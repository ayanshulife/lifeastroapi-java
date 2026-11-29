package com.lifeastroapi.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

/** The chart symbols after a planet label and the legend under the Brihad charts (Node's chart-symbols test). */
class ChartSymbolsTest {

    @Test
    void marksRetrogradeCombustVargottamaExaltedAndDebilitated() {
        assertEquals("", NorthIndianChart.chartSymbols(Js.obj("label", "Sa", "house", 1d)));
        assertEquals("*□↓", NorthIndianChart.chartSymbols(Js.obj("label", "Sa", "house", 1d,
                "retro", true, "vargottama", true, "dignity", "debilitated")));
        assertEquals("^↑", NorthIndianChart.chartSymbols(Js.obj("label", "Me", "house", 1d,
                "combust", true, "dignity", "exalted")));
        assertEquals("", NorthIndianChart.chartSymbols(Js.obj("label", "Ju", "house", 1d, "dignity", "own_sign")));
        String svg = Js.s(NorthIndianChart.northIndianChartSvg(Js.obj("lagnaSignIndex", 4d, "planets",
                Js.list(Js.obj("label", "श", "house", 9d, "retro", true, "vargottama", true, "dignity", "debilitated")))));
        assertTrue(svg.contains(">श<tspan font-size=\"125%\">*□↓</tspan></tspan>"), svg);
    }

    @Test
    void legendLineIsEscapedAndEmptyWithoutText() {
        assertEquals("", BrihadSections.chartLegend(null));
        assertEquals("", BrihadSections.chartLegend(""));
        assertTrue(BrihadSections.chartLegend("* वक्री   ^ अस्त").contains("* वक्री   ^ अस्त"));
        assertTrue(BrihadSections.chartLegend("a < b").contains(">a &lt; b</div>"));
    }

    @Test
    void theBrihadChartsCarryTheFlagsFromTheReportAndTheLegend() throws Exception {
        JsonNode data = PdfTestSupport.JSON.readTree("{\"Locale\":\"hi\",\"Ascendant\":{\"sign\":\"Aquarius\"},"
                + "\"Planets\":[{\"name\":\"Jupiter\",\"name_en\":\"Jupiter\",\"house_num\":5,\"retro\":true,"
                + "\"vargottama\":true,\"dignity\":\"own_sign\"},{\"name\":\"Mercury\",\"name_en\":\"Mercury\","
                + "\"house_num\":11,\"combust\":true,\"dignity\":\"exalted\"}],"
                + "\"DivisionalCharts\":[{\"varga\":\"D9\",\"lagna_sign\":\"Aquarius\",\"planets\":[{\"name\":\"Jupiter\","
                + "\"house\":5,\"retro\":true,\"vargottama\":true,\"dignity\":\"debilitated\"}]}]}");
        String html = Js.s(KundliBrihadTemplate.renderKundliBrihadHtml(PdfTestSupport.js(data), null));
        assertTrue(html.contains(">गु<tspan font-size=\"125%\">*□</tspan></tspan>"), "D1 Jupiter");
        assertTrue(html.contains(">बु<tspan font-size=\"125%\">^↑</tspan></tspan>"), "D1 Mercury");
        assertTrue(html.contains(">गु<tspan font-size=\"125%\">*□↓</tspan></tspan>"), "D9 Jupiter");
        String legend = "<div class=\"chart-legend\" style=\"text-align:center;font-size:8.5pt;color:#5a5a5a;"
                + "margin:1mm 0 2mm;\">* वक्री   ^ अस्त   □ वर्गोत्तम   ↑ उच्च   ↓ नीच</div>";
        assertTrue(html.split(java.util.regex.Pattern.quote(legend), -1).length - 1 >= 2,
                "legend under the Lagna/Navamsa row and under the D9 block");
    }
}
