package com.lifeastroapi.pdf;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Byte parity with the Node.js SDK on full reports: every renderer, three people, ten languages,
 * with and without branding (432 cases). Runs when the shared reference exists
 * ({@code LIFEASTRO_PDF_WORK}, default {@code ../LifeAstroAPI/pdf_work} from the repository root).
 */
class PdfDeepParityTest {

    private static Path workDirectory() {
        String set = System.getenv("LIFEASTRO_PDF_WORK");
        Path work = PdfTestSupport.repositoryRoot()
                .resolve(set == null || set.isBlank() ? "../LifeAstroAPI/pdf_work" : set).normalize();
        assumeTrue(Files.isRegularFile(work.resolve("manifest.json")),
                "No PDF reference at " + work + " (set LIFEASTRO_PDF_WORK): the 432-case parity test is skipped");
        return work;
    }

    private static List<JsonNode> cases(Path work) {
        try {
            List<JsonNode> out = new ArrayList<>();
            PdfTestSupport.JSON.readTree(work.resolve("manifest.json").toFile()).path("cases").forEach(out::add);
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @TestFactory
    List<DynamicTest> everyCaseIsByteIdenticalToNode() {
        Path work = workDirectory();
        List<JsonNode> cases = cases(work);
        assertTrue(cases.size() >= 432, "the manifest has " + cases.size() + " cases, expected 432");
        List<DynamicTest> tests = new ArrayList<>();
        for (JsonNode c : cases) {
            tests.add(DynamicTest.dynamicTest(c.path("id").asText(), () -> check(work, c)));
        }
        return tests;
    }

    @Test
    void theDefaultLocaleAndTimeZoneDoNotChangeAByte() {
        Path work = workDirectory();
        List<JsonNode> cases = cases(work);
        for (int i = 0; i < cases.size(); i++) {
            JsonNode c = cases.get(i);
            PdfTestSupport.inCulture(PdfTestSupport.CULTURES.get(i % PdfTestSupport.CULTURES.size()),
                    () -> check(work, c));
        }
    }

    @Test
    void marathiBrihadDrawsTheSamePlanetsInTheSameCellsAsEnglish() throws IOException {
        Path work = workDirectory();
        for (String person : List.of("mumbai", "chennai", "kolkata")) {
            Path inputs = work.resolve("inputs");
            List<String> english = PdfTestSupport.drawn(
                    ReportHtml.kundliBrihad(Files.readString(inputs.resolve(person + ".kundli-brihad.en.json"))));
            List<String> marathi = PdfTestSupport.drawn(
                    ReportHtml.kundliBrihad(Files.readString(inputs.resolve(person + ".kundli-brihad.mr.json"))));
            assertTrue(english.size() > 20, person);
            assertEquals(english, marathi, person);
        }
    }

    private static void check(Path work, JsonNode c) {
        String id = c.path("id").asText();
        try {
            String input = Files.readString(work.resolve("inputs").resolve(c.path("input").asText()));
            String html = ReportHtml.render(PdfTestSupport.report(c.path("renderer").asText()),
                    PdfTestSupport.JSON.readTree(input), PdfTestSupport.branding(c.get("branding")));
            byte[] actual = html.getBytes(StandardCharsets.UTF_8);
            byte[] expected = Files.readAllBytes(work.resolve("expected").resolve(id + ".html"));
            if (!html.equals(new String(expected, StandardCharsets.UTF_8))) {
                throw new AssertionError(
                        PdfTestSupport.firstDifference(id, new String(expected, StandardCharsets.UTF_8), html));
            }
            assertArrayEquals(expected, actual, id);
            assertEquals(c.path("sha256").asText(), PdfTestSupport.sha256(actual), id);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
