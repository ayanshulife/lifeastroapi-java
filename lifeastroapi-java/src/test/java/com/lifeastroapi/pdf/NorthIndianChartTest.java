package com.lifeastroapi.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The chart's layout per cell shape: every house with 1 to 12 planets gives Node's SVG (chart.json). */
class NorthIndianChartTest {

    @Test
    void everyHouseAndCountMatchesNode() {
        JsonNode golden = PdfTestSupport.fixture("chart.json");
        assertEquals(146, golden.path("charts").size());
        for (JsonNode chart : golden.path("charts")) {
            List<Object> planets = new ArrayList<>();
            for (JsonNode house : chart.path("houses")) {
                planets.add(Js.obj("label", golden.path("labels").get(planets.size()).asText(), "house", house.asDouble()));
            }
            String svg = Js.s(NorthIndianChart.northIndianChartSvg(
                    Js.obj("lagnaSignIndex", chart.path("lagna").asDouble(), "planets", planets)));
            assertEquals(chart.path("sha256").asText(), PdfTestSupport.sha256(svg), chart.path("houses").toString());
        }
    }
}
