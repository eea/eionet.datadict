package eionet.util;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.Locale;

/**
 * Opens a URL given by a user (URL-based imports and uploads) without letting the user make the server read local files or
 * reach internal network services (SSRF).
 *
 * Rules, applied to the given URL and again to every redirect it leads to:
 * <ul>
 * <li>only http and https are allowed (always, whatever the configuration);</li>
 * <li>the host must not resolve to a loopback, link-local (cloud metadata), private or otherwise internal address, unless the host
 * is on the allow-list. An empty allow-list switches this second check off.</li>
 * </ul>
 * Redirects are followed by hand so that each hop can be checked; the JDK would follow them silently.
 */
public final class SafeUrlOpener {

    /** Maximum number of redirects followed before giving up. */
    static final int MAX_REDIRECTS = 5;

    private static final int CONNECT_TIMEOUT_MS = 10000;
    private static final int READ_TIMEOUT_MS = 60000;

    private SafeUrlOpener() {
        // utility class
    }

    /**
     * Opens the URL using the allow-list from the configuration property {@link PropsIF#INTERNAL_HOSTS_WHITELIST}.
     *
     * @param url the URL a user gave
     * @return the content of the URL
     * @throws IOException if the URL is refused ({@link UnsafeUrlException}) or cannot be fetched
     */
    public static InputStream open(String url) throws IOException {
        return open(url, Props.getProperty(PropsIF.INTERNAL_HOSTS_WHITELIST));
    }

    /**
     * @param url the URL a user gave
     * @param internalHostsWhitelist comma-separated hosts that may resolve to an internal address; a leading dot also covers
     *        subdomains; empty or null switches the internal-address check off
     * @return the content of the URL
     * @throws IOException if the URL is refused ({@link UnsafeUrlException}) or cannot be fetched
     */
    public static InputStream open(String url, String internalHostsWhitelist) throws IOException {
        if (url == null || url.trim().isEmpty()) {
            throw new UnsafeUrlException("No http(s) URL was given.");
        }

        URL current;
        try {
            current = new URL(url.trim());
        } catch (MalformedURLException e) {
            throw new UnsafeUrlException("The value is not a valid http(s) URL.");
        }

        for (int hops = 0; hops <= MAX_REDIRECTS; hops++) {
            check(current, internalHostsWhitelist);

            HttpURLConnection connection = (HttpURLConnection) current.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);

            int status = connection.getResponseCode();
            if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                String location = connection.getHeaderField("Location");
                connection.disconnect();
                if (location == null || location.trim().isEmpty()) {
                    throw new UnsafeUrlException("The server sent a redirect without a target.");
                }
                try {
                    // the target may be relative to the URL that sent it
                    current = new URL(current, location.trim());
                } catch (MalformedURLException e) {
                    throw new UnsafeUrlException("The server sent a redirect to an invalid URL.");
                }
                continue;
            }
            if (status >= 400) {
                connection.disconnect();
                throw new IOException("The server answered with HTTP status " + status + ".");
            }
            return connection.getInputStream();
        }
        throw new UnsafeUrlException("Too many redirects.");
    }

    /** Refuses the URL if its scheme is not http(s) or if its host is internal and not allow-listed. */
    private static void check(URL url, String internalHostsWhitelist) throws IOException {
        String protocol = url.getProtocol().toLowerCase(Locale.ROOT);
        if (!protocol.equals("http") && !protocol.equals("https")) {
            throw new UnsafeUrlException("Only http and https URLs are allowed.");
        }

        String host = stripBrackets(url.getHost());
        if (host.isEmpty()) {
            throw new UnsafeUrlException("The URL has no host name; only http(s) URLs are allowed.");
        }

        if (internalHostsWhitelist == null || internalHostsWhitelist.trim().isEmpty()) {
            return; // internal-address check is switched off
        }
        if (isWhitelisted(host, internalHostsWhitelist)) {
            return;
        }
        // every address the name resolves to must be public, otherwise a name could hide an internal one among public ones
        for (InetAddress address : InetAddress.getAllByName(host)) {
            if (isInternal(address)) {
                throw new UnsafeUrlException("The URL points to an internal network address, which is not allowed.");
            }
        }
    }

    private static boolean isWhitelisted(String host, String whitelist) {
        String lowerHost = host.toLowerCase(Locale.ROOT);
        for (String entry : whitelist.split(",")) {
            String allowed = entry.trim().toLowerCase(Locale.ROOT);
            if (allowed.isEmpty()) {
                continue;
            }
            boolean subdomainsToo = allowed.startsWith(".");
            String bare = subdomainsToo ? allowed.substring(1) : allowed;
            if (lowerHost.equals(bare) || lowerHost.endsWith("." + bare)) {
                return true;
            }
        }
        return false;
    }

    static boolean isInternal(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return true;
        }
        byte[] b = address.getAddress();
        if (b.length == 16) {
            return (b[0] & 0xfe) == 0xfc; // IPv6 unique-local fc00::/7
        }
        return (b[0] & 0xff) == 100 && (b[1] & 0xc0) == 64; // 100.64.0.0/10 carrier-grade NAT
    }

    private static String stripBrackets(String host) {
        if (host.startsWith("[") && host.endsWith("]")) {
            return host.substring(1, host.length() - 1);
        }
        return host;
    }
}
