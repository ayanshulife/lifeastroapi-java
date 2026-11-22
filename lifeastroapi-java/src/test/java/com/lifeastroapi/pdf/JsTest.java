package com.lifeastroapi.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The JavaScript semantics behind the templates. */
class JsTest {

    @Test
    void numbersPrintAsJavaScriptPrintsThem() {
        for (JsonNode row : PdfTestSupport.fixture("numbers.json")) {
            double n = Double.parseDouble(row.get(0).asText());
            String id = "for " + row.get(0).asText();
            assertEquals(row.get(1).asText(), Js.s(n), "String(n) " + id);
            for (int digits = 0; digits <= 2; digits++) {
                assertEquals(row.get(2 + digits).asText(), Js.toFixed(n, (double) digits), digits + " digits " + id);
            }
            assertEquals(row.get(5).asText(), Js.s(NorthIndianChart.svgNumber(n)), "svgNumber " + id);
            assertEquals(row.get(6).asText(), Js.s(Js.round(n)), "Math.round " + id);
        }
    }

    @Test
    void theNamesEveryJavaScriptObjectHas() {
        for (JsonNode name : PdfTestSupport.fixture("chart.json").path("objectPrototype")) {
            assertEquals(true, Js.inObjectPrototype(name.asText()), name.asText());
            assertEquals("en", Shared.safeLocale(name.asText()), name.asText());
        }
        for (String name : List.of("en", "pa", "tostring", "", "xx")) {
            assertFalse(Js.inObjectPrototype(name), name);
            assertEquals(name, Shared.safeLocale(name));
        }
    }

    @Test
    void truthinessAndDefaults() {
        for (Object falsy : new Object[] {null, Js.NULL, "", 0d, -0d, Double.NaN, false}) {
            assertFalse(Js.t(falsy), String.valueOf(falsy));
        }
        assertEquals(List.of(true, true, true), List.of(Js.t("0"), Js.t(List.of()), Js.t(Js.obj())));
        assertEquals(0d, Js.nn(0d, "x"));
        assertEquals("x", Js.or(0d, "x"));
        assertEquals("x", Js.nn(Js.NULL, "x"));
        assertEquals(Js.NULL, Js.dflt(Js.NULL, "x")); // a default replaces undefined only
        assertEquals("undefined|null", Js.s((Object) null) + "|" + Js.s(Js.NULL));
        assertEquals("a,,b", Js.join(Js.list("a", Js.NULL, "b"), ","));
    }

    @Test
    void objectKeysAreInJavaScriptOrder() {
        ObjectNode json = JsonNodeFactory.instance.objectNode();
        json.put("z", 1).put("10", 1).put("2", 1).put("01", 1).put("0", 1);
        assertEquals(List.of("0", "2", "10", "z", "01"), Js.keys(ReportData.of(json)));
    }

    @Test
    void jacksonNumbersBecomeJavaScriptNumbers() {
        ObjectNode json = JsonNodeFactory.instance.objectNode();
        json.put("f", 0.1f).put("i", 36).put("l", 9007199254740993L).put("d", 36.0).put("b", new BigDecimal("2.50"));
        Object data = ReportData.of(json);
        assertEquals("0.1", Js.s(Js.get(data, "f")));
        assertEquals("36", Js.s(Js.get(data, "i")));
        assertEquals("36", Js.s(Js.get(data, "d")));
        assertEquals("2.5", Js.s(Js.get(data, "b")));
        assertEquals("9007199254740992", Js.s(Js.get(data, "l")));
    }

    @Test
    void datesAreReadInUtcWhateverTheServersZone() {
        for (PdfTestSupport.Culture culture : PdfTestSupport.CULTURES) {
            PdfTestSupport.inCulture(culture, () -> {
                assertEquals("2027-1-15 05:00", utc("2027-01-15T10:30:00.123456789+05:30"));
                assertEquals("2027-1-15 00:00", utc("2027-01-15"));
                assertEquals("2027-1-15 10:30", utc("2027-01-15T10:30:00"));
                assertEquals("2027-3-2 00:00", utc("2027-02-30"));
                assertEquals("NaN", Js.s(Js.date("15th of January")));
            });
        }
    }

    private static String utc(String iso) {
        double at = Js.date(iso);
        return Js.s(Js.getUTCFullYear(at)) + "-" + Js.s(Js.getUTCMonth(at) + 1) + "-" + Js.s(Js.getUTCDate(at))
                + " " + Js.padStart(Js.getUTCHours(at), 2d, "0") + ":" + Js.padStart(Js.getUTCMinutes(at), 2d, "0");
    }

    @Test
    void replacementsFollowJavaScript() {
        Js.Re re = Js.re("(a)(b)?", true, false, false, "a");
        assertEquals("[a$][ab$b]", re.replace("aab", "[$&$$$2]"));
        assertEquals("$3 x", Js.re("a", false, false, false).replace("a x", "$3"));
        assertEquals("\\n", Js.re("a", false, false, false).replace("a", "\\n"));
    }
}
