package com.lifeastroapi.pdf;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The Gotenberg engine sends the right form, against a stub server (no Docker needed). */
class GotenbergPdfEngineTest {

    private static final byte[] PDF = {'%', 'P', 'D', 'F', '-', (byte) 0xE2, 0, (byte) 0xFF};

    private final CountDownLatch release = new CountDownLatch(1);
    private final CountDownLatch slowArrived = new CountDownLatch(1);
    private final ExecutorService threads = Executors.newCachedThreadPool();
    private final Map<String, String> fields = new LinkedHashMap<>();
    private final Map<String, String> files = new LinkedHashMap<>();
    private volatile String authorization;
    private volatile String contentType;
    private HttpServer server;
    private String base;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(threads);
        server.createContext("/gotenberg/forms/chromium/convert/html", exchange -> {
            contentType = exchange.getRequestHeaders().getFirst("Content-Type");
            authorization = exchange.getRequestHeaders().getFirst("Authorization");
            parse(contentType.substring(contentType.indexOf("boundary=") + 9),
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(200, PDF.length);
            exchange.getResponseBody().write(PDF);
            exchange.close();
        });
        server.createContext("/slow/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            slowArrived.countDown();
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        release.countDown();
        server.stop(0);
        threads.shutdownNow();
    }

    private void parse(String boundary, String body) {
        Pattern part = Pattern.compile("name=\"([^\"]+)\"(?:; filename=\"([^\"]+)\")?");
        for (String chunk : body.split(Pattern.quote("--" + boundary))) {
            int split = chunk.indexOf("\r\n\r\n");
            if (split < 0) {
                continue;
            }
            String value = chunk.substring(split + 4, chunk.length() - 2);
            Matcher m = part.matcher(chunk.substring(0, split));
            if (m.find()) {
                if (m.group(2) != null) {
                    assertEquals("files", m.group(1));
                    files.put(m.group(2), value);
                } else {
                    fields.put(m.group(1), value);
                }
            }
        }
    }

    @Test
    void sendsTheHtmlAndThePageGeometry() {
        try (GotenbergPdfEngine engine = GotenbergPdfEngine.builder(base + "/gotenberg/")
                .header("Authorization", "Basic dXNlcjpwYXNz").build()) {
            byte[] pdf = engine.htmlToPdf("<p>नमस्ते</p>", PdfOptions.builder()
                    .format(PaperFormat.LETTER).landscape(true)
                    .margin(new PdfMargin("25.4mm", null, null, "1in")).build());
            assertArrayEquals(PDF, pdf);
        }
        assertEquals(Map.of(
                "paperWidth", "11", "paperHeight", "8.5",
                "marginTop", "1", "marginBottom", "0", "marginLeft", "1", "marginRight", "0",
                "preferCssPageSize", "true", "printBackground", "true"),
                without(fields, "landscape", "scale"));
        assertEquals("false", fields.get("landscape"));
        assertEquals("1", fields.get("scale"));
        assertEquals(Map.of("index.html", "<p>नमस्ते</p>\n<style>@page { margin-top: 25.4mm !important; "
                + "margin-left: 1in !important; size: 11in 8.5in !important; }\n</style>"), files);
        assertEquals("Basic dXNlcjpwYXNz", authorization);
        assertTrue(contentType.startsWith("multipart/form-data; boundary="));
    }

    private static Map<String, String> without(Map<String, String> map, String... keys) {
        Map<String, String> out = new LinkedHashMap<>(map);
        for (String key : keys) {
            out.remove(key);
        }
        return out;
    }

    @Test
    void sendsTheRunningHeaderAndFooterAsDocuments() {
        try (GotenbergPdfEngine engine = GotenbergPdfEngine.create(base + "/gotenberg")) {
            engine.htmlToPdf("<p>x</p>", PdfOptions.builder().displayHeaderFooter(true)
                    .headerTemplate("<b>H</b>").footerTemplate("<i>F</i>")
                    .margin(new PdfMargin("26mm", null, "16mm", null)).build());
        }
        assertEquals("false", fields.get("preferCssPageSize"));
        assertEquals(List.of("index.html", "header.html", "footer.html"), List.copyOf(files.keySet()));
        assertTrue(files.get("header.html").contains("<body style=\"margin:0\"><b>H</b></body>"));
        assertTrue(files.get("footer.html").contains("<body style=\"margin:0\"><i>F</i></body>"));
        assertTrue(files.get("index.html").contains("margin-top: 26mm !important;"));
        assertTrue(files.get("index.html").contains("@bottom-center { content: none !important; }"));
    }

    @Test
    void printBackgroundFalseAndDefaultsReachTheDocument() {
        try (GotenbergPdfEngine engine = GotenbergPdfEngine.create(base + "/gotenberg")) {
            engine.htmlToPdf("<p>x</p>");
            assertEquals("<p>x</p>", files.get("index.html"), "all-default options leave the HTML untouched");
            engine.htmlToPdf("<p>x</p>", PdfOptions.builder().printBackground(false).build());
            assertTrue(files.get("index.html").contains("print-color-adjust: economy !important"));
            assertTrue(files.get("index.html").contains("background: transparent !important"));
            assertEquals("false", fields.get("printBackground"));
        }
    }

    @Test
    void numbersAreWrittenTheSameInEveryCulture() {
        for (PdfTestSupport.Culture culture : PdfTestSupport.CULTURES) {
            PdfTestSupport.inCulture(culture, () -> {
                try (GotenbergPdfEngine engine = GotenbergPdfEngine.create(base + "/gotenberg")) {
                    engine.htmlToPdf("<p>x</p>");
                }
                assertEquals("8.2677", fields.get("paperWidth"), culture.languageTag());
            });
        }
    }

    @Test
    void anErrorStatusThrows() {
        try (GotenbergPdfEngine engine = GotenbergPdfEngine.create(base + "/missing/")) {
            PdfException e = assertThrows(PdfException.class, () -> engine.htmlToPdf("<p>x</p>"));
            assertTrue(e.getMessage().startsWith("Gotenberg returned 404"), e.getMessage());
        }
    }

    @Test
    void aSlowServiceTimesOut() {
        try (GotenbergPdfEngine engine = GotenbergPdfEngine.create(base + "/slow")) {
            PdfOptions options = PdfOptions.builder().timeout(Duration.ofMillis(150)).build();
            PdfException e = assertThrows(PdfException.class, () -> engine.htmlToPdf("<p>x</p>", options));
            assertFalse(e.getMessage().isEmpty());
        }
    }

    @Test
    void cancellingTheFutureStopsWaiting() throws Exception {
        try (GotenbergPdfEngine engine = GotenbergPdfEngine.create(base + "/slow")) {
            CompletableFuture<Thread> worker = new CompletableFuture<>();
            CompletableFuture<Boolean> interrupted = new CompletableFuture<>();
            CompletableFuture<byte[]> pdf = Background.run(() -> {
                worker.complete(Thread.currentThread());
                try {
                    return engine.htmlToPdf("<p>x</p>");
                } finally {
                    interrupted.complete(Thread.currentThread().isInterrupted());
                }
            });
            assertTrue(slowArrived.await(20, TimeUnit.SECONDS));
            pdf.cancel(true);
            assertTrue(interrupted.get(10, TimeUnit.SECONDS));
        }
    }

    @Test
    void closingWhileACallRunsLetsItSettle() throws Exception {
        GotenbergPdfEngine engine = GotenbergPdfEngine.create(base + "/slow");
        CompletableFuture<byte[]> pdf = engine.htmlToPdfAsync("<p>x</p>", null);
        assertTrue(slowArrived.await(20, TimeUnit.SECONDS));
        engine.close();
        release.countDown(); // the service drops the connection
        ExecutionException e = assertThrows(ExecutionException.class, () -> pdf.get(20, TimeUnit.SECONDS));
        assertTrue(e.getCause() instanceof PdfException, String.valueOf(e.getCause()));
    }

    @Test
    void refusesWhatIsNotAnHttpUrlAndCallsAfterClose() {
        assertThrows(IllegalArgumentException.class, () -> GotenbergPdfEngine.create("file:///tmp/x"));
        GotenbergPdfEngine engine = GotenbergPdfEngine.create(base);
        engine.close();
        assertThrows(PdfException.class, () -> engine.htmlToPdf("<p>x</p>"));
    }
}
