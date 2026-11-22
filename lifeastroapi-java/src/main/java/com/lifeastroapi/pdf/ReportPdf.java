package com.lifeastroapi.pdf;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * Report JSON to branded PDF bytes, made on your machine: one method per report. LifeAstroAPI
 * returns the JSON only; nothing is sent to it for rendering.
 *
 * <pre>{@code
 * try (ReportPdf pdf = ReportPdf.create()) {
 *     JsonNode report = client.reports().kundliLite(params);
 *     byte[] bytes = pdf.kundliLite(report, Branding.builder().companyName("Acme Astro").build());
 * }
 * }</pre>
 *
 * <p>Thread-safe. Create <b>one</b> and share it, like the client (a Spring singleton bean, for
 * example): {@link #create()} starts one headless browser at the first PDF and reuses it until
 * {@link #close()}. {@link #create(PdfEngine)} prints with an engine of yours instead.
 * {@link #async()} has the same methods returning {@link CompletableFuture}.
 */
public final class ReportPdf implements AutoCloseable {

    private final PdfEngine engine;
    private final boolean ownsEngine;
    private final PdfOptions defaults;
    private final ReportPdfAsync async;

    private ReportPdf(PdfEngine engine, boolean ownsEngine, PdfOptions defaults) {
        this.engine = engine;
        this.ownsEngine = ownsEngine;
        this.defaults = defaults == null ? PdfOptions.defaults() : defaults;
        this.async = new ReportPdfAsync(this);
    }

    /**
     * Prints with a {@link ChromePdfEngine} of its own, which {@link #close()} stops. The browser
     * starts with the first PDF.
     *
     * @return the renderer
     */
    public static ReportPdf create() {
        return new ReportPdf(ChromePdfEngine.create(), true, null);
    }

    /**
     * Prints with your engine, which stays open when this is closed.
     *
     * @param engine the engine
     * @return the renderer
     */
    public static ReportPdf create(PdfEngine engine) {
        return create(engine, null);
    }

    /**
     * Prints with your engine and these options for every call that gives none.
     *
     * @param engine  the engine; it stays open when this is closed
     * @param options the default options, or null
     * @return the renderer
     */
    public static ReportPdf create(PdfEngine engine, PdfOptions options) {
        return new ReportPdf(Objects.requireNonNull(engine, "engine"), false, options);
    }

    /**
     * The same methods, returning {@link CompletableFuture}.
     *
     * @return the asynchronous view
     */
    public ReportPdfAsync async() {
        return async;
    }

    /**
     * The engine this prints with.
     *
     * @return the engine
     */
    public PdfEngine engine() {
        return engine;
    }

    /**
     * Prints any HTML document with this renderer's engine and options.
     *
     * @param html a complete HTML document
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] htmlToPdf(String html) {
        return htmlToPdf(html, null);
    }

    /**
     * Prints any HTML document.
     *
     * @param html    a complete HTML document
     * @param options the options, or null for this renderer's
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] htmlToPdf(String html, PdfOptions options) {
        return engine.htmlToPdf(html, options == null ? defaults : options);
    }

    /**
     * Any report as PDF bytes.
     *
     * @param kind     the kind of report
     * @param report   the report JSON
     * @param branding your branding, or null for the report's own
     * @param options  the options, or null for this renderer's
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] render(Report kind, JsonNode report, Branding branding, PdfOptions options) {
        return print(kind, ReportData.of(report), branding, options);
    }

    /**
     * Any report as PDF bytes, from JSON text.
     *
     * @param kind     the kind of report
     * @param report   the report as JSON text
     * @param branding your branding, or null for the report's own
     * @param options  the options, or null for this renderer's
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] render(Report kind, String report, Branding branding, PdfOptions options) {
        return print(kind, ReportData.of(report), branding, options);
    }

    private byte[] print(Report kind, Object data, Branding branding, PdfOptions options) {
        PdfOptions o = options == null ? defaults : options;
        return kind == Report.KUNDLI_BRIHAD
                ? BrihadPdf.print(data, branding, o, engine)
                : engine.htmlToPdf(kind.render(data, branding), o);
    }

    /**
     * Vedic birth chart (lite) as PDF bytes.
     *
     * @param report the report JSON from {@code client.reports().kundliLite(...)}
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] kundliLite(JsonNode report) {
        return render(Report.KUNDLI_LITE, report, null, null);
    }

    /**
     * Vedic birth chart (lite) as PDF bytes, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().kundliLite(...)}
     * @param branding your branding, or null for the report's own
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] kundliLite(JsonNode report, Branding branding) {
        return render(Report.KUNDLI_LITE, report, branding, null);
    }

    /**
     * Vedic birth chart (lite) as PDF bytes, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().kundliLite(...)}
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] kundliLite(String report) {
        return render(Report.KUNDLI_LITE, report, null, null);
    }

    /**
     * Vedic birth chart (lite) as PDF bytes, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().kundliLite(...)}
     * @param branding your branding, or null for the report's own
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] kundliLite(String report, Branding branding) {
        return render(Report.KUNDLI_LITE, report, branding, null);
    }

    /**
     * Detailed kundli as PDF bytes.
     *
     * @param report the report JSON from {@code client.reports().kundliDetailed(...)}
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] kundliDetailed(JsonNode report) {
        return render(Report.KUNDLI_DETAILED, report, null, null);
    }

    /**
     * Detailed kundli as PDF bytes, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().kundliDetailed(...)}
     * @param branding your branding, or null for the report's own
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] kundliDetailed(JsonNode report, Branding branding) {
        return render(Report.KUNDLI_DETAILED, report, branding, null);
    }

    /**
     * Detailed kundli as PDF bytes, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().kundliDetailed(...)}
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] kundliDetailed(String report) {
        return render(Report.KUNDLI_DETAILED, report, null, null);
    }

    /**
     * Detailed kundli as PDF bytes, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().kundliDetailed(...)}
     * @param branding your branding, or null for the report's own
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] kundliDetailed(String report, Branding branding) {
        return render(Report.KUNDLI_DETAILED, report, branding, null);
    }

    /**
     * Brihad (comprehensive) kundli as PDF bytes. It has a running header and footer, a table of contents with the real page of every section, and bookmarks; it prints twice and is long, so run it in a background job.
     *
     * @param report the report JSON from {@code client.reports().kundliBrihad(...)}
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] kundliBrihad(JsonNode report) {
        return render(Report.KUNDLI_BRIHAD, report, null, null);
    }

    /**
     * Brihad (comprehensive) kundli as PDF bytes, with your branding. It has a running header and footer, a table of contents with the real page of every section, and bookmarks; it prints twice and is long, so run it in a background job.
     *
     * @param report   the report JSON from {@code client.reports().kundliBrihad(...)}
     * @param branding your branding, or null for the report's own
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] kundliBrihad(JsonNode report, Branding branding) {
        return render(Report.KUNDLI_BRIHAD, report, branding, null);
    }

    /**
     * Brihad (comprehensive) kundli as PDF bytes, from JSON text. It has a running header and footer, a table of contents with the real page of every section, and bookmarks; it prints twice and is long, so run it in a background job.
     *
     * @param report the JSON text of the report from {@code client.reports().kundliBrihad(...)}
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] kundliBrihad(String report) {
        return render(Report.KUNDLI_BRIHAD, report, null, null);
    }

    /**
     * Brihad (comprehensive) kundli as PDF bytes, from JSON text, with your branding. It has a running header and footer, a table of contents with the real page of every section, and bookmarks; it prints twice and is long, so run it in a background job.
     *
     * @param report   the JSON text of the report from {@code client.reports().kundliBrihad(...)}
     * @param branding your branding, or null for the report's own
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] kundliBrihad(String report, Branding branding) {
        return render(Report.KUNDLI_BRIHAD, report, branding, null);
    }

    /**
     * Match making (kundli milan) as PDF bytes.
     *
     * @param report the report JSON from {@code client.reports().matchMaking(...)}
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] matchMaking(JsonNode report) {
        return render(Report.MATCH_MAKING, report, null, null);
    }

    /**
     * Match making (kundli milan) as PDF bytes, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().matchMaking(...)}
     * @param branding your branding, or null for the report's own
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] matchMaking(JsonNode report, Branding branding) {
        return render(Report.MATCH_MAKING, report, branding, null);
    }

    /**
     * Match making (kundli milan) as PDF bytes, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().matchMaking(...)}
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] matchMaking(String report) {
        return render(Report.MATCH_MAKING, report, null, null);
    }

    /**
     * Match making (kundli milan) as PDF bytes, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().matchMaking(...)}
     * @param branding your branding, or null for the report's own
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] matchMaking(String report, Branding branding) {
        return render(Report.MATCH_MAKING, report, branding, null);
    }

    /**
     * Dasha analysis as PDF bytes.
     *
     * @param report the report JSON from {@code client.reports().dashaAnalysis(...)}
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] dashaAnalysis(JsonNode report) {
        return render(Report.DASHA_ANALYSIS, report, null, null);
    }

    /**
     * Dasha analysis as PDF bytes, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().dashaAnalysis(...)}
     * @param branding your branding, or null for the report's own
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] dashaAnalysis(JsonNode report, Branding branding) {
        return render(Report.DASHA_ANALYSIS, report, branding, null);
    }

    /**
     * Dasha analysis as PDF bytes, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().dashaAnalysis(...)}
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] dashaAnalysis(String report) {
        return render(Report.DASHA_ANALYSIS, report, null, null);
    }

    /**
     * Dasha analysis as PDF bytes, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().dashaAnalysis(...)}
     * @param branding your branding, or null for the report's own
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] dashaAnalysis(String report, Branding branding) {
        return render(Report.DASHA_ANALYSIS, report, branding, null);
    }

    /**
     * Numerology as PDF bytes.
     *
     * @param report the report JSON from {@code client.reports().numerology(...)}
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] numerology(JsonNode report) {
        return render(Report.NUMEROLOGY, report, null, null);
    }

    /**
     * Numerology as PDF bytes, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().numerology(...)}
     * @param branding your branding, or null for the report's own
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] numerology(JsonNode report, Branding branding) {
        return render(Report.NUMEROLOGY, report, branding, null);
    }

    /**
     * Numerology as PDF bytes, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().numerology(...)}
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] numerology(String report) {
        return render(Report.NUMEROLOGY, report, null, null);
    }

    /**
     * Numerology as PDF bytes, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().numerology(...)}
     * @param branding your branding, or null for the report's own
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] numerology(String report, Branding branding) {
        return render(Report.NUMEROLOGY, report, branding, null);
    }

    /**
     * Sade Sati as PDF bytes.
     *
     * @param report the report JSON from {@code client.reports().sadeSati(...)}
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] sadeSati(JsonNode report) {
        return render(Report.SADE_SATI, report, null, null);
    }

    /**
     * Sade Sati as PDF bytes, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().sadeSati(...)}
     * @param branding your branding, or null for the report's own
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] sadeSati(JsonNode report, Branding branding) {
        return render(Report.SADE_SATI, report, branding, null);
    }

    /**
     * Sade Sati as PDF bytes, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().sadeSati(...)}
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] sadeSati(String report) {
        return render(Report.SADE_SATI, report, null, null);
    }

    /**
     * Sade Sati as PDF bytes, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().sadeSati(...)}
     * @param branding your branding, or null for the report's own
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] sadeSati(String report, Branding branding) {
        return render(Report.SADE_SATI, report, branding, null);
    }

    /**
     * Mangal dosha as PDF bytes.
     *
     * @param report the report JSON from {@code client.reports().mangalDosha(...)}
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] mangalDosha(JsonNode report) {
        return render(Report.MANGAL_DOSHA, report, null, null);
    }

    /**
     * Mangal dosha as PDF bytes, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().mangalDosha(...)}
     * @param branding your branding, or null for the report's own
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] mangalDosha(JsonNode report, Branding branding) {
        return render(Report.MANGAL_DOSHA, report, branding, null);
    }

    /**
     * Mangal dosha as PDF bytes, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().mangalDosha(...)}
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] mangalDosha(String report) {
        return render(Report.MANGAL_DOSHA, report, null, null);
    }

    /**
     * Mangal dosha as PDF bytes, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().mangalDosha(...)}
     * @param branding your branding, or null for the report's own
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] mangalDosha(String report, Branding branding) {
        return render(Report.MANGAL_DOSHA, report, branding, null);
    }

    /**
     * Varshaphal (annual chart) as PDF bytes.
     *
     * @param report the report JSON from {@code client.reports().varshaphal(...)}
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] varshaphal(JsonNode report) {
        return render(Report.VARSHAPHAL, report, null, null);
    }

    /**
     * Varshaphal (annual chart) as PDF bytes, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().varshaphal(...)}
     * @param branding your branding, or null for the report's own
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] varshaphal(JsonNode report, Branding branding) {
        return render(Report.VARSHAPHAL, report, branding, null);
    }

    /**
     * Varshaphal (annual chart) as PDF bytes, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().varshaphal(...)}
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] varshaphal(String report) {
        return render(Report.VARSHAPHAL, report, null, null);
    }

    /**
     * Varshaphal (annual chart) as PDF bytes, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().varshaphal(...)}
     * @param branding your branding, or null for the report's own
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] varshaphal(String report, Branding branding) {
        return render(Report.VARSHAPHAL, report, branding, null);
    }

    /**
     * Daily, weekly or monthly horoscope as PDF bytes.
     *
     * @param report the report JSON from {@code client.reports().horoscopeDaily(...)}, {@code horoscopeWeekly(...)} or {@code horoscopeMonthly(...)}
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] horoscope(JsonNode report) {
        return render(Report.HOROSCOPE, report, null, null);
    }

    /**
     * Daily, weekly or monthly horoscope as PDF bytes, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().horoscopeDaily(...)}, {@code horoscopeWeekly(...)} or {@code horoscopeMonthly(...)}
     * @param branding your branding, or null for the report's own
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] horoscope(JsonNode report, Branding branding) {
        return render(Report.HOROSCOPE, report, branding, null);
    }

    /**
     * Daily, weekly or monthly horoscope as PDF bytes, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().horoscopeDaily(...)}, {@code horoscopeWeekly(...)} or {@code horoscopeMonthly(...)}
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] horoscope(String report) {
        return render(Report.HOROSCOPE, report, null, null);
    }

    /**
     * Daily, weekly or monthly horoscope as PDF bytes, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().horoscopeDaily(...)}, {@code horoscopeWeekly(...)} or {@code horoscopeMonthly(...)}
     * @param branding your branding, or null for the report's own
     * @return the PDF bytes
     * @throws PdfException when printing fails
     */
    public byte[] horoscope(String report, Branding branding) {
        return render(Report.HOROSCOPE, report, branding, null);
    }

    /**
     * Stops the browser that {@link #create()} started. Prints still running, and later calls, then
     * fail with a {@link PdfException}. An engine you passed stays open.
     */
    @Override
    public void close() {
        if (ownsEngine) {
            engine.close();
        }
    }
}
