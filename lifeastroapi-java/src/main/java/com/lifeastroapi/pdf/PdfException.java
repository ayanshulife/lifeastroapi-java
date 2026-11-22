package com.lifeastroapi.pdf;

/**
 * A PDF could not be printed: no browser, a timeout, a cancelled call, or an engine failure.
 * Unchecked. API failures are {@link com.lifeastroapi.errors.LifeAstroException}s instead.
 */
public class PdfException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception.
     *
     * @param message what went wrong
     */
    public PdfException(String message) {
        super(message);
    }

    /**
     * Creates the exception.
     *
     * @param message what went wrong
     * @param cause   the underlying failure
     */
    public PdfException(String message, Throwable cause) {
        super(message, cause);
    }
}
