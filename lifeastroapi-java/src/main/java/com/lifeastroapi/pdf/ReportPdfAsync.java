package com.lifeastroapi.pdf;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.concurrent.CompletableFuture;

/**
 * The asynchronous view of a {@link ReportPdf}, from {@link ReportPdf#async()}: the same methods,
 * each returning a {@link CompletableFuture}. As with {@code client.async()}, a failure completes
 * the future exceptionally ({@link PdfException}) and cancelling the future aborts the work.
 *
 * <pre>{@code
 * client.async().reports().kundliLite(params)
 *         .thenCompose(pdf.async()::kundliLite)
 *         .thenAccept(bytes -> save(bytes));
 * }</pre>
 */
public final class ReportPdfAsync {

    private final ReportPdf blocking;

    ReportPdfAsync(ReportPdf blocking) {
        this.blocking = blocking;
    }

    /**
     * Prints any HTML document with the renderer's engine and options.
     *
     * @param html a complete HTML document
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> htmlToPdf(String html) {
        return htmlToPdf(html, null);
    }

    /**
     * Prints any HTML document.
     *
     * @param html    a complete HTML document
     * @param options the options, or null for the renderer's
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> htmlToPdf(String html, PdfOptions options) {
        return Background.run(() -> blocking.htmlToPdf(html, options));
    }

    /**
     * Any report as PDF bytes.
     *
     * @param kind     the kind of report
     * @param report   the report JSON
     * @param branding your branding, or null for the report's own
     * @param options  the options, or null for the renderer's
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> render(Report kind, JsonNode report, Branding branding, PdfOptions options) {
        return Background.run(() -> blocking.render(kind, report, branding, options));
    }

    /**
     * Any report as PDF bytes, from JSON text.
     *
     * @param kind     the kind of report
     * @param report   the report as JSON text
     * @param branding your branding, or null for the report's own
     * @param options  the options, or null for the renderer's
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> render(Report kind, String report, Branding branding, PdfOptions options) {
        return Background.run(() -> blocking.render(kind, report, branding, options));
    }

    /**
     * Vedic birth chart (lite) as PDF bytes.
     *
     * @param report the report JSON from {@code client.reports().kundliLite(...)}
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> kundliLite(JsonNode report) {
        return render(Report.KUNDLI_LITE, report, null, null);
    }

    /**
     * Vedic birth chart (lite) as PDF bytes, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().kundliLite(...)}
     * @param branding your branding, or null for the report's own
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> kundliLite(JsonNode report, Branding branding) {
        return render(Report.KUNDLI_LITE, report, branding, null);
    }

    /**
     * Vedic birth chart (lite) as PDF bytes, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().kundliLite(...)}
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> kundliLite(String report) {
        return render(Report.KUNDLI_LITE, report, null, null);
    }

    /**
     * Vedic birth chart (lite) as PDF bytes, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().kundliLite(...)}
     * @param branding your branding, or null for the report's own
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> kundliLite(String report, Branding branding) {
        return render(Report.KUNDLI_LITE, report, branding, null);
    }

    /**
     * Detailed kundli as PDF bytes.
     *
     * @param report the report JSON from {@code client.reports().kundliDetailed(...)}
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> kundliDetailed(JsonNode report) {
        return render(Report.KUNDLI_DETAILED, report, null, null);
    }

    /**
     * Detailed kundli as PDF bytes, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().kundliDetailed(...)}
     * @param branding your branding, or null for the report's own
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> kundliDetailed(JsonNode report, Branding branding) {
        return render(Report.KUNDLI_DETAILED, report, branding, null);
    }

    /**
     * Detailed kundli as PDF bytes, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().kundliDetailed(...)}
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> kundliDetailed(String report) {
        return render(Report.KUNDLI_DETAILED, report, null, null);
    }

    /**
     * Detailed kundli as PDF bytes, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().kundliDetailed(...)}
     * @param branding your branding, or null for the report's own
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> kundliDetailed(String report, Branding branding) {
        return render(Report.KUNDLI_DETAILED, report, branding, null);
    }

    /**
     * Brihad (comprehensive) kundli as PDF bytes. It has a running header and footer, a table of contents with the real page of every section, and bookmarks; it prints twice and is long, so run it in a background job.
     *
     * @param report the report JSON from {@code client.reports().kundliBrihad(...)}
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> kundliBrihad(JsonNode report) {
        return render(Report.KUNDLI_BRIHAD, report, null, null);
    }

    /**
     * Brihad (comprehensive) kundli as PDF bytes, with your branding. It has a running header and footer, a table of contents with the real page of every section, and bookmarks; it prints twice and is long, so run it in a background job.
     *
     * @param report   the report JSON from {@code client.reports().kundliBrihad(...)}
     * @param branding your branding, or null for the report's own
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> kundliBrihad(JsonNode report, Branding branding) {
        return render(Report.KUNDLI_BRIHAD, report, branding, null);
    }

    /**
     * Brihad (comprehensive) kundli as PDF bytes, from JSON text. It has a running header and footer, a table of contents with the real page of every section, and bookmarks; it prints twice and is long, so run it in a background job.
     *
     * @param report the JSON text of the report from {@code client.reports().kundliBrihad(...)}
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> kundliBrihad(String report) {
        return render(Report.KUNDLI_BRIHAD, report, null, null);
    }

    /**
     * Brihad (comprehensive) kundli as PDF bytes, from JSON text, with your branding. It has a running header and footer, a table of contents with the real page of every section, and bookmarks; it prints twice and is long, so run it in a background job.
     *
     * @param report   the JSON text of the report from {@code client.reports().kundliBrihad(...)}
     * @param branding your branding, or null for the report's own
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> kundliBrihad(String report, Branding branding) {
        return render(Report.KUNDLI_BRIHAD, report, branding, null);
    }

    /**
     * Match making (kundli milan) as PDF bytes.
     *
     * @param report the report JSON from {@code client.reports().matchMaking(...)}
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> matchMaking(JsonNode report) {
        return render(Report.MATCH_MAKING, report, null, null);
    }

    /**
     * Match making (kundli milan) as PDF bytes, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().matchMaking(...)}
     * @param branding your branding, or null for the report's own
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> matchMaking(JsonNode report, Branding branding) {
        return render(Report.MATCH_MAKING, report, branding, null);
    }

    /**
     * Match making (kundli milan) as PDF bytes, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().matchMaking(...)}
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> matchMaking(String report) {
        return render(Report.MATCH_MAKING, report, null, null);
    }

    /**
     * Match making (kundli milan) as PDF bytes, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().matchMaking(...)}
     * @param branding your branding, or null for the report's own
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> matchMaking(String report, Branding branding) {
        return render(Report.MATCH_MAKING, report, branding, null);
    }

    /**
     * Dasha analysis as PDF bytes.
     *
     * @param report the report JSON from {@code client.reports().dashaAnalysis(...)}
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> dashaAnalysis(JsonNode report) {
        return render(Report.DASHA_ANALYSIS, report, null, null);
    }

    /**
     * Dasha analysis as PDF bytes, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().dashaAnalysis(...)}
     * @param branding your branding, or null for the report's own
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> dashaAnalysis(JsonNode report, Branding branding) {
        return render(Report.DASHA_ANALYSIS, report, branding, null);
    }

    /**
     * Dasha analysis as PDF bytes, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().dashaAnalysis(...)}
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> dashaAnalysis(String report) {
        return render(Report.DASHA_ANALYSIS, report, null, null);
    }

    /**
     * Dasha analysis as PDF bytes, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().dashaAnalysis(...)}
     * @param branding your branding, or null for the report's own
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> dashaAnalysis(String report, Branding branding) {
        return render(Report.DASHA_ANALYSIS, report, branding, null);
    }

    /**
     * Numerology as PDF bytes.
     *
     * @param report the report JSON from {@code client.reports().numerology(...)}
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> numerology(JsonNode report) {
        return render(Report.NUMEROLOGY, report, null, null);
    }

    /**
     * Numerology as PDF bytes, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().numerology(...)}
     * @param branding your branding, or null for the report's own
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> numerology(JsonNode report, Branding branding) {
        return render(Report.NUMEROLOGY, report, branding, null);
    }

    /**
     * Numerology as PDF bytes, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().numerology(...)}
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> numerology(String report) {
        return render(Report.NUMEROLOGY, report, null, null);
    }

    /**
     * Numerology as PDF bytes, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().numerology(...)}
     * @param branding your branding, or null for the report's own
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> numerology(String report, Branding branding) {
        return render(Report.NUMEROLOGY, report, branding, null);
    }

    /**
     * Sade Sati as PDF bytes.
     *
     * @param report the report JSON from {@code client.reports().sadeSati(...)}
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> sadeSati(JsonNode report) {
        return render(Report.SADE_SATI, report, null, null);
    }

    /**
     * Sade Sati as PDF bytes, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().sadeSati(...)}
     * @param branding your branding, or null for the report's own
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> sadeSati(JsonNode report, Branding branding) {
        return render(Report.SADE_SATI, report, branding, null);
    }

    /**
     * Sade Sati as PDF bytes, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().sadeSati(...)}
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> sadeSati(String report) {
        return render(Report.SADE_SATI, report, null, null);
    }

    /**
     * Sade Sati as PDF bytes, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().sadeSati(...)}
     * @param branding your branding, or null for the report's own
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> sadeSati(String report, Branding branding) {
        return render(Report.SADE_SATI, report, branding, null);
    }

    /**
     * Mangal dosha as PDF bytes.
     *
     * @param report the report JSON from {@code client.reports().mangalDosha(...)}
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> mangalDosha(JsonNode report) {
        return render(Report.MANGAL_DOSHA, report, null, null);
    }

    /**
     * Mangal dosha as PDF bytes, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().mangalDosha(...)}
     * @param branding your branding, or null for the report's own
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> mangalDosha(JsonNode report, Branding branding) {
        return render(Report.MANGAL_DOSHA, report, branding, null);
    }

    /**
     * Mangal dosha as PDF bytes, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().mangalDosha(...)}
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> mangalDosha(String report) {
        return render(Report.MANGAL_DOSHA, report, null, null);
    }

    /**
     * Mangal dosha as PDF bytes, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().mangalDosha(...)}
     * @param branding your branding, or null for the report's own
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> mangalDosha(String report, Branding branding) {
        return render(Report.MANGAL_DOSHA, report, branding, null);
    }

    /**
     * Varshaphal (annual chart) as PDF bytes.
     *
     * @param report the report JSON from {@code client.reports().varshaphal(...)}
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> varshaphal(JsonNode report) {
        return render(Report.VARSHAPHAL, report, null, null);
    }

    /**
     * Varshaphal (annual chart) as PDF bytes, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().varshaphal(...)}
     * @param branding your branding, or null for the report's own
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> varshaphal(JsonNode report, Branding branding) {
        return render(Report.VARSHAPHAL, report, branding, null);
    }

    /**
     * Varshaphal (annual chart) as PDF bytes, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().varshaphal(...)}
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> varshaphal(String report) {
        return render(Report.VARSHAPHAL, report, null, null);
    }

    /**
     * Varshaphal (annual chart) as PDF bytes, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().varshaphal(...)}
     * @param branding your branding, or null for the report's own
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> varshaphal(String report, Branding branding) {
        return render(Report.VARSHAPHAL, report, branding, null);
    }

    /**
     * Daily, weekly or monthly horoscope as PDF bytes.
     *
     * @param report the report JSON from {@code client.reports().horoscopeDaily(...)}, {@code horoscopeWeekly(...)} or {@code horoscopeMonthly(...)}
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> horoscope(JsonNode report) {
        return render(Report.HOROSCOPE, report, null, null);
    }

    /**
     * Daily, weekly or monthly horoscope as PDF bytes, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().horoscopeDaily(...)}, {@code horoscopeWeekly(...)} or {@code horoscopeMonthly(...)}
     * @param branding your branding, or null for the report's own
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> horoscope(JsonNode report, Branding branding) {
        return render(Report.HOROSCOPE, report, branding, null);
    }

    /**
     * Daily, weekly or monthly horoscope as PDF bytes, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().horoscopeDaily(...)}, {@code horoscopeWeekly(...)} or {@code horoscopeMonthly(...)}
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> horoscope(String report) {
        return render(Report.HOROSCOPE, report, null, null);
    }

    /**
     * Daily, weekly or monthly horoscope as PDF bytes, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().horoscopeDaily(...)}, {@code horoscopeWeekly(...)} or {@code horoscopeMonthly(...)}
     * @param branding your branding, or null for the report's own
     * @return the future PDF bytes
     */
    public CompletableFuture<byte[]> horoscope(String report, Branding branding) {
        return render(Report.HOROSCOPE, report, branding, null);
    }
}
