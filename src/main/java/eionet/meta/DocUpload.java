package eionet.meta;

import java.io.File;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.LinkedHashMap;
import java.util.UUID;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import eionet.util.CsrfToken;
import eionet.util.HttpUploader;
import eionet.util.Props;
import eionet.util.PropsIF;
import eionet.util.SecurityUtil;
import eionet.util.Util;
import eionet.util.sql.ConnectionUtil;
import eionet.util.sql.DDConnectionException;
import eionet.util.sql.INParameters;
import eionet.util.sql.SQL;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 *
 * @author Jaanus Heinlaid, e-mail: <a href="mailto:jaanus.heinlaid@tietoenator.com">jaanus.heinlaid@tietoenator.com</a>
 *
 */
public class DocUpload extends HttpServlet {

    private static final Logger LOGGER = LoggerFactory.getLogger(DocUpload.class);
    public  static final String REQPAR_FILE   = "file";
    public  static final String REQPAR_DSID   = "ds_id";
    public  static final String REQPAR_TITLE  = "title";
    public  static final String REQPAR_IDF    = "idf";
    public  static final String REQPAR_DELETE = "delete";

    private static final String PERM = "du";

    Connection conn = null;

    /* (non-Javadoc)
     * @see javax.servlet.http.HttpServlet#doGet(javax.servlet.http.HttpServletRequest, javax.servlet.http.HttpServletResponse)
     */
    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse res)
    throws ServletException, IOException {
        // A GET can be made by any other web site (a link, an image, a redirect), so it must never change anything.
        res.setHeader("Allow", "POST");
        res.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "Use POST.");
    }

    /* (non-Javadoc)
     * @see javax.servlet.http.HttpServlet#doPost(javax.servlet.http.HttpServletRequest, javax.servlet.http.HttpServletResponse)
     */
    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse res)
    throws ServletException, IOException {

        req.setCharacterEncoding("UTF-8");

        // Only our own pages know the user's token; a request made by another web site does not carry it.
        if (!CsrfToken.isValid(req)) {
            LOGGER.warn("Refused a request without a valid token");
            res.sendError(HttpServletResponse.SC_FORBIDDEN, "Invalid or missing token. Open the dataset page again and retry.");
            return;
        }

        try {
            guard(req);

            String dstID = req.getParameter(REQPAR_DSID);

            String del = req.getParameter(REQPAR_DELETE);
            if (!Util.isEmpty(del)) {
                delete(dstID, del);
                res.sendRedirect(req.getContextPath() + "/datasets/" + dstID);
                return;
            }

            String filePath = Props.getProperty(PropsIF.DOC_PATH);
            if (Util.isEmpty(filePath)) {
                throw new ServletException("Missing property: " + PropsIF.DOC_PATH);
            }

            File file = newUploadTarget(req.getParameter(REQPAR_FILE));
            boolean saved = false;
            try {
                HttpUploader.upload(req, file);
                save(dstID, file, req.getParameter(REQPAR_TITLE));
                saved = true;
            } finally {
                if (!saved) {
                    removeUpload(file); // do not leave an orphan file behind when the upload or the DB insert fails
                }
            }
            res.sendRedirect(req.getContextPath() + "/datasets/" + dstID);
        } catch (Exception e) {
            if (e instanceof SQLException) {
                int errCode = ((SQLException) e).getErrorCode();
                LOGGER.warn(Integer.toString(errCode));
            }
            LOGGER.error(e.getMessage(), e);
            throw new ServletException(e.getMessage() == null ? "" : e.getMessage(), e);
        } finally {
            closeConnection();
        }
    }

    /**
     * @param req
     * @return
     * @throws Exception
     */
    public static String getAbsFilePath(String submittedFilePath) throws Exception {

        String path = Props.getProperty(PropsIF.DOC_PATH);
        if (Util.isEmpty(path)) {
            throw new Exception("Missing property: " + PropsIF.DOC_PATH);
        }

        File f = new File(path, extractFileName(submittedFilePath));
        return f.getAbsolutePath();
    }

    /**
     * Returns the file where a new upload is to be stored. Every upload gets a new, unique sub-folder under the documents
     * folder, so an upload can never replace a file that already exists, whatever name the client chose. The file inside
     * keeps the client's file name (without any directory part), because that is the name seen when downloading.
     *
     * @param submittedFilePath the file name or path as submitted by the client
     * @return the (not yet existing) file to write the upload to
     * @throws Exception if the name is not usable or the folder cannot be created
     */
    static File newUploadTarget(String submittedFilePath) throws Exception {

        String docRoot = Props.getProperty(PropsIF.DOC_PATH);
        if (Util.isEmpty(docRoot)) {
            throw new Exception("Missing property: " + PropsIF.DOC_PATH);
        }

        String name = extractFileName(submittedFilePath);
        if (name.trim().length() == 0 || ".".equals(name) || "..".equals(name)) {
            throw new DDException("Invalid file name!");
        }

        File dir = new File(docRoot, UUID.randomUUID().toString());
        if (!dir.mkdirs()) {
            throw new Exception("Could not create the folder for the upload!");
        }
        return new File(dir, name);
    }

    /**
     * Deletes an upload's file and the folder made for it, if that is empty.
     *
     * @param file the stored file
     */
    private static void removeUpload(File file) {
        if (file == null) {
            return;
        }
        file.delete();
        File dir = file.getParentFile();
        File docRoot = new File(Props.getProperty(PropsIF.DOC_PATH));
        // only ever remove a folder that is directly under the documents folder (files from before VG-034 live in it directly)
        if (dir != null && dir.getParentFile() != null && dir.getParentFile().getAbsoluteFile().equals(docRoot.getAbsoluteFile())) {
            dir.delete(); // succeeds only when empty
        }
    }

    /**
     * Removes the directory structure from a file path.
     *
     * @param submittedFilePath
     *         The path like C:\Windows\registry.reg
     * @return the file name (registry.reg)
     * @throws DDException if the file path is empty or missing
     */
    private static String extractFileName(String submittedFilePath) throws DDException {

        if (Util.isEmpty(submittedFilePath)) {
            throw new DDException("Missing file path!");
        }

        if (submittedFilePath.indexOf("\\") < 0 && submittedFilePath.indexOf("/") < 0) {
            return submittedFilePath;
        } else {
            int i = submittedFilePath.lastIndexOf("\\");
            if (i < 0) {
                i = submittedFilePath.lastIndexOf("/");
            }
            return submittedFilePath.substring(i + 1, submittedFilePath.length());
        }
    }

    /**
     * Checks that the user is logged in and may update the dataset that is going to be changed. The dataset is the one given
     * by the "ds_id" request parameter, and its identifier is read from the database. The client-supplied "idf" parameter is
     * deliberately not used for the permission check: it is not tied to "ds_id", so it could name a dataset the user may
     * update while "ds_id" points to someone else's dataset.
     *
     * @param req
     * @throws Exception
     */
    private void guard(HttpServletRequest req) throws Exception {
        DDUser user = SecurityUtil.getUser(req);
        if (user == null) {
            throw new Exception("Not authenticated!");
        }

        String dstID = req.getParameter(REQPAR_DSID);
        if (Util.isEmpty(dstID)) {
            throw new ServletException("Missing " + REQPAR_DSID + " request parameter!");
        }

        String identifier = getDatasetIdentifier(dstID);
        if (Util.isEmpty(identifier) || !SecurityUtil.hasPerm(user, "/datasets/" + identifier, "u")) {
            throw new Exception("Not permitted!");
        }
    }

    /**
     * Returns the identifier of the dataset with the given numeric id, or null if there is no such dataset.
     *
     * @param dstID the dataset id as submitted by the client
     * @return identifier or null
     * @throws DDConnectionException
     * @throws SQLException
     */
    private String getDatasetIdentifier(String dstID) throws DDConnectionException, SQLException {

        int id;
        try {
            id = Integer.parseInt(dstID);
        } catch (NumberFormatException e) {
            return null;
        }

        openConnection();
        ResultSet rs = null;
        PreparedStatement stmt = null;
        try {
            INParameters inParams = new INParameters();
            stmt = SQL.preparedStatement("select IDENTIFIER from DATASET where DATASET_ID=" + inParams.add(id, Types.INTEGER),
                    inParams, conn);
            rs = stmt.executeQuery();
            return rs.next() ? rs.getString("IDENTIFIER") : null;
        } finally {
            SQL.close(rs);
            SQL.close(stmt);
        }
    }

    /**
     * @param dstID
     * @param file
     * @param title
     * @throws Exception
     */
    private void save(String dstID, File file, String title) throws Exception {

        openConnection();

        String legalizedPath = legalizePath(file.getAbsolutePath());

        INParameters inParams = new INParameters();
        LinkedHashMap insertCols = new LinkedHashMap();
        insertCols.put("OWNER_ID", inParams.add(dstID, Types.INTEGER));
        insertCols.put("MD5_PATH", "md5(" + inParams.add(legalizedPath) + ")");
        insertCols.put("ABS_PATH", inParams.add(legalizedPath));

        if (title == null || title.length() == 0) {
            title = file.getName();
        }
        insertCols.put("TITLE", inParams.add(title));

        SQL.preparedStatement(SQL.insertStatement("DOC", insertCols), inParams, conn).executeUpdate();
    }

    /**
     * @param md5
     * @throws DDConnectionException
     * @throws SQLException
     */
    private void delete(String dstId, String md5) throws DDConnectionException, SQLException {

        openConnection();

        ResultSet rs = null;
        PreparedStatement stmt = null;
        try {
            // we might need to delete the physical file as well, so before deleting the row in
            // DOC table, we must query the physical path of the physical file
            INParameters inParams = new INParameters();
            String sqlStr = "select * from DOC where MD5_PATH=" + inParams.add(md5) +
            " and OWNER_TYPE='dst' and OWNER_ID=" + inParams.add(dstId, Types.INTEGER);
            stmt = SQL.preparedStatement(sqlStr, inParams, conn);
            rs = stmt.executeQuery();
            String absPath = null;
            if (rs.next()) {
                absPath = rs.getString("ABS_PATH");
            } else {
                return; // if the above query returned no rows, there's nothing to de here no more
            }

            SQL.close(rs);
            SQL.close(stmt);

            // delete the row in DOC table
            stmt = SQL.preparedStatement("delete from DOC where MD5_PATH=? and OWNER_TYPE='dst' and OWNER_ID=?", inParams, conn);
            stmt.executeUpdate();
            SQL.close(stmt);

            // see if there are any more rows left with the same file path,
            // if no then delete the physically as well
            stmt = conn.prepareStatement("select count(*) from DOC where MD5_PATH=?");
            stmt.setString(1, md5);
            rs = stmt.executeQuery();
            if (rs.next() && rs.getInt(1) == 0) {
                File file = new File(absPath);
                if (file.exists() && !file.isDirectory()) {
                    removeUpload(file);
                }
            }
        } finally {
            SQL.close(rs);
            SQL.close(stmt);
        }
    }

    /**
     * @throws SQLException
     * @throws DDConnectionException
     *
     */
    private void openConnection() throws DDConnectionException, SQLException {
        if (conn == null) {
            conn = ConnectionUtil.getConnection();
        }
    }

    /**
     *
     */
    private void closeConnection() {
        if (conn != null) {
            try {
                conn.close();
            } catch (SQLException sqle) {
            } finally {
                conn = null;
            }
        }
    }

    /**
     * @param path
     * @return
     */
    public static String legalizePath(String path) {
        StringBuffer buf = new StringBuffer();
        for (int i = 0; path != null && i < path.length(); i++) {
            char c = path.charAt(i);
            if (c == '\\') {
                buf.append("\\\\");
            } else {
                buf.append(c);
            }
        }

        return buf.toString();
    }
}
