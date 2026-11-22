/**
 * Branded report PDFs and print-ready HTML, made on your machine from the JSON that
 * {@code client.reports()} returns. The API renders no PDF.
 *
 * <ul>
 *   <li>{@link com.lifeastroapi.pdf.ReportHtml}: report JSON to HTML. Pure, no browser needed.</li>
 *   <li>{@link com.lifeastroapi.pdf.ReportPdf}: report JSON to PDF bytes, blocking or async.</li>
 *   <li>{@link com.lifeastroapi.pdf.ChromePdfEngine}: a headless Chrome, Chromium or Edge.</li>
 *   <li>{@link com.lifeastroapi.pdf.GotenbergPdfEngine}: a Gotenberg service you run.</li>
 * </ul>
 */
package com.lifeastroapi.pdf;
