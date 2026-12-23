/*
 * The contents of this file are subject to the Mozilla Public
 * License Version 1.1 (the "License"); you may not use this file
 * except in compliance with the License. You may obtain a copy of
 * the License at http://www.mozilla.org/MPL/
 *
 * Software distributed under the License is distributed on an "AS
 * IS" basis, WITHOUT WARRANTY OF ANY KIND, either express or
 * implied. See the License for the specific language governing
 * rights and limitations under the License.
 *
 * The Original Code is Content Registry 3
 *
 * The Initial Owner of the Original Code is European Environment
 * Agency. Portions created by TripleDev or Zero Technologies are Copyright
 * (C) European Environment Agency.  All Rights Reserved.
 *
 * Contributor(s):
 *        Juhan Voolaid
 */

package eionet.meta.dao.mysql;

import java.util.Map;
import java.util.Set;

import javax.annotation.PostConstruct;
import javax.sql.DataSource;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcDaoSupport;

import eionet.meta.dao.IGeneralDao;
import eionet.meta.dao.domain.Attribute;
import eionet.meta.service.data.IObjectWithDynamicAttrs;
import eionet.meta.service.data.PagedRequest;

/**
 * General dao.
 *
 * @author Juhan Voolaid
 */
public abstract class GeneralDAOImpl extends NamedParameterJdbcDaoSupport implements IGeneralDao {

    /** Logger. */
    protected static final Logger LOGGER = LoggerFactory.getLogger(GeneralDAOImpl.class);

    /**
     * Data source.
     */
    @Autowired
    private DataSource dataSource;

    /** Initializes the needed objects after bean creation */
    @PostConstruct
    private void init() {
        super.setDataSource(dataSource);
    }

    /**
     * @return
     */
    protected int getLastInsertId() {
        return getJdbcTemplate().queryForObject("select last_insert_id()",Integer.class);
    }

    /**
     * Returns the sort property of a search request, after checking it. The sort property goes into the SQL text
     * as it is, so it must be one of the columns the search can be sorted by.
     *
     * @param request the search request
     * @param sortColumns the columns the search can be sorted by
     * @return the sort property; null or empty when no sorting is asked for
     * @throws IllegalArgumentException when the sort property is anything else
     */
    protected static String checkedSortProperty(PagedRequest request, Set<String> sortColumns) {
        String sortProperty = request.getSortProperty();
        if (StringUtils.isNotEmpty(sortProperty) && !sortColumns.contains(sortProperty)) {
            throw new IllegalArgumentException("Wrong Search parameters. Please try again");
        }
        return sortProperty;
    }

    /**
     * Get the ID of 'Name' attribute
     *
     * @return
     */
    protected int getNameAttributeId() {
        return getJdbcTemplate().queryForObject("select M_ATTRIBUTE_ID from M_ATTRIBUTE where SHORT_NAME='Name'", Integer.class);
    }

    /**
     * Build SQL for searching objects by dynamic attribute values. The method also fills SQL query parameters map.
     *
     * @param filter
     *            IObjectWithDynamicAttrsFilter object where attribute values have been defined
     * @param params
     *            SQL query parameters map.
     * @param keyField
     *            Foreign key field in SQL to be used when joining ATTRIBUTE table.
     * @return SQL constraint with attributes values.
     */
    protected StringBuilder getAttributesSqlConstraintAndAppendParams(IObjectWithDynamicAttrs filter, Map<String, Object> params,
            String keyField) {

        StringBuilder sql = new StringBuilder();
        boolean attributesExist = false;
        if (filter.getAttributes() != null) {
            for (Attribute attr : filter.getAttributes()) {
                if (StringUtils.isNotEmpty(attr.getValue())) {
                    attributesExist = true;
                    break;
                }
            }
        }
        if (attributesExist) {
            for (int i = 0; i < filter.getAttributes().size(); i++) {
                Attribute a = filter.getAttributes().get(i);
                String idKey = "attrId" + i;
                String valueKey = "attrValue" + i;
                if (StringUtils.isNotEmpty(a.getValue())) {
                    sql.append("and " + keyField + " in ( ");
                    sql.append("select a.DATAELEM_ID from ATTRIBUTE a where a.PARENT_TYPE = :parentType ");
                    sql.append(" and a.M_ATTRIBUTE_ID = :" + idKey + " and a.VALUE like :" + valueKey);
                    sql.append(") ");
                    params.put(idKey, a.getId());
                    params.put(valueKey, "%" + a.getValue() + "%");
                }
            }
        }
        return sql;
    }

}
