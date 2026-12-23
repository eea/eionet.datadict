package eionet.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

/**
 * Unit tests of {@link CsrfToken} (VG-026).
 */
public class CsrfTokenTest {

    @Test
    public void tokenIsCreatedOncePerSession() {
        MockHttpSession session = new MockHttpSession();
        String first = CsrfToken.getToken(session);
        assertEquals(first, CsrfToken.getToken(session));
        assertEquals(first, session.getAttribute(CsrfToken.SESSION_ATTRIBUTE));
    }

    @Test
    public void tokenIsLongRandomHex() {
        String a = CsrfToken.getToken(new MockHttpSession());
        String b = CsrfToken.getToken(new MockHttpSession());
        assertTrue(a.matches("[0-9a-f]{64}"));
        assertNotEquals("Two sessions must not share a token", a, b);
    }

    @Test
    public void requestWithTheSessionsTokenIsValid() {
        MockHttpServletRequest req = request(new MockHttpSession(), null);
        req.setParameter(CsrfToken.REQUEST_PARAMETER, CsrfToken.getToken(req.getSession()));
        assertTrue(CsrfToken.isValid(req));
    }

    @Test
    public void tokenOfAnotherSessionIsNotValid() {
        MockHttpServletRequest req = request(new MockHttpSession(), CsrfToken.getToken(new MockHttpSession()));
        CsrfToken.getToken(req.getSession());
        assertFalse(CsrfToken.isValid(req));
    }

    @Test
    public void missingOrEmptyTokenIsNotValid() {
        MockHttpSession session = new MockHttpSession();
        CsrfToken.getToken(session);
        assertFalse(CsrfToken.isValid(request(session, null)));
        assertFalse(CsrfToken.isValid(request(session, "")));
    }

    @Test
    public void emptyTokenDoesNotMatchAMissingSessionToken() {
        assertFalse(CsrfToken.isValid(request(new MockHttpSession(), "")));
        assertFalse(CsrfToken.isValid(request(new MockHttpSession(), null)));
    }

    @Test
    public void requestWithoutSessionIsNotValid() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter(CsrfToken.REQUEST_PARAMETER, "anything");
        assertFalse(CsrfToken.isValid(req));
    }

    private MockHttpServletRequest request(MockHttpSession session, String token) {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setSession(session);
        if (token != null) {
            req.setParameter(CsrfToken.REQUEST_PARAMETER, token);
        }
        return req;
    }
}
