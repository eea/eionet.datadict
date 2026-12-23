package eionet.meta;

import java.io.File;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.LinkedHashMap;
import java.util.Map;

import org.dbunit.database.QueryDataSet;
import org.dbunit.dataset.ITable;

import com.meterware.httpunit.PostMethodWebRequest;
import com.meterware.httpunit.WebRequest;
import com.meterware.servletunit.InvocationContext;
import com.meterware.servletunit.ServletRunner;
import com.meterware.servletunit.ServletUnitClient;

import eionet.DDDatabaseTestCase;
import eionet.test.Seed;
import eionet.util.Props;
import eionet.util.PropsIF;
import eionet.util.SecurityUtil;

/**
 * VG-033: the permission of {@link DocUpload} must be checked against the dataset that is actually changed ("ds_id"),
 * not against the dataset identifier the client claims ("idf").
 *
 * Two datasets are seeded. User "attacker" may update ATTACKERDS (id 101) only, user "victimowner" may update
 * VICTIMDS (id 102) only. VICTIMDS already has one attachment.
 */
public class DocUploadDatasetBindingTestIT extends DDDatabaseTestCase {

    private static final String ATTACKERDS_ID = "101";
    private static final String VICTIMDS_ID = "102";
    private static final String VICTIM_MD5 = "0123456789abcdef0123456789abcdef";
    private static final String UPLOADED_NAME = "vg033-proof.txt";

    @Override
    protected String getSeedFilename() {
        return "seed-docupload-binding.xml";
    }

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        new File(Props.getRequiredProperty(PropsIF.DOC_PATH)).mkdirs();
        deleteUploadedFiles();
    }

    @Override
    protected void tearDown() throws Exception {
        deleteUploadedFiles();
        super.tearDown();
    }

    // ---------------------------------------------------------------- attacks

    /** The attacker may update ATTACKERDS only, but names the victim's dataset id as the target of the upload. */
    public void testUploadToAnotherDatasetIsRefused() throws Exception {
        Outcome outcome = upload("attacker", VICTIMDS_ID, "ATTACKERDS");

        assertFalse("Upload into a dataset the user may not update must not succeed", outcome.redirected);
        assertEquals("Victim dataset must not receive a new document", 1, docRows(VICTIMDS_ID));
        assertNoUploadedFile();
    }

    /** Same trick for deletion: attacker's idf, victim's ds_id and the victim's document locator. */
    public void testDeleteFromAnotherDatasetIsRefused() throws Exception {
        Outcome outcome = delete("attacker", VICTIMDS_ID, "ATTACKERDS", VICTIM_MD5);

        assertFalse("Delete in a dataset the user may not update must not succeed", outcome.redirected);
        assertEquals("Victim's document must still be there", 1, docRows(VICTIMDS_ID));
    }

    /** A dataset id that does not exist cannot be authorised, whatever the idf says. */
    public void testUploadToUnknownDatasetIsRefused() throws Exception {
        Outcome outcome = upload("attacker", "999999", "ATTACKERDS");

        assertFalse("Upload into an unknown dataset must not succeed", outcome.redirected);
        assertEquals("No document must be created for an unknown dataset", 0, docRows("999999"));
        assertNoUploadedFile();
    }

    // ------------------------------------------------------- normal behaviour

    /** An editor can still add a document to the dataset he or she may update. */
    public void testUploadToOwnDatasetWorks() throws Exception {
        Outcome outcome = upload("attacker", ATTACKERDS_ID, "ATTACKERDS");

        assertTrue("Upload into own dataset must succeed", outcome.redirected);
        assertEquals(1, docRows(ATTACKERDS_ID));
        assertEquals("Other datasets must be untouched", 1, docRows(VICTIMDS_ID));
    }

    /** The owner of the victim dataset can still add and delete documents in it. */
    public void testOwnerCanUploadAndDeleteInOwnDataset() throws Exception {
        assertTrue(upload("victimowner", VICTIMDS_ID, "VICTIMDS").redirected);
        assertEquals(2, docRows(VICTIMDS_ID));

        assertTrue(delete("victimowner", VICTIMDS_ID, "VICTIMDS", VICTIM_MD5).redirected);
        assertEquals(1, docRows(VICTIMDS_ID));
    }

    // ---------------------------------------------------------------- helpers

    private static final class Outcome {
        boolean redirected;
    }

    private Outcome upload(String userName, String dsId, String idf) throws Exception {
        Map<String, String> params = new LinkedHashMap<String, String>();
        params.put("csrfToken", "test-token");
        params.put("ds_id", dsId);
        params.put("idf", idf);
        params.put("title", "VG-033 proof");
        params.put("file", UPLOADED_NAME);
        String body = getClass().getClassLoader().getResource(Seed.HLP).getFile();
        return call(userName, params, new PostMethodWebRequest(url(params), new ServletInputStreamMock(body), "text/xml"));
    }

    private Outcome delete(String userName, String dsId, String idf, String md5) throws Exception {
        Map<String, String> params = new LinkedHashMap<String, String>();
        params.put("csrfToken", "test-token");
        params.put("ds_id", dsId);
        params.put("idf", idf);
        params.put("delete", md5);
        return call(userName, params, new PostMethodWebRequest(url(params)));
    }

    private Outcome call(String userName, Map<String, String> params, WebRequest request) throws Exception {
        ServletRunner runner = new ServletRunner();
        runner.registerServlet("DocUpload", DocUpload.class.getName());
        ServletUnitClient client = runner.newClient();

        InvocationContext context = client.newInvocation(request);
        DDUser user = new FakeUser();
        user.authenticate(userName, userName);
        context.getRequest().getSession().setAttribute(SecurityUtil.REMOTEUSER, user);
        context.getRequest().getSession().setAttribute("eionet.datadict.csrfToken", "test-token");

        Outcome outcome = new Outcome();
        try {
            context.service();
            outcome.redirected = context.getServletResponse().getResponseCode() == 302;
        } catch (Exception e) {
            // the servlet refused the request by throwing: the request did not succeed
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

    private void assertNoUploadedFile() {
        File[] found = findUploadedFiles();
        assertEquals("No file must be written for a refused upload", 0, found.length);
    }

    private File[] findUploadedFiles() {
        File root = new File(Props.getRequiredProperty(PropsIF.DOC_PATH));
        java.util.List<File> found = new java.util.ArrayList<File>();
        collect(root, found);
        return found.toArray(new File[0]);
    }

    private void collect(File dir, java.util.List<File> found) {
        File[] children = dir.listFiles();
        for (int i = 0; children != null && i < children.length; i++) {
            if (children[i].isDirectory()) {
                collect(children[i], found);
            } else if (children[i].getName().equals(UPLOADED_NAME)) {
                found.add(children[i]);
            }
        }
    }

    private void deleteUploadedFiles() {
        for (File f : findUploadedFiles()) {
            f.delete();
        }
    }
}
