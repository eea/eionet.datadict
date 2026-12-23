package eionet.meta.web.action;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

import net.sourceforge.stripes.mock.MockRoundtrip;
import net.sourceforge.stripes.mock.MockServletContext;

import org.junit.Assert;

import eionet.DDDatabaseTestCase;
import eionet.datadict.model.VocabularySet;
import eionet.datadict.services.data.VocabularyDataService;
import eionet.meta.ActionBeanUtils;
import eionet.meta.DDUser;
import eionet.meta.FakeUser;
import eionet.util.SecurityUtil;
import eionet.meta.spring.SpringApplicationContext;
import eionet.web.action.VocabularyFolderActionBean;
import eionet.web.action.VocabularyFoldersActionBean;

/**
 * VG-030: a vocabulary set identifier is printed on public pages, so it must not hold HTML. The tests send the
 * request the way a hand-made client would and look at what ended up in the database.
 */
public class VocabularySetIdentifierXssTestIT extends DDDatabaseTestCase {

    private static final int SET_ID = 10;
    private static final String ORIGINAL = "wise";

    private static final String[] UNSAFE_IDENTIFIERS = {
            "<img src=x onerror=document.documentElement.dataset.vigilo=1>",
            "<script>alert(1)</script>",
            "a\"b",
            "a'b",
            "a&b",
            "a<b",
            "a>b"
    };

    // ---- the form that saves a set (the finding) ----

    public void testSaveRefusesIdentifiersWithHtmlCharacters() throws Exception {
        for (String identifier : UNSAFE_IDENTIFIERS) {
            saveFolder("testUser", SET_ID, identifier, "WISE label");
            assertEquals("identifier '" + identifier + "' must not be stored", ORIGINAL, identifierOf(SET_ID));
        }
    }

    public void testSaveStillAcceptsOrdinaryIdentifiers() throws Exception {
        saveFolder("testUser", SET_ID, "wise-renamed_1.0", "WISE label");

        assertEquals("wise-renamed_1.0", identifierOf(SET_ID));
    }

    // ---- the API that creates a set ----

    public void testApiRefusesIdentifiersWithHtmlCharacters() throws Exception {
        VocabularyDataService service = SpringApplicationContext.getContext().getBean(VocabularyDataService.class);
        for (String identifier : UNSAFE_IDENTIFIERS) {
            VocabularySet set = new VocabularySet();
            set.setIdentifier(identifier);
            set.setLabel("created through the API");
            try {
                service.createVocabularySet(set);
            } catch (Exception expected) {
                // refusing is the point
            }
            assertEquals("identifier '" + identifier + "' must not be stored", 0, countWithIdentifier(identifier));
        }
    }

    public void testApiStillCreatesOrdinarySets() throws Exception {
        VocabularyDataService service = SpringApplicationContext.getContext().getBean(VocabularyDataService.class);
        VocabularySet set = new VocabularySet();
        set.setIdentifier("ordinary-set_1");
        set.setLabel("an ordinary set");

        service.createVocabularySet(set);

        assertEquals(1, countWithIdentifier("ordinary-set_1"));
    }

    // ---- creating a vocabulary together with a new set ----

    public void testNewVocabularyRefusesASetIdentifierWithHtmlCharacters() throws Exception {
        for (String identifier : UNSAFE_IDENTIFIERS) {
            createVocabularyWithNewSet("testUser", "vocab_x", identifier);
            assertEquals("identifier '" + identifier + "' must not be stored", 0, countWithIdentifier(identifier));
        }
    }

    public void testNewVocabularyStillCreatesAnOrdinarySet() throws Exception {
        createVocabularyWithNewSet("testUser", "vocab_y", "brand-new_set1");

        assertEquals(1, countWithIdentifier("brand-new_set1"));
    }

    // ---- helpers ----

    private void createVocabularyWithNewSet(String userName, String vocabularyIdentifier, String setIdentifier) {
        MockServletContext ctx = ActionBeanUtils.getServletContext();
        try {
            MockRoundtrip trip = new MockRoundtrip(ctx, VocabularyFolderActionBean.class);
            DDUser user = new FakeUser();
            user.authenticate(userName, userName);
            trip.getRequest().getSession().setAttribute(SecurityUtil.REMOTEUSER, user);
            trip.addParameter("vocabularyFolder.id", "0");
            trip.addParameter("vocabularyFolder.identifier", vocabularyIdentifier);
            trip.addParameter("vocabularyFolder.label", "A new vocabulary");
            trip.addParameter("vocabularyFolder.type", "COMMON");
            trip.addParameter("folderChoice", "new");
            trip.addParameter("folder.identifier", setIdentifier);
            trip.addParameter("folder.label", "A new set");
            trip.execute("saveFolder");
        } catch (Exception e) {
            LOGGER.info("Request ended with: " + e);
        }
    }

    /** A refused request may end as an exception; what counts is what is in the database. */
    private void saveFolder(String userName, int id, String identifier, String label) {
        MockServletContext ctx = ActionBeanUtils.getServletContext();
        try {
            MockRoundtrip trip = new MockRoundtrip(ctx, VocabularyFoldersActionBean.class);
            DDUser user = new FakeUser();
            user.authenticate(userName, userName);
            trip.getRequest().getSession().setAttribute(SecurityUtil.REMOTEUSER, user);
            trip.addParameter("folders[0].id", String.valueOf(id));
            trip.addParameter("folders[0].identifier", identifier);
            trip.addParameter("folders[0].label", label);
            trip.execute("saveFolder");
        } catch (Exception e) {
            LOGGER.info("Request ended with: " + e);
        }
    }

    private String identifierOf(int id) throws Exception {
        Connection conn = getConnection().getConnection();
        try (PreparedStatement ps = conn.prepareStatement("select IDENTIFIER from VOCABULARY_SET where ID=?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                Assert.assertTrue(rs.next());
                return rs.getString(1);
            }
        }
    }

    private int countWithIdentifier(String identifier) throws Exception {
        Connection conn = getConnection().getConnection();
        try (PreparedStatement ps = conn.prepareStatement("select count(*) from VOCABULARY_SET where IDENTIFIER=?")) {
            ps.setString(1, identifier);
            try (ResultSet rs = ps.executeQuery()) {
                Assert.assertTrue(rs.next());
                return rs.getInt(1);
            }
        }
    }

    @Override
    protected String getSeedFilename() {
        return "seed-vocabularycsv.xml";
    }
}
