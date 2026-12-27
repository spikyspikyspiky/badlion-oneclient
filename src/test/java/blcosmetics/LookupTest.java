package blcosmetics;

import blcosmetics.net.CosmeticLookup;
import blcosmetics.net.Grpc;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** HasCosmeticBulk framing and reply parsing (abx_0 / response.c semantics). */
public final class LookupTest {
  public static void main(String[] args) throws Exception {
    String request = "{\"uuids\":[\"00000000-0000-4000-8000-000000000000\"]}";
    byte[] framed = Grpc.frame(request);
    check(framed[0] == 0, "uncompressed flag");
    int length = (framed[1] & 255) << 24 | (framed[2] & 255) << 16 | (framed[3] & 255) << 8 | framed[4] & 255;
    check(length == framed.length - 5, "gRPC length prefix");
    check(framed[5] == 0x0A, "protobuf field 1, length-delimited");
    check(Grpc.unframe(framed).equals(request), "round trip");

    // A 300-byte JSON needs a two-byte varint.
    String longJson = "{\"uuids\":[" + "\"x\",".repeat(70) + "\"y\"]}";
    check(Grpc.unframe(Grpc.frame(longJson)).equals(longJson), "multi-byte varint");

    String reply = Files.readString(Path.of("tests/fixtures/has-cosmetic-bulk.json"), StandardCharsets.UTF_8);
    List<List<Equipped>> players = CosmeticLookup.parse(reply, 5);
    check(players.size() == 5, "one entry per requested player");
    List<Equipped> first = players.get(0);
    check(first.size() == 3, "unknown types are dropped: " + first);
    Equipped cape = first.get(0);
    check(cape.type == CosmeticType.CAPE && cape.id == 147, "cape record");
    check(cape.cloakStyle == Equipped.CloakStyle.RECTANGLE && !cape.shoulders, "cape global data");
    check(first.get(2).data == null, "missing o stays null (Badlion: no tint)");
    check(players.get(1).isEmpty(), "empty d list");
    check(players.get(2) == null, "null element: not cached");
    Equipped wings = players.get(3).get(0);
    check(wings.type == CosmeticType.WINGS && wings.cloakStyle == Equipped.CloakStyle.DYNAMIC_CURVE, "single-record element");
    check(players.get(4) == null, "missing trailing element");
    check(first.get(1).cloakStyle == Equipped.CloakStyle.DYNAMIC_CURVE, "non-cape default");

    boolean failed = false;
    try {
      CosmeticLookup.parse("{\"error\":\"rate_limited\"}", 1);
    } catch (java.io.IOException expected) {
      failed = true;
    }
    check(failed, "a reply containing error is a failure (abx_0 re-queues)");
    System.out.println("LookupTest ok");
  }

  static void check(boolean ok, String what) {
    if (!ok) throw new AssertionError(what);
  }
}
