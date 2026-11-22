package com.lifeastroapi.pdf;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Report JSON to a complete, branded, print-ready HTML document, byte for byte the same as the
 * Node.js SDK's templates, in the language the report was requested in.
 *
 * <p>Pure functions: no browser, process, file or network access, and no dependency on the default
 * locale or time zone. The report is what {@code client.reports()} returns, or its JSON as a
 * string (for example as you saved it, or as a desktop application received it from your backend).
 *
 * <pre>{@code
 * String html = ReportHtml.kundliLite(report, Branding.builder().companyName("Acme Astro").build());
 * }</pre>
 *
 * <p>{@link ReportPdf} prints the same HTML to PDF bytes. To print it with a web view instead, pass
 * {@link #A4_PRINT} to the print API.
 */
public final class ReportHtml {

    /** A4 and the reports' page margins, in points, for a web view's print API. */
    public static final PrintGeometry A4_PRINT = new PrintGeometry(595, 842, 51, 43, 62, 43);

    private ReportHtml() {
    }

    /**
     * Any report as HTML.
     *
     * @param kind     the kind of report
     * @param report   the report JSON
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     * @throws IllegalArgumentException when the report is not a JSON object
     */
    public static String render(Report kind, JsonNode report, Branding branding) {
        return kind.render(ReportData.of(report), branding);
    }

    /**
     * Any report as HTML, from JSON text.
     *
     * @param kind     the kind of report
     * @param report   the report as JSON text
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     * @throws IllegalArgumentException when the text is not a JSON object
     */
    public static String render(Report kind, String report, Branding branding) {
        return kind.render(ReportData.of(report), branding);
    }

    /**
     * Vedic birth chart (lite) as HTML.
     *
     * @param report the report JSON from {@code client.reports().kundliLite(...)}
     * @return the HTML document
     */
    public static String kundliLite(JsonNode report) {
        return render(Report.KUNDLI_LITE, report, null);
    }

    /**
     * Vedic birth chart (lite) as HTML, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().kundliLite(...)}
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     */
    public static String kundliLite(JsonNode report, Branding branding) {
        return render(Report.KUNDLI_LITE, report, branding);
    }

    /**
     * Vedic birth chart (lite) as HTML, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().kundliLite(...)}
     * @return the HTML document
     */
    public static String kundliLite(String report) {
        return render(Report.KUNDLI_LITE, report, null);
    }

    /**
     * Vedic birth chart (lite) as HTML, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().kundliLite(...)}
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     */
    public static String kundliLite(String report, Branding branding) {
        return render(Report.KUNDLI_LITE, report, branding);
    }

    /**
     * Detailed kundli as HTML.
     *
     * @param report the report JSON from {@code client.reports().kundliDetailed(...)}
     * @return the HTML document
     */
    public static String kundliDetailed(JsonNode report) {
        return render(Report.KUNDLI_DETAILED, report, null);
    }

    /**
     * Detailed kundli as HTML, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().kundliDetailed(...)}
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     */
    public static String kundliDetailed(JsonNode report, Branding branding) {
        return render(Report.KUNDLI_DETAILED, report, branding);
    }

    /**
     * Detailed kundli as HTML, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().kundliDetailed(...)}
     * @return the HTML document
     */
    public static String kundliDetailed(String report) {
        return render(Report.KUNDLI_DETAILED, report, null);
    }

    /**
     * Detailed kundli as HTML, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().kundliDetailed(...)}
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     */
    public static String kundliDetailed(String report, Branding branding) {
        return render(Report.KUNDLI_DETAILED, report, branding);
    }

    /**
     * Brihad (comprehensive) kundli as HTML.
     *
     * @param report the report JSON from {@code client.reports().kundliBrihad(...)}
     * @return the HTML document
     */
    public static String kundliBrihad(JsonNode report) {
        return render(Report.KUNDLI_BRIHAD, report, null);
    }

    /**
     * Brihad (comprehensive) kundli as HTML, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().kundliBrihad(...)}
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     */
    public static String kundliBrihad(JsonNode report, Branding branding) {
        return render(Report.KUNDLI_BRIHAD, report, branding);
    }

    /**
     * Brihad (comprehensive) kundli as HTML, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().kundliBrihad(...)}
     * @return the HTML document
     */
    public static String kundliBrihad(String report) {
        return render(Report.KUNDLI_BRIHAD, report, null);
    }

    /**
     * Brihad (comprehensive) kundli as HTML, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().kundliBrihad(...)}
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     */
    public static String kundliBrihad(String report, Branding branding) {
        return render(Report.KUNDLI_BRIHAD, report, branding);
    }

    /**
     * Match making (kundli milan) as HTML.
     *
     * @param report the report JSON from {@code client.reports().matchMaking(...)}
     * @return the HTML document
     */
    public static String matchMaking(JsonNode report) {
        return render(Report.MATCH_MAKING, report, null);
    }

    /**
     * Match making (kundli milan) as HTML, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().matchMaking(...)}
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     */
    public static String matchMaking(JsonNode report, Branding branding) {
        return render(Report.MATCH_MAKING, report, branding);
    }

    /**
     * Match making (kundli milan) as HTML, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().matchMaking(...)}
     * @return the HTML document
     */
    public static String matchMaking(String report) {
        return render(Report.MATCH_MAKING, report, null);
    }

    /**
     * Match making (kundli milan) as HTML, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().matchMaking(...)}
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     */
    public static String matchMaking(String report, Branding branding) {
        return render(Report.MATCH_MAKING, report, branding);
    }

    /**
     * Dasha analysis as HTML.
     *
     * @param report the report JSON from {@code client.reports().dashaAnalysis(...)}
     * @return the HTML document
     */
    public static String dashaAnalysis(JsonNode report) {
        return render(Report.DASHA_ANALYSIS, report, null);
    }

    /**
     * Dasha analysis as HTML, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().dashaAnalysis(...)}
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     */
    public static String dashaAnalysis(JsonNode report, Branding branding) {
        return render(Report.DASHA_ANALYSIS, report, branding);
    }

    /**
     * Dasha analysis as HTML, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().dashaAnalysis(...)}
     * @return the HTML document
     */
    public static String dashaAnalysis(String report) {
        return render(Report.DASHA_ANALYSIS, report, null);
    }

    /**
     * Dasha analysis as HTML, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().dashaAnalysis(...)}
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     */
    public static String dashaAnalysis(String report, Branding branding) {
        return render(Report.DASHA_ANALYSIS, report, branding);
    }

    /**
     * Numerology as HTML.
     *
     * @param report the report JSON from {@code client.reports().numerology(...)}
     * @return the HTML document
     */
    public static String numerology(JsonNode report) {
        return render(Report.NUMEROLOGY, report, null);
    }

    /**
     * Numerology as HTML, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().numerology(...)}
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     */
    public static String numerology(JsonNode report, Branding branding) {
        return render(Report.NUMEROLOGY, report, branding);
    }

    /**
     * Numerology as HTML, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().numerology(...)}
     * @return the HTML document
     */
    public static String numerology(String report) {
        return render(Report.NUMEROLOGY, report, null);
    }

    /**
     * Numerology as HTML, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().numerology(...)}
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     */
    public static String numerology(String report, Branding branding) {
        return render(Report.NUMEROLOGY, report, branding);
    }

    /**
     * Sade Sati as HTML.
     *
     * @param report the report JSON from {@code client.reports().sadeSati(...)}
     * @return the HTML document
     */
    public static String sadeSati(JsonNode report) {
        return render(Report.SADE_SATI, report, null);
    }

    /**
     * Sade Sati as HTML, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().sadeSati(...)}
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     */
    public static String sadeSati(JsonNode report, Branding branding) {
        return render(Report.SADE_SATI, report, branding);
    }

    /**
     * Sade Sati as HTML, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().sadeSati(...)}
     * @return the HTML document
     */
    public static String sadeSati(String report) {
        return render(Report.SADE_SATI, report, null);
    }

    /**
     * Sade Sati as HTML, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().sadeSati(...)}
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     */
    public static String sadeSati(String report, Branding branding) {
        return render(Report.SADE_SATI, report, branding);
    }

    /**
     * Mangal dosha as HTML.
     *
     * @param report the report JSON from {@code client.reports().mangalDosha(...)}
     * @return the HTML document
     */
    public static String mangalDosha(JsonNode report) {
        return render(Report.MANGAL_DOSHA, report, null);
    }

    /**
     * Mangal dosha as HTML, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().mangalDosha(...)}
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     */
    public static String mangalDosha(JsonNode report, Branding branding) {
        return render(Report.MANGAL_DOSHA, report, branding);
    }

    /**
     * Mangal dosha as HTML, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().mangalDosha(...)}
     * @return the HTML document
     */
    public static String mangalDosha(String report) {
        return render(Report.MANGAL_DOSHA, report, null);
    }

    /**
     * Mangal dosha as HTML, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().mangalDosha(...)}
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     */
    public static String mangalDosha(String report, Branding branding) {
        return render(Report.MANGAL_DOSHA, report, branding);
    }

    /**
     * Varshaphal (annual chart) as HTML.
     *
     * @param report the report JSON from {@code client.reports().varshaphal(...)}
     * @return the HTML document
     */
    public static String varshaphal(JsonNode report) {
        return render(Report.VARSHAPHAL, report, null);
    }

    /**
     * Varshaphal (annual chart) as HTML, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().varshaphal(...)}
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     */
    public static String varshaphal(JsonNode report, Branding branding) {
        return render(Report.VARSHAPHAL, report, branding);
    }

    /**
     * Varshaphal (annual chart) as HTML, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().varshaphal(...)}
     * @return the HTML document
     */
    public static String varshaphal(String report) {
        return render(Report.VARSHAPHAL, report, null);
    }

    /**
     * Varshaphal (annual chart) as HTML, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().varshaphal(...)}
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     */
    public static String varshaphal(String report, Branding branding) {
        return render(Report.VARSHAPHAL, report, branding);
    }

    /**
     * Daily, weekly or monthly horoscope as HTML.
     *
     * @param report the report JSON from {@code client.reports().horoscopeDaily(...)}, {@code horoscopeWeekly(...)} or {@code horoscopeMonthly(...)}
     * @return the HTML document
     */
    public static String horoscope(JsonNode report) {
        return render(Report.HOROSCOPE, report, null);
    }

    /**
     * Daily, weekly or monthly horoscope as HTML, with your branding.
     *
     * @param report   the report JSON from {@code client.reports().horoscopeDaily(...)}, {@code horoscopeWeekly(...)} or {@code horoscopeMonthly(...)}
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     */
    public static String horoscope(JsonNode report, Branding branding) {
        return render(Report.HOROSCOPE, report, branding);
    }

    /**
     * Daily, weekly or monthly horoscope as HTML, from JSON text.
     *
     * @param report the JSON text of the report from {@code client.reports().horoscopeDaily(...)}, {@code horoscopeWeekly(...)} or {@code horoscopeMonthly(...)}
     * @return the HTML document
     */
    public static String horoscope(String report) {
        return render(Report.HOROSCOPE, report, null);
    }

    /**
     * Daily, weekly or monthly horoscope as HTML, from JSON text, with your branding.
     *
     * @param report   the JSON text of the report from {@code client.reports().horoscopeDaily(...)}, {@code horoscopeWeekly(...)} or {@code horoscopeMonthly(...)}
     * @param branding your branding, or null for the report's own
     * @return the HTML document
     */
    public static String horoscope(String report, Branding branding) {
        return render(Report.HOROSCOPE, report, branding);
    }
}
