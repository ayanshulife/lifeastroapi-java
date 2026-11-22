package com.lifeastroapi.pdf;

/**
 * The report renderers: one for each report endpoint of {@code client.reports()}, and one for
 * the three horoscope reports. Use it with {@link ReportHtml#render} and {@link ReportPdf#render}
 * when the kind of report is a variable.
 */
public enum Report {
    /** Vedic birth chart (lite): {@code client.reports().kundliLite(...)}. */
    KUNDLI_LITE((data, branding) -> KundliLiteTemplate.renderKundliLiteHtml(data, branding)),
    /** Detailed kundli: {@code client.reports().kundliDetailed(...)}. */
    KUNDLI_DETAILED((data, branding) -> KundliDetailedTemplate.renderKundliDetailedHtml(data, branding)),
    /** Brihad (comprehensive) kundli: {@code client.reports().kundliBrihad(...)}. */
    KUNDLI_BRIHAD((data, branding) -> KundliBrihadTemplate.renderKundliBrihadHtml(data, branding)),
    /** Match making (kundli milan): {@code client.reports().matchMaking(...)}. */
    MATCH_MAKING((data, branding) -> MatchMakingTemplate.renderMatchMakingHtml(data, branding)),
    /** Dasha analysis: {@code client.reports().dashaAnalysis(...)}. */
    DASHA_ANALYSIS((data, branding) -> DashaAnalysisTemplate.renderDashaAnalysisHtml(data, branding)),
    /** Numerology: {@code client.reports().numerology(...)}. */
    NUMEROLOGY((data, branding) -> NumerologyTemplate.renderNumerologyHtml(data, branding)),
    /** Sade Sati: {@code client.reports().sadeSati(...)}. */
    SADE_SATI((data, branding) -> SadeSatiTemplate.renderSadeSatiHtml(data, branding)),
    /** Mangal dosha: {@code client.reports().mangalDosha(...)}. */
    MANGAL_DOSHA((data, branding) -> MangalDoshaTemplate.renderMangalDoshaHtml(data, branding)),
    /** Varshaphal (annual chart): {@code client.reports().varshaphal(...)}. */
    VARSHAPHAL((data, branding) -> VarshaphalTemplate.renderVarshaphalHtml(data, branding)),
    /** Daily, weekly or monthly horoscope: {@code client.reports().horoscopeDaily(...)}, {@code horoscopeWeekly(...)} or {@code horoscopeMonthly(...)}. */
    HOROSCOPE((data, branding) -> HoroscopeTemplate.renderHoroscopeHtml(data, branding));

    private final Js.F2 template;

    Report(Js.F2 template) {
        this.template = template;
    }

    String render(Object data, Branding branding) {
        return Js.s(template.call(data, branding == null ? null : branding.toJs()));
    }
}
