package com.lifeastroapi.pdf;

/**
 * Page size and margins in PDF points (1/72 inch), for the print API of a desktop or mobile web
 * view. Chromium reads the same geometry from the report's CSS {@code @page} rule; print engines
 * that ignore that rule need it passed next to the HTML.
 *
 * @param width  the page width
 * @param height the page height
 * @param top    the top margin
 * @param right  the right margin
 * @param bottom the bottom margin
 * @param left   the left margin
 * @see ReportHtml#A4_PRINT
 */
public record PrintGeometry(int width, int height, int top, int right, int bottom, int left) {
}
