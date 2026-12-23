package eionet.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;

/**
 * A per-session secret that state-changing requests must send back, so that a request made by a page of another web site
 * (which the browser would send together with the user's session cookie) can be told apart from one made by our own pages.
 *
 * Pages that make a state-changing request put {@link #getToken(HttpSession)} into the request, in the request parameter
 * {@link #REQUEST_PARAMETER}. The receiving servlet calls {@link #isValid(HttpServletRequest)}.
 */
public final class CsrfToken {

    /** The session attribute that holds the token. */
    public static final String SESSION_ATTRIBUTE = "eionet.datadict.csrfToken";

    /** The request parameter that carries the token back. */
    public static final String REQUEST_PARAMETER = "csrfToken";

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private CsrfToken() {
    }

    /**
     * Returns the session's token, creating it the first time.
     *
     * @param session the user's session
     * @return the token, a random hexadecimal string
     */
    public static String getToken(HttpSession session) {
        synchronized (session) {
            Object token = session.getAttribute(SESSION_ATTRIBUTE);
            if (token instanceof String && !((String) token).isEmpty()) {
                return (String) token;
            }
            byte[] bytes = new byte[32];
            RANDOM.nextBytes(bytes);
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(HEX[(b >> 4) & 0xF]).append(HEX[b & 0xF]);
            }
            session.setAttribute(SESSION_ATTRIBUTE, sb.toString());
            return sb.toString();
        }
    }

    /**
     * Tells whether the request carries the token of its own session. A request without a session, a session without a token
     * (no page ever issued one) or a missing or empty parameter is never valid.
     *
     * @param req the request
     * @return true if the token sent matches the session's token
     */
    public static boolean isValid(HttpServletRequest req) {
        HttpSession session = req.getSession(false);
        if (session == null) {
            return false;
        }
        Object expected = session.getAttribute(SESSION_ATTRIBUTE);
        String actual = req.getParameter(REQUEST_PARAMETER);
        if (!(expected instanceof String) || ((String) expected).isEmpty() || actual == null || actual.isEmpty()) {
            return false;
        }
        // constant-time comparison
        return MessageDigest.isEqual(((String) expected).getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8));
    }
}
