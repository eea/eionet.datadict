package eionet.meta.dao.mysql;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.Map;

import org.displaytag.properties.SortOrderEnum;
import org.junit.Before;
import org.junit.Test;

import eionet.meta.service.data.SiteCodeFilter;

/**
 * The sort property of the site code search goes into the SQL text, so only the sortable columns of the site codes
 * page may get there. No database is needed: the SQL that would be sent is recorded.
 */
public class SiteCodeDAOImplSortTest {

    private RecordingJdbcTemplate jdbcTemplate;

    private SiteCodeDAOImpl siteCodeDao;

    private final Map<String, Integer> noElements = new HashMap<String, Integer>();

    @Before
    public void setUp() {
        jdbcTemplate = new RecordingJdbcTemplate();
        siteCodeDao = new SiteCodeDAOImpl();
        siteCodeDao.setJdbcTemplate(jdbcTemplate);
    }

    @Test
    public void sortsTheSiteCodeNumerically() throws Exception {
        siteCodeDao.createQueryAndRetrieveSiteCodes(filter("identifier", SortOrderEnum.DESCENDING), noElements);
        assertTrue(searchSql().contains("order by vc.IDENTIFIER + 0 DESC "));
    }

    @Test
    public void sortsByTheOtherColumnsOfThePage() throws Exception {
        siteCodeDao.createQueryAndRetrieveSiteCodes(filter("label", SortOrderEnum.ASCENDING), noElements);
        assertTrue(searchSql().contains("order by label ASC "));

        jdbcTemplate.reset();
        siteCodeDao.createQueryAndRetrieveSiteCodes(filter("status", SortOrderEnum.DESCENDING), noElements);
        assertTrue(searchSql().contains("order by status DESC "));
    }

    @Test
    public void sortsByTheConceptIdAsTheIntegrationTestsDo() throws Exception {
        // SiteCodeDAOTestIT: siteCodeFilter.setSortProperty("vc.VOCABULARY_CONCEPT_ID")
        siteCodeDao.createQueryAndRetrieveSiteCodes(filter("vc.VOCABULARY_CONCEPT_ID", SortOrderEnum.ASCENDING),
                noElements);
        assertTrue(searchSql().contains("order by vc.VOCABULARY_CONCEPT_ID ASC "));
    }

    @Test
    public void sortsBySiteCodeWithoutASortProperty() throws Exception {
        siteCodeDao.createQueryAndRetrieveSiteCodes(filter(null, null), noElements);
        assertTrue(searchSql().contains("order by vc.IDENTIFIER + 0 "));

        jdbcTemplate.reset();
        siteCodeDao.createQueryAndRetrieveSiteCodes(filter("", SortOrderEnum.ASCENDING), noElements);
        assertTrue(searchSql().contains("order by vc.IDENTIFIER + 0 "));
    }

    @Test
    public void refusesASqlExpression() {
        assertRefused("IF(1=1,SLEEP(1),1)");
        assertRefused("(SELECT SLEEP(2))");
        assertRefused("updatexml(1,concat(0x7e,(SELECT CURRENT_USER())),1)");
    }

    @Test
    public void refusesEverythingElseThanTheKnownColumns() {
        assertRefused("vc.LABEL");
        assertRefused("vc.DEFINITION");
        assertRefused("IDENTIFIER");
        assertRefused("Label");
        assertRefused("label ");
        assertRefused("label,SLEEP(1)");
        assertRefused("identifier -- ");
        assertRefused("1");
        assertRefused(" ");
    }

    @Test
    public void theAcceptedColumnsAreTheOnesOfTheSiteCodesPage() {
        // siteCodes.jsp: the sortProperty of each sortable column; the concept id is what the integration tests sort by
        assertEquals(8, SiteCodeDAOImpl.SEARCH_SORT_COLUMNS.size());
        for (String column : new String[] {"identifier", "label", "status", "cc_iso2", "date_allocated",
                "user_allocated", "initial_site_name", "vc.VOCABULARY_CONCEPT_ID"}) {
            assertTrue(column, SiteCodeDAOImpl.SEARCH_SORT_COLUMNS.contains(column));
        }
    }

    private void assertRefused(String sortProperty) {
        assertThrows(sortProperty, IllegalArgumentException.class, () -> siteCodeDao
                .createQueryAndRetrieveSiteCodes(filter(sortProperty, SortOrderEnum.ASCENDING), noElements));
        assertTrue("nothing may be sent to the database for: " + sortProperty, jdbcTemplate.nothingSent());
    }

    private String searchSql() {
        return jdbcTemplate.queryContaining("select vc.* from VOCABULARY_CONCEPT vc");
    }

    private static SiteCodeFilter filter(String sortProperty, SortOrderEnum sortOrder) {
        SiteCodeFilter filter = new SiteCodeFilter();
        filter.setSortProperty(sortProperty);
        filter.setSortOrder(sortOrder);
        return filter;
    }
}
