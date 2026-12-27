package blcosmetics.net;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * A blocking wrapper over the JDK {@link WebSocket} so the sign-in protocols ({@link SignIn}) read top to bottom on
 * their worker thread instead of as callback state machines. The JDK client is used so the mod adds no websocket
 * dependency. Fragmented text and binary frames are reassembled into whole messages before they reach {@link #recv}.
 */
final class Ws implements AutoCloseable {
  /** One received message: text or binary (never both). */
  record Message(String text, byte[] binary) {}

  /**
   * The peer closed the socket. The message is fixed ("websocket closed"); the server's close reason is kept only for
   * {@link #reasonHas} checks and never reaches a log or F3.
   */
  static final class Closed extends IOException {
    private final String reason;

    Closed(String reason) {
      super("websocket closed");
      this.reason = reason == null ? "" : reason;
    }

    /** Whether the close reason contains {@code marker} (e.g. Lunar authenticator's "HTTP_ERROR_204"). */
    boolean reasonHas(String marker) {
      return reason.contains(marker);
    }
  }

  private final WebSocket socket;
  private final BlockingQueue<Object> inbox; // Message, Throwable, or Closed

  private Ws(WebSocket socket, BlockingQueue<Object> inbox) {
    this.socket = socket;
    this.inbox = inbox;
  }

  static Ws connect(HttpClient http, String uri, Map<String, String> headers, int timeoutMs) throws IOException {
    BlockingQueue<Object> inbox = new LinkedBlockingQueue<>();
    WebSocket.Builder builder = http.newWebSocketBuilder().connectTimeout(Duration.ofMillis(timeoutMs));
    headers.forEach(builder::header);
    WebSocket.Listener listener = new WebSocket.Listener() {
      private final StringBuilder text = new StringBuilder();
      private ByteArrayOutputStream bin;

      public void onOpen(WebSocket ws) {
        ws.request(1);
      }

      public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
        text.append(data);
        if (last) {
          inbox.add(new Message(text.toString(), null));
          text.setLength(0);
        }
        ws.request(1);
        return null;
      }

      public CompletionStage<?> onBinary(WebSocket ws, ByteBuffer data, boolean last) {
        if (bin == null) bin = new ByteArrayOutputStream();
        byte[] chunk = new byte[data.remaining()];
        data.get(chunk);
        bin.write(chunk, 0, chunk.length);
        if (last) {
          inbox.add(new Message(null, bin.toByteArray()));
          bin = null;
        }
        ws.request(1);
        return null;
      }

      public CompletionStage<?> onClose(WebSocket ws, int statusCode, String reason) {
        inbox.add(new Closed(reason));
        return null;
      }

      public void onError(WebSocket ws, Throwable error) {
        inbox.add(error);
      }
    };
    try {
      WebSocket socket = builder.buildAsync(URI.create(uri), listener).get(timeoutMs, TimeUnit.MILLISECONDS);
      return new Ws(socket, inbox);
    } catch (ExecutionException e) {
      // A 403 on the upgrade is a refusal that a retry won't change (A2-M1).
      if (e.getCause() instanceof WebSocketHandshakeException h && h.getResponse().statusCode() == 403)
        throw new SignIn.Failure("websocket refused (HTTP 403)", true, true);
      throw new IOException("websocket connect failed: " + SignIn.brief(e), e);
    } catch (Exception e) {
      throw new IOException("websocket connect failed: " + SignIn.brief(e), e);
    }
  }

  /** The next whole message, or throws on close/error/timeout. */
  Message recv(int timeoutMs) throws IOException {
    Message message = poll(timeoutMs);
    if (message == null) throw new IOException("websocket read timed out");
    return message;
  }

  /** The next whole message, or null after {@code timeoutMs}; throws on close/error. */
  Message poll(int timeoutMs) throws IOException {
    try {
      Object item = inbox.poll(timeoutMs, TimeUnit.MILLISECONDS);
      if (item == null) return null;
      if (item instanceof Closed closed) throw closed;
      if (item instanceof Throwable t) throw new IOException("websocket error: " + SignIn.brief(t), t);
      return (Message) item;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IOException("interrupted");
    }
  }

  void sendText(String s) {
    socket.sendText(s, true).join();
  }

  void sendBinary(byte[] b) {
    socket.sendBinary(ByteBuffer.wrap(b), true).join();
  }

  @Override
  public void close() {
    try {
      socket.sendClose(WebSocket.NORMAL_CLOSURE, "").join();
    } catch (RuntimeException ignored) {
    }
  }
}
