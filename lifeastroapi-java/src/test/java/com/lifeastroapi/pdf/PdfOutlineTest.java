package com.lifeastroapi.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Bookmarks: byte for byte Node's addPdfOutline (outline.json). */
class PdfOutlineTest {

    private final JsonNode golden = PdfTestSupport.fixture("outline.json");
    private final byte[] pdf = Base64.getDecoder().decode(golden.path("pdf").asText());
    private final byte[] withoutInfo = Base64.getDecoder().decode(golden.path("pdfWithoutInfo").asText());

    @Test
    void sameBytesAsNode() {
        for (JsonNode o : golden.path("outlines")) {
            List<PdfOutline.Item> items = new ArrayList<>();
            o.path("items").forEach(i -> items.add(new PdfOutline.Item(
                    i.path("title").asText(), i.path("page").asInt(), i.path("level").asInt())));
            for (PdfTestSupport.Culture culture : PdfTestSupport.CULTURES) {
                PdfTestSupport.inCulture(culture, () -> assertEquals(o.path("sha256").asText(),
                        PdfTestSupport.sha256(PdfOutline.add(o.path("info").asBoolean() ? pdf : withoutInfo, items)),
                        o.path("items").toString()));
            }
        }
    }

    @Test
    void nothingToAddReturnsTheInput() {
        assertSame(pdf, PdfOutline.add(pdf, List.of()));
        assertSame(pdf, PdfOutline.add(pdf, List.of(new PdfOutline.Item("  ", 1, 1))));
    }

    @Test
    void theOriginalBytesStayAndTheLastPageIsTheLimit() {
        byte[] out = PdfOutline.add(pdf, List.of(new PdfOutline.Item("End", 99, 1)));
        String text = PdfTestSupport.latin1(out);
        assertTrue(text.startsWith(PdfTestSupport.latin1(pdf)));
        assertTrue(text.contains("/PageMode /UseOutlines"));
        assertTrue(text.contains("/Dest [5 0 R /Fit]"));
        assertEquals(3, PdfFile.parse(out).pages().size());
    }

    @Test
    void titlesInEveryScriptReadBack() throws Exception {
        List<String> titles = List.of("ഭാഗം 1: അടിസ്ഥാനം", "ഗ്രഹസ്ഥിതി (D1)",
                "" + (char) 0x0D0A + (char) 0x0A0D + "x" + (char) 0x200A + "y", "भाग 2", "ਭਾਗ 3", "back\\slash (x)");
        List<PdfOutline.Item> items = new ArrayList<>();
        for (int i = 0; i < titles.size(); i++) {
            items.add(new PdfOutline.Item(titles.get(i), i + 1, i == 0 ? 1 : 2));
        }
        byte[] out = PdfOutline.add(pdf, items);
        assertEquals(titles, PdfTestSupport.bookmarkTitles(out));

        Optional<String> qpdf = PdfTestSupport.pdfTool(out, "qpdf", "--json=2", "--json-key=outlines", "FILE");
        if (qpdf.isPresent()) {
            assertEquals(titles, PdfTestSupport.qpdfBookmarkTitles(qpdf.get()), "as qpdf reads them");
        }
    }

    @Test
    void theDocumentInformationIsCarriedIntoTheNewTrailer() throws Exception {
        List<PdfOutline.Item> one = List.of(new PdfOutline.Item("x", 1, 1));
        byte[] out = PdfOutline.add(pdf, one);
        assertEquals(6, PdfFile.parse(out).info());
        assertEquals(6, PdfFile.parse(PdfOutline.add(out, one)).info(), "also after a second update");
        Optional<String> info = PdfTestSupport.pdfTool(out, "pdfinfo", "FILE");
        if (info.isPresent()) {
            assertTrue(info.get().matches("(?s).*Title: +Kundli.*"), info.get());
        }
        assertEquals(-1, PdfFile.parse(PdfOutline.add(withoutInfo, one)).info(), "none is invented");
    }

    @Test
    void everyByteOfTheCatalogSurvives() {
        StringBuilder bytes = new StringBuilder();
        for (char b = 0x80; b < 0xA0; b++) {
            bytes.append(b); // these differ between ISO-8859-1 and windows-1252
        }
        String out = PdfTestSupport.latin1(PdfOutline.add(pdf, List.of(new PdfOutline.Item("x", 1, 1))));
        String update = out.substring(pdf.length);
        assertTrue(update.contains("/Lang (" + bytes + ")"), "the rewritten catalog keeps its bytes");
    }

    @Test
    void readsThePageOfEachMarkerLink() {
        byte[] linked = PdfTestSupport.syntheticPdf(List.of(
                List.of("https://example.com/T9"),
                List.of(BrihadPdf.MARKER_URL + "0", BrihadPdf.MARKER_URL + "1"),
                List.of(BrihadPdf.MARKER_URL + "1", BrihadPdf.MARKER_URL + "12")));
        assertEquals(Map.of(0, 2, 1, 2, 12, 3), PdfFile.parse(linked).numberedLinkPages(BrihadPdf.MARKER_URL));
    }

    @Test
    void somethingElseThanAPdfIsRefused() {
        byte[] junk = "not a PDF".getBytes(StandardCharsets.UTF_8);
        assertThrows(PdfException.class, () -> PdfOutline.add(junk, List.of(new PdfOutline.Item("x", 1, 1))));
    }
}
