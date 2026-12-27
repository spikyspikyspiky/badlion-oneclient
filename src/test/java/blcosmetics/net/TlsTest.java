package blcosmetics.net;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLSocket;

/**
 * The gRPC channel's TLS checks the server's hostname (A5-H1): launchermessenger's own certificate is accepted for its
 * name and refused when the same server is asked for another name. Needs the network; skipped offline.
 */
public final class TlsTest {
  public static void main(String[] args) throws Exception {
    String host = "launchermessenger.badlion.net";
    InetAddress ip;
    try {
      ip = InetAddress.getByName(host);
    } catch (UnknownHostException offline) {
      System.out.println("TlsTest skipped (offline)");
      return;
    }
    InetSocketAddress address = new InetSocketAddress(ip, 443);
    try (SSLSocket ok = H2Channel.Connection.tls(host, address)) {
      check("h2".equals(ok.getApplicationProtocol()), "the right name connects with h2");
    }
    try (SSLSocket wrong = H2Channel.Connection.tls("wrong-host.example.com", address)) {
      throw new AssertionError("a certificate for another name was accepted");
    } catch (SSLHandshakeException expected) {
      // refused, as it must be
    }
    System.out.println("TlsTest passed");
  }

  private static void check(boolean ok, String what) {
    if (!ok) throw new AssertionError(what);
  }
}
