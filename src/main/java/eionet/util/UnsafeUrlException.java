package eionet.util;

import java.io.IOException;

/**
 * Thrown when a URL given by a user must not be fetched by the server, for example because it is not an http(s) URL or points
 * to an internal network address. The message says why, in words that can be shown to the user.
 */
public class UnsafeUrlException extends IOException {

    private static final long serialVersionUID = 1L;

    /**
     * @param message the reason the URL was refused
     */
    public UnsafeUrlException(String message) {
        super(message);
    }
}
