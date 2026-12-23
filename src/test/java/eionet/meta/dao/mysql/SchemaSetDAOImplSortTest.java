package eionet.meta.dao.mysql;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.displaytag.properties.SortOrderEnum;
import org.junit.Before;
import org.junit.Test;

import eionet.meta.service.data.SchemaSetFilter;

/**
 * The sort property of the schema set search goes into the SQL text, so only the columns the application itself
 * sorts by may get there. No database is needed: the SQL that would be sent is recorded.
 */
public class SchemaSetDAOImplSortTest {

    private RecordingJdbcTemplate jdbcTemplate;

    private SchemaSetDAOImpl schemaSetDao;

    @Before
    public void setUp() {
        jdbcTemplate = new RecordingJdbcTemplate();
        schemaSetDao = new SchemaSetDAOImpl();
        schemaSetDao.setJdbcTemplate(jdbcTemplate);
    }

    @Test
    public void sortsByTheColumnsOfTheSearchPage() {
        schemaSetDao.searchSchemaSets(filter("NAME_ATTR", SortOrderEnum.ASCENDING));
        assertTrue(searchSql().contains("ORDER BY NAME_ATTR ASC "));

        jdbcTemplate.reset();
        schemaSetDao.searchSchemaSets(filter("reg_status", SortOrderEnum.DESCENDING));
        assertTrue(searchSql().contains("ORDER BY reg_status DESC "));
    }

    @Test
    public void sortsByModificationDateForTheReleasedItemsPage() {
        // ReleasedItemsActionBean: filter.setSortProperty("DATE_MODIFIED")
        schemaSetDao.searchSchemaSets(filter("DATE_MODIFIED", SortOrderEnum.DESCENDING));
        assertTrue(searchSql().contains("ORDER BY DATE_MODIFIED DESC "));
    }

    @Test
    public void doesNotSortWithoutASortProperty() {
        schemaSetDao.searchSchemaSets(filter(null, null));
        assertFalse(searchSql().contains("ORDER BY"));

        jdbcTemplate.reset();
        schemaSetDao.searchSchemaSets(filter("", SortOrderEnum.ASCENDING));
        assertFalse(searchSql().contains("ORDER BY"));
    }

    @Test
    public void refusesASqlExpression() {
        assertRefused("IF(1=1,SLEEP(1),1)");
        assertRefused("(SELECT SLEEP(2))");
        assertRefused("updatexml(1,concat(0x7e,(SELECT CURRENT_USER())),1)");
    }

    @Test
    public void refusesEverythingElseThanTheKnownColumns() {
        assertRefused("ss.WORKING_USER");
        assertRefused("IDENTIFIER");
        assertRefused("name_attr");
        assertRefused("REG_STATUS");
        assertRefused("NAME_ATTR ");
        assertRefused("NAME_ATTR,SLEEP(1)");
        assertRefused("reg_status -- ");
        assertRefused("1");
        assertRefused(" ");
    }

    @Test
    public void theAcceptedColumnsAreTheOnesTheApplicationUses() {
        // searchSchemaSets.jsp: sortProperty="NAME_ATTR" and sortProperty="reg_status"
        assertEquals(3, SchemaSetDAOImpl.SEARCH_SORT_COLUMNS.size());
        assertTrue(SchemaSetDAOImpl.SEARCH_SORT_COLUMNS.contains("NAME_ATTR"));
        assertTrue(SchemaSetDAOImpl.SEARCH_SORT_COLUMNS.contains("reg_status"));
        assertTrue(SchemaSetDAOImpl.SEARCH_SORT_COLUMNS.contains("DATE_MODIFIED"));
    }

    private void assertRefused(String sortProperty) {
        assertThrows(sortProperty, IllegalArgumentException.class,
                () -> schemaSetDao.searchSchemaSets(filter(sortProperty, SortOrderEnum.ASCENDING)));
        assertTrue("nothing may be sent to the database for: " + sortProperty, jdbcTemplate.nothingSent());
    }

    private String searchSql() {
        return jdbcTemplate.queryContaining("FROM T_SCHEMA_SET ss");
    }

    private static SchemaSetFilter filter(String sortProperty, SortOrderEnum sortOrder) {
        SchemaSetFilter filter = new SchemaSetFilter();
        filter.setSortProperty(sortProperty);
        filter.setSortOrder(sortOrder);
        return filter;
    }
}
