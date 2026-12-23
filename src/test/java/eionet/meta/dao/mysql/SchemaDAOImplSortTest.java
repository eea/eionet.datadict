package eionet.meta.dao.mysql;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.displaytag.properties.SortOrderEnum;
import org.junit.Before;
import org.junit.Test;

import eionet.meta.service.data.SchemaFilter;

/**
 * The sort property of the schema search goes into the SQL text, so only the sortable columns of the search page
 * may get there. No database is needed: the SQL that would be sent is recorded.
 */
public class SchemaDAOImplSortTest {

    private RecordingJdbcTemplate jdbcTemplate;

    private SchemaDAOImpl schemaDao;

    @Before
    public void setUp() {
        jdbcTemplate = new RecordingJdbcTemplate();
        schemaDao = new SchemaDAOImpl();
        schemaDao.setJdbcTemplate(jdbcTemplate);
    }

    @Test
    public void sortsByTheColumnsOfTheSearchPage() {
        schemaDao.searchSchemas(filter("NAME_ATTR", SortOrderEnum.ASCENDING));
        assertTrue(searchSql().contains("order by NAME_ATTR asc "));

        jdbcTemplate.reset();
        schemaDao.searchSchemas(filter("SS_NAME_ATTR", SortOrderEnum.DESCENDING));
        assertTrue(searchSql().contains("order by SS_NAME_ATTR desc "));
    }

    @Test
    public void doesNotSortWithoutASortProperty() {
        schemaDao.searchSchemas(filter(null, null));
        assertFalse(searchSql().contains("order by"));

        jdbcTemplate.reset();
        schemaDao.searchSchemas(filter("", SortOrderEnum.ASCENDING));
        assertFalse(searchSql().contains("order by"));
    }

    @Test
    public void refusesASqlExpression() {
        assertRefused("IF((SELECT ASCII(SUBSTRING(VERSION(),1,1)))=56,SLEEP(2),1)");
        assertRefused("(SELECT SLEEP(2))");
        assertRefused("updatexml(1,concat(0x7e,(SELECT CURRENT_USER())),1)");
    }

    @Test
    public void refusesEverythingElseThanTheTwoColumns() {
        assertRefused("S.WORKING_USER");
        assertRefused("S.FILENAME");
        assertRefused("name_attr");
        assertRefused("NAME_ATTR ");
        assertRefused(" NAME_ATTR");
        assertRefused("NAME_ATTR,SLEEP(1)");
        assertRefused("NAME_ATTR asc, (SELECT 1)");
        assertRefused("NAME_ATTR -- ");
        assertRefused("1");
        assertRefused(" ");
    }

    @Test
    public void theAcceptedColumnsAreTheOnesOfTheSearchPage() {
        // searchSchemas.jsp: sortProperty="NAME_ATTR" and sortProperty="SS_NAME_ATTR"
        assertEquals(2, SchemaDAOImpl.SEARCH_SORT_COLUMNS.size());
        assertTrue(SchemaDAOImpl.SEARCH_SORT_COLUMNS.contains("NAME_ATTR"));
        assertTrue(SchemaDAOImpl.SEARCH_SORT_COLUMNS.contains("SS_NAME_ATTR"));
    }

    private void assertRefused(String sortProperty) {
        assertThrows(sortProperty, IllegalArgumentException.class,
                () -> schemaDao.searchSchemas(filter(sortProperty, SortOrderEnum.ASCENDING)));
        assertTrue("nothing may be sent to the database for: " + sortProperty, jdbcTemplate.nothingSent());
    }

    private String searchSql() {
        return jdbcTemplate.queryContaining("from T_SCHEMA as S");
    }

    private static SchemaFilter filter(String sortProperty, SortOrderEnum sortOrder) {
        SchemaFilter filter = new SchemaFilter();
        filter.setSortProperty(sortProperty);
        filter.setSortOrder(sortOrder);
        return filter;
    }
}
