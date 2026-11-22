package com.lifeastroapi.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/** humanize, esc and cleanNarrative give Node's output (text.json, from tool/pdf-goldens.mjs). */
class PdfTextTest {

    private static final List<String> LOCALES = List.of("en", "hi", "mr", "te", "ta", "kn", "ml", "gu", "bn", "pa");

    /**
     * Megabyte texts without the pivot words: the guards keep cleanNarrative from scanning them
     * quadratically, which took minutes.
     */
    @Test
    void cleaningIsLinearOnLongText() {
        List<String> texts = List.of(
                "क ".repeat(500_000),
                "शास्त्र यह कुंडली ".repeat(60_000),
                "तीन भाव और स्तर शास्त्र ".repeat(45_000),
                "इन तीन भावों का देख ".repeat(50_000),
                "In Vedic astrology the native reads ".repeat(30_000));
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            for (String text : texts) {
                for (String locale : List.of("hi", "en", "ml")) {
                    Shared.escBody(text, locale);
                }
            }
        });
    }

    @Test
    void textHelpersMatchNode() {
        JsonNode rows = PdfTestSupport.fixture("text.json");
        assertEquals(false, rows.isEmpty());
        for (JsonNode row : rows) {
            String s = row.path("s").textValue();
            assertEquals(row.path("humanize").asText(s), Js.s(Shared.humanize(s)), "humanize: " + s);
            assertEquals(row.path("esc").asText(s), Js.s(Shared.esc(s)), "esc: " + s);
            for (String locale : LOCALES) {
                assertEquals(row.path("clean").path(locale).asText(s), Js.s(Shared.cleanNarrative(s, locale)),
                        "cleanNarrative " + locale + ": " + s);
            }
        }
    }
}
