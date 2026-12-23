// The doPost method of DocUpload is protected
// Therefore we must be in the same package
package eionet.meta;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;

import javax.servlet.ServletConfig;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

import junit.framework.TestCase;

import org.dbunit.database.QueryDataSet;
import org.dbunit.dataset.ITable;

import eionet.DDDatabaseTestCase;
import eionet.test.Seed;
import eionet.util.SecurityUtil;
import eionet.util.Util;

/**
 * This unittest tests the DocUpload servlet
 *
 * See www.easymock.org and http://www.evolutionnext.com/blog/2006/01/27.html
 */
public class DocUploadTestIT extends DDDatabaseTestCase {

    /*
     * (non-Javadoc)
     * @see eionet.DDDatabaseTestCase#getSeedFilename()
     */
    @Override
    protected String getSeedFilename() {
        return "seed-docupload.xml";
    }

    /**
     * This test simply uploads the {@link Seed#HLP} file.
     * For some reason, the object is not completely reset at each test, so the first
     * time the servletContext.getInitParameter("module-db_pool") once, and not again and user.isAuthentic()
     * is called twice the first time and once on every additional test run.
     */
    private void runSimpleUpload(String title, String ds_id) throws Exception {

        // Create the mock objects
        HttpServletRequest request = createMock(HttpServletRequest.class);
        HttpServletResponse response = createMock(HttpServletResponse.class);
        ServletConfig servletConfig = createMock(ServletConfig.class);
        HttpSession httpSession = createMock(HttpSession.class);

        // Create the target object
        DocUpload instance = new DocUpload();

        // Call the init of the servlet with the mock ServletConfig
        instance.init(servletConfig);

        // This is what we expect for the request object
        request.setCharacterEncoding("UTF-8");
        expectLastCall().atLeastOnce();
        expect(request.getSession()).andReturn(httpSession);
        // the token check at the start of doPost (VG-026)
        expect(request.getSession(false)).andReturn(httpSession);
        expect(httpSession.getAttribute("eionet.datadict.csrfToken")).andReturn("test-token");
        expect(request.getParameter("csrfToken")).andReturn("test-token");
        expect(httpSession.getId()).andReturn(null);
        // the permission is checked against the dataset found by ds_id (read in the guard and again by doPost);
        // the client-supplied idf is no longer used (VG-033)
        expect(request.getParameter("ds_id")).andReturn(ds_id).times(2);
        expect(request.getParameter("title")).andReturn(title);

        String filename = this.getClass().getClassLoader().getResource(Seed.HLP).getFile();

        expect(request.getParameter("file")).andReturn(filename);
        expect(request.getContentType()).andReturn("text/xml");
        expect(request.getParameter("delete")).andReturn("");
        expect(request.getContextPath()).andReturn("/");
        ServletInputStreamMock instream = new ServletInputStreamMock(filename);

        expect(request.getInputStream()).andReturn(instream);

        // this is what expect for the httpSession
        DDUser user = new FakeUser();
        user.authenticate("heinlja", "heinlja"); // THIS USER ACCOUNT MUST BE LISTED IN dd.group!

        expect(httpSession.getAttribute(SecurityUtil.REMOTEUSER)).andReturn(user);
        expectLastCall().times(1, 2);

        // this is what expect for the response object
        response.sendRedirect((String) anyObject());

        // start the replay for all mock objects
        replay(request);
        replay(response);
        replay(servletConfig);
        replay(httpSession);

        // and call your doGet, doPost, or service methods at will.
        instance.doPost(request, response);

        // verify the responses
        verify(request);
        verify(response);
        verify(servletConfig);
        verify(httpSession);
        // Verify that there are the expected number of rows in the DOC table
        QueryDataSet queryDataSet = new QueryDataSet(getConnection());

        queryDataSet.addTable("DOC", "SELECT * FROM DOC ORDER BY OWNER_ID");
        ITable tmpTable = queryDataSet.getTable("DOC");

        TestCase.assertEquals(tmpTable.getRowCount(), 2);
        // Verify the title survived
        // Ensure owner_id/ds_id is under 27 for your test record
        TestCase.assertEquals(title, tmpTable.getValue(0, "TITLE"));
    }

    /**
     *
     * @param title
     * @param ds_id
     * @throws Exception
     */
    private void runSimpleDelete(String ds_id) throws Exception {

        // Create the mock objects
        HttpServletRequest request = createMock(HttpServletRequest.class);
        HttpServletResponse response = createMock(HttpServletResponse.class);
        ServletConfig servletConfig = createMock(ServletConfig.class);
        HttpSession httpSession = createMock(HttpSession.class);

        // Create the target object
        DocUpload instance = new DocUpload();

        // Call the init of the servlet with the mock ServletConfig
        instance.init(servletConfig);

        // This is what we expect for the request object
        request.setCharacterEncoding("UTF-8");
        expect(request.getSession()).andReturn(httpSession);
        // the token check at the start of doPost (VG-026)
        expect(request.getSession(false)).andReturn(httpSession);
        expect(httpSession.getAttribute("eionet.datadict.csrfToken")).andReturn("test-token");
        expect(request.getParameter("csrfToken")).andReturn("test-token");
        expect(httpSession.getId()).andReturn(null);
        expect(request.getParameter("ds_id")).andReturn(ds_id).times(2);
        expect(request.getContextPath()).andReturn("/");

        // every upload is stored in a folder of its own (VG-034), so the locator is read from the document row
        QueryDataSet locatorQuery = new QueryDataSet(getConnection());
        locatorQuery.addTable("DOC", "select * from DOC where OWNER_TYPE='dst' and OWNER_ID=" + ds_id);
        ITable uploaded = locatorQuery.getTable("DOC");
        TestCase.assertEquals("Expected exactly one uploaded document", 1, uploaded.getRowCount());
        String filePathMd5 = uploaded.getValue(0, "MD5_PATH").toString();
        expect(request.getParameter("delete")).andReturn(filePathMd5);

        // this is what expect for the httpSession
        DDUser user = new FakeUser();
        user.authenticate("heinlja", "heinlja"); // THIS USER ACCOUNT MUST BE LISTED IN dd.group!

        expect(httpSession.getAttribute("eionet.util.SecurityUtil.user")).andReturn(user);
        expectLastCall().times(1, 2);

        // this is what we expect for the response object
        response.sendRedirect((String) anyObject());

        // start the replay for all mock objects
        replay(request);
        replay(response);
        replay(servletConfig);
        replay(httpSession);

        // and call your doGet, doPost, or service methods at will.
        instance.doPost(request, response);

        // verify the responses
        verify(request);
        verify(response);
        verify(servletConfig);
        verify(httpSession);

        // verify that there are the expected number of rows in the DOC table
        QueryDataSet queryDataSet = new QueryDataSet(getConnection());
        queryDataSet.addTable("DOC", "select * from DOC where OWNER_TYPE='dst' and OWNER_ID=" + ds_id + " and MD5_PATH='"
                + filePathMd5 + "'");
        ITable tmpTable = queryDataSet.getTable("DOC");
        TestCase.assertEquals(tmpTable.getRowCount(), 0);
    }

    /**
     *
     * @param title
     * @throws Exception
     */
    private void runSimpleUpload(String title) throws Exception {
        runSimpleUpload(title, "23");
    }

    /**
     *
     * @throws Exception
     */
    public void testUploadAndDelete() throws Exception {
        runSimpleUpload("Test file for Dataset ¤23");
        runSimpleDelete("23");
    }
}
