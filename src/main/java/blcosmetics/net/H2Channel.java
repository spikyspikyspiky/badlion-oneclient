package blcosmetics.net;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * One gRPC channel to a host: a single HTTP/2 connection that carries every call, as Badlion's native client keeps one
 * channel per location ({@code GRPCWrapper::AddLocation}, libbadlion_electron.dylib 0x40230-0x40424) for the Track
 * stream and all unary calls. Its channel arguments are {@code grpc.keepalive_time_ms} 25000,
 * {@code grpc.keepalive_timeout_ms} 10000, {@code grpc.keepalive_permit_without_calls} 1,
 * {@code grpc.http2.min_time_between_pings_ms} 25000, {@code grpc.http2.max_pings_without_data} 0 and
 * {@code grpc.http2.bdp_probe} 1: a PING after 25 s without traffic (also with no call open), and the connection is
 * closed when its ACK takes over 10 s. No idle timeout is set, so gRPC's default applies: the connection is closed after
 * 30 minutes without an open call ({@code grpc.client_idle_timeout_ms}). A call after the connection dropped connects
 * again (the Track stream's reconnect backoff is {@link PlayerTracker}'s). The JDK's HTTP client can't send PINGs or
 * share its connection with this one, so all of it is here (requests carry literal headers; responses are fully
 * decoded by {@link Hpack}).
 *
 * <p>A call's listener runs on the connection's reader thread; {@link Listener#closed} is called exactly once per call.
 */
final class H2Channel {
  /** Keepalive as {@code AddLocation} sets it; gRPC core's default client idle timeout. */
  static final long KEEPALIVE_TIME_MS = 25_000, KEEPALIVE_TIMEOUT_MS = 10_000, IDLE_TIMEOUT_MS = 30 * 60_000;
  private static final int DATA = 0, HEADERS = 1, RST_STREAM = 3, SETTINGS = 4, PING = 6, GOAWAY = 7, WINDOW_UPDATE = 8,
      CONTINUATION = 9;
  private static final int END_STREAM = 0x1, ACK = 0x1, END_HEADERS = 0x4, PADDED = 0x8, PRIORITY = 0x20;
  private static final int MAX_FRAME = 16_384;
  private static final ScheduledExecutorService TIMER = Executors.newSingleThreadScheduledExecutor(r -> {
    Thread t = new Thread(r, "Badlion gRPC keepalive");
    t.setDaemon(true);
    return t;
  });

  /** launchermessenger.badlion.net, the one location the mod talks gRPC to. */
  static final H2Channel BADLION = new H2Channel("launchermessenger.badlion.net");
  /** {@code -Dblcosmetics.logRequests}: each call's connection number, and connects and drops, are logged too. */
  private static final boolean LOG = Boolean.getBoolean("blcosmetics.logRequests");
  private static final java.util.concurrent.atomic.AtomicInteger SERIAL = new java.util.concurrent.atomic.AtomicInteger();

  interface Listener {
    /** The response headers (or a trailers-only response, then {@code grpcStatus} is set and {@link #closed} follows). */
    default void headers(int httpStatus, Integer grpcStatus, Map<String, String> headers) {}

    /** One gRPC message (the protobuf bytes). */
    default void message(byte[] proto) {}

    /** The call ended: the trailers' {@code grpc-status} if there were any, and a short reason. */
    void closed(Integer grpcStatus, int httpStatus, String reason);
  }

  /** A finished unary call: HTTP status, {@code grpc-status} (null if none), the response headers, the reply message. */
  record Response(int httpStatus, Integer grpcStatus, Map<String, String> headers, byte[] message) {}

  private final String host;
  private Connection connection;
  /** Switched off ({@link blcosmetics.ModSwitch}): no connection is opened and every call fails at once. Guarded by this. */
  private boolean off;

  H2Channel(String host) {
    this.host = host;
  }

  /**
   * Closes the connection (its calls end with "closed") so the next call opens a new one: on an account switch, so two
   * accounts' calls never share a TLS connection (audit 6 M4).
   */
  void drop() {
    drop("account changed");
  }

  private void drop(String reason) {
    Connection c;
    synchronized (this) {
      c = connection;
      connection = null;
    }
    if (c != null) {
      if (LOG) blcosmetics.BadlionCosmetics.LOG.info("[request] connection #{} closed ({})", c.serial, reason);
      c.fail(reason);
    }
  }

  /**
   * The master switch ({@link blcosmetics.ModSwitch}). Off closes the connection (its calls, the Track stream among
   * them, end with "switched off", and its keepalive stops) and refuses every call until it is on again; on, the next
   * call connects as after any drop.
   */
  void setOn(boolean on) {
    synchronized (this) {
      off = !on;
    }
    if (!on) drop("switched off");
  }

  /** Opens a call (a bidi stream) on the channel's connection, connecting first if there is none. */
  Call open(String path, List<Hpack.Field> extraHeaders, Listener listener) throws IOException {
    Connection c;
    synchronized (this) {
      if (off) throw new blcosmetics.ModSwitch.Off();
      if (connection == null || !connection.usable()) {
        connection = Connection.connect(host);
        if (LOG) blcosmetics.BadlionCosmetics.LOG.info("[request] connection #{} to {}", connection.serial, host);
      }
      c = connection;
    }
    if (LOG) blcosmetics.BadlionCosmetics.LOG.info("[request]   {} on connection #{}", path.substring(path.lastIndexOf('/') + 1), c.serial);
    return c.open(host, path, extraHeaders, listener);
  }

  /** One unary call: sends {@code proto} as the only message, half-closes and waits up to {@code timeoutMs} for the end. */
  Response unary(String path, List<Hpack.Field> extraHeaders, byte[] proto, long timeoutMs) throws IOException, InterruptedException {
    CompletableFuture<Response> done = new CompletableFuture<>();
    Listener collect = new Listener() {
      int http;
      Map<String, String> headers = Map.of();
      byte[] message;

      @Override
      public void headers(int httpStatus, Integer grpcStatus, Map<String, String> h) {
        http = httpStatus;
        headers = h;
      }

      @Override
      public void message(byte[] m) {
        if (message == null) message = m;
      }

      @Override
      public void closed(Integer grpcStatus, int httpStatus, String reason) {
        if (http == 0 && httpStatus == 0) done.completeExceptionally(new IOException(reason));
        else done.complete(new Response(httpStatus != 0 ? httpStatus : http, grpcStatus, headers, message));
      }
    };
    Call call = open(path, extraHeaders, collect);
    if (!call.send(proto, true, timeoutMs)) throw new IOException("send failed");
    try {
      return done.get(timeoutMs, TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      call.cancel();
      throw new IOException("timed out");
    } catch (ExecutionException e) {
      throw e.getCause() instanceof IOException io ? io : new IOException(e.getCause());
    }
  }

  /** One stream of a connection. */
  static final class Call {
    private final Connection conn;
    final int id;
    final Listener listener;
    private long sendWindow;
    // Written on the reader thread, also read from the keepalive timer's fail() (audit 17 A5-I1).
    private volatile int httpStatus;
    private volatile Integer grpcStatus;
    private boolean gotHeaders, headersEndStream;
    private volatile String encoding = "identity";
    private ByteArrayOutputStream headerBlock;
    private final ByteArrayOutputStream pending = new ByteArrayOutputStream();
    private volatile boolean closed;

    private Call(Connection conn, int id, Listener listener, long sendWindow) {
      this.conn = conn;
      this.id = id;
      this.listener = listener;
      this.sendWindow = sendWindow;
    }

    /** Sends one message; see {@link Connection#send}. */
    boolean send(byte[] proto, long timeoutMs) {
      return conn.send(this, proto, false, timeoutMs);
    }

    boolean send(byte[] proto, boolean endStream, long timeoutMs) {
      return conn.send(this, proto, endStream, timeoutMs);
    }

    /** Ends the call from our side (RST_STREAM CANCEL); the connection stays up for the other calls. */
    void cancel() {
      conn.cancel(this);
    }

    boolean isClosed() {
      return closed;
    }
  }

  /** One TLS connection with ALPN h2 and the streams on it. */
  static final class Connection {
    private final Socket socket;
    /**
     * Buffered, and flushed after each group of frames: every write to a TLS socket is a record (and a segment) of its
     * own, so unbuffered a frame went out as two (its 9-byte header, then its payload), and a keepalive PING was two
     * socket writes. gRPC core writes a batch of frames at once, as this now does; the frames are unchanged.
     */
    private final OutputStream out;
    private final Hpack.Decoder decoder = new Hpack.Decoder();
    private final Map<Integer, Call> calls = new ConcurrentHashMap<>();
    private final Object windowLock = new Object();
    private long sendWindowConn = 65_535;
    private int peerInitialWindow = 65_535;
    private int nextId = 1;
    private volatile boolean closed, goingAway;
    private volatile long lastPingSent, lastReceived = System.nanoTime(), lastActive = System.nanoTime();
    private volatile boolean pingOutstanding;
    private final ScheduledFuture<?> keepalive;
    /** Numbers the connections for the request log. */
    final int serial = SERIAL.incrementAndGet();

    private Connection(Socket socket) throws IOException {
      this.socket = socket;
      this.out = new BufferedOutputStream(socket.getOutputStream(), 9 + MAX_FRAME);
      synchronized (out) {
        out.write("PRI * HTTP/2.0\r\n\r\nSM\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
        frame(SETTINGS, 0, 0, new byte[] {0, 2, 0, 0, 0, 0}); // ENABLE_PUSH 0
        out.flush();
      }
      keepalive = TIMER.scheduleWithFixedDelay(this::keepalive, 1, 1, TimeUnit.SECONDS);
      Thread reader = new Thread(this::read, "Badlion gRPC reader");
      reader.setDaemon(true);
      reader.start();
    }

    static Connection connect(String host) throws IOException {
      return new Connection(tls(host, new InetSocketAddress(host, 443)));
    }

    /**
     * A TLS socket to {@code address} for {@code host}: SNI {@code host}, ALPN h2, and the certificate checked against
     * {@code host} (endpoint identification "HTTPS"; a JDK SSLSocket checks no hostname without it, A5-H1), as gRPC
     * core always does.
     */
    static SSLSocket tls(String host, InetSocketAddress address) throws IOException {
      Socket raw = new Socket();
      raw.connect(address, 10_000);
      SSLSocket tls = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(raw, host, 443, true);
      SSLParameters p = tls.getSSLParameters();
      p.setApplicationProtocols(new String[] {"h2"});
      p.setServerNames(List.of(new javax.net.ssl.SNIHostName(host)));
      p.setEndpointIdentificationAlgorithm("HTTPS");
      tls.setSSLParameters(p);
      // A middlebox that takes the TCP connection but never answers TLS would otherwise hang the handshake, and with it
      // every call waiting on the channel's lock, for the session (audit 6 M2). Reads after it block (the reader thread).
      tls.setSoTimeout(10_000);
      try {
        tls.startHandshake();
      } catch (IOException e) {
        tls.close();
        throw e;
      }
      tls.setSoTimeout(0);
      if (!"h2".equals(tls.getApplicationProtocol())) {
        tls.close();
        throw new IOException("no HTTP/2");
      }
      return tls;
    }

    boolean usable() {
      return !closed && !goingAway && nextId < Integer.MAX_VALUE / 2;
    }

    Call open(String host, String path, List<Hpack.Field> extraHeaders, Listener listener) throws IOException {
      List<Hpack.Field> h = new ArrayList<>();
      h.add(new Hpack.Field(":method", "POST"));
      h.add(new Hpack.Field(":scheme", "https"));
      h.add(new Hpack.Field(":path", path));
      h.add(new Hpack.Field(":authority", host));
      h.add(new Hpack.Field("content-type", "application/grpc"));
      h.add(new Hpack.Field("te", "trailers"));
      h.addAll(extraHeaders);
      byte[] block = Hpack.encode(h);
      Call call;
      synchronized (out) { // ids must reach the wire in order
        if (closed) throw new IOException("connection closed");
        synchronized (windowLock) {
          call = new Call(this, nextId, listener, peerInitialWindow);
        }
        nextId += 2;
        calls.put(call.id, call);
        lastActive = System.nanoTime();
        frame(HEADERS, END_HEADERS, call.id, block);
        out.flush();
      }
      return call;
    }

    /**
     * Sends one gRPC message (uncompressed), with END_STREAM when {@code endStream}. Waits up to {@code timeoutMs} for
     * flow-control credit; false (and the call is closed) if it can't be sent, so a stalled stream never blocks the
     * caller for good (A4-L4).
     */
    boolean send(Call call, byte[] proto, boolean endStream, long timeoutMs) {
      if (call.closed) return false;
      ByteBuffer msg = ByteBuffer.allocate(5 + proto.length);
      msg.put((byte) 0).putInt(proto.length).put(proto);
      byte[] bytes = msg.array();
      long deadline = System.currentTimeMillis() + timeoutMs;
      try {
        int off = 0;
        while (off < bytes.length) {
          int n;
          synchronized (windowLock) {
            while (!call.closed && Math.min(sendWindowConn, call.sendWindow) <= 0) {
              long left = deadline - System.currentTimeMillis();
              if (left <= 0) {
                cancel(call);
                finish(call, null, "send stalled");
                return false;
              }
              windowLock.wait(left);
            }
            if (call.closed) return false;
            n = (int) Math.min(Math.min(bytes.length - off, MAX_FRAME), Math.min(sendWindowConn, call.sendWindow));
            sendWindowConn -= n;
            call.sendWindow -= n;
          }
          byte[] chunk = java.util.Arrays.copyOfRange(bytes, off, off + n);
          off += n;
          synchronized (out) {
            frame(DATA, endStream && off == bytes.length ? END_STREAM : 0, call.id, chunk);
            out.flush();
          }
        }
        lastActive = System.nanoTime();
        return true;
      } catch (IOException | InterruptedException e) {
        fail(e.getClass().getSimpleName());
        return false;
      }
    }

    void cancel(Call call) {
      if (call.closed) return;
      try {
        synchronized (out) {
          frame(RST_STREAM, 0, call.id, new byte[] {0, 0, 0, 8});
          out.flush();
        }
      } catch (IOException ignored) {
        // the connection is going anyway
      }
      finish(call, null, "cancelled");
    }

    /**
     * gRPC core's keepalive: a PING after 25 s without traffic, the connection closed if its ACK takes over 10 s (data
     * counts as alive); and the idle timeout once no call has been open for 30 minutes.
     */
    private void keepalive() {
      if (closed) return;
      long now = System.nanoTime();
      if (calls.isEmpty() && now - lastActive > TimeUnit.MILLISECONDS.toNanos(IDLE_TIMEOUT_MS)) {
        fail("idle");
        return;
      }
      if (pingOutstanding) {
        if (lastReceived > lastPingSent) pingOutstanding = false;
        else if (now - lastPingSent > TimeUnit.MILLISECONDS.toNanos(KEEPALIVE_TIMEOUT_MS)) fail("keepalive timeout");
        return;
      }
      if (now - Math.max(lastPingSent, lastReceived) >= TimeUnit.MILLISECONDS.toNanos(KEEPALIVE_TIME_MS)) {
        try {
          synchronized (out) {
            frame(PING, 0, 0, new byte[8]);
            out.flush();
          }
          lastPingSent = System.nanoTime();
          pingOutstanding = true;
        } catch (IOException e) {
          fail("ping failed");
        }
      }
    }

    private void frame(int type, int flags, int stream, byte[] payload) throws IOException {
      byte[] h = new byte[9];
      h[0] = (byte) (payload.length >>> 16);
      h[1] = (byte) (payload.length >>> 8);
      h[2] = (byte) payload.length;
      h[3] = (byte) type;
      h[4] = (byte) flags;
      h[5] = (byte) (stream >>> 24);
      h[6] = (byte) (stream >>> 16);
      h[7] = (byte) (stream >>> 8);
      h[8] = (byte) stream;
      out.write(h);
      out.write(payload);
    }

    private void read() {
      String reason = "ended";
      // Header blocks are decoded in arrival order on one HPACK state, also for streams no longer known here.
      ByteArrayOutputStream orphanBlock = null;
      try (DataInputStream in = new DataInputStream(socket.getInputStream())) {
        while (true) {
          int len = (in.readUnsignedByte() << 16) | in.readUnsignedShort();
          int type = in.readUnsignedByte(), flags = in.readUnsignedByte(), stream = in.readInt() & 0x7FFFFFFF;
          if (len > 1 << 20) throw new IOException("frame too large");
          byte[] payload = in.readNBytes(len);
          if (payload.length < len) throw new IOException("truncated frame");
          lastReceived = System.nanoTime();
          Call call = stream == 0 ? null : calls.get(stream);
          switch (type) {
            case SETTINGS -> {
              if ((flags & ACK) == 0) {
                settings(payload);
                synchronized (out) {
                  frame(SETTINGS, ACK, 0, new byte[0]);
                  out.flush();
                }
              }
            }
            case PING -> {
              if ((flags & ACK) == 0) {
                synchronized (out) {
                  frame(PING, ACK, 0, payload);
                  out.flush();
                }
              } else pingOutstanding = false;
            }
            case WINDOW_UPDATE -> {
              int inc = ByteBuffer.wrap(payload).getInt() & 0x7FFFFFFF;
              synchronized (windowLock) {
                if (stream == 0) sendWindowConn += inc;
                else if (call != null) call.sendWindow += inc;
                windowLock.notifyAll();
              }
            }
            case GOAWAY -> { // no new calls here; calls above the last stream id were never seen by the server
              goingAway = true;
              int last = ByteBuffer.wrap(payload).getInt() & 0x7FFFFFFF;
              for (Call c : List.copyOf(calls.values())) if (c.id > last) finish(c, null, "GOAWAY");
              if (calls.isEmpty()) return;
            }
            case RST_STREAM -> {
              if (call != null) finish(call, null, "reset (" + ByteBuffer.wrap(payload).getInt() + ")");
            }
            case HEADERS, CONTINUATION -> {
              int off = 0, end = payload.length;
              if (type == HEADERS) {
                if ((flags & PADDED) != 0) {
                  end -= payload[0] & 0xFF;
                  off = 1;
                }
                if ((flags & PRIORITY) != 0) off += 5;
              }
              ByteArrayOutputStream block;
              if (call != null) {
                if (type == HEADERS) {
                  call.headerBlock = new ByteArrayOutputStream();
                  call.headersEndStream = (flags & END_STREAM) != 0;
                }
                block = call.headerBlock;
              } else {
                if (type == HEADERS) orphanBlock = new ByteArrayOutputStream();
                block = orphanBlock;
              }
              if (block == null) throw new IOException("stray CONTINUATION");
              block.write(payload, off, Math.max(0, end - off));
              if ((flags & END_HEADERS) != 0) {
                List<Hpack.Field> fields = decoder.decode(block.toByteArray());
                if (call == null) {
                  orphanBlock = null;
                  break;
                }
                call.headerBlock = null;
                headers(call, fields);
              }
            }
            case DATA -> {
              int off = 0, end = payload.length;
              if ((flags & PADDED) != 0) {
                end -= payload[0] & 0xFF;
                off = 1;
              }
              if (call != null) {
                call.pending.write(payload, off, Math.max(0, end - off));
                try {
                  messages(call);
                } catch (IOException bad) {
                  cancel(call);
                }
              }
              if (len > 0) {
                byte[] inc = ByteBuffer.allocate(4).putInt(len).array();
                synchronized (out) {
                  frame(WINDOW_UPDATE, 0, 0, inc);
                  if ((flags & END_STREAM) == 0 && call != null && !call.closed) frame(WINDOW_UPDATE, 0, stream, inc);
                  out.flush();
                }
              }
              if ((flags & END_STREAM) != 0 && call != null) finish(call, null, "ended without trailers");
            }
            default -> { } // PRIORITY, PUSH_PROMISE (disabled) and unknown frames are ignored
          }
          if (goingAway && calls.isEmpty()) return;
        }
      } catch (Exception e) {
        reason = closed ? "closed" : e.getClass().getSimpleName();
      } finally {
        fail(reason);
      }
    }

    private void headers(Call call, List<Hpack.Field> fields) {
      Integer status = null;
      Map<String, String> all = new java.util.HashMap<>();
      for (Hpack.Field f : fields) {
        all.put(f.name(), f.value());
        switch (f.name()) {
          case ":status" -> call.httpStatus = Integer.parseInt(f.value());
          case "grpc-status" -> status = Integer.parseInt(f.value());
          case "grpc-encoding" -> call.encoding = f.value();
          default -> { }
        }
      }
      if (!call.gotHeaders) {
        call.gotHeaders = true;
        call.listener.headers(call.httpStatus, status, Map.copyOf(all));
      }
      if (status != null) call.grpcStatus = status;
      if (call.headersEndStream || call.httpStatus != 200)
        finish(call, call.grpcStatus, call.httpStatus != 200 ? "HTTP " + call.httpStatus : "ended");
    }

    private void settings(byte[] p) {
      ByteBuffer b = ByteBuffer.wrap(p);
      while (b.remaining() >= 6) {
        int id = b.getShort() & 0xFFFF, value = b.getInt();
        if (id == 4) { // INITIAL_WINDOW_SIZE applies to every stream's window
          synchronized (windowLock) {
            for (Call c : calls.values()) c.sendWindow += value - peerInitialWindow;
            peerInitialWindow = value;
            windowLock.notifyAll();
          }
        }
      }
    }

    /** Splits complete gRPC messages off the call's buffer. */
    private void messages(Call call) throws IOException {
      byte[] all = call.pending.toByteArray();
      int pos = 0;
      while (all.length - pos >= 5) {
        int compressed = all[pos];
        int n = ByteBuffer.wrap(all, pos + 1, 4).getInt();
        if (n < 0 || n > 1 << 22) throw new IOException("bad gRPC message");
        if (all.length - pos - 5 < n) break;
        byte[] msg = java.util.Arrays.copyOfRange(all, pos + 5, pos + 5 + n);
        if (compressed != 0) msg = inflate(call.encoding, msg);
        pos += 5 + n;
        call.listener.message(msg);
      }
      call.pending.reset();
      call.pending.write(all, pos, all.length - pos);
    }

    private static byte[] inflate(String encoding, byte[] msg) throws IOException {
      InputStream in = switch (encoding) {
        case "gzip" -> new GZIPInputStream(new java.io.ByteArrayInputStream(msg));
        case "deflate" -> new InflaterInputStream(new java.io.ByteArrayInputStream(msg));
        default -> throw new IOException("unsupported grpc-encoding");
      };
      try (in) {
        return in.readAllBytes();
      }
    }

    /** Ends one call (once): it leaves the connection and its listener hears why. */
    private void finish(Call call, Integer grpcStatus, String reason) {
      synchronized (call) {
        if (call.closed) return;
        call.closed = true;
      }
      calls.remove(call.id);
      lastActive = System.nanoTime();
      synchronized (windowLock) {
        windowLock.notifyAll();
      }
      call.listener.closed(grpcStatus != null ? grpcStatus : call.grpcStatus, call.httpStatus, reason);
    }

    /** The connection is gone: every open call ends with {@code reason}. */
    private void fail(String reason) {
      synchronized (this) {
        if (closed) return;
        closed = true;
      }
      keepalive.cancel(false);
      try {
        socket.close();
      } catch (IOException ignored) {
        // already closed
      }
      for (Call c : List.copyOf(calls.values())) finish(c, null, reason);
    }
  }
}
