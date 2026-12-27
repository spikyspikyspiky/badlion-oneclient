package blcosmetics.ui;

import blcosmetics.BadlionCosmetics;
import java.util.Locale;

/** Opens a store page in the system browser, as Badlion's {@code ave.dI(url)} does. */
public final class Links {
  private Links() {}

  public static void open(String url) {
    String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
    String[] cmd = os.contains("mac") ? new String[] {"open", url}
        : os.contains("win") ? new String[] {"rundll32", "url.dll,FileProtocolHandler", url} : new String[] {"xdg-open", url};
    BadlionCosmetics.LOG.info("Opening {}", url);
    try {
      new ProcessBuilder(cmd).start();
    } catch (Exception e) {
      BadlionCosmetics.LOG.warn("Couldn't open the browser: {}", e.getClass().getSimpleName());
    }
  }
}
