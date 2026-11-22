package com.lifeastroapi.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** The options that a page's own CSS would win over travel as CSS: printOptionsCss, as in Node. */
class PrintOptionsTest {

    private static PdfMargin margin(JsonNode sides) {
        if (!sides.isObject()) {
            return null;
        }
        return new PdfMargin(sides.path("top").asText(null), sides.path("right").asText(null),
                sides.path("bottom").asText(null), sides.path("left").asText(null));
    }

    @Test
    void theCssIsNodesForEveryCombinationInEveryCulture() {
        JsonNode fixture = PdfTestSupport.fixture("options.json");
        assertEquals(6 * 2 * 3 * 2 * 3 * 3, fixture.path("rows").size());
        for (PdfTestSupport.Culture culture : PdfTestSupport.CULTURES) {
            PdfTestSupport.inCulture(culture, () -> {
                for (JsonNode row : fixture.path("rows")) {
                    PdfOptions.Builder b = PdfOptions.builder()
                            .format(PaperFormat.valueOf(row.get(0).asText().toUpperCase(Locale.ROOT)))
                            .landscape(row.get(1).asBoolean())
                            .printBackground(row.get(3).asBoolean())
                            .footerTemplate(row.get(5).isNull() ? null : row.get(5).asText())
                            .margin(margin(fixture.path("margins").get(row.get(6).asInt())));
                    if (!row.get(2).isNull()) {
                        b.preferCssPageSize(row.get(2).asBoolean());
                    }
                    if (!row.get(4).isNull()) {
                        b.displayHeaderFooter(row.get(4).asBoolean());
                    }
                    assertEquals(fixture.path("css").get(row.get(7).asInt()).asText(), PrintCss.of(b.build()),
                            row.toString());
                }
            });
        }
    }

    @Test
    void marginsMergeSideBySideOverBrihads() {
        JsonNode fixture = PdfTestSupport.fixture("options.json");
        for (int i = 0; i < fixture.path("margins").size(); i++) {
            assertEquals(margin(fixture.path("merged").get(i)),
                    BrihadPdf.margin().mergedWith(margin(fixture.path("margins").get(i))), "margins " + i);
        }
        PdfMargin zero = new PdfMargin("0", null, null, " ");
        assertEquals(new PdfMargin("0", "0mm", "16mm", "0mm"), BrihadPdf.margin().mergedWith(zero), "0 is zero");
    }

    @Test
    void allDefaultOptionsLeaveTheHtmlUntouched() {
        String html = "<p>x</p>";
        assertSame(html, PdfOptions.defaults().applyPrintCss(html));
        assertSame(html, PdfOptions.builder().format(PaperFormat.A4).landscape(false).printBackground(true).build()
                .applyPrintCss(html));
        assertSame(html, PdfOptions.builder().footerTemplate("<b>x</b>").build().applyPrintCss(html), "not shown");
        assertSame(html, PdfOptions.builder().scale(0.9).timeout(Duration.ofSeconds(90)).build().applyPrintCss(html));
    }

    @Test
    void theStyleSheetIsAppendedToTheDocument() {
        PdfOptions options = PdfOptions.builder().margin(new PdfMargin("40mm", null, null, "0")).build();
        assertEquals("<p>x</p>\n<style>@page { margin-top: 40mm !important; margin-left: 0px !important; }\n</style>",
                options.applyPrintCss("<p>x</p>"));
    }

    @Test
    void withoutBackgroundsEveryFillIsSeeThrough() {
        String rule = "body *, body *::before, body *::after "
                + "{ background: transparent !important; box-shadow: none !important; }\n";
        String css = PrintCss.of(PdfOptions.builder().printBackground(false).build());
        assertTrue(css.startsWith(rule + "html { -webkit-print-color-adjust: economy"), css);
        String withMargin = PrintCss.of(PdfOptions.builder().printBackground(false).margin(PdfMargin.all("9mm")).build());
        assertTrue(withMargin.contains("}\n" + rule), withMargin);
        assertEquals("", PrintCss.of(PdfOptions.defaults()));
    }

    @Test
    void onlyALengthBecomesCss() {
        for (String value : List.of("1mm}body{display:none", "1em", "5.", "-3mm", "1 mm", "auto", "")) {
            assertNull(PrintCss.length(value), value);
        }
        assertEquals("12px", PrintCss.length("12"));
        assertEquals(".5in", PrintCss.length(" .5IN "));
        assertThrows(IllegalArgumentException.class, () -> PdfMargin.all("1mm}body{display:none"));
    }

    private static final class Recorder implements PdfEngine {
        final List<String> html = new ArrayList<>();
        final List<PdfOptions> options = new ArrayList<>();

        @Override
        public byte[] htmlToPdf(String document, PdfOptions given) {
            html.add(document);
            options.add(given);
            return PdfTestSupport.syntheticPdf(List.of(List.of(BrihadPdf.MARKER_URL + "0", BrihadPdf.MARKER_URL + "1")));
        }

        @Override
        public void close() {
        }
    }

    private static final String BRIHAD = "{\"Subject\":{\"Name\":\"A\"}}";

    private static List<PdfOptions> brihadPrints(PdfOptions given) {
        Recorder engine = new Recorder();
        try (ReportPdf pdf = ReportPdf.create(engine)) {
            pdf.render(Report.KUNDLI_BRIHAD, BRIHAD, null, given);
        }
        assertEquals(2, engine.options.size());
        return engine.options;
    }

    @Test
    void theOptionsReachBothBrihadPrints() {
        PdfOptions given = PdfOptions.builder()
                .margin(new PdfMargin("40mm", null, " ", null))
                .format(PaperFormat.A5)
                .headerTemplate("<p>my header</p>")
                .footerTemplate("<p>my footer</p>")
                .build();
        for (PdfOptions used : brihadPrints(given)) {
            assertEquals(new PdfMargin("40mm", "0mm", "16mm", "0mm"), used.margin());
            assertEquals("<p>my header</p>", used.headerTemplate());
            assertEquals("<p>my footer</p>", used.footerTemplate());
            assertTrue(used.displayHeaderFooter());
            String css = PrintCss.of(used);
            assertTrue(css.contains("size: 148mm 210mm !important;"), css);
            assertTrue(css.contains("@bottom-center { content: none !important; }"), css);
        }
    }

    @Test
    void anEmptyTemplateKeepsBrihads() {
        for (PdfOptions used : brihadPrints(PdfOptions.builder().headerTemplate("").footerTemplate("").build())) {
            assertTrue(used.headerTemplate().contains("pageNumber"));
            assertTrue(used.footerTemplate().contains("Generated using LifeAstroAPI"));
        }
    }

    @Test
    void brihadHasItsHeaderAndFooterUnlessTheCallerSaidFalse() {
        for (PdfOptions used : brihadPrints(PdfOptions.defaults())) {
            assertTrue(used.displayHeaderFooter());
        }
        for (PdfOptions used : brihadPrints(PdfOptions.defaults().toBuilder().scale(0.9).build())) {
            assertTrue(used.displayHeaderFooter(), "toBuilder keeps 'not said'");
        }
        for (PdfOptions used : brihadPrints(PdfOptions.builder().displayHeaderFooter(false).build())) {
            assertFalse(used.displayHeaderFooter());
            assertTrue(used.preferCssPageSize());
            assertFalse(PrintCss.of(used).contains("@bottom-center"));
        }
        assertFalse(PdfOptions.defaults().displayHeaderFooter(), "only Brihad is on by itself");
    }

    @Test
    void aLongBrihadCanBeAllowedMoreTime() {
        PdfOptions longer = PdfOptions.builder().timeout(Duration.ofMinutes(2)).printTimeout(Duration.ofMinutes(15)).build();
        for (PdfOptions used : brihadPrints(longer)) {
            assertEquals(Duration.ofMinutes(2), used.timeout());
            assertEquals(Duration.ofMinutes(15), used.printTimeout());
        }
        PdfOptions timeoutOnly = PdfOptions.builder().timeout(Duration.ofMinutes(3)).build();
        assertEquals(Duration.ofMinutes(12), brihadPrints(timeoutOnly).get(1).printTimeout(), "timeout reaches printing");
    }
}
