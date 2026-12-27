package blcosmetics.net;

import java.util.HexFormat;
import java.util.List;

/**
 * The Track stream's transport pieces: HPACK decoding against RFC 7541's own examples (C.4.1 Huffman request, C.6.1-2
 * Huffman responses sharing a dynamic table), the literal encoding round trip, and the reconnect backoff (A4-H1: every
 * open takes a step, and a stream that ends at once can't be reopened before that step has passed).
 */
public final class TrackTest {
  public static void main(String[] args) throws Exception {
    hpackRfcExamples();
    hpackRoundTrip();
    backoff();
    System.out.println("TrackTest ok");
  }

  private static void hpackRfcExamples() throws Exception {
    Hpack.Decoder request = new Hpack.Decoder();
    check(request.decode(hex("828684418cf1e3c2e5f23a6ba0ab90f4ff")).equals(List.of(
        new Hpack.Field(":method", "GET"), new Hpack.Field(":scheme", "http"), new Hpack.Field(":path", "/"),
        new Hpack.Field(":authority", "www.example.com"))), "C.4.1");
    Hpack.Decoder response = new Hpack.Decoder();
    List<Hpack.Field> first = response.decode(hex("488264025885aec3771a4b6196d07abe941054d444a8200595040b8166e082a62d1bff"
        + "6e919d29ad171863c78f0b97c8e9ae82ae43d3"));
    check(first.equals(List.of(new Hpack.Field(":status", "302"), new Hpack.Field("cache-control", "private"),
        new Hpack.Field("date", "Mon, 21 Oct 2013 20:13:21 GMT"), new Hpack.Field("location", "https://www.example.com"))), "C.6.1 " + first);
    List<Hpack.Field> second = response.decode(hex("4883640effc1c0bf"));
    check(second.equals(List.of(new Hpack.Field(":status", "307"), new Hpack.Field("cache-control", "private"),
        new Hpack.Field("date", "Mon, 21 Oct 2013 20:13:21 GMT"), new Hpack.Field("location", "https://www.example.com"))), "C.6.2 " + second);
  }

  private static void hpackRoundTrip() throws Exception {
    List<Hpack.Field> fields = List.of(new Hpack.Field(":path", "/playertracker.PlayerTracker/Track"),
        new Hpack.Field("user-agent", "x".repeat(300)));
    check(new Hpack.Decoder().decode(Hpack.encode(fields)).equals(fields), "literal round trip");
  }

  private static void backoff() throws Exception {
    PlayerTracker.Backoff b = new PlayerTracker.Backoff();
    check(b.ready(), "first open allowed");
    b.opened();
    check(!b.ready(), "a stream that ended at once can't reopen before its step");
    long step = PlayerTracker.BACKOFF_INITIAL_MS;
    for (int i = 0; i < 20; i++) {
      step = Math.min((long) (step * PlayerTracker.BACKOFF_MULTIPLIER), PlayerTracker.BACKOFF_MAX_MS);
      check(b.delay() == step, "step " + i + ": " + b.delay());
      b.opened();
    }
    check(b.delay() == PlayerTracker.BACKOFF_MAX_MS, "capped");
    b.reset();
    check(b.delay() == PlayerTracker.BACKOFF_INITIAL_MS, "reset after a message");
  }

  private static byte[] hex(String s) {
    return HexFormat.of().parseHex(s);
  }

  private static void check(boolean ok, String what) {
    if (!ok) throw new AssertionError(what);
  }
}
