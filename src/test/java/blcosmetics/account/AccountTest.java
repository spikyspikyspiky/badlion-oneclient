package blcosmetics.account;

import blcosmetics.CosmeticType;
import blcosmetics.Equipped;
import blcosmetics.net.BadlionApi;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Own-list rules without the network: the owned reply parses as Badlion's Gson would ({@link Account#parse}), only
 * active items render, and (A2-H1) your list lives in {@link Account}, apart from the other-player lookup cache (which
 * expires and is cleared on world unload), and is only returned for its own account.
 */
public final class AccountTest {
  public static void main(String[] args) throws Exception {
    UUID me = UUID.fromString("00000000-0000-4000-8000-000000000001");
    UUID other = UUID.fromString("00000000-0000-4000-8000-000000000002");
    String json = "{\"cosmetics\":[{\"cosmeticId\":1438,\"cosmeticType\":\"CAPE\",\"cosmeticData\":{},\"active\":true,"
        + "\"sourceData\":{\"source\":\"LUNAR\"}},{\"cosmeticId\":45,\"cosmeticType\":\"EMOTE\",\"cosmeticData\":"
        + "{\"locked\":true},\"active\":false},{\"cosmeticId\":3,\"cosmeticType\":\"NOT_A_TYPE\",\"active\":true}]}";
    List<Cosmetic> owned = new ArrayList<>(Account.parse(json, false));
    check(owned.size() == 2, "unknown type dropped");
    check(owned.get(0).source().equals("UNRECOGNIZED") && owned.get(1).locked(), "source and locked flags");
    check(Account.parse("{\"error\":\"rate_limited\"}", false) == null, "error reply is a failure");

    Account account = new Account(new BadlionApi(false));
    account.set(new BadlionApi.Identity(me, "jwt"), owned);
    List<Equipped> mine = account.equipped(me);
    check(mine.size() == 1 && mine.get(0).type == CosmeticType.CAPE && mine.get(0).id == 1438, "only active items render");

    check(account.equipped(me) == mine, "own list stays until it changes");
    check(account.equipped(other) == null, "own list is only returned for its account");
    accountSwitch(me, owned);
    System.out.println("AccountTest ok");
  }

  /**
   * Stage 12, an in-game account switch: {@link Account#clear} forgets the list and identity and bumps the generation and
   * the version (the open menus rebuild on the version); a sign-in that started before it sends nothing more and
   * installs nothing ({@link Account#load} with its starting generation; this throws before any request, so no network).
   */
  private static void accountSwitch(UUID me, List<Cosmetic> owned) throws Exception {
    Account account = new Account(new BadlionApi(false));
    BadlionApi.Identity id = new BadlionApi.Identity(me, "jwt");
    account.set(id, owned);
    int started = account.generation(), version = account.version();
    account.clear();
    check(account.generation() != started, "clear() starts a new generation");
    check(account.version() != version, "clear() changes the version, so open menus rebuild");
    check(account.identity() == null && account.owned() == null && account.equipped(me) == null, "clear() forgets the old account");
    try {
      account.load(id, started);
      check(false, "a sign-in overtaken by a switch must not load");
    } catch (java.io.IOException expected) {
      check("account switched".equals(expected.getMessage()), "overtaken sign-in stops before sending: " + expected.getMessage());
    }
    check(account.identity() == null && account.owned() == null, "nothing installed for the old account");
    int afterSet = account.version();
    account.set(new BadlionApi.Identity(me, "jwt2"), owned);
    check(account.version() != afterSet, "a new owned list changes the version");
  }

  private static void check(boolean condition, String what) {
    if (!condition) throw new AssertionError("AccountTest failed: " + what);
  }
}
