package com.lifeastroapi.pdf;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** The Brihad helpers against Node (brihad.json) and the two-pass print against a stand-in engine. */
class BrihadPdfTest {

    private static final JsonNode GOLDEN = PdfTestSupport.fixture("brihad.json");

    @Test
    void runningHeaderAndFooterTemplatesMatchNode() {
        assertTrue(GOLDEN.path("templates").size() > 15);
        for (JsonNode t : GOLDEN.path("templates")) {
            Object report = PdfTestSupport.js(t.get("report"));
            Object caller = PdfTestSupport.caller(t.get("caller"));
            String id = t.get("report") + " + " + t.get("caller");
            Object palette = BrihadSections.brihadPalette(report, caller);
            for (String part : List.of("primary", "accent", "muted")) {
                assertEquals(PdfTestSupport.numbers(t.path("palette").get(part)), Js.get(palette, part), part + ": " + id);
            }
            assertEquals(t.path("header").asText(), BrihadSections.brihadHeaderTemplate(report, caller), id);
            assertEquals(t.path("footer").asText(), BrihadSections.brihadFooterTemplate(report, caller), id);

            // The wrapper gives the same, from the report and the caller's Branding.
            PdfOptions wrapped = BrihadPdf.options(Js.obj("Branding", report),
                    PdfTestSupport.branding(t.get("caller")), PdfOptions.defaults());
            assertEquals(t.path("header").asText(), wrapped.headerTemplate(), id);
            assertEquals(t.path("footer").asText(), wrapped.footerTemplate(), id);
        }
        assertTrue(Js.s(BrihadSections.brihadHeaderTemplate(Js.obj("CompanyName", "Acme & Co"), null))
                .contains("</span> Acme &amp; Co"));
    }

    @Test
    void theRunningHeaderAndFooterHaveTheirOwnFontStack() {
        for (Object template : List.of(
                BrihadSections.brihadHeaderTemplate(null, null), BrihadSections.brihadFooterTemplate(null, null))) {
            assertTrue(Js.s(template).contains("font-family:" + Locales.PRINT_MARGIN_FONT_STACK_ATTR + ";"));
        }
        assertTrue(Locales.PRINT_MARGIN_FONT_STACK_ATTR
                .endsWith("Helvetica Neue, Helvetica, Arial, Liberation Sans, sans-serif"));
        String svg = Js.s(NorthIndianChart.northIndianChartSvg(Js.obj("lagnaSignIndex", 0d, "planets", Js.list())));
        assertTrue(svg.contains("font-family:" + Locales.INDIC_FONT_STACK_ATTR + ";"), "the chart keeps the Indic stack");
        assertFalse(svg.contains("Helvetica"));
    }

    @Test
    void aLocaleEveryObjectHasGetsTheEnglishContentsHeading() {
        for (String name : List.of("toString", "constructor", "__proto__")) {
            assertEquals("Table of Contents", BrihadPdf.heading(name));
            ObjectNode data = PdfTestSupport.example(Report.KUNDLI_BRIHAD, "hi");
            data.put("Locale", name);
            StandInEngine engine = new StandInEngine();
            try (ReportPdf renderer = ReportPdf.create(engine)) {
                renderer.kundliBrihad(data);
            }
            assertTrue(engine.html.get(1).contains("<div class=\"toc-banner\">Table of Contents</div>"), name);
            assertTrue(engine.html.get(1).contains("<html lang=\"en\">"), name);
        }
    }

    @Test
    void tableOfContentsMatchesNode() {
        List<Object> entries = new ArrayList<>();
        GOLDEN.path("tocEntries").forEach(e -> entries.add(
                Js.obj("title", e.path("title").asText(), "page", e.path("page").asDouble())));
        for (JsonNode toc : GOLDEN.path("toc")) {
            String heading = toc.path("heading").asText();
            assertEquals(heading, BrihadPdf.heading(toc.path("locale").asText()));
            assertEquals(toc.path("html").asText(), BrihadSections.buildBrihadToc(entries, heading), heading);
        }
        assertEquals("Table of Contents", BrihadPdf.heading(null));
        assertEquals("", BrihadSections.buildBrihadToc(Js.list(), "Table of Contents"));
    }

    @Test
    void sectionTaggingMatchesNode() {
        JsonNode cases = PdfTestSupport.fixture("cases.json");
        int checked = 0;
        for (JsonNode c : cases.path("cases")) {
            for (JsonNode t : GOLDEN.path("tagged")) {
                if (!t.path("id").equals(c.path("id"))) {
                    continue;
                }
                String html = ReportHtml.kundliBrihad(PdfTestSupport.input(cases, c),
                        PdfTestSupport.branding(c.get("branding")));
                Object tagged = BrihadSections.tagBrihadSectionsForToc(html);
                List<Object> titles = new ArrayList<>();
                t.path("titles").forEach(title -> titles.add(title.asText()));
                assertEquals(titles, Js.get(tagged, "titles"), t.path("id").asText());
                assertEquals(t.path("sha256").asText(), PdfTestSupport.sha256(Js.s(Js.get(tagged, "html"))));
                checked++;
            }
        }
        assertEquals(GOLDEN.path("tagged").size(), checked);
    }

    /** "Prints" two sections a page, starting at page 4, and keeps what it was given. */
    private static final class StandInEngine implements PdfEngine {
        final List<String> html = new ArrayList<>();
        final List<PdfOptions> options = new ArrayList<>();
        boolean noLinks;
        boolean unreadable;

        @Override
        public byte[] htmlToPdf(String document, PdfOptions o) {
            html.add(document);
            options.add(o);
            if (unreadable) {
                return "not a PDF".getBytes(StandardCharsets.UTF_8);
            }
            List<List<String>> pages = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                pages.add(new ArrayList<>());
            }
            Matcher m = Pattern.compile("href=\"(" + Pattern.quote(BrihadPdf.MARKER_URL) + "([0-9]+))\"")
                    .matcher(document);
            while (!noLinks && m.find()) {
                int page = 3 + Integer.parseInt(m.group(2)) / 2;
                while (pages.size() <= page) {
                    pages.add(new ArrayList<>());
                }
                pages.get(page).add(m.group(1));
            }
            return PdfTestSupport.syntheticPdf(pages);
        }

        @Override
        public void close() {
        }
    }

    @Test
    void printsTwiceAndPutsTheRealPagesInTheTableOfContentsAndBookmarks() {
        ObjectNode data = PdfTestSupport.example(Report.KUNDLI_BRIHAD, "hi");
        StandInEngine engine = new StandInEngine();
        byte[] pdf;
        try (ReportPdf renderer = ReportPdf.create(engine)) {
            pdf = renderer.kundliBrihad(data, Branding.builder().companyName("Acme & Co").footerText("Acme footer").build());
        }
        assertEquals(2, engine.html.size());
        assertTrue(engine.html.get(0).contains(BrihadPdf.MARKER_URL));
        assertFalse(engine.html.get(1).contains(BrihadPdf.MARKER_URL), "the links are only in the first print");
        assertTrue(engine.html.get(0).contains("⟦T0⟧"));
        assertFalse(engine.html.get(1).contains("⟦T"), "no locator token in the final print");
        assertTrue(engine.html.get(1).contains("विषय-सूची"));

        List<Integer> placeholder = PdfTestSupport.tocPages(engine.html.get(0));
        List<Integer> real = PdfTestSupport.tocPages(engine.html.get(1));
        assertTrue(real.size() > 5);
        assertEquals(placeholder.size(), real.size(), "the first print has the final number of rows");
        assertEquals(real.size(), engine.html.get(1).split("font-size:1px;\">&nbsp;</span>", -1).length - 1,
                "every locator became a no-break space");
        for (int i = 0; i < real.size(); i++) {
            assertEquals(4 + i / 2, real.get(i), "row " + i);
        }

        for (PdfOptions o : engine.options) {
            assertTrue(o.displayHeaderFooter());
            assertFalse(o.preferCssPageSize());
            assertEquals(new PdfMargin("26mm", "0mm", "16mm", "0mm"), o.margin());
            assertTrue(o.headerTemplate().contains("Acme &amp; Co"), "the caller's company is in the running header");
            assertTrue(o.footerTemplate().contains("Acme footer"), "the caller's footer is in the running footer");
        }

        String text = PdfTestSupport.latin1(pdf);
        assertTrue(text.contains("/Type /Outlines"));
        assertEquals(real.size(), text.split("/Dest \\[", -1).length - 1, "one bookmark for each row");
        assertEquals(real.get(0), real.get(1), "two sections on one page are two rows with the same page");
    }

    @Test
    void theReportsOwnBrandingIsUsedWhenTheCallerGivesNone() {
        ObjectNode data = PdfTestSupport.example(Report.KUNDLI_BRIHAD, "en");
        data.putObject("Branding").put("CompanyName", "Report Co");
        StandInEngine engine = new StandInEngine();
        try (ReportPdf renderer = ReportPdf.create(engine)) {
            renderer.kundliBrihad(data);
        }
        assertTrue(engine.options.get(0).headerTemplate().contains("Report Co"));
    }

    @Test
    void theCallersBrandingGoesOverTheReportsFieldByField() {
        ObjectNode data = PdfTestSupport.example(Report.KUNDLI_BRIHAD, "en");
        data.putObject("Branding").put("CompanyName", "Report Co").put("FooterText", "Report footer");
        for (String[] c : new String[][] {
            {"Caller Co", null, "Caller Co", "Report footer"},
            {null, "Caller footer", "Report Co", "Caller footer"},
            {"", "", "Report Co", "Report footer"},
            {"Caller Co", "Caller footer", "Caller Co", "Caller footer"},
        }) {
            StandInEngine engine = new StandInEngine();
            try (ReportPdf renderer = ReportPdf.create(engine)) {
                renderer.kundliBrihad(data, Branding.builder().companyName(c[0]).footerText(c[1]).build());
            }
            for (PdfOptions options : engine.options) {
                assertTrue(options.headerTemplate().contains("</span> " + c[2]), c[2]);
                assertTrue(options.footerTemplate().contains(">" + c[3] + "</span>"), c[3]);
            }
        }
    }

    @Test
    void theCallersMarginIsKept() {
        StandInEngine engine = new StandInEngine();
        PdfMargin margin = PdfMargin.all("30mm");
        try (ReportPdf renderer = ReportPdf.create(engine, PdfOptions.builder().margin(margin).build())) {
            renderer.kundliBrihad(PdfTestSupport.example(Report.KUNDLI_BRIHAD, "en"));
        }
        assertEquals(margin, engine.options.get(1).margin());
    }

    @Test
    void printsWithoutATableOfContentsRatherThanWithWrongPages() {
        ObjectNode data = PdfTestSupport.example(Report.KUNDLI_BRIHAD, "en");
        for (boolean unreadable : new boolean[] {false, true}) {
            StandInEngine engine = new StandInEngine();
            engine.noLinks = true;
            engine.unreadable = unreadable;
            byte[] pdf;
            try (ReportPdf renderer = ReportPdf.create(engine)) {
                pdf = renderer.kundliBrihad(data);
            }
            assertEquals(2, engine.html.size());
            assertEquals(ReportHtml.kundliBrihad(data), engine.html.get(1));
            assertNull(PdfTestSupport.latin1(pdf).contains("/Outlines") ? "bookmarks" : null);
            if (unreadable) {
                assertArrayEquals("not a PDF".getBytes(StandardCharsets.UTF_8), pdf);
            }
        }
    }
}
