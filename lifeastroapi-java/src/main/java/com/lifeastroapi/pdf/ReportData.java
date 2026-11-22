package com.lifeastroapi.pdf;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Report JSON as the templates read it (see {@link Js}): a copy, as {@code JSON.parse} gives it. */
final class ReportData {

    private static final ObjectMapper JSON =
            JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    private ReportData() {
    }

    static Object of(JsonNode report) {
        Objects.requireNonNull(report, "report");
        if (!report.isObject()) {
            throw new IllegalArgumentException("The report must be a JSON object (what client.reports() returns), got "
                    + (report.isMissingNode() ? "nothing" : report.getNodeType().name().toLowerCase(Locale.ROOT)));
        }
        return value(report);
    }

    static Object of(String json) {
        Objects.requireNonNull(json, "report");
        try {
            return of(JSON.readTree(json));
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("The report is not valid JSON: " + e.getOriginalMessage(), e);
        }
    }

    private static Object value(JsonNode node) {
        switch (node.getNodeType()) {
            case OBJECT -> {
                Map<String, Object> out = new LinkedHashMap<>();
                node.fieldNames().forEachRemaining(name -> out.put(name, value(node.get(name))));
                return Js.inKeyOrder(out);
            }
            case ARRAY -> {
                List<Object> out = new ArrayList<>(node.size());
                for (JsonNode item : node) {
                    out.add(value(item));
                }
                return out;
            }
            case STRING -> {
                return node.textValue();
            }
            case BOOLEAN -> {
                return node.booleanValue();
            }
            case NUMBER -> {
                // A float widened to double would print digits that JSON never had.
                return node.isFloat() ? Double.valueOf(node.asText()) : (Object) node.doubleValue();
            }
            case BINARY -> {
                return node.asText();
            }
            case POJO -> {
                try {
                    return value(JSON.readTree(JSON.writeValueAsString(node)));
                } catch (JsonProcessingException e) {
                    throw new IllegalArgumentException("The report holds a value that is not JSON", e);
                }
            }
            case MISSING -> {
                return null;
            }
            default -> {
                return Js.NULL;
            }
        }
    }
}
