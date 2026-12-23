package eionet.meta.dao.mysql;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.SingleColumnRowMapper;
import org.springframework.jdbc.core.SqlProvider;

/**
 * Records the SQL of the queries instead of running them, so that a test can check the SQL a DAO would send
 * without a database. A query for a single value (an id or a count) answers 0, any other query answers no rows.
 */
class RecordingJdbcTemplate extends JdbcTemplate {

    private final List<String> queries = new ArrayList<String>();

    @Override
    public <T> T queryForObject(String sql, Class<T> requiredType) {
        queries.add(sql);
        return requiredType.cast(Integer.valueOf(0));
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> List<T> query(PreparedStatementCreator psc, RowMapper<T> rowMapper) {
        queries.add(((SqlProvider) psc).getSql());
        if (rowMapper instanceof SingleColumnRowMapper) {
            return (List<T>) Collections.singletonList(Integer.valueOf(0));
        }
        return new ArrayList<T>();
    }

    /** True when no query was sent. */
    boolean nothingSent() {
        return queries.isEmpty();
    }

    /** Forgets the queries recorded so far. */
    void reset() {
        queries.clear();
    }

    /** The recorded query that contains the given text. */
    String queryContaining(String text) {
        for (String sql : queries) {
            if (sql.contains(text)) {
                return sql;
            }
        }
        throw new AssertionError("No query with '" + text + "' was sent: " + queries);
    }
}
