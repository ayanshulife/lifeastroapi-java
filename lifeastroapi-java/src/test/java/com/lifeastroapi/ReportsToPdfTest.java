package com.lifeastroapi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lifeastroapi.params.ReportsKundliLiteParams;
import com.lifeastroapi.pdf.PdfEngine;
import com.lifeastroapi.pdf.PdfOptions;
import com.lifeastroapi.pdf.ReportHtml;
import com.lifeastroapi.pdf.ReportPdf;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

/** What {@code client.reports()} returns goes straight into the renderers, with no conversion. */
class ReportsToPdfTest {

    private static final String BODY = "{\"Locale\":\"hi\",\"Subject\":{\"Name\":\"Arjun Mehta\",\"BirthPlace\":\"Mumbai\"},"
            + "\"Planets\":[{\"name\":\"सूर्य\",\"house_num\":12.0,\"placement\":{\"pada\":3}}]}";

    private static final PdfEngine ECHO = new PdfEngine() {
        @Override
        public byte[] htmlToPdf(String html, PdfOptions options) {
            return html.getBytes(StandardCharsets.UTF_8);
        }

        @Override
        public void close() {
        }
    };

    @Test
    void theClientsJsonRendersLikeTheRawText() throws Exception {
        ReportsKundliLiteParams params = ReportsKundliLiteParams.builder()
                .birth(BirthInput.of("1990-01-15", "10:30", "Asia/Kolkata", 19.076, 72.8777)).lang(Lang.HI).build();
        String expected = ReportHtml.kundliLite(BODY);
        assertTrue(expected.contains("Arjun Mehta") && expected.contains("<td>12</td>"));
        try (StubServer stub = new StubServer().respond(StubServer.Reply.ok(BODY));
                LifeAstro client = stub.client().build();
                ReportPdf pdf = ReportPdf.create(ECHO)) {
            JsonNode report = client.reports().kundliLite(params);
            assertEquals(expected, ReportHtml.kundliLite(report));
            CompletableFuture<byte[]> bytes = client.async().reports().kundliLite(params)
                    .thenCompose(pdf.async()::kundliLite);
            assertEquals(expected, new String(bytes.get(), StandardCharsets.UTF_8));
        }
        // A caller's own mapper may keep decimals as BigDecimal.
        ObjectMapper decimals = new ObjectMapper().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
        assertEquals(expected, ReportHtml.kundliLite(decimals.readTree(BODY)));
    }
}
