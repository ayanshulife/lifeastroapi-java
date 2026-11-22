package com.lifeastroapi.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/**
 * HTML to PDF with a real headless browser. Skipped when no Chrome, Chromium or Edge is installed
 * (set LIFEASTRO_CHROME or CHROME_PATH to point at one).
 */
@Timeout(180)
class ChromePdfEngineTest {

    private static final String SKIP =
            "No Chrome, Chromium or Microsoft Edge found (set LIFEASTRO_CHROME): browser tests are skipped";

    private static ChromePdfEngine engine;

    @TempDir
    Path temp;

    @BeforeAll
    static void launch() {
        assumeTrue(ChromePdfEngine.findExecutable().isPresent(), SKIP);
        engine = ChromePdfEngine.create().start();
    }

    @AfterAll
    static void close() {
        if (engine != null) {
            engine.close();
        }
    }

    private static String page(String body) {
        return "<!doctype html><html><head><meta charset=\"utf-8\"></head><body>" + body + "</body></html>";
    }

    private void assertValidPdf(byte[] pdf) throws Exception {
        assertTrue(PdfTestSupport.latin1(pdf).startsWith("%PDF-"));
        for (String dir : System.getenv().getOrDefault("PATH", "").split(":")) {
            Path qpdf = Path.of(dir, "qpdf");
            if (!dir.isEmpty() && Files.isExecutable(qpdf)) {
                Path file = Files.write(Files.createTempFile(temp, "check", ".pdf"), pdf);
                Process check = new ProcessBuilder(qpdf.toString(), "--check", file.toString())
                        .redirectErrorStream(true).start();
                String output = new String(check.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                assertEquals(0, check.waitFor(), output);
                return;
            }
        }
    }

    private static int pageTargets(ChromePdfEngine of) throws Exception {
        JsonNode targets = of.runningBrowser().orElseThrow().tools()
                .send("Target.getTargets", Map.of(), null).get(20, TimeUnit.SECONDS);
        int pages = 0;
        for (JsonNode target : targets.path("targetInfos")) {
            if ("page".equals(target.path("type").asText())) {
                pages++;
            }
        }
        return pages;
    }

    private static void awaitPageTargets(int expected) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (pageTargets(engine) != expected && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }
        assertEquals(expected, pageTargets(engine), "every print closes its tab");
    }

    @Test
    void aReportPrintsToAValidPdf() throws Exception {
        try (ReportPdf pdf = ReportPdf.create(engine)) {
            byte[] bytes = pdf.kundliLite(PdfTestSupport.example(Report.KUNDLI_LITE, "hi"),
                    Branding.builder().companyName("Acme Astro").build());
            assertValidPdf(bytes);
            assertTrue(PdfFile.parse(bytes).pages().size() >= 2, "cover and body");
        }
    }

    @Test
    void honoursPaperSizeMarginsAndLandscape() {
        byte[] pdf = engine.htmlToPdf(page("<p>x</p>"), PdfOptions.builder()
                .format(PaperFormat.LETTER).landscape(true).margin(PdfMargin.all("10mm")).build());
        assertTrue(PdfTestSupport.latin1(pdf).contains("/MediaBox [0 0 792 612]"));
    }

    @Test
    void linkAnnotationsGiveThePageOfEachMarkerAndBookmarksCanBeAdded() throws Exception {
        StringBuilder body = new StringBuilder();
        List<String> titles = List.of("पहला", "Second", "తెలుగు");
        for (int i = 0; i < titles.size(); i++) {
            body.append("<section style=\"page-break-before:always\"><h1>").append(titles.get(i)).append("</h1><a href=\"")
                    .append(BrihadPdf.MARKER_URL).append(i).append("\">⟦T").append(i).append("⟧</a></section>");
        }
        byte[] pdf = engine.htmlToPdf(page(body.toString()));
        assertEquals(Map.of(0, 1, 1, 2, 2, 3), PdfFile.parse(pdf).numberedLinkPages(BrihadPdf.MARKER_URL));

        byte[] outlined = PdfOutline.add(pdf, List.of(
                new PdfOutline.Item("भाग 1: जन्म", 1, 1),
                new PdfOutline.Item("Planets (D1)", 2, 2),
                new PdfOutline.Item("తెలుగు", 9, 1)));
        assertEquals(3, PdfFile.parse(outlined).pages().size());
        assertTrue(PdfTestSupport.latin1(outlined).contains("/PageMode /UseOutlines"));
        assertValidPdf(outlined);
    }

    @Test
    void brihadHasTheRealPageOfEverySectionAndBookmarks() throws Exception {
        for (String locale : List.of("hi", "ml")) { // Malayalam: every bookmark letter has a CR byte
            checkBrihad(locale);
        }
    }

    private void checkBrihad(String locale) throws Exception {
        List<String> printed = new ArrayList<>();
        List<PdfOptions> used = new ArrayList<>();
        PdfEngine recording = new PdfEngine() {
            @Override
            public byte[] htmlToPdf(String html, PdfOptions options) {
                printed.add(html);
                used.add(options);
                return engine.htmlToPdf(html, options);
            }

            @Override
            public void close() {
            }
        };
        byte[] pdf;
        try (ReportPdf renderer = ReportPdf.create(recording)) {
            pdf = renderer.kundliBrihad(PdfTestSupport.example(Report.KUNDLI_BRIHAD, locale));
        }
        assertValidPdf(pdf);
        String text = PdfTestSupport.latin1(pdf);
        assertTrue(text.contains("/Type /Outlines"));
        assertFalse(text.contains(BrihadPdf.MARKER_URL), "the marker links are only in the first print");

        assertFalse(printed.get(1).contains("⟦T"), "no locator token in the final print");

        // Print the final document once more with its blanked markers linked: they must be on the pages the TOC names.
        byte[] check = engine.htmlToPdf(
                PdfTestSupport.linkLastTocRow(PdfTestSupport.linkBlankMarkers(printed.get(1))), used.get(1));
        Map<Integer, Integer> actual = PdfFile.parse(check).numberedLinkPages(BrihadPdf.MARKER_URL);
        List<Integer> inToc = PdfTestSupport.tocPages(printed.get(1));
        assertTrue(inToc.size() > 5);
        for (int i = 0; i < inToc.size(); i++) {
            assertEquals(actual.get(i), inToc.get(i), "TOC row " + i);
        }
        assertEquals(inToc.size() + 1, actual.size());
        assertEquals(actual.get(PdfTestSupport.LAST_TOC_ROW) + 1, actual.get(0),
                "Part 1 starts on the page after the table of contents");
        assertEquals(PdfFile.parse(check).pages().size(), PdfFile.parse(pdf).pages().size());

        // The markers take no height: the contents add their own pages and move nothing (cover, contents, Part 1).
        byte[] plain = engine.htmlToPdf(
                ReportHtml.kundliBrihad(PdfTestSupport.example(Report.KUNDLI_BRIHAD, locale)), used.get(1));
        int contentsPages = actual.get(PdfTestSupport.LAST_TOC_ROW) - 1;
        assertEquals(PdfFile.parse(plain).pages().size() + contentsPages, PdfFile.parse(pdf).pages().size(),
                locale + ": with contents = plain print + contents pages");
        for (String content : PdfTestSupport.pageContents(pdf)) {
            double[] box = PdfTestSupport.pageBox(content);
            if (box != null) {
                assertEquals(3.125, box[0], 0.001, locale + ": printed at 100%");
            }
        }

        List<String> titles = new ArrayList<>();
        Object tagged = BrihadSections.tagBrihadSectionsForToc(
                ReportHtml.kundliBrihad(PdfTestSupport.example(Report.KUNDLI_BRIHAD, locale)));
        for (Object title : Js.iter(Js.get(tagged, "titles"))) {
            titles.add(Js.s(title));
        }
        assertEquals(titles, PdfTestSupport.bookmarkTitles(pdf), locale + " bookmarks read back");
        assertEquals(PdfFile.parse(check).info(), PdfFile.parse(pdf).info(), "the trailer keeps /Info");
        assertTrue(PdfFile.parse(pdf).info() > 0);

        Optional<String> outlines = PdfTestSupport.pdfTool(pdf, "qpdf", "--json=2", "--json-key=outlines", "FILE");
        if (outlines.isPresent()) {
            assertEquals(titles, PdfTestSupport.qpdfBookmarkTitles(outlines.get()), locale + " bookmarks in qpdf");
        }
        Optional<String> info = PdfTestSupport.pdfTool(pdf, "pdfinfo", "FILE");
        if (info.isPresent()) {
            assertTrue(info.get().lines().anyMatch(line -> line.startsWith("Title:") && line.length() > 18),
                    "pdfinfo shows the title: " + info.get());
        }
        Optional<String> words = PdfTestSupport.pdfTool(pdf, "pdftotext", "FILE", "-");
        if (words.isPresent()) {
            assertFalse(words.get().contains("⟦"), "no locator token in the PDF's text");
        }
    }

    private static final String PAGE_CSS = "<style>@page { size: A4; margin: 10mm; }"
            + " html { -webkit-print-color-adjust: exact; print-color-adjust: exact; }</style>";
    private static final String BRAND_FILL = ".4196 .1294 .6588 rg"; // #6b21a8
    private static final double MM = 72 / 25.4;

    /** Millimetres in the units of a page's content offset (300 per inch). */
    private static double dots(double millimetres) {
        return millimetres * 300 / 25.4;
    }

    @Test
    void aMarginTheCallerSetsWinsOverThePagesCss() {
        String html = page(PAGE_CSS + "<p style=\"margin:0\">x</p>");
        double[] own = PdfTestSupport.pageBox(PdfTestSupport.pageContents(engine.htmlToPdf(html)).get(0));
        assertEquals(dots(10), own[1], 6, "the page's own left margin");
        assertEquals(dots(10), own[2], 6, "the page's own top margin");
        byte[] pdf = engine.htmlToPdf(html, PdfOptions.builder().margin(new PdfMargin("40mm", null, null, "0")).build());
        double[] set = PdfTestSupport.pageBox(PdfTestSupport.pageContents(pdf).get(0));
        assertEquals(0, set[1], 6, "left 0");
        assertEquals(dots(40), set[2], 6, "top 40mm");
    }

    @Test
    void formatAndLandscapeSetAReportsPaperUnlessTheCssSizeIsAskedFor() {
        String html = ReportHtml.kundliLite(PdfTestSupport.example(Report.KUNDLI_LITE, "en"));
        assertPaper(210, 297, engine.htmlToPdf(html));
        assertPaper(297, 210, engine.htmlToPdf(html, PdfOptions.builder().landscape(true).build()));
        assertPaper(148, 210, engine.htmlToPdf(html, PdfOptions.builder().format(PaperFormat.A5).build()));
        assertPaper(210, 148,
                engine.htmlToPdf(html, PdfOptions.builder().format(PaperFormat.A5).landscape(true).build()));
        assertPaper(215.9, 279.4, engine.htmlToPdf(html, PdfOptions.builder().format(PaperFormat.LETTER).build()));
        assertPaper(210, 297,
                engine.htmlToPdf(html, PdfOptions.builder().format(PaperFormat.A5).preferCssPageSize(true).build()));
    }

    private static void assertPaper(double widthMm, double heightMm, byte[] pdf) {
        double[] box = PdfTestSupport.mediaBox(pdf);
        assertEquals(widthMm * MM, box[0], 2, "width");
        assertEquals(heightMm * MM, box[1], 2, "height");
    }

    @Test
    void printBackgroundFalseWinsOverExactColours() {
        String html = page(PAGE_CSS + "<table><tr><th style=\"background:#6b21a8;color:#fff\">x</th></tr></table>");
        assertTrue(String.join("", PdfTestSupport.pageContents(engine.htmlToPdf(html))).contains(BRAND_FILL));
        String plain = String.join("", PdfTestSupport.pageContents(
                engine.htmlToPdf(html, PdfOptions.builder().printBackground(false).build())));
        assertFalse(plain.contains(BRAND_FILL), "no background");
        assertTrue(plain.contains(".102 .102 .102 rg") || plain.contains(".10196"), "dark ink for the white text");
    }

    @Test
    void withoutBackgroundsNoFillIsPaintedWhiteOverTheWatermark() {
        String html = page(PAGE_CSS + "<div style=\"position:fixed;z-index:-1;font-size:80pt;color:#ddd\">SAMPLE</div>"
                + "<div style=\"background:rgba(11,92,173,.06);box-shadow:0 1px 3px #999;padding:20mm\">x</div>");
        String printed = String.join("", PdfTestSupport.pageContents(
                engine.htmlToPdf(html, PdfOptions.builder().printBackground(false).build())));
        assertTrue(printed.contains(" Tj"), "the page printed");
        assertFalse(printed.contains("1 1 1 rg"), "a fill painted white hides the watermark");
    }

    @Test
    void aCallersFooterReplacesTheReportsFooterLine() {
        String html = page("<style>@page { size: A4; margin: 20mm; @bottom-center { content: \"OWN LINE\"; } }</style>");
        assertTrue(String.join("", PdfTestSupport.pageContents(engine.htmlToPdf(html))).contains(" Tj"));
        byte[] pdf = engine.htmlToPdf(html,
                PdfOptions.builder().displayHeaderFooter(true).footerTemplate("<span></span>").build());
        assertFalse(String.join("", PdfTestSupport.pageContents(pdf)).contains(" Tj"), "no second footer line");
    }

    @Test
    void aWatermarkIsBehindTheContentOfEveryBrihadPageAndMovesNothing() {
        ObjectNode data = PdfTestSupport.example(Report.KUNDLI_BRIHAD, "en");
        Branding sample = Branding.builder().watermarkText("SAMPLE").build();
        PdfOptions options = BrihadPdf.options(ReportData.of(data), sample, PdfOptions.defaults());
        List<String> plain = PdfTestSupport.pageContents(engine.htmlToPdf(ReportHtml.kundliBrihad(data), options));
        List<String> marked = PdfTestSupport.pageContents(engine.htmlToPdf(ReportHtml.kundliBrihad(data, sample), options));
        assertEquals(plain.size(), marked.size(), "the page count");
        for (int i = 0; i < marked.size(); i++) {
            int mark = marked.get(i).indexOf(" 106.6"); // the font of an 80pt watermark, in CSS pixels
            assertTrue(mark >= 0, "no watermark on content stream " + i);
            assertFalse(marked.get(i).substring(0, mark).contains(" Tj"), "content before the watermark, stream " + i);
        }
    }

    @Test
    void manyThreadsShareOneBrowser() throws Exception {
        List<CompletableFuture<byte[]>> prints = new ArrayList<>();
        for (int n = 1; n <= 12; n++) {
            StringBuilder body = new StringBuilder();
            for (int p = 0; p < n; p++) {
                body.append("<div style=\"page-break-after:").append(p < n - 1 ? "always" : "auto").append("\">x</div>");
            }
            prints.add(engine.htmlToPdfAsync(page(body.toString()), null));
        }
        for (int n = 1; n <= prints.size(); n++) {
            assertEquals(n, PdfFile.parse(prints.get(n - 1).get(60, TimeUnit.SECONDS)).pages().size(), "each its own PDF");
        }
        awaitPageTargets(1);
    }

    @Test
    void aPageThatNeverLoadsTimesOutAndACancelledPrintClosesItsTab() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch requested = new CountDownLatch(2);
        ExecutorService threads = Executors.newCachedThreadPool();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(threads);
        server.createContext("/", exchange -> {
            requested.countDown();
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        });
        server.start();
        try {
            String image = "<img src=\"http://127.0.0.1:" + server.getAddress().getPort() + "/never.png";
            PdfOptions quick = PdfOptions.builder().timeout(Duration.ofSeconds(1)).build();
            PdfException timeout = assertThrows(PdfException.class, () -> engine.htmlToPdf(page(image + "?1\">"), quick));
            assertTrue(timeout.getMessage().startsWith("Timed out"), timeout.getMessage());

            CompletableFuture<byte[]> cancelled = engine.htmlToPdfAsync(page(image + "?2\">"), null);
            assertTrue(requested.await(20, TimeUnit.SECONDS));
            cancelled.cancel(true);
            awaitPageTargets(1);
            assertValidPdf(engine.htmlToPdf(page("<p>still works</p>")));
        } finally {
            release.countDown();
            server.stop(0);
            threads.shutdownNow();
        }
    }

    @Test
    void aPrintThatTakesTooLongTimesOut() throws Exception {
        String heavy = page("<div>" + "<p>word word word word word word</p>".repeat(40_000) + "</div>");
        PdfOptions quick = PdfOptions.builder().printTimeout(Duration.ofMillis(50)).build();
        PdfException e = assertThrows(PdfException.class, () -> engine.htmlToPdf(heavy, quick));
        assertTrue(e.getMessage().startsWith("Timed out"), e.getMessage());
        awaitPageTargets(1);
    }

    @Test
    void aScriptThatNeverEndsDoesNotHangTheCaller() throws Exception {
        PdfOptions quick = PdfOptions.builder().timeout(Duration.ofSeconds(1)).build();
        assertThrows(PdfException.class, () -> engine.htmlToPdf(page("<script>for (;;) {}</script>"), quick));
        assertValidPdf(engine.htmlToPdf(page("<p>still works</p>")));
        awaitPageTargets(1);
    }

    @Test
    void loneSurrogatesAndLargeDocumentsPrint() throws Exception {
        String lone = String.valueOf((char) 0xD83D);
        String large = "<p hidden>" + "नमस्ते ".repeat(400_000) + "</p><p>" + lone + "</p>";
        assertValidPdf(engine.htmlToPdf(page(large)));
    }

    @Test
    void restartsAfterACrashAndLeavesNothingBehindWhenClosed() throws Exception {
        ChromePdfEngine own = ChromePdfEngine.create().start();
        Browser first = own.runningBrowser().orElseThrow();
        ProcessHandle process = ProcessHandle.of(first.pid()).orElseThrow();
        process.destroyForcibly(); // only the browser this test started
        process.onExit().get(20, TimeUnit.SECONDS);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (first.isOpen() && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }
        assertValidPdf(own.htmlToPdf(page("<p>again</p>")));

        Browser second = own.runningBrowser().orElseThrow();
        assertTrue(second != first, "a new browser");
        ProcessHandle running = ProcessHandle.of(second.pid()).orElseThrow();
        own.close();
        own.close(); // twice is fine
        assertFalse(running.isAlive(), "the browser stopped");
        assertFalse(Files.exists(first.directory()), "the crashed browser's profile is deleted");
        assertFalse(Files.exists(second.directory()), "the profile is deleted");
        assertThrows(PdfException.class, () -> own.htmlToPdf(page("<p>x</p>")));
    }

    @Test
    void aBrowserThatHangsIsReplaced() throws Exception {
        Path kill = Path.of("/bin/kill");
        assumeTrue(Files.isExecutable(kill), "needs /bin/kill to pause the test's own browser");
        try (ChromePdfEngine own = ChromePdfEngine.create().start()) {
            Browser hung = own.runningBrowser().orElseThrow();
            // Paused, only the process this test started: the connection stays open and silent.
            assertEquals(0, new ProcessBuilder(kill.toString(), "-STOP", Long.toString(hung.pid())).start().waitFor());
            PdfOptions quick = PdfOptions.builder().timeout(Duration.ofSeconds(1)).build();
            assertThrows(PdfException.class, () -> own.htmlToPdf(page("<p>x</p>"), quick));
            assertFalse(hung.isOpen(), "the silent browser was stopped");
            assertValidPdf(own.htmlToPdf(page("<p>replaced</p>")));
        }
    }

    @Test
    void connectsToARunningBrowserAndLeavesItRunning() throws Exception {
        Browser running = engine.runningBrowser().orElseThrow();
        List<String> port = Files.readAllLines(running.directory().resolve("profile").resolve("DevToolsActivePort"));
        try (ChromePdfEngine attached = ChromePdfEngine.connect("ws://127.0.0.1:" + port.get(0) + port.get(1))) {
            assertValidPdf(attached.htmlToPdf(page("<p>attached</p>")));
        }
        assertTrue(running.isOpen());
        assertValidPdf(engine.htmlToPdf(page("<p>still running</p>")));
    }
}
