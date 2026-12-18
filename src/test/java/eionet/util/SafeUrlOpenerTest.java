package eionet.util;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.apache.commons.io.IOUtils;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * The URL-based imports and uploads (VG-037) must only fetch http(s) URLs that do not point to an internal network address,
 * and must apply the same rules to every redirect.
 *
 * The tests run against a throwaway HTTP server on the loopback address. Because that address is "internal", the tests
 * that need the fetch to succeed put it on the allow-list, and the tests that need it refused use a different allow-list.
 */
public class SafeUrlOpenerTest {

    /** A non-empty allow-list that does not contain the test server: the check is on and loopback is not trusted. */
    private static final String CHECK_ON = "trusted.example.org";

    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    private HttpServer server;
    private int port;

    @Before
    public void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        port = server.getAddress().getPort();
        server.createContext("/data", exchange -> reply(exchange, 200, "imported content"));
        server.createContext("/redirect-to-loopback-ip",
                exchange -> redirect(exchange, "http://127.0.0.1:" + port + "/data"));
        server.createContext("/redirect-to-file", exchange -> redirect(exchange, "file:///etc/passwd"));
        server.createContext("/redirect-to-metadata", exchange -> redirect(exchange, "http://169.254.169.254/latest/meta-data/"));
        server.createContext("/loop", exchange -> redirect(exchange, "http://localhost:" + port + "/loop"));
        server.createContext("/redirect-chain-ok", exchange -> redirect(exchange, "http://localhost:" + port + "/data"));
        server.start();
    }

    @After
    public void stopServer() {
        server.stop(0);
    }

    // ---------------------------------------------------------------- scheme

    @Test
    public void fileUrlIsRefused() throws Exception {
        File secret = temp.newFile("secret.txt");
        Files.write(secret.toPath(), "top secret".getBytes(StandardCharsets.UTF_8));

        assertRefused(secret.toURI().toString(), CHECK_ON, "http");
    }

    @Test
    public void fileUrlIsRefusedEvenWhenTheInternalAddressCheckIsOff() throws Exception {
        File secret = temp.newFile("secret2.txt");
        Files.write(secret.toPath(), "top secret".getBytes(StandardCharsets.UTF_8));

        assertRefused(secret.toURI().toString(), "", "http");
    }

    @Test
    public void otherSchemesAreRefused() throws Exception {
        assertRefused("ftp://example.org/file.xml", CHECK_ON, "http");
        assertRefused("jar:file:/tmp/x.jar!/a.xml", CHECK_ON, "http");
    }

    @Test
    public void emptyAndMalformedUrlsAreRefused() throws Exception {
        assertRefused(null, CHECK_ON, "http");
        assertRefused("   ", CHECK_ON, "http");
        assertRefused("not a url", CHECK_ON, "http");
    }

    // ------------------------------------------------------ internal addresses

    @Test
    public void loopbackAddressIsRefused() throws Exception {
        assertRefused("http://127.0.0.1:" + port + "/data", CHECK_ON, "internal");
    }

    @Test
    public void localhostNameIsRefused() throws Exception {
        assertRefused("http://localhost:" + port + "/data", CHECK_ON, "internal");
    }

    @Test
    public void ipv6LoopbackIsRefused() throws Exception {
        assertRefused("http://[::1]:" + port + "/data", CHECK_ON, "internal");
    }

    @Test
    public void cloudMetadataAddressIsRefused() throws Exception {
        assertRefused("http://169.254.169.254/latest/meta-data/", CHECK_ON, "internal");
    }

    @Test
    public void privateNetworkAddressesAreRefused() throws Exception {
        assertRefused("http://10.0.0.5/admin", CHECK_ON, "internal");
        assertRefused("http://192.168.1.1/", CHECK_ON, "internal");
        assertRefused("http://172.16.0.9/", CHECK_ON, "internal");
    }

    // --------------------------------------------------------------- redirects

    @Test
    public void redirectToAnInternalAddressIsRefused() throws Exception {
        // the first URL is on the allow-list ("localhost"), where it redirects to is not ("127.0.0.1")
        assertRefused("http://localhost:" + port + "/redirect-to-loopback-ip", "localhost", "internal");
    }

    @Test
    public void redirectToTheMetadataAddressIsRefused() throws Exception {
        assertRefused("http://localhost:" + port + "/redirect-to-metadata", "localhost", "internal");
    }

    @Test
    public void redirectToAFileUrlIsRefused() throws Exception {
        assertRefused("http://localhost:" + port + "/redirect-to-file", "localhost", "http");
    }

    @Test
    public void endlessRedirectsAreStopped() throws Exception {
        assertRefused("http://localhost:" + port + "/loop", "localhost", "redirect");
    }

    @Test
    public void redirectBetweenAllowedHostsIsFollowed() throws Exception {
        assertEquals("imported content", read("http://localhost:" + port + "/redirect-chain-ok", "localhost"));
    }

    // ------------------------------------------------------------ normal use

    @Test
    public void allowListedHostReturnsItsContent() throws Exception {
        assertEquals("imported content", read("http://127.0.0.1:" + port + "/data", "127.0.0.1"));
    }

    @Test
    public void allowListEntryAlsoCoversSubdomains() throws Exception {
        // ".localhost" covers "app.localhost", which resolves to the loopback address on the JDK's resolver
        assertEquals("imported content", read("http://localhost:" + port + "/data", ".localhost,localhost"));
    }

    @Test
    public void emptyAllowListSwitchesTheInternalAddressCheckOff() throws Exception {
        assertEquals("imported content", read("http://127.0.0.1:" + port + "/data", ""));
        assertEquals("imported content", read("http://127.0.0.1:" + port + "/data", null));
    }

    // ----------------------------------------------------------------- helpers

    private static String read(String url, String allowList) throws IOException {
        try (InputStream in = SafeUrlOpener.open(url, allowList)) {
            return IOUtils.toString(in, StandardCharsets.UTF_8);
        }
    }

    /** The URL must be refused with an UnsafeUrlException whose message mentions the given word. */
    private static void assertRefused(String url, String allowList, String reasonKeyword) throws IOException {
        try (InputStream in = SafeUrlOpener.open(url, allowList)) {
            fail("Expected the URL to be refused, but it was opened and returned: " + IOUtils.toString(in, StandardCharsets.UTF_8));
        } catch (UnsafeUrlException expected) {
            assertTrue("Reason should mention '" + reasonKeyword + "' but was: " + expected.getMessage(),
                    expected.getMessage().toLowerCase().contains(reasonKeyword));
        }
    }

    private static void reply(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static void redirect(HttpExchange exchange, String location) throws IOException {
        exchange.getResponseHeaders().add("Location", location);
        exchange.sendResponseHeaders(302, -1);
        exchange.close();
    }
}
