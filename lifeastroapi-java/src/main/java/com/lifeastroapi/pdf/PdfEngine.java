package com.lifeastroapi.pdf;

import java.util.concurrent.CompletableFuture;

/**
 * Prints a complete HTML document to PDF bytes. The SDK has {@link ChromePdfEngine} (a headless
 * Chrome, Chromium or Microsoft Edge on your machine) and {@link GotenbergPdfEngine} (a Gotenberg
 * service you run); implement this interface for anything else. An engine must be thread-safe, and
 * one that prints with a browser should print {@link PdfOptions#applyPrintCss(String)}.
 */
public interface PdfEngine extends AutoCloseable {

    /**
     * Prints HTML.
     *
     * @param html    a complete HTML document
     * @param options the options, or null for {@link PdfOptions#defaults()}
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    byte[] htmlToPdf(String html, PdfOptions options);

    /**
     * Prints HTML with the default options.
     *
     * @param html a complete HTML document
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    default byte[] htmlToPdf(String html) {
        return htmlToPdf(html, null);
    }

    /**
     * Prints HTML without blocking the caller. Cancelling the future interrupts the print.
     *
     * @param html    a complete HTML document
     * @param options the options, or null for {@link PdfOptions#defaults()}
     * @return the future PDF bytes; completes exceptionally with a {@link PdfException}
     */
    default CompletableFuture<byte[]> htmlToPdfAsync(String html, PdfOptions options) {
        return Background.run(() -> htmlToPdf(html, options));
    }

    /**
     * Releases the engine. Safe to call twice, from any thread and while prints run. The SDK's
     * engines settle every such call with its PDF or a {@link PdfException}, and refuse later calls
     * with a {@link PdfException}.
     */
    @Override
    void close();
}
