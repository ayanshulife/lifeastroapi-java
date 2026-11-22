package com.lifeastroapi.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Every Branding field reaches the paper: colours, the Brihad palette, the watermark, the text. */
class BrandingTest {

    private static final List<String> LANGS = List.of("en", "hi", "mr", "te", "ta", "kn", "ml", "gu", "bn", "pa");

    private static ObjectNode object() {
        return JsonNodeFactory.instance.objectNode();
    }

    private static ObjectNode apiDefaults() {
        return object().put("CompanyName", "").put("LogoURL", "").put("PrimaryColor", "#1a1a1a")
                .put("SecondaryColor", "#666666").put("FooterText", "Generated using LifeAstroAPI").put("WatermarkText", "");
    }

    private static ObjectNode with(ObjectNode branding) {
        ObjectNode report = object();
        report.set("Branding", branding);
        return report;
    }

    private static Branding colours(String primary, String secondary) {
        return Branding.builder().primaryColor(primary).secondaryColor(secondary).build();
    }

    private static Object palette(ObjectNode report, Branding caller) {
        return BrihadSections.brihadPalette(PdfTestSupport.js(report), caller == null ? null : caller.toJs());
    }

    @Test
    void theWatermarkIsInEveryRendererAndLanguage() {
        Branding sample = Branding.builder().watermarkText("SAMPLE").build();
        for (Report report : Report.values()) {
            for (String lang : LANGS) {
                ObjectNode data = object().put("Locale", lang).put("language", lang);
                assertTrue(ReportHtml.render(report, data, sample).contains("content: \"SAMPLE\""), report + " " + lang);
            }
        }
    }

    @Test
    void theWatermarkShrinksForALongWordOrLine() {
        assertEquals(80, watermarkSize("SAMPLE"));
        assertEquals(51, watermarkSize("CONFIDENTIAL"));
        assertEquals(61, watermarkSize("DRAFT FOR REVIEW ONLY"));
        assertEquals(10, watermarkSize("x".repeat(500)));
        String emoji = new String(Character.toChars(0x1F600));
        assertEquals(68, watermarkSize(emoji.repeat(9)), "code points, not UTF-16 units");
        assertEquals(80, watermarkSize((char) 0xA0 + "SAMPLE" + (char) 0xFEFF), "JavaScript's trim");
        assertEquals(80, watermarkSize("DRAFT" + (char) 0x3000 + "COPY"), "JavaScript's white space");
    }

    private static int watermarkSize(String text) {
        String html = ReportHtml.kundliLite("{}", Branding.builder().watermarkText(text).build());
        Matcher m = Pattern.compile("body::before \\{[^}]*font-size: ([0-9]+)pt").matcher(html);
        assertTrue(m.find(), text);
        return Integer.parseInt(m.group(1));
    }

    @Test
    void brihadPrintsTheWatermarkBehindItsContentAndThroughItsFills() {
        String marked = ReportHtml.kundliBrihad("{}", Branding.builder().watermarkText("SAMPLE").build());
        assertTrue(marked.contains("body::before { z-index: -1; }"));
        assertFalse(Pattern.compile("body::before\\s*\\{[^}]*display:\\s*none").matcher(marked).find());
        String seeThrough = "tr:nth-child(even) td, .graha-card { background: transparent;";
        assertTrue(marked.contains(seeThrough));
        assertFalse(ReportHtml.kundliBrihad("{}").contains(seeThrough), "only with a watermark");
    }

    @Test
    void brihadStaysSaffronForTheApisDefaultColours() {
        ObjectNode spaced = apiDefaults().put("PrimaryColor", "#1A1A1A").put("SecondaryColor", " #666666 ");
        assertNull(palette(null, null));
        assertNull(palette(apiDefaults(), null));
        assertNull(palette(spaced, null));
        assertNull(palette(apiDefaults(), colours("#1a1a1a", "#666666")), "the default pair, passed on");
        assertEquals(ReportHtml.kundliBrihad("{}"), ReportHtml.kundliBrihad(with(apiDefaults())));
        assertTrue(Js.s(BrihadSections.brihadHeaderTemplate(PdfTestSupport.js(apiDefaults()), null)).contains("#9e2b25"));
        assertTrue(Js.s(BrihadSections.brihadFooterTemplate(PdfTestSupport.js(apiDefaults()), null)).contains("#c25e10"));
    }

    @Test
    void brihadFollowsTheCallersColoursInPagesContentsHeaderAndFooter() {
        Branding brand = colours("#0b5cad", "#0b6b36");
        String html = ReportHtml.kundliBrihad(with(apiDefaults()), brand);
        assertTrue(html.contains("--as-teal:#0b5cad"));
        assertTrue(html.contains("--as-amber:#0b6b36"));
        assertTrue(html.contains(".toc-row .toc-page { color: #0b5cad !important; }"));
        PdfOptions options = BrihadPdf.options(PdfTestSupport.js(with(apiDefaults())), brand, PdfOptions.defaults());
        for (String template : List.of(options.headerTemplate(), options.footerTemplate())) {
            assertTrue(template.contains("color:#0b5cad") && template.contains("color:#0b6b36"), template);
            assertFalse(template.contains("#9e2b25") || template.contains("#c25e10"), template);
        }
    }

    @Test
    void brihadFollowsTheReportsColoursToo() {
        assertTrue(ReportHtml.kundliBrihad(with(apiDefaults().put("PrimaryColor", "#0b5cad"))).contains("--as-teal:#0b5cad"));
    }

    @Test
    void aCallersColourAlwaysCounts() {
        assertEquals(List.of(26d, 26d, 26d), Js.get(palette(apiDefaults(), colours("#1a1a1a", null)), "primary"));
        assertNotNull(palette(apiDefaults(), colours(null, "#666666")), "half of the default pair");
        // The same, through the PDF wrapper: the merged report branding could not tell who gave the colour.
        PdfOptions options = BrihadPdf.options(
                PdfTestSupport.js(with(apiDefaults())), colours("#1a1a1a", null), PdfOptions.defaults());
        assertTrue(options.headerTemplate().contains("color:#1a1a1a"), options.headerTemplate());
    }

    @Test
    void thePrimaryAlsoPaintsTheGoldDetailsAndASecondaryAloneKeepsSaffronHeadings() {
        assertEquals(List.of(11d, 92d, 173d), Js.get(palette(null, colours("#0b5cad", null)), "accent"));
        String only = ReportHtml.kundliBrihad("{}", colours(null, "#0b6b36"));
        assertTrue(only.contains("--as-amber:#0b6b36"));
        assertFalse(only.contains("--as-teal:#0b6b36"));
    }

    @Test
    void aPaleColourPrintsDarkerEverywhere() {
        String html = ReportHtml.kundliLite("{}", colours("#ffe14d", "#ffe14d"));
        assertFalse(html.contains("#ffe14d"), "in the variables and in the page footer");
    }

    @Test
    void blankCallerFieldsAreUnsetInEveryRenderer() {
        Branding blank = Branding.builder().companyName(" ").logoUrl("\t").primaryColor("  ").secondaryColor("\n")
                .footerText(String.valueOf((char) 0xA0)).watermarkText(String.valueOf((char) 0xFEFF)).build();
        ObjectNode branded = with(object().put("CompanyName", "Json Co").put("LogoURL", "https://j/l.png")
                .put("PrimaryColor", "#0b5cad").put("SecondaryColor", "#0b6b36").put("FooterText", "Json footer")
                .put("WatermarkText", "JSON"));
        for (Report report : Report.values()) {
            assertEquals(ReportHtml.render(report, branded, null), ReportHtml.render(report, branded, blank), report.name());
            assertEquals(ReportHtml.render(report, object(), null), ReportHtml.render(report, object(), blank), report.name());
        }
        PdfOptions mine = BrihadPdf.options(PdfTestSupport.js(branded), blank, PdfOptions.defaults());
        PdfOptions none = BrihadPdf.options(PdfTestSupport.js(branded), null, PdfOptions.defaults());
        assertTrue(mine.headerTemplate().contains("Json Co") && mine.footerTemplate().contains("Json footer"));
        assertEquals(none.headerTemplate(), mine.headerTemplate());
        assertEquals(none.footerTemplate(), mine.footerTemplate());
    }

    @Test
    void textPrintsAsTheCallerWroteIt() {
        Branding brand = Branding.builder().companyName("Acme — Astro").footerText("© Acme — <private>").build();
        String html = ReportHtml.kundliLite("{}", brand);
        assertTrue(html.contains("<div class=\"company\">Acme — Astro</div>"));
        assertTrue(html.contains("<footer>© Acme — &lt;private&gt;</footer>"));
        assertTrue(Js.s(BrihadSections.brihadHeaderTemplate(null, brand.toJs())).contains("Acme — Astro"));
        assertTrue(Js.s(BrihadSections.brihadFooterTemplate(null, brand.toJs())).contains("© Acme — &lt;private&gt;"));
    }

    @Test
    void aProtocolRelativeLogoGetsHttps() {
        String html = ReportHtml.kundliLite("{}", Branding.builder().logoUrl("//cdn.example/l.png").build());
        assertTrue(html.contains("<img src=\"https://cdn.example/l.png\""));
    }
}
