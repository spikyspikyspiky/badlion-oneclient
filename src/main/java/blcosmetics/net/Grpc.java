package blcosmetics.net;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/**
 * gRPC framing for Badlion's JSON-in-protobuf messages. Every cosmetics RPC wraps one JSON string as protobuf field 1
 * ({@code HasCosmeticBulkRequest.requests} / {@code HasCosmeticBulkResponse.responses}, cosmetics.proto in the native
 * library), sent as one uncompressed gRPC message: flag byte 0, a big-endian length, the protobuf bytes.
 */
public final class Grpc {
  private Grpc() {}

  /** The request body for one JSON message. */
  public static byte[] frame(String json) {
    byte[] text = json.getBytes(StandardCharsets.UTF_8);
    ByteArrayOutputStream proto = new ByteArrayOutputStream(text.length + 6);
    proto.write(0x0A); // field 1, length-delimited
    writeVarint(proto, text.length);
    proto.writeBytes(text);
    ByteBuffer out = ByteBuffer.allocate(5 + proto.size());
    out.put((byte) 0).putInt(proto.size()).put(proto.toByteArray());
    return out.array();
  }

  /** The JSON string in a unary response body (one framed message; field 1). */
  public static String unframe(byte[] body) throws IOException {
    if (body.length < 5) throw new IOException("Empty gRPC response");
    ByteBuffer in = ByteBuffer.wrap(body);
    if (in.get() != 0) throw new IOException("Compressed gRPC responses aren't supported");
    int length = in.getInt();
    if (length < 0 || length > in.remaining()) throw new IOException("Truncated gRPC message");
    byte[] proto = new byte[length];
    in.get(proto);
    return json(proto);
  }

  /** The JSON string in a message's protobuf (field 1). Other protobuf fields are skipped. */
  public static String json(byte[] message) throws IOException {
    ByteBuffer proto = ByteBuffer.wrap(message);
    String json = null;
    while (proto.hasRemaining()) {
      int key = readVarint(proto), field = key >>> 3, wire = key & 7;
      switch (wire) {
        case 0 -> readVarint(proto);
        case 1 -> skip(proto, 8);
        case 2 -> {
          int n = readVarint(proto);
          if (n < 0 || n > proto.remaining()) throw new IOException("Truncated protobuf field");
          byte[] bytes = new byte[n];
          proto.get(bytes);
          if (field == 1) json = new String(bytes, StandardCharsets.UTF_8);
        }
        case 5 -> skip(proto, 4);
        default -> throw new IOException("Unsupported protobuf wire type " + wire);
      }
    }
    if (json == null) throw new IOException("gRPC response has no JSON field");
    return json;
  }

  private static void skip(ByteBuffer b, int n) throws IOException {
    if (b.remaining() < n) throw new IOException("Truncated protobuf field");
    b.position(b.position() + n);
  }

  static void writeVarint(ByteArrayOutputStream out, int value) {
    while ((value & ~0x7F) != 0) {
      out.write((value & 0x7F) | 0x80);
      value >>>= 7;
    }
    out.write(value);
  }

  static int readVarint(ByteBuffer in) throws IOException {
    int value = 0;
    for (int shift = 0; shift < 35; shift += 7) {
      if (!in.hasRemaining()) throw new IOException("Truncated varint");
      int b = in.get() & 0xFF;
      value |= (b & 0x7F) << shift;
      if ((b & 0x80) == 0) return value;
    }
    throw new IOException("Varint too long");
  }
}
