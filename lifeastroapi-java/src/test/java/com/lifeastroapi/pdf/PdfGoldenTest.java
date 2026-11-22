package com.lifeastroapi.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Every renderer gives the Node.js SDK's HTML, byte for byte, for the inputs of the Node SDK's own
 * PDF tests, the example responses in every language and with branding, and the porting traps
 * (cases.json, from tool/pdf-goldens.mjs).
 */
class PdfGoldenTest {

    private static final JsonNode FIXTURE = PdfTestSupport.fixture("cases.json");

    @TestFactory
    List<DynamicTest> rendersLikeNode() {
        List<DynamicTest> tests = new ArrayList<>();
        for (JsonNode c : FIXTURE.path("cases")) {
            tests.add(DynamicTest.dynamicTest(c.path("id").asText(), () -> check(c, true)));
        }
        return tests;
    }

    @Test
    void everyRendererHasCases() {
        EnumSet<Report> seen = EnumSet.noneOf(Report.class);
        FIXTURE.path("cases").forEach(c -> seen.add(PdfTestSupport.report(c.path("fn").asText())));
        assertEquals(EnumSet.allOf(Report.class), seen);
    }

    @Test
    void theDefaultLocaleAndTimeZoneDoNotChangeAByte() {
        for (PdfTestSupport.Culture culture : PdfTestSupport.CULTURES) {
            PdfTestSupport.inCulture(culture, () -> FIXTURE.path("cases").forEach(c -> check(c, false)));
        }
    }

    private static void check(JsonNode c, boolean alsoFromText) {
        String id = c.path("id").asText();
        Report report = PdfTestSupport.report(c.path("fn").asText());
        ObjectNode data = PdfTestSupport.input(FIXTURE, c);
        Branding branding = PdfTestSupport.branding(c.get("branding"));
        String html = ReportHtml.render(report, data, branding);
        assertEquals(c.path("chars").asInt(), html.length(), id + ": length (the HTML differs from Node)");
        assertEquals(c.path("sha256").asText(), PdfTestSupport.sha256(html), id + ": the HTML differs from Node");
        if (alsoFromText) {
            assertEquals(html, ReportHtml.render(report, data.toString(), branding), id + ": from JSON text");
        }
    }
}
