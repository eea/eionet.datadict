package eionet.meta;

import static org.junit.Assert.assertEquals;
import static org.mockito.Matchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

import javax.servlet.http.HttpServletResponse;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import eionet.util.SecurityUtil;

/**
 * Who gets a document from {@link DocDownload}: a logged-in user every document, a visitor without login only the
 * documents of datasets that visitors may see. The database is replaced by mocks; the two queries of the servlet
 * are told apart by the table they read.
 */
public class DocDownloadTest {

    private static final String LOCATOR = "0123456789abcdef0123456789abcdef";
    private static final String CONTENT = "content of the document";

    /** The query that finds the stored file of a document. */
    private static final String FILE_QUERY = "from DOC where";
    /** The query that looks for a dataset, open to visitors, that has the document. */
    private static final String VISITOR_QUERY = "DATASET";

    private File document;
    private Connection connection;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private DocDownload servlet;

    @Before
    public void setUp() throws Exception {
        document = File.createTempFile("docdownload", ".txt");
        Files.write(document.toPath(), CONTENT.getBytes(StandardCharsets.UTF_8));

        connection = mock(Connection.class);
        ResultSet file = mock(ResultSet.class);
        when(file.next()).thenReturn(true);
        when(file.getString("ABS_PATH")).thenReturn(document.getAbsolutePath());
        answerWith(FILE_QUERY, file);

        request = new MockHttpServletRequest("GET", "/DocDownload");
        request.setParameter(DocDownload.REQPAR_FILE, LOCATOR);
        response = new MockHttpServletResponse();

        servlet = new DocDownload();
        ReflectionTestUtils.setField(servlet, "conn", connection);
    }

    @After
    public void tearDown() throws IOException {
        Files.deleteIfExists(document.toPath());
    }

    @Test
    public void visitorGetsADocumentOfADatasetOpenToVisitors() throws Exception {
        datasetsOpenToVisitorsWithTheDocument(1);

        servlet.doGet(request, response);

        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(CONTENT, response.getContentAsString());
    }

    @Test
    public void visitorIsRefusedADocumentThatNoDatasetOpenToVisitorsHas() throws Exception {
        datasetsOpenToVisitorsWithTheDocument(0);

        servlet.doGet(request, response);

        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertEquals("", response.getContentAsString());
    }

    @Test
    public void visitorIsRefusedTheSameWayWithPost() throws Exception {
        datasetsOpenToVisitorsWithTheDocument(0);
        request.setMethod("POST");

        servlet.doPost(request, response);

        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertEquals("", response.getContentAsString());
    }

    @Test
    public void loggedInUserGetsEveryDocumentAndNoDatasetIsLookedUp() throws Exception {
        request.getSession().setAttribute(SecurityUtil.REMOTEUSER, new FakeUser());

        servlet.doGet(request, response);

        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(CONTENT, response.getContentAsString());
        verify(connection, never()).prepareStatement(contains(VISITOR_QUERY));
    }

    /** Makes the visitor's query answer with this number of datasets. */
    private void datasetsOpenToVisitorsWithTheDocument(int count) throws Exception {
        ResultSet datasets = mock(ResultSet.class);
        when(datasets.next()).thenReturn(true);
        when(datasets.getInt(1)).thenReturn(count);
        answerWith(VISITOR_QUERY, datasets);
    }

    private void answerWith(String partOfQuery, ResultSet result) throws Exception {
        PreparedStatement statement = mock(PreparedStatement.class);
        when(statement.executeQuery()).thenReturn(result);
        when(connection.prepareStatement(contains(partOfQuery))).thenReturn(statement);
    }
}
