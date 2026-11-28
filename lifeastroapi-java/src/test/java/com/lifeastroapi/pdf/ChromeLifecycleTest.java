package com.lifeastroapi.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Closing the engine and losing the browser while blocking and async prints run. Every call settles
 * with a PDF or a {@link PdfException}, nothing reaches a thread's uncaught-exception handler, and no
 * browser process or profile is left.
 */
@Timeout(300)
class ChromeLifecycleTest {

    private static final String HEAVY = "<!doctype html><html><body>"
            + "<p>word word word word word word word word</p>".repeat(6000) + "</body></html>";
    private static final String LIGHT = "<!doctype html><html><body><p>x</p></body></html>";
    private static final String ENDLESS = "<!doctype html><html><body><script>for (;;) {}</script></body></html>";
    private static final String PROFILE = "--user-data-dir=";

    private final List<String> uncaught = new CopyOnWriteArrayList<>();
    private final Set<ProcessHandle> started = ConcurrentHashMap.newKeySet();
    private final Set<Path> profiles = ConcurrentHashMap.newKeySet();
    private Thread.UncaughtExceptionHandler handlerBefore;
    private ScheduledExecutorService sampler;
    private volatile ChromePdfEngine watched;

    @BeforeEach
    void watch() {
        assumeTrue(ChromePdfEngine.findExecutable().isPresent(),
                "No Chrome, Chromium or Microsoft Edge found (set LIFEASTRO_CHROME): browser tests are skipped");
        handlerBefore = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> uncaught.add(thread.getName() + ": " + error));
        Set<ProcessHandle> before = ProcessHandle.current().descendants().collect(Collectors.toSet());
        sampler = Executors.newSingleThreadScheduledExecutor();
        sampler.scheduleWithFixedDelay(() -> sample(before), 0, 25, TimeUnit.MILLISECONDS);
    }

    /** Every process this JVM started during the test, also those that lose their parent later. */
    private void sample(Set<ProcessHandle> before) {
        try {
            for (ProcessHandle process : ProcessHandle.current().descendants().toList()) {
                if (before.contains(process) || !started.add(process)) {
                    continue;
                }
                for (String arg : process.info().arguments().orElse(new String[0])) {
                    if (arg.startsWith(PROFILE)) {
                        profiles.add(Path.of(arg.substring(PROFILE.length())));
                    }
                }
            }
            ChromePdfEngine engine = watched;
            if (engine != null) {
                engine.runningBrowser().ifPresent(browser -> profiles.add(browser.directory()));
            }
        } catch (RuntimeException e) {
            // A process that went away while it was looked at: the next sample has the rest.
        }
    }

    @AfterEach
    void unwatch() {
        if (sampler != null) {
            sampler.shutdownNow();
            Thread.setDefaultUncaughtExceptionHandler(handlerBefore);
        }
    }

    private ChromePdfEngine engine() {
        watched = ChromePdfEngine.builder().maxConcurrency(3).build();
        return watched;
    }

    private static final class Calls {
        final List<CompletableFuture<byte[]>> all = new ArrayList<>();

        void async(CompletableFuture<byte[]> future) {
            all.add(future);
        }

        void blocking(Callable<byte[]> call) {
            CompletableFuture<byte[]> outcome = new CompletableFuture<>();
            all.add(outcome);
            new Thread(() -> {
                try {
                    outcome.complete(call.call());
                } catch (Throwable e) {
                    outcome.completeExceptionally(e);
                }
            }, "caller-" + all.size()).start();
        }

        /** Returns what did not settle as a PDF or a PdfException. */
        List<String> wrong() {
            List<String> out = new ArrayList<>();
            for (int i = 0; i < all.size(); i++) {
                try {
                    byte[] pdf = all.get(i).get(30, TimeUnit.SECONDS);
                    if (!PdfTestSupport.latin1(pdf).startsWith("%PDF-")) {
                        out.add(i + ": not a PDF");
                    }
                } catch (Exception e) {
                    Throwable cause = e.getCause() != null ? e.getCause() : e;
                    if (cause instanceof CompletionException && cause.getCause() != null) {
                        cause = cause.getCause();
                    }
                    if (!(cause instanceof PdfException)) {
                        out.add(i + ": " + cause);
                    }
                }
            }
            return out;
        }
    }

    private static Calls mixedCalls(ChromePdfEngine engine) {
        Calls calls = new Calls();
        ReportPdf reports = ReportPdf.create(engine);
        String brihad = PdfTestSupport.example(Report.KUNDLI_BRIHAD, "hi").toString();
        calls.async(reports.async().kundliBrihad(brihad));
        calls.blocking(() -> reports.kundliBrihad(brihad));
        for (int i = 0; i < 4; i++) {
            String html = i % 2 == 0 ? HEAVY : LIGHT;
            calls.async(engine.htmlToPdfAsync(html, null));
            calls.blocking(() -> engine.htmlToPdf(html, null));
            calls.async(reports.async().htmlToPdf(html));
        }
        return calls;
    }

    private void assertNothingLeft(List<String> wrong) throws InterruptedException {
        assertEquals(List.of(), wrong, "every call settles with a PDF or a PdfException");
        assertTrue(!started.isEmpty() && !profiles.isEmpty(), "the test saw the browsers it checks on");
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (System.nanoTime() < deadline
                && (started.stream().anyMatch(ProcessHandle::isAlive) || profiles.stream().anyMatch(Files::exists))) {
            Thread.sleep(100);
        }
        assertEquals(List.of(), started.stream().filter(ProcessHandle::isAlive)
                .map(p -> p.pid() + " " + p.info().command().orElse("")).toList(), "no browser process is left");
        assertEquals(List.of(), profiles.stream().filter(Files::exists).toList(), "no profile is left");
        assertEquals(List.of(), List.copyOf(uncaught), "no uncaught exception on any thread");
    }

    @Test
    void closeBeforeAndWhileTheBrowserStarts() throws Exception {
        List<String> wrong = new ArrayList<>();
        for (long delay : new long[] {0, 1, 5, 20, 80, 200, 400, 700}) {
            ChromePdfEngine engine = engine();
            Calls calls = mixedCalls(engine);
            Thread.sleep(delay);
            engine.close();
            calls.wrong().forEach(w -> wrong.add("close after " + delay + " ms: " + w));
        }
        assertNothingLeft(wrong);
    }

    @Test
    void closeWhileBlockingAndAsyncPrintsRun() throws Exception {
        List<String> wrong = new ArrayList<>();
        for (long delay : new long[] {0, 10, 50, 150, 400, 900, 1800}) {
            ChromePdfEngine engine = engine().start();
            Calls calls = mixedCalls(engine);
            Thread.sleep(delay);
            engine.close();
            calls.wrong().forEach(w -> wrong.add("close after " + delay + " ms: " + w));
        }
        assertNothingLeft(wrong);
    }

    @Test
    void theBrowserCrashesWhileBlockingAndAsyncPrintsRun() throws Exception {
        List<String> wrong = new ArrayList<>();
        for (long delay : new long[] {0, 50, 150, 400, 900, 1800}) {
            try (ChromePdfEngine engine = engine().start()) {
                ProcessHandle browser = ProcessHandle.of(engine.runningBrowser().orElseThrow().pid()).orElseThrow();
                Calls calls = mixedCalls(engine);
                Thread.sleep(delay);
                browser.destroyForcibly(); // only the browser this test started
                calls.wrong().forEach(w -> wrong.add("crash after " + delay + " ms: " + w));
                // A call made in the same instant as the crash can still reach the dying browser;
                // the recovery check starts once the crash has landed.
                browser.onExit().get(10, java.util.concurrent.TimeUnit.SECONDS);
                long by = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
                while (engine.runningBrowser().map(Browser::isOpen).orElse(false) && System.nanoTime() < by) {
                    Thread.sleep(20);
                }
                assertTrue(PdfTestSupport.latin1(engine.htmlToPdf(LIGHT, null)).startsWith("%PDF-"),
                        "the engine prints again after a crash");
            }
        }
        assertNothingLeft(wrong);
    }

    @Test
    void closeAndCrashWhileAPageIsStuck() throws Exception {
        List<String> wrong = new ArrayList<>();
        for (boolean crash : new boolean[] {false, true}) {
            ChromePdfEngine engine = engine().start();
            try {
                Calls calls = new Calls();
                calls.async(engine.htmlToPdfAsync(ENDLESS, null));
                calls.blocking(() -> engine.htmlToPdf(ENDLESS, null));
                calls.async(engine.htmlToPdfAsync(LIGHT, null));
                Thread.sleep(700);
                if (crash) {
                    ProcessHandle.of(engine.runningBrowser().orElseThrow().pid()).orElseThrow().destroyForcibly();
                } else {
                    engine.close();
                }
                calls.wrong().forEach(w -> wrong.add((crash ? "crash: " : "close: ") + w));
            } finally {
                engine.close();
            }
        }
        assertNothingLeft(wrong);
    }

    @Test
    void closeFromAnInterruptedThread() throws Exception {
        ChromePdfEngine engine = engine().start();
        Calls calls = mixedCalls(engine);
        Thread.sleep(300);
        Thread.currentThread().interrupt();
        engine.close();
        assertTrue(Thread.interrupted(), "the interrupt is kept");
        assertNothingLeft(calls.wrong());
    }

    @Test
    void closingAConnectedEngineLeavesTheBrowserAndNoTabs() throws Exception {
        List<String> wrong = new ArrayList<>();
        try (ChromePdfEngine host = engine().start()) {
            Browser browser = host.runningBrowser().orElseThrow();
            List<String> port = Files.readAllLines(browser.directory().resolve("profile").resolve("DevToolsActivePort"));
            for (long delay : new long[] {0, 1, 2, 3, 3, 4, 5, 7, 10, 15, 30, 100, 400, 0, 1, 2}) {
                ChromePdfEngine guest = ChromePdfEngine.connect("ws://127.0.0.1:" + port.get(0) + port.get(1)).start();
                Calls calls = mixedCalls(guest);
                Thread.sleep(delay);
                guest.close();
                calls.wrong().forEach(w -> wrong.add("disconnect after " + delay + " ms: " + w));

                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
                long tabs;
                while ((tabs = pageTargets(browser)) != 1 && System.nanoTime() < deadline) {
                    Thread.sleep(50);
                }
                assertEquals(1, tabs, "only the browser's own page after disconnecting at " + delay + " ms");
            }
            assertTrue(PdfTestSupport.latin1(host.htmlToPdf(LIGHT, null)).startsWith("%PDF-"), "still running");
        }
        assertNothingLeft(wrong);
    }

    @Test
    void noTabOpensOnceDisconnectingBegan() throws Exception {
        try (ChromePdfEngine host = engine().start()) {
            Browser browser = host.runningBrowser().orElseThrow();
            List<String> port = Files.readAllLines(browser.directory().resolve("profile").resolve("DevToolsActivePort"));
            URI url = URI.create("ws://127.0.0.1:" + port.get(0) + port.get(1));
            for (int round = 0; round < 3; round++) {
                Browser guest = Browser.connect(url, Duration.ofSeconds(30));
                for (int i = 0; i < 20; i++) {
                    guest.openTab(); // still opening when the disconnect begins, which keeps it busy
                }
                Thread closer = new Thread(guest::stop, "disconnect");
                closer.start();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                while (guest.isOpen() && System.nanoTime() < deadline) {
                    Thread.onSpinWait();
                }
                for (int i = 0; i < 5; i++) {
                    assertThrows(PdfException.class, guest::openTab, "a tab opened while disconnecting");
                }
                closer.join(TimeUnit.SECONDS.toMillis(30));
                assertFalse(closer.isAlive(), "disconnecting ends");

                deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
                long tabs;
                while ((tabs = pageTargets(browser)) != 1 && System.nanoTime() < deadline) {
                    Thread.sleep(50);
                }
                assertEquals(1, tabs, "only the browser's own page after disconnect " + round);
            }
        }
        assertNothingLeft(List.of());
    }

    private static long pageTargets(Browser browser) throws Exception {
        long pages = 0;
        for (JsonNode target : browser.tools().send("Target.getTargets", Map.of(), null)
                .get(20, TimeUnit.SECONDS).path("targetInfos")) {
            if ("page".equals(target.path("type").asText())) {
                pages++;
            }
        }
        return pages;
    }

    @Test
    void closeBetweenTheTwoBrihadPrints() throws Exception {
        ChromePdfEngine engine = engine();
        PdfEngine closesAfterTheFirstPrint = new PdfEngine() {
            @Override
            public byte[] htmlToPdf(String html, PdfOptions options) {
                try {
                    return engine.htmlToPdf(html, options);
                } finally {
                    engine.close();
                }
            }

            @Override
            public void close() {
                engine.close();
            }
        };
        Calls calls = new Calls();
        String brihad = PdfTestSupport.example(Report.KUNDLI_BRIHAD, "en").toString();
        calls.async(ReportPdf.create(closesAfterTheFirstPrint).async().kundliBrihad(brihad));
        assertNothingLeft(calls.wrong());
    }
}
