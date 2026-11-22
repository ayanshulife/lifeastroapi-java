package com.lifeastroapi.pdf;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/** The public API: one method per report, HTML and PDF, blocking and async. */
class ReportApiTest {

    private static final class EchoEngine implements PdfEngine {
        boolean closed;
        volatile PdfOptions options;

        @Override
        public byte[] htmlToPdf(String html, PdfOptions given) {
            options = given;
            if (html.contains("FAIL")) {
                throw new PdfException("cannot print");
            }
            return html.getBytes(StandardCharsets.UTF_8);
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    private static final JsonNode EMPTY = JsonNodeFactory.instance.objectNode();
    private static final Branding BRANDING = Branding.builder().companyName("Acme Astro").build();

    /** KUNDLI_LITE is kundliLite. */
    private static String method(Report report) {
        StringBuilder out = new StringBuilder();
        for (String word : report.name().toLowerCase(Locale.ROOT).split("_")) {
            out.append(out.length() == 0 ? word : Character.toUpperCase(word.charAt(0)) + word.substring(1));
        }
        return out.toString();
    }

    @Test
    void everyNamedMethodRendersItsOwnReport() throws ReflectiveOperationException {
        EchoEngine engine = new EchoEngine();
        try (ReportPdf pdf = ReportPdf.create(engine)) {
            for (Report report : Report.values()) {
                String name = method(report);
                for (Class<?> type : List.of(JsonNode.class, String.class)) {
                    Object data = type == String.class ? "{}" : EMPTY;
                    for (Branding branding : new Branding[] {null, BRANDING}) {
                        Class<?>[] types = branding == null
                                ? new Class<?>[] {type} : new Class<?>[] {type, Branding.class};
                        Object[] args = branding == null ? new Object[] {data} : new Object[] {data, branding};
                        String html = ReportHtml.render(report, EMPTY, branding);
                        assertEquals(html, ReportHtml.class.getMethod(name, types).invoke(null, args), name);
                        if (report == Report.KUNDLI_BRIHAD) {
                            continue; // prints twice: BrihadPdfTest
                        }
                        Method blocking = ReportPdf.class.getMethod(name, types);
                        assertEquals(html, new String((byte[]) blocking.invoke(pdf, args), StandardCharsets.UTF_8), name);
                        Object future = ReportPdfAsync.class.getMethod(name, types).invoke(pdf.async(), args);
                        Object bytes = ((CompletableFuture<?>) future).join();
                        assertEquals(html, new String((byte[]) bytes, StandardCharsets.UTF_8), name + " async");
                    }
                }
            }
        }
        assertFalse(engine.closed, "an engine you passed stays open");
    }

    @Test
    void defaultAndPerCallOptions() {
        EchoEngine engine = new EchoEngine();
        PdfOptions mine = PdfOptions.builder().landscape(true).build();
        PdfOptions other = PdfOptions.builder().format(PaperFormat.A5).build();
        try (ReportPdf pdf = ReportPdf.create(engine, mine)) {
            pdf.numerology(EMPTY);
            assertEquals(mine, engine.options);
            pdf.render(Report.NUMEROLOGY, EMPTY, null, other);
            assertEquals(other, engine.options);
            assertArrayEquals("<p>x</p>".getBytes(StandardCharsets.UTF_8), pdf.htmlToPdf("<p>x</p>"));
            assertEquals(mine, engine.options);
        }
    }

    @Test
    void asyncFailuresCompleteTheFutureExceptionally() {
        try (ReportPdf pdf = ReportPdf.create(new EchoEngine())) {
            CompletionException e = assertThrows(CompletionException.class,
                    () -> pdf.async().htmlToPdf("FAIL").join());
            assertInstanceOf(PdfException.class, e.getCause());
            CompletionException bad = assertThrows(CompletionException.class,
                    () -> pdf.async().numerology("not json").join());
            assertInstanceOf(IllegalArgumentException.class, bad.getCause());
        }
    }

    @Test
    void aFailureDoesNotInterruptTheCallersOwnCallback() throws Exception {
        for (int i = 0; i < 50; i++) {
            CountDownLatch go = new CountDownLatch(1);
            CompletableFuture<byte[]> failed = Background.run(() -> {
                try {
                    go.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                throw new PdfException("cannot print");
            });
            CompletableFuture<Boolean> interrupted = failed.handle((bytes, error) -> Thread.currentThread().isInterrupted());
            go.countDown();
            assertFalse(interrupted.get(10, TimeUnit.SECONDS));
        }
    }

    @Test
    void cancellingAnAsyncCallInterruptsTheEngine() throws Exception {
        CompletableFuture<Void> started = new CompletableFuture<>();
        CompletableFuture<Void> interrupted = new CompletableFuture<>();
        PdfEngine slow = new PdfEngine() {
            @Override
            public byte[] htmlToPdf(String html, PdfOptions options) {
                started.complete(null);
                try {
                    Thread.sleep(30_000);
                } catch (InterruptedException e) {
                    interrupted.complete(null);
                    throw new PdfException("cancelled", e);
                }
                return new byte[0];
            }

            @Override
            public void close() {
            }
        };
        try (ReportPdf pdf = ReportPdf.create(slow)) {
            CompletableFuture<byte[]> future = pdf.async().numerology(EMPTY);
            started.get(10, TimeUnit.SECONDS);
            future.cancel(true);
            interrupted.get(10, TimeUnit.SECONDS);
        }
    }

    @Test
    void refusesWhatIsNotAReport() {
        assertThrows(NullPointerException.class, () -> ReportHtml.numerology((JsonNode) null));
        assertThrows(IllegalArgumentException.class, () -> ReportHtml.numerology("[1]"));
        assertThrows(IllegalArgumentException.class, () -> ReportHtml.numerology("{} {}"));
        assertThrows(IllegalArgumentException.class, () -> ReportHtml.numerology(""));
        assertThrows(IllegalArgumentException.class, () -> ReportHtml.numerology(JsonNodeFactory.instance.nullNode()));
    }

    @Test
    void brandingIsEscapedAndUnsafeValuesAreDropped() {
        String html = ReportHtml.kundliLite(EMPTY, Branding.builder()
                .companyName("<script>alert(1)</script>")
                .logoUrl("file:///etc/passwd")
                .primaryColor("red}body{display:none")
                .watermarkText("\"}</style><b>")
                .build());
        assertFalse(html.contains("<script>"));
        assertFalse(html.contains("file:///etc/passwd"));
        assertFalse(html.contains("display:none}") || html.contains("red}body"));
        assertFalse(html.contains("</style><b>"));
        assertEquals(BRANDING, Branding.builder().companyName("Acme Astro").build());
        assertEquals(BRANDING.hashCode(), Branding.builder().companyName("Acme Astro").build().hashCode());
    }

    @Test
    void theLogoUrlIsEscapedButNotHumanized() {
        String html = ReportHtml.kundliLite(EMPTY,
                Branding.builder().logoUrl("https://cdn.example/a--b->c—d,,e.png?x=1&y=\"2\"").build());
        assertTrue(html.contains("<img src=\"https://cdn.example/a--b-&gt;c—d,,e.png?x=1&amp;y=&quot;2&quot;\""), html);
    }

    @Test
    void theFooterColourFollowsTheRuleOfTheOtherColours() {
        for (String colour : List.of("#9333ea", "rgb(1, 2, 3)", "hsl(1, 2%, 3%)")) {
            String html = ReportHtml.kundliLite(EMPTY, Branding.builder().secondaryColor(colour).build());
            assertTrue(html.contains("--brand-secondary: " + colour + ";"), colour);
            assertTrue(html.contains("color: " + colour + ";\n  }"), colour + " in the page footer");
        }
        for (String colour : List.of("#12345", "#1234567")) { // the footer alone used to take these
            String html = ReportHtml.kundliLite(EMPTY, Branding.builder().secondaryColor(colour).build());
            assertFalse(html.contains(colour), colour);
            assertTrue(html.contains("color: #666666;\n  }"), colour);
        }
    }

    @Test
    void theStylesheetsShipWithoutMaintainerComments() {
        for (Report report : Report.values()) {
            String html = ReportHtml.render(report, EMPTY, null);
            String css = html.substring(html.indexOf("<style>"), html.indexOf("</style>"));
            assertFalse(css.contains("/*") || css.contains("*/"), report.name());
        }
    }

    @Test
    void numerologyShowsTheNameTheEndpointSends() {
        String html = ReportHtml.numerology("{\"name\":\"Asha Rao\",\"driver\":5}");
        assertTrue(html.contains("<div class=\"subject\">Asha Rao</div>"));
    }

    @Test
    void aLocaleEveryObjectHasIsEnglish() {
        for (Report report : Report.values()) {
            String key = report == Report.HOROSCOPE ? "language" : "Locale";
            String english = ReportHtml.render(report, "{\"" + key + "\":\"en\"}", null);
            assertTrue(english.contains("<html lang=\"en\">"), report.name());
            for (String name : List.of("toString", "constructor", "__proto__", "valueOf", "hasOwnProperty")) {
                ObjectNode data = JsonNodeFactory.instance.objectNode().put(key, name);
                assertEquals(english, ReportHtml.render(report, data, null), report + " in " + name);
                assertEquals(name, data.path(key).asText(), "the caller's report is not changed");
            }
        }
    }

    @Test
    void aValueNamedLikeAnObjectPropertyIsPlainText() {
        for (String json : List.of(
                "{\"CurrentStatus\":{\"status\":\"constructor\"}}",
                "{\"Locale\":\"te\",\"HasDosha\":true,\"Status\":\"constructor\"}",
                "{\"Ashtakoota\":{\"Verdict\":\"toString\"}}",
                "{\"Ascendant\":{\"sign\":\"constructor\"},\"Remedies\":[{\"Category\":\"valueOf\"}]}")) {
            for (Report report : Report.values()) {
                String html = ReportHtml.render(report, json, null);
                assertFalse(html.contains("[native code]") || html.contains("NaN"), report + " " + json);
            }
        }
    }

    @Test
    void aTimestampWithoutAZoneIsUtcInEveryZone() {
        for (PdfTestSupport.Culture culture : PdfTestSupport.CULTURES) {
            PdfTestSupport.inCulture(culture, () -> {
                for (String separator : List.of("T", "t", " ")) {
                    for (Report report : Report.values()) {
                        if (report == Report.HOROSCOPE) {
                            continue; // prints no timestamp
                        }
                        String html = ReportHtml.render(report,
                                "{\"GeneratedAt\":\"2027-01-15" + separator + "23:30:00.5\"}", null);
                        assertTrue(html.contains("2027-01-15 23:30 UTC"), report + separator + " in " + culture.zone());
                    }
                    String html = ReportHtml.varshaphal("{\"SolarReturnISO\":\"2027-03-28" + separator + "02:30\"}");
                    assertTrue(html.contains("2027-03-28 02:30 UTC"), separator + culture.zone());
                }
            });
        }
    }

    @Test
    void thePrintGeometryIsA4WithTheTemplatesMargins() {
        assertEquals(new PrintGeometry(points(210), points(297), points(18), points(15), points(22), points(15)),
                ReportHtml.A4_PRINT);
        assertTrue(ReportHtml.numerology(EMPTY).contains("@page { size: A4; margin: 18mm 15mm 22mm 15mm; }"));
    }

    private static int points(int millimetres) {
        return (int) Math.round(millimetres * 72 / 25.4);
    }

    /** The HTML renderers are pure: nothing they are made of can reach a browser, process, file or network. */
    @Test
    void theHtmlRenderersHaveNoIo() throws Exception {
        Path sources = PdfTestSupport.repositoryRoot().resolve("lifeastroapi-java/src/main/java/com/lifeastroapi/pdf");
        int checked = 0;
        try (var files = Files.list(sources)) {
            for (Path file : files.toList()) {
                String name = file.getFileName().toString();
                String source = Files.readString(file);
                boolean html = source.startsWith("// Generated by tool/pdf-generate.mjs")
                        || List.of("Js.java", "ReportHtml.java", "Report.java", "ReportData.java").contains(name);
                if (!html) {
                    continue;
                }
                checked++;
                for (String banned : List.of("PrintCss.", "java.io", "java.net", "java.nio", "ProcessBuilder", "Runtime.get",
                        "System.getenv", "ChromePdfEngine.", "DevTools.")) {
                    assertFalse(source.contains(banned), name + " uses " + banned);
                }
            }
        }
        assertEquals(20, checked);
    }
}
