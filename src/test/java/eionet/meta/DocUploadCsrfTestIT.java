package eionet.meta;

import java.io.File;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;

import org.dbunit.database.QueryDataSet;
import org.dbunit.dataset.ITable;

import com.meterware.httpunit.GetMethodWebRequest;
import com.meterware.httpunit.PostMethodWebRequest;
import com.meterware.httpunit.WebRequest;
import com.meterware.servletunit.InvocationContext;
import com.meterware.servletunit.ServletRunner;
import com.meterware.servletunit.ServletUnitClient;

import eionet.DDDatabaseTestCase;
import eionet.util.Props;
import eionet.util.PropsIF;
import eionet.util.SecurityUtil;

/**
 * VG-026: a document must not be deleted (or added) by a request that another web site can make on behalf of a logged-in
 * user. {@link DocUpload} therefore
 * <ul>
 * <li>never changes anything on GET (a link, an image or a redirect on another site is a GET), and</li>
 * <li>on POST requires the secret token the application put in the user's session, sent back as the "csrfToken" request
 * parameter. A page of another site cannot read it.</li>
 * </ul>
 *
 * Datasets of seed-docupload-binding.xml: user "victimowner" may update VICTIMDS (id 102), which has one attachment;
 * user "attacker" may update ATTACKERDS (id 101).
 */
public class DocUploadCsrfTestIT extends DDDatabaseTestCase {

    /** The session attribute holding the user's token, and the request parameter carrying it back. */
    private static final String TOKEN_ATTRIBUTE = "eionet.datadict.csrfToken";
    private static final String TOKEN_PARAM = "csrfToken";
    private static final String SESSION_TOKEN = "session-token-0123456789abcdef";

    private static final String VICTIM_DS_ID = "102";
    private static final String ATTACKER_DS_ID = "101";
    private static final String VICTIM_MD5 = "0123456789abcdef0123456789abcdef";
    private static final String UPLOADED_NAME = "vg026-proof.txt";

    @Override
    protected String getSeedFilename() {
        return "seed-docupload-binding.xml";
    }

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        new File(Props.getRequiredProperty(PropsIF.DOC_PATH)).mkdirs();
        deleteUploadedFiles(new File(Props.getRequiredProperty(PropsIF.DOC_PATH)));
    }

    @Override
    protected void tearDown() throws Exception {
        deleteUploadedFiles(new File(Props.getRequiredProperty(PropsIF.DOC_PATH)));
        super.tearDown();
    }

    // ---------------------------------------------------------------- attacks

    /** The attack of the report: a link or image on another site makes the victim's browser send a GET. */
    public void testDeleteByGetIsRefused() throws Exception {
        Outcome outcome = deleteRequest("victimowner", true, SESSION_TOKEN, SESSION_TOKEN);

        assertFalse("A GET request must not delete a document", outcome.redirected);
        assertEquals("The document must still be there", 1, docRows(VICTIM_DS_ID));
    }

    /** A cross-site form post carries the victim's cookie, but cannot know the token. */
    public void testDeleteByPostWithoutTokenIsRefused() throws Exception {
        Outcome outcome = deleteRequest("victimowner", false, SESSION_TOKEN, null);

        assertFalse("A POST without the token must not delete a document", outcome.redirected);
        assertEquals(1, docRows(VICTIM_DS_ID));
    }

    public void testDeleteByPostWithWrongTokenIsRefused() throws Exception {
        Outcome outcome = deleteRequest("victimowner", false, SESSION_TOKEN, "some-other-token");

        assertFalse("A POST with a wrong token must not delete a document", outcome.redirected);
        assertEquals(1, docRows(VICTIM_DS_ID));
    }

    /** If the session has no token (the user never opened a page that issues one), an empty token must not match. */
    public void testDeleteWithEmptyTokenAndNoSessionTokenIsRefused() throws Exception {
        Outcome outcome = deleteRequest("victimowner", false, null, "");

        assertFalse("An empty token must not match a missing session token", outcome.redirected);
        assertEquals(1, docRows(VICTIM_DS_ID));
    }

    /** Adding a document is a change too. */
    public void testUploadByPostWithoutTokenIsRefused() throws Exception {
        Outcome outcome = uploadRequest("attacker", SESSION_TOKEN, null);

        assertFalse("An upload without the token must not succeed", outcome.redirected);
        assertEquals("No document row must be created", 0, docRows(ATTACKER_DS_ID));
        assertEquals("No file must be written", 0, findUploadedFiles(new File(Props.getRequiredProperty(PropsIF.DOC_PATH))).size());
    }

    public void testUploadByGetIsRefused() throws Exception {
        Outcome outcome = call("attacker", new GetMethodWebRequest(url(uploadParams(SESSION_TOKEN))), SESSION_TOKEN);

        assertFalse("A GET request must not add a document", outcome.redirected);
        assertEquals(0, docRows(ATTACKER_DS_ID));
    }

    // ------------------------------------------------------- normal behaviour

    /** What the delete link/button of the dataset page will send: a POST with the user's own token. */
    public void testDeleteByPostWithTheSessionTokenWorks() throws Exception {
        Outcome outcome = deleteRequest("victimowner", false, SESSION_TOKEN, SESSION_TOKEN);

        assertTrue("A POST with the session's token must delete the document", outcome.redirected);
        assertEquals(0, docRows(VICTIM_DS_ID));
    }

    public void testUploadByPostWithTheSessionTokenWorks() throws Exception {
        Outcome outcome = uploadRequest("attacker", SESSION_TOKEN, SESSION_TOKEN);

        assertTrue("An upload with the session's token must succeed", outcome.redirected);
        assertEquals(1, docRows(ATTACKER_DS_ID));
    }

    /** The token protects against other sites only; it does not replace the permission check of VG-033. */
    public void testTokenDoesNotReplaceThePermissionCheck() throws Exception {
        Outcome outcome = deleteRequest("attacker", false, SESSION_TOKEN, SESSION_TOKEN);

        assertFalse("A valid token must not let a user delete in a dataset they may not update", outcome.redirected);
        assertEquals(1, docRows(VICTIM_DS_ID));
    }

    // ---------------------------------------------------------------- helpers

    private static final class Outcome {
        boolean redirected;
    }

    private Map<String, String> uploadParams(String requestToken) {
        Map<String, String> params = new LinkedHashMap<String, String>();
        params.put("ds_id", ATTACKER_DS_ID);
        params.put("idf", "ATTACKERDS");
        params.put("title", "VG-026 proof");
        params.put("file", UPLOADED_NAME);
        if (requestToken != null) {
            params.put(TOKEN_PARAM, requestToken);
        }
        return params;
    }

    /**
     * @param get whether to send a GET instead of a POST
     * @param sessionToken the token stored in the user's session, or null for none
     * @param requestToken the token sent with the request, or null for none
     */
    private Outcome deleteRequest(String userName, boolean get, String sessionToken, String requestToken) throws Exception {
        Map<String, String> params = new LinkedHashMap<String, String>();
        params.put("ds_id", VICTIM_DS_ID);
        params.put("idf", "VICTIMDS");
        params.put("delete", VICTIM_MD5);
        if (requestToken != null) {
            params.put(TOKEN_PARAM, requestToken);
        }
        WebRequest request = get ? new GetMethodWebRequest(url(params)) : new PostMethodWebRequest(url(params));
        return call(userName, request, sessionToken);
    }

    private Outcome uploadRequest(String userName, String sessionToken, String requestToken) throws Exception {
        File body = File.createTempFile("vg026-body", ".tmp");
        try {
            Files.write(body.toPath(), "UPLOAD_CONTENT".getBytes(StandardCharsets.UTF_8));
            return call(userName, new PostMethodWebRequest(url(uploadParams(requestToken)),
                    new ServletInputStreamMock(body.getPath()), "text/plain"), sessionToken);
        } finally {
            body.delete();
        }
    }

    private Outcome call(String userName, WebRequest request, String sessionToken) throws Exception {
        ServletRunner runner = new ServletRunner();
        runner.registerServlet("DocUpload", DocUpload.class.getName());
        ServletUnitClient client = runner.newClient();

        InvocationContext context = client.newInvocation(request);
        DDUser user = new FakeUser();
        user.authenticate(userName, userName);
        context.getRequest().getSession().setAttribute(SecurityUtil.REMOTEUSER, user);
        if (sessionToken != null) {
            context.getRequest().getSession().setAttribute(TOKEN_ATTRIBUTE, sessionToken);
        }

        Outcome outcome = new Outcome();
        try {
            context.service();
            outcome.redirected = context.getServletResponse().getResponseCode() == 302;
        } catch (Exception e) {
            outcome.redirected = false;
        }
        return outcome;
    }

    private String url(Map<String, String> params) throws UnsupportedEncodingException {
        StringBuilder sb = new StringBuilder("http://host.ignored.anyway/DocUpload?");
        for (Map.Entry<String, String> e : params.entrySet()) {
            sb.append(e.getKey()).append('=').append(URLEncoder.encode(e.getValue(), "UTF-8")).append('&');
        }
        return sb.toString();
    }

    private int docRows(String ownerId) throws Exception {
        QueryDataSet qds = new QueryDataSet(getConnection());
        qds.addTable("DOC", "select * from DOC where OWNER_TYPE='dst' and OWNER_ID=" + ownerId);
        ITable table = qds.getTable("DOC");
        return table.getRowCount();
    }

    private java.util.List<File> findUploadedFiles(File dir) {
        java.util.List<File> found = new java.util.ArrayList<File>();
        File[] children = dir.listFiles();
        for (int i = 0; children != null && i < children.length; i++) {
            if (children[i].isDirectory()) {
                found.addAll(findUploadedFiles(children[i]));
            } else if (children[i].getName().equals(UPLOADED_NAME)) {
                found.add(children[i]);
            }
        }
        return found;
    }

    private void deleteUploadedFiles(File dir) {
        for (File f : findUploadedFiles(dir)) {
            File parent = f.getParentFile();
            f.delete();
            if (!parent.equals(dir)) {
                parent.delete();
            }
        }
    }
}
