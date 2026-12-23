package eionet.meta;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.mock.web.MockServletContext;

import com.sun.net.httpserver.HttpServer;

import eionet.DDDatabaseTestCase;
import eionet.test.Seed;
import eionet.util.SecurityUtil;

/**
 * VG-036: the dataset import must not follow external entities or external DTDs. A local HTTP server counts how
 * many requests the importing server makes to it; for a safe import that number is zero.
 */
public class ImportXxeTestIT extends DDDatabaseTestCase {

    private static final String BOUNDARY = "----vg036boundary";
    private static final String MARKER = "XXE-MARKER-VG036";

    private HttpServer server;
    private final AtomicInteger hits = new AtomicInteger();
    private int port;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            hits.incrementAndGet();
            byte[] body = MARKER.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        port = server.getAddress().getPort();
    }

    @Override
    protected void tearDown() throws Exception {
        server.stop(0);
        super.tearDown();
    }

    public void testExternalEntityIsNotFetched() throws Exception {
        String xml = withDoctype("<!DOCTYPE import [<!ENTITY x SYSTEM \"http://127.0.0.1:" + port + "/marker\">]>", true);

        MockHttpServletRequest req = importXml(xml);

        assertEquals("the server fetched the external entity", 0, hits.get());
        assertFalse("entity content reached the import", String.valueOf(req.getAttribute("TEXT")).contains(MARKER));
    }

    public void testExternalDtdIsNotFetched() throws Exception {
        String xml = withDoctype("<!DOCTYPE import SYSTEM \"http://127.0.0.1:" + port + "/evil.dtd\">", false);

        importXml(xml);

        assertEquals("the server fetched the external DTD", 0, hits.get());
    }

    public void testParameterEntityIsNotFetched() throws Exception {
        String xml = withDoctype("<!DOCTYPE import [<!ENTITY % p SYSTEM \"http://127.0.0.1:" + port
                + "/param.dtd\"> %p;]>", false);

        importXml(xml);

        assertEquals("the server fetched the parameter entity", 0, hits.get());
    }

    public void testAnyDoctypeIsRefused() throws Exception {
        String xml = withDoctype("<!DOCTYPE import [<!ENTITY x \"plain text\">]>", true);

        MockHttpServletRequest req = importXml(xml);

        assertNotNull("the import with a DOCTYPE should be refused", req.getAttribute("DD_ERR_MSG"));
        assertNull("nothing should have been imported", req.getAttribute("TEXT"));
    }

    public void testOrdinaryImportStillReachesTheImporter() throws Exception {
        MockHttpServletRequest req = importXml(readSample());

        assertNull("an ordinary file was refused: " + req.getAttribute("DD_ERR_MSG"), req.getAttribute("DD_ERR_MSG"));
        assertNotNull("the importer did not run", req.getAttribute("TEXT"));
    }

    // ---- helpers ----

    /** Puts the DOCTYPE after the XML declaration of the sample file; optionally uses the entity in a field. */
    private String withDoctype(String doctype, boolean useEntity) throws IOException {
        String xml = readSample();
        int afterDeclaration = xml.indexOf("?>") + 2;
        String result = xml.substring(0, afterDeclaration) + "\n" + doctype + xml.substring(afterDeclaration);
        if (useEntity) {
            result = result.replace("<![CDATA[NiD_test]]>", "&x;");
        }
        return result;
    }

    private String readSample() throws IOException {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(Seed.DST_IMPORT)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    /** Sends the XML to the import servlet the way the upload form does and returns the request with its result. */
    private MockHttpServletRequest importXml(String xml) throws Exception {
        String body = "--" + BOUNDARY + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"import.xml\"\r\n"
                + "Content-Type: text/xml\r\n\r\n"
                + xml + "\r\n--" + BOUNDARY + "--\r\n";

        MockServletContext ctx = new MockServletContext();
        Import servlet = new Import();
        servlet.init(new MockServletConfig(ctx));

        MockHttpServletRequest req = new MockHttpServletRequest(ctx, "POST", "/import");
        req.setContentType("multipart/form-data; boundary=" + BOUNDARY);
        req.setContent(body.getBytes(StandardCharsets.UTF_8));
        req.setParameter("fileORurl", "file");
        req.setParameter("type", "DST");
        req.setRequestedSessionId("vg036-session");
        DDUser user = new FakeUser();
        user.authenticate("testUser", "testUser");
        req.getSession().setAttribute(SecurityUtil.REMOTEUSER, user);

        servlet.service(req, new MockHttpServletResponse());
        return req;
    }

    @Override
    protected String getSeedFilename() {
        return "seed-emptydb.xml";
    }
}
