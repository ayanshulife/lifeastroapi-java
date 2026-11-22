package com.lifeastroapi.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Template rules that the parity inputs do not exercise. */
class TemplateRulesTest {

    private static final List<String> LANGS = List.of("en", "hi", "mr", "te", "ta", "kn", "ml", "gu", "bn", "pa");
    private static final List<String> NAMES =
            List.of("constructor", "toString", "__proto__", "valueOf", "hasOwnProperty", "isPrototypeOf");

    @Test
    void valuesNamedLikeObjectPropertiesAreUnknownWordsInEveryLookup() {
        for (String name : NAMES) {
            assertEquals("", Js.s(PlanetGlyphs.planetGlyph(name)));
            assertEquals("", Js.s(Locales.southPlanetToEn(name)));
            assertEquals(name, Js.s(Locales.localizeLord("te", name)));
            assertEquals("Sun", Js.s(Locales.localizeLord(name, "Sun")));
            assertEquals("Sunday", Js.s(Locales.localizeWeekday(name, "Sunday")));
            assertEquals("", Js.s(BrihadSections.renderNorthChart(name, Js.list(), "", "en", "#000", null)));
            assertFalse(Js.hasOwn(Locales.TOC_HEADING, name));
        }
    }

    @Test
    void mangalWithoutADoshaHasNoEmptyHouseRowInAnyLanguage() {
        for (String lang : LANGS) {
            String start = "{\"Locale\":\"" + lang + "\",\"HousesOccupied\":";
            for (String houses : List.of("null", "[]")) {
                String html = ReportHtml.mangalDosha(start + houses + ",\"HasDosha\":false,\"Status\":\"none\"}");
                assertFalse(html.contains("<dd>—</dd>"), lang);
                assertEquals(3, count(html, "<dt>"), lang);
            }
            assertEquals(4, count(ReportHtml.mangalDosha(start + "[-4],\"HasDosha\":true}"), "<dt>"), lang);
        }
    }

    private static int count(String text, String part) {
        return text.split(Pattern.quote(part), -1).length - 1;
    }

    @Test
    void theGemNoteSendsNobodyToAnAstrologerInAnyLanguage() {
        for (String lang : LANGS) {
            String html = ReportHtml.kundliBrihad(
                    "{\"Locale\":\"" + lang + "\",\"gems\":{\"stones\":[{\"stone\":\"x\"}]}}");
            Matcher note = Pattern.compile("<p class=\"gems-note\">(.*?)</p>").matcher(html);
            assertTrue(note.find() && !note.group(1).isEmpty(), lang);
            assertFalse(Pattern.compile("astrologer|consult|ज्योतिष", Pattern.CASE_INSENSITIVE).matcher(note.group(1)).find(),
                    lang + ": " + note.group(1));
        }
    }

    @Test
    void englishPrintsWordsForTheApisCodesInEveryCulture() {
        String json = """
                {"maitri":{"order":["Sun","Moon"],
                  "tatkalik":[{"planet":"Sun","relations":{"Sun":"TempFriend","Moon":"TempEnemy"}}]},
                 "Remedies":[{"Title":"A","Category":"graha_shanti","Description":"D"},
                             {"Title":"B","Category":"ishta_devata","Description":"D"}]}""";
        for (PdfTestSupport.Culture culture : PdfTestSupport.CULTURES) { // tr-TR would write a dotted capital i
            PdfTestSupport.inCulture(culture, () -> {
                String html = ReportHtml.kundliBrihad(json);
                for (String words : List.of("Temporary friend", "Temporary enemy", "Graha shanti", "Ishta devata")) {
                    assertTrue(html.contains(">" + words + "<"), words + " in " + culture.languageTag());
                }
                assertFalse(html.contains("TempFriend") || html.contains("graha_shanti"));
            });
        }
    }

    @Test
    void onlyASectionOfAFewLinesJoinsTheNext() {
        String section = "<section class=\"section short-section\"";
        String row = "{\"lord\":\"Moon\"}";
        String start = "{\"rajyoga_power\":{\"percent\":50,\"swarnim_kaal\":[";
        assertTrue(ReportHtml.kundliBrihad(start + row + "]}}").contains(section));
        assertFalse(ReportHtml.kundliBrihad(start + row + "," + row + "," + row + "]}}").contains(section));
        String css = ReportHtml.kundliBrihad("{}");
        assertTrue(css.contains(".short-section + .section { page-break-before: auto;"));
        assertTrue(css.contains("body { color: var(--as-ink); font-size: 11.5pt; line-height: 1.8; }"), "the text size");
    }

    @Test
    void theFriendshipTablesFitThePaper() {
        String html = ReportHtml.kundliBrihad(
                "{\"maitri\":{\"order\":[\"Sun\"],\"tatkalik\":[{\"planet\":\"Sun\",\"relations\":{}}]}}");
        assertTrue(html.contains("<section class=\"section maitri-section\">"));
        assertTrue(html.contains(
                ".section.maitri-section table tbody td { padding-left: 1.2mm; padding-right: 1.2mm; }"));
    }
}
