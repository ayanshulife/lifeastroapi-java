package com.lifeastroapi.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A field that should be a list and is not, or a null inside a list, loses that block or that item,
 * never the whole PDF.
 */
class MalformedListTest {

    @Test
    void everyListReplacedByAnotherValueRendersLikeNode() {
        JsonNode cases = PdfTestSupport.fixture("cases.json");
        JsonNode fixture = PdfTestSupport.fixture("lists.json");
        List<String> wrong = new ArrayList<>();
        for (JsonNode row : fixture.path("rows")) {
            JsonNode c = cases.path("cases").get(row.get(0).asInt());
            ObjectNode data = PdfTestSupport.input(cases, c).deepCopy();
            JsonNode path = row.get(1);
            JsonNode parent = data;
            for (int i = 0; i < path.size() - 1; i++) {
                JsonNode key = path.get(i);
                parent = key.isNumber() ? parent.get(key.asInt()) : parent.get(key.asText());
            }
            JsonNode last = path.get(path.size() - 1);
            JsonNode value = fixture.path("values").get(row.get(2).asInt());
            if (parent instanceof ArrayNode list) {
                list.set(last.asInt(), value);
            } else {
                ((ObjectNode) parent).replace(last.asText(), value);
            }
            String where = c.path("fn").asText() + " " + path + " = " + value;
            try {
                String html = ReportHtml.render(PdfTestSupport.report(c.path("fn").asText()), data, null);
                if (!row.get(3).asText().equals(PdfTestSupport.sha256(html))) {
                    wrong.add(where + ": the HTML differs from Node");
                }
            } catch (RuntimeException e) {
                wrong.add(where + ": " + e);
            }
        }
        assertTrue(fixture.path("rows").size() > 100, "the fixture has the lists");
        assertEquals(List.of(), wrong);
    }

    @Test
    void everyListWithANullOrAWrongItemInsideRendersLikeNode() {
        JsonNode cases = PdfTestSupport.fixture("cases.json");
        JsonNode fixture = PdfTestSupport.fixture("nulls.json");
        List<String> wrong = new ArrayList<>();
        for (JsonNode row : fixture.path("rows")) {
            JsonNode c = cases.path("cases").get(row.get(0).asInt());
            ObjectNode data = PdfTestSupport.input(cases, c).deepCopy();
            JsonNode target = data;
            for (JsonNode key : row.get(1)) {
                target = key.isNumber() ? target.get(key.asInt()) : target.get(key.asText());
            }
            ArrayNode list = (ArrayNode) target;
            JsonNode edit = fixture.path("edits").get(row.get(2).asInt());
            String how = edit.get(0).asText();
            if ("replace".equals(how)) {
                list.removeAll();
            }
            int at = "prepend".equals(how) ? 0 : list.size();
            for (JsonNode item : edit.get(1)) {
                list.insert(at++, item.deepCopy());
            }
            JsonNode given = data.deepCopy();
            String where = c.path("fn").asText() + " " + row.get(1) + " " + edit;
            try {
                String html = ReportHtml.render(PdfTestSupport.report(c.path("fn").asText()), data, null);
                if (!row.get(3).asText().equals(PdfTestSupport.sha256(html))) {
                    wrong.add(where + ": the HTML differs from Node");
                }
            } catch (RuntimeException e) {
                wrong.add(where + ": " + e);
            }
            assertEquals(given, data, where + ": the caller's report is never edited");
        }
        assertTrue(fixture.path("rows").size() > 100, "the fixture has the items");
        assertEquals(List.of(), wrong);
    }

    @Test
    void aNullAmongPlainValuesKeepsThePlacesAndAnyOtherIsDropped() {
        assertEquals(Js.list("", "a", "", 7d, false), withoutNulls("[null,\"a\",null,7,false]"));
        assertEquals(Js.list(Js.obj("k", 1d)), withoutNulls("[null,{\"k\":1},null]"));
        assertEquals(Js.list(), withoutNulls("[null,null]"), "only nulls");
        assertEquals(Js.list(Js.list(), Js.list("x", "")), withoutNulls("[null,[null],[\"x\",null]]"), "nested");
    }

    @Test
    void onlyAReportWithANullInAListIsCopiedAndTheOriginalIsNeverEdited() {
        Object clean = ReportData.of("{\"a\":[1,{\"b\":null,\"c\":[]}],\"d\":null}");
        assertSame(clean, Shared.withoutNullItems(clean, null), "no such null: the same object");

        String json = "{\"first\":1,\"list\":[null,{\"name\":\"Sun\"}],\"same\":{\"deep\":[2]}}";
        Object given = ReportData.of(json);
        Object out = Shared.withoutNullItems(given, null);
        assertEquals(ReportData.of(json), given, "the original");
        assertEquals(ReportData.of("{\"first\":1,\"list\":[{\"name\":\"Sun\"}],\"same\":{\"deep\":[2]}}"), out);
        assertEquals(List.of("first", "list", "same"), Js.keys(out), "the order of the fields");
        assertSame(Js.get(given, "same"), Js.get(out, "same"), "what has no null is not copied");
    }

    @Test
    void theNullSearchStopsAtADepthOf32() {
        // The report is depth 0, so a list that 30 lists hold is at depth 31.
        assertFalse(contains(withoutNulls("[".repeat(30) + "[null]" + "]".repeat(30)), Js.NULL));
        assertTrue(contains(withoutNulls("[".repeat(40) + "[null]" + "]".repeat(40)), Js.NULL));
    }

    private static Object withoutNulls(String list) {
        return Js.get(Shared.withoutNullItems(ReportData.of("{\"list\":" + list + "}"), null), "list");
    }

    private static boolean contains(Object value, Object wanted) {
        return value == wanted || (value instanceof List<?> list && list.stream().anyMatch(x -> contains(x, wanted)));
    }

    @Test
    void aLoneValueWhereAListBelongsPrintsAsItIs() {
        String brihad = ReportHtml.kundliBrihad("""
                {"kp":{"cusps":[{"house":1}],"planet_significators":[{"key":"Sun","values":"1, 5"},
                  {"key":"Moon","values":7},{"key":"Mars","values":{"a":1}},{"key":"Venus","values":true}]},
                 "rajyoga_power":{"percent":5,"planets":"Sun & Moon"}}""");
        assertTrue(brihad.contains("<td>Sun</td><td>1, 5</td>"));
        assertTrue(brihad.contains("<td>Moon</td><td>7</td>"));
        assertTrue(brihad.contains("<td>Mars</td><td></td>"));
        assertTrue(brihad.contains("<td>Venus</td><td></td>"));
        assertTrue(brihad.contains(": Sun &amp; Moon</p>"));
        assertFalse(brihad.contains("[object Object]"));
        assertTrue(ReportHtml.sadeSati("{\"Past\":[{\"SignsTraversed\":\"Makara, Kumbha\"}]}")
                .contains("<td>Makara, Kumbha</td>"));
    }
}
