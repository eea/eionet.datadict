package eionet.meta;

import java.io.File;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.dbunit.database.QueryDataSet;
import org.dbunit.dataset.ITable;

import com.meterware.httpunit.PostMethodWebRequest;
import com.meterware.servletunit.InvocationContext;
import com.meterware.servletunit.ServletRunner;
import com.meterware.servletunit.ServletUnitClient;

import eionet.DDDatabaseTestCase;
import eionet.util.Props;
import eionet.util.PropsIF;
import eionet.util.SecurityUtil;

/**
 * VG-034: an upload must never replace the bytes of a document that already exists, whatever file name the client sends.
 *
 * Uses the datasets of seed-docupload-binding.xml: user "attacker" may update ATTACKERDS (id 101) only. The victim dataset
 * VICTIMDS (id 102) has an attachment whose file is called {@link #VICTIM_NAME} in the shared document folder.
 */
public class DocUploadFileNamesTestIT extends DDDatabaseTestCase {

    private static final String ATTACKER_DS_ID = "101";
    private static final String VICTIM_DS_ID = "102";
    private static final String VICTIM_NAME = "vg034-shared.txt";
    private static final String VICTIM_BYTES = "VICTIM_BYTES_VICTIM_BYTES";
    private static final String VICTIM_MD5 = "0123456789abcdef0123456789abcdef";

    private File docRoot;
    private File victimFile;

    @Override
    protected String getSeedFilename() {
        return "seed-docupload-binding.xml";
    }

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        docRoot = new File(Props.getRequiredProperty(PropsIF.DOC_PATH)).getCanonicalFile();
        docRoot.mkdirs();
        cleanUp();

        // the victim attachment: a real file in the shared folder, referenced by the seeded DOC row
        victimFile = new File(docRoot, VICTIM_NAME);
        Files.write(victimFile.toPath(), VICTIM_BYTES.getBytes(StandardCharsets.UTF_8));
        PreparedStatement stmt = getConnection().getConnection().prepareStatement("update DOC set ABS_PATH=? where MD5_PATH=?");
        stmt.setString(1, victimFile.getAbsolutePath());
        stmt.setString(2, VICTIM_MD5);
        stmt.executeUpdate();
        stmt.close();
    }

    @Override
    protected void tearDown() throws Exception {
        cleanUp();
        super.tearDown();
    }

    // ---------------------------------------------------------------- attacks

    /** The attacker picks the file name of the victim's attachment: the victim's bytes must survive. */
    public void testUploadWithTheNameOfAnExistingDocumentDoesNotReplaceIt() throws Exception {
        assertTrue(upload(ATTACKER_DS_ID, VICTIM_NAME, "ATTACKER_BYTES").redirected);

        assertEquals("The victim's file was overwritten", VICTIM_BYTES, read(victimFile));
    }

    /** Two uploads with the same name must end up in two different files, each with its own content. */
    public void testTwoUploadsWithTheSameNameAreStoredSeparately() throws Exception {
        assertTrue(upload(ATTACKER_DS_ID, "vg034-same.txt", "FIRST_UPLOAD_CONTENT").redirected);
        assertTrue(upload(ATTACKER_DS_ID, "vg034-same.txt", "SECOND").redirected);

        List<String> paths = absPaths(ATTACKER_DS_ID);
        assertEquals(2, paths.size());
        assertFalse("Both uploads were stored in the same file", paths.get(0).equals(paths.get(1)));
        // the database does not promise any row order, so tell the two files apart by their content
        List<String> contents = new ArrayList<String>();
        for (String p : paths) {
            contents.add(read(new File(p)));
        }
        assertTrue("First upload lost: " + contents, contents.contains("FIRST_UPLOAD_CONTENT"));
        assertTrue("Second upload lost: " + contents, contents.contains("SECOND"));
    }

    /** "." and ".." are not file names. Nothing may be created or changed, and no document row may appear. */
    public void testDotNamesAreRefused() throws Exception {
        for (String name : new String[] {"..", "."}) {
            Outcome outcome = upload(ATTACKER_DS_ID, name, "ATTACKER_BYTES");
            assertFalse("'" + name + "' must not be accepted as a file name", outcome.redirected);
        }
        assertEquals("No document row must be created for refused names", 0, absPaths(ATTACKER_DS_ID).size());
        assertEquals(VICTIM_BYTES, read(victimFile));
    }

    // ------------------------------------------------------- normal behaviour

    /** The stored file keeps the name the user sees when downloading, and stays inside the document folder. */
    public void testStoredFileKeepsItsNameAndStaysInTheDocumentFolder() throws Exception {
        assertTrue(upload(ATTACKER_DS_ID, "vg034-report.txt", "REPORT").redirected);

        List<String> paths = absPaths(ATTACKER_DS_ID);
        assertEquals(1, paths.size());
        File stored = new File(paths.get(0));
        assertEquals("vg034-report.txt", stored.getName());
        assertTrue("Stored outside the document folder: " + stored, stored.getCanonicalPath().startsWith(docRoot.getPath() + File.separator));
        assertEquals("REPORT", read(stored));
    }

    /** Directory parts of the client's name are dropped, as before. */
    public void testDirectoryPartsOfTheNameAreDropped() throws Exception {
        assertTrue(upload(ATTACKER_DS_ID, "..\\..\\evil\\vg034-path.txt", "PATH").redirected);
        assertTrue(upload(ATTACKER_DS_ID, "../../evil/vg034-path2.txt", "PATH2").redirected);

        for (String p : absPaths(ATTACKER_DS_ID)) {
            File stored = new File(p);
            assertTrue("Stored outside the document folder: " + stored, stored.getCanonicalPath().startsWith(docRoot.getPath() + File.separator));
            assertTrue(stored.getName().startsWith("vg034-path"));
        }
    }

    /** Deleting a document removes its file, and only its file. */
    public void testDeleteRemovesOnlyTheDeletedUploadsFile() throws Exception {
        assertTrue(upload(ATTACKER_DS_ID, "vg034-same.txt", "FIRST").redirected);
        assertTrue(upload(ATTACKER_DS_ID, "vg034-same.txt", "SECOND").redirected);
        List<String> paths = absPaths(ATTACKER_DS_ID);
        assertEquals(2, paths.size());
        String toDelete = paths.get(0);
        String toKeep = paths.get(1);
        String keptContent = read(new File(toKeep));

        assertTrue(delete(ATTACKER_DS_ID, md5Of(toDelete)).redirected);

        assertFalse("The deleted document's file must be removed", new File(toDelete).exists());
        assertFalse("The folder made for the deleted upload must be removed", new File(toDelete).getParentFile().exists());
        assertTrue("The other document's file must stay", new File(toKeep).exists());
        assertEquals(keptContent, read(new File(toKeep)));
        assertEquals(1, absPaths(ATTACKER_DS_ID).size());
    }

    // ---------------------------------------------------------------- helpers

    private static final class Outcome {
        boolean redirected;
    }

    private Outcome upload(String dsId, String clientFileName, String content) throws Exception {
        File body = File.createTempFile("vg034-body", ".tmp");
        try {
            Files.write(body.toPath(), content.getBytes(StandardCharsets.UTF_8));
            Map<String, String> params = new LinkedHashMap<String, String>();
            params.put("csrfToken", "test-token");
        params.put("ds_id", dsId);
            params.put("idf", "ATTACKERDS");
            params.put("title", "VG-034 proof");
            params.put("file", clientFileName);
            return call(new PostMethodWebRequest(url(params), new ServletInputStreamMock(body.getPath()), "text/plain"));
        } finally {
            body.delete();
        }
    }

    private Outcome delete(String dsId, String md5) throws Exception {
        Map<String, String> params = new LinkedHashMap<String, String>();
        params.put("csrfToken", "test-token");
        params.put("ds_id", dsId);
        params.put("idf", "ATTACKERDS");
        params.put("delete", md5);
        return call(new PostMethodWebRequest(url(params)));
    }

    private Outcome call(com.meterware.httpunit.WebRequest request) throws Exception {
        ServletRunner runner = new ServletRunner();
        runner.registerServlet("DocUpload", DocUpload.class.getName());
        ServletUnitClient client = runner.newClient();

        InvocationContext context = client.newInvocation(request);
        DDUser user = new FakeUser();
        user.authenticate("attacker", "attacker");
        context.getRequest().getSession().setAttribute(SecurityUtil.REMOTEUSER, user);
        context.getRequest().getSession().setAttribute("eionet.datadict.csrfToken", "test-token");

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

    /** ABS_PATH of the documents of a dataset, oldest first (rows come back in insertion order). */
    private List<String> absPaths(String ownerId) throws Exception {
        QueryDataSet qds = new QueryDataSet(getConnection());
        qds.addTable("DOC", "select * from DOC where OWNER_TYPE='dst' and OWNER_ID=" + ownerId);
        ITable table = qds.getTable("DOC");
        List<String> paths = new ArrayList<String>();
        for (int i = 0; i < table.getRowCount(); i++) {
            paths.add((String) table.getValue(i, "ABS_PATH"));
        }
        return paths;
    }

    private String md5Of(String absPath) throws Exception {
        QueryDataSet qds = new QueryDataSet(getConnection());
        qds.addTable("DOC", "select * from DOC where OWNER_TYPE='dst' and OWNER_ID=" + ATTACKER_DS_ID);
        ITable table = qds.getTable("DOC");
        for (int i = 0; i < table.getRowCount(); i++) {
            if (absPath.equals(table.getValue(i, "ABS_PATH"))) {
                return (String) table.getValue(i, "MD5_PATH");
            }
        }
        throw new IllegalStateException("No document with path " + absPath);
    }

    private String read(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    /** Removes what these tests may have left in the document folder: files named vg034-* and the folders around them. */
    private void cleanUp() {
        removeTestFiles(docRoot);
    }

    private boolean removeTestFiles(File dir) {
        File[] children = dir.listFiles();
        boolean empty = true;
        for (int i = 0; children != null && i < children.length; i++) {
            File c = children[i];
            if (c.isDirectory()) {
                if (!removeTestFiles(c) || !c.delete()) {
                    empty = false;
                }
            } else if (c.getName().startsWith("vg034-")) {
                c.delete();
            } else {
                empty = false;
            }
        }
        return empty;
    }
}
