package com.lifeastroapi.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A Marathi Brihad draws the same planets in the same cells as the English one. The divisional
 * charts carry only the localized names, and five of those differ from Hindi.
 */
class MarathiChartTest {

    private static final List<String> PLANETS_EN =
            List.of("Sun", "Moon", "Mars", "Mercury", "Jupiter", "Venus", "Saturn", "Rahu", "Ketu");
    private static final List<String> PLANETS_MR =
            List.of("सूर्य", "चंद्र", "मंगळ", "बुध", "बृहस्पती", "शुक्र", "शनी", "राहू", "केतू");
    private static final List<String> SIGNS_EN = List.of("Aries", "Taurus", "Gemini", "Cancer", "Leo", "Virgo",
            "Libra", "Scorpio", "Sagittarius", "Capricorn", "Aquarius", "Pisces");
    private static final List<String> SIGNS_MR = List.of("मेष", "वृषभ", "मिथुन", "कर्क", "सिंह", "कन्या",
            "तूळ", "वृश्चिक", "धनु", "मकर", "कुंभ", "मीन");

    /** As the API sends it: the birth chart and a divisional chart for each lagna sign. */
    private static ObjectNode report(String locale, List<String> planets, List<String> signs) {
        ObjectNode report = JsonNodeFactory.instance.objectNode().put("Locale", locale);
        report.putObject("Ascendant").put("sign", signs.get(6));
        ArrayNode birth = report.putArray("Planets");
        for (int p = 0; p < planets.size(); p++) {
            birth.addObject().put("name", planets.get(p)).put("house_num", p % 12 + 1);
        }
        ArrayNode divisional = report.putArray("DivisionalCharts");
        for (int s = 0; s < signs.size(); s++) {
            ObjectNode chart = divisional.addObject().put("varga", "D" + (s + 2)).put("lagna_sign", signs.get(s));
            ArrayNode placed = chart.putArray("planets");
            for (int p = 0; p < planets.size(); p++) {
                placed.addObject().put("name", planets.get(p)).put("house", (s * p) % 12 + 1);
            }
        }
        return report;
    }

    @Test
    void marathiDrawsTheSamePlanetsInTheSameCellsAsEnglish() {
        String english = ReportHtml.kundliBrihad(report("en", PLANETS_EN, SIGNS_EN));
        String marathi = ReportHtml.kundliBrihad(report("mr", PLANETS_MR, SIGNS_MR));
        List<String> drawn = PdfTestSupport.drawn(marathi);
        assertEquals(PdfTestSupport.drawn(english), drawn);

        // The lagna chart, the navamsa beside it, 12 divisional charts and 9 glyph cards, none empty.
        assertEquals(14 + 9, drawn.size());
        for (String chart : drawn.subList(0, 14)) {
            assertEquals(9, chart.split("<tspan fill=", -1).length - 1, "nine planets in every chart");
        }
    }
}
