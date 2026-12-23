package eionet.meta.web.action;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

import net.sourceforge.stripes.mock.MockRoundtrip;
import net.sourceforge.stripes.mock.MockServletContext;

import org.junit.Assert;

import eionet.DDDatabaseTestCase;
import eionet.meta.ActionBeanUtils;
import eionet.meta.DDUser;
import eionet.meta.FakeUser;
import eionet.util.SecurityUtil;
import eionet.web.action.SchemaActionBean;
import eionet.web.action.SchemaSetActionBean;

/**
 * VG-028: changing or deleting a schema or a schema set must need a login and the ownership of the working copy,
 * whatever web address is used. The tests send the requests the way a hand-made client would.
 */
public class SchemaAuthorizationTestIT extends DDDatabaseTestCase {

    private static final String ORIGINAL = "original";
    private static final String HACKED = "hacked";

    // ---- schema: the caller has no login ----

    public void testAnonymousCannotSaveReleasedSchema() throws Exception {
        schemaEvent(null, "save", 7001, "released.xsd");
        assertEquals(ORIGINAL, schemaComment(7001));
    }

    public void testAnonymousCannotSaveAndCloseReleasedSchema() throws Exception {
        schemaEvent(null, "saveAndClose", 7001, "released.xsd");
        assertEquals(ORIGINAL, schemaComment(7001));
    }

    public void testAnonymousCannotDeleteReleasedSchema() throws Exception {
        schemaEvent(null, "delete", 7001, "released.xsd");
        assertTrue("The schema was deleted", schemaExists(7001));
    }

    // ---- schema: a logged-in user who is not the owner ----

    public void testNonOwnerCannotSaveReleasedSchema() throws Exception {
        schemaEvent("intruder", "save", 7001, "released.xsd");
        assertEquals(ORIGINAL, schemaComment(7001));
    }

    public void testNonOwnerCannotSaveWorkingCopyOfAnother() throws Exception {
        schemaEvent("intruder", "save", 7002, "wc.xsd");
        assertEquals(ORIGINAL, schemaComment(7002));
    }

    public void testNonOwnerCannotDeleteWorkingCopyOfAnother() throws Exception {
        schemaEvent("intruder", "delete", 7002, "wc.xsd");
        assertTrue("The schema was deleted", schemaExists(7002));
    }

    // ---- schema: the owner keeps working ----

    public void testOwnerCanSaveOwnWorkingCopy() throws Exception {
        schemaEvent("owner1", "save", 7002, "wc.xsd");
        assertEquals(HACKED, schemaComment(7002));
    }

    // ---- schema inside the working copy of a schema set ----

    public void testNonOwnerCannotSaveSchemaOfAnotherWorkingCopySet() throws Exception {
        schemaEvent("intruder", "save", 7003, "inset.xsd", "WCSET");
        assertEquals(ORIGINAL, schemaComment(7003));
    }

    public void testOwnerCanSaveSchemaOfOwnWorkingCopySet() throws Exception {
        schemaEvent("owner1", "save", 7003, "inset.xsd", "WCSET");
        assertEquals(HACKED, schemaComment(7003));
    }

    // ---- schema set ----

    public void testAnonymousCannotSaveReleasedSchemaSet() throws Exception {
        schemaSetEvent(null, "save", 701, "RELEASEDSET");
        assertEquals(ORIGINAL, schemaSetComment(701));
    }

    public void testAnonymousCannotSaveAndCloseReleasedSchemaSet() throws Exception {
        schemaSetEvent(null, "saveAndClose", 701, "RELEASEDSET");
        assertEquals(ORIGINAL, schemaSetComment(701));
    }

    public void testNonOwnerCannotSaveReleasedSchemaSet() throws Exception {
        schemaSetEvent("intruder", "save", 701, "RELEASEDSET");
        assertEquals(ORIGINAL, schemaSetComment(701));
    }

    public void testNonOwnerCannotSaveWorkingCopySchemaSetOfAnother() throws Exception {
        schemaSetEvent("intruder", "save", 702, "WCSET");
        assertEquals(ORIGINAL, schemaSetComment(702));
    }

    public void testOwnerCanSaveOwnWorkingCopySchemaSet() throws Exception {
        schemaSetEvent("owner1", "save", 702, "WCSET");
        assertEquals(HACKED, schemaSetComment(702));
    }

    // ---- helpers ----

    private void schemaEvent(String userName, String event, int schemaId, String fileName) throws Exception {
        schemaEvent(userName, event, schemaId, fileName, "root");
    }

    private void schemaEvent(String userName, String event, int schemaId, String fileName, String setIdentifier) throws Exception {
        MockServletContext ctx = ActionBeanUtils.getServletContext();
        MockRoundtrip trip = new MockRoundtrip(ctx, SchemaActionBean.class);
        login(trip, userName);
        trip.addParameter("schemaSet.identifier", setIdentifier);
        trip.addParameter("schema.id", String.valueOf(schemaId));
        trip.addParameter("schema.fileName", fileName);
        trip.addParameter("schema.comment", HACKED);
        execute(trip, event);
    }

    private void schemaSetEvent(String userName, String event, int schemaSetId, String identifier) throws Exception {
        MockServletContext ctx = ActionBeanUtils.getServletContext();
        MockRoundtrip trip = new MockRoundtrip(ctx, SchemaSetActionBean.class);
        login(trip, userName);
        trip.addParameter("schemaSet.id", String.valueOf(schemaSetId));
        trip.addParameter("schemaSet.identifier", identifier);
        trip.addParameter("schemaSet.comment", HACKED);
        execute(trip, event);
    }

    /** A refused request may end as an exception; what counts is whether the data changed. */
    private void execute(MockRoundtrip trip, String event) {
        try {
            trip.execute(event);
        } catch (Exception e) {
            LOGGER.info("Request ended with: " + e);
        }
    }

    private void login(MockRoundtrip trip, String userName) {
        if (userName != null) {
            DDUser user = new FakeUser();
            user.authenticate(userName, userName);
            trip.getRequest().getSession().setAttribute(SecurityUtil.REMOTEUSER, user);
        }
    }

    private String schemaComment(int id) throws Exception {
        return queryString("select COMMENT from T_SCHEMA where SCHEMA_ID=?", id);
    }

    private String schemaSetComment(int id) throws Exception {
        return queryString("select COMMENT from T_SCHEMA_SET where SCHEMA_SET_ID=?", id);
    }

    private boolean schemaExists(int id) throws Exception {
        return queryString("select count(*) from T_SCHEMA where SCHEMA_ID=?", id).equals("1");
    }

    private String queryString(String sql, int id) throws Exception {
        Connection conn = getConnection().getConnection();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                Assert.assertTrue(rs.next());
                return rs.getString(1);
            }
        }
    }

    @Override
    protected String getSeedFilename() {
        return "seed-schema-authorization.xml";
    }
}
