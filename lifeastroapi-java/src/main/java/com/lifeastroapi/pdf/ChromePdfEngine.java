package com.lifeastroapi.pdf;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Prints HTML with a headless Chrome, Chromium or Microsoft Edge on your machine, over the DevTools
 * protocol. No Node.js and no other library: only the browser. Nothing is sent to LifeAstroAPI.
 *
 * <p>Thread-safe. Create <b>one</b> and share it: the browser starts with the first PDF (or
 * {@link #start()}), prints each PDF in a tab of its own, is started again if it exits, and stops
 * with {@link #close()} or when the JVM exits. Each browser gets a temporary profile, deleted when
 * it stops. A print that close() or a crash cuts short fails with a {@link PdfException}, as does a
 * call after close().
 *
 * <pre>{@code
 * try (ChromePdfEngine engine = ChromePdfEngine.create()) {
 *     byte[] pdf = engine.htmlToPdf(html);
 * }
 * }</pre>
 *
 * <p>The browser is the builder's {@link Builder#executable(Path)}, else {@code LIFEASTRO_CHROME},
 * {@code CHROME_PATH} or {@code PUPPETEER_EXECUTABLE_PATH}, else the usual install locations of
 * Windows, macOS and Linux. On Debian: {@code apt install chromium fonts-noto-core}.
 */
public final class ChromePdfEngine implements PdfEngine {

    /** Resolves when the document, its images and its web fonts are ready. */
    private static final String WAIT_FOR_LOAD = """
            (async () => {
              if (document.readyState !== 'complete') {
                await new Promise((r) => window.addEventListener('load', r, { once: true }));
              }
              await Promise.all(Array.from(document.images).map((img) => img.complete ? null :
                new Promise((r) => { img.addEventListener('load', r, { once: true });
                                     img.addEventListener('error', r, { once: true }); })));
              if (document.fonts && document.fonts.ready) await document.fonts.ready;
              return true;
            })()""";

    private final Builder config;
    private final Semaphore tabs;
    private final ReentrantLock starting = new ReentrantLock();
    private volatile Browser browser;
    private volatile boolean closed;

    private ChromePdfEngine(Builder config) {
        this.config = config;
        this.tabs = new Semaphore(config.maxConcurrency, true);
    }

    /**
     * An engine with the defaults. The browser starts with the first PDF.
     *
     * @return the engine
     */
    public static ChromePdfEngine create() {
        return builder().build();
    }

    /**
     * An engine on a browser that already runs with remote debugging, for example a Chromium
     * container. {@link #close()} disconnects and leaves that browser running.
     *
     * @param webSocketDebuggerUrl the {@code ws://.../devtools/browser/...} URL, from
     *                             {@code http://host:9222/json/version}
     * @return the engine
     */
    public static ChromePdfEngine connect(String webSocketDebuggerUrl) {
        return builder().webSocketDebuggerUrl(webSocketDebuggerUrl).build();
    }

    /**
     * A new builder.
     *
     * @return the builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * The Chrome, Chromium or Edge this engine would use by default.
     *
     * @return the executable, or empty when none is installed
     */
    public static Optional<Path> findExecutable() {
        return BrowserLocator.find(System::getenv, System.getProperty("os.name", ""));
    }

    /**
     * Starts the browser now, to fail at application start-up rather than at the first PDF.
     *
     * @return this engine
     * @throws PdfException when no browser is installed or it does not start
     */
    public ChromePdfEngine start() {
        try {
            browser();
        } catch (RuntimeException e) {
            throw failed(e);
        }
        return this;
    }

    @Override
    public byte[] htmlToPdf(String html, PdfOptions options) {
        Objects.requireNonNull(html, "html");
        PdfOptions o = options == null ? PdfOptions.defaults() : options;
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("landscape", false); // already in paperWidth and paperHeight
        params.put("printBackground", o.printBackground());
        params.put("preferCSSPageSize", o.preferCssPageSize());
        params.put("paperWidth", o.paperWidthInches());
        params.put("paperHeight", o.paperHeightInches());
        params.put("marginTop", o.marginTopInches());
        params.put("marginRight", o.marginRightInches());
        params.put("marginBottom", o.marginBottomInches());
        params.put("marginLeft", o.marginLeftInches());
        params.put("scale", o.scale());
        params.put("displayHeaderFooter", o.displayHeaderFooter());
        if (o.displayHeaderFooter()) {
            params.put("headerTemplate", wellFormed(o.headerTemplate()));
            params.put("footerTemplate", wellFormed(o.footerTemplate()));
        }
        params.put("transferMode", "ReturnAsStream");

        checkOpen();
        Pending.checkNotCancelled();
        try {
            return printInATab(PrintCss.appliedTo(html, o), o, params);
        } catch (RuntimeException e) {
            throw failed(e);
        }
    }

    private byte[] printInATab(String html, PdfOptions options, Map<String, Object> params) {
        try {
            tabs.acquire();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PdfException("The PDF call was cancelled while waiting for a browser tab", e);
        }
        try {
            return print(browser(), wellFormed(html), options, params);
        } finally {
            tabs.release();
        }
    }

    private byte[] print(Browser in, String html, PdfOptions options, Map<String, Object> params) {
        DevTools tools = in.tools();
        long loadBy = Pending.deadline(options.timeout());
        CompletableFuture<JsonNode> created = in.openTab();
        String target;
        try {
            // copy(): a cancelled wait must not lose the id of a tab that does open.
            target = Pending.await(created.copy(), loadBy, "opening a tab").path("targetId").asText();
        } catch (PdfException e) {
            created.thenAccept(tab -> in.closeTab(tab.path("targetId").asText()));
            if (e.getCause() instanceof TimeoutException) {
                // A browser that cannot open a tab is asked once more, then replaced by the next call.
                in.stopIfUnresponsive();
            }
            throw e;
        }
        try {
            String session = Pending.await(
                    tools.send("Target.attachToTarget", Map.of("targetId", target, "flatten", true), null),
                    loadBy, "attaching to the tab").path("sessionId").asText();
            Pending.await(tools.send("Page.enable", Map.of(), session), loadBy, "preparing the tab");
            String frame = Pending.await(tools.send("Page.getFrameTree", Map.of(), session), loadBy, "preparing the tab")
                    .path("frameTree").path("frame").path("id").asText();
            Pending.await(tools.send("Page.setDocumentContent", Map.of("frameId", frame, "html", html), session),
                    loadBy, "loading the page");
            Pending.await(
                    tools.send("Runtime.evaluate",
                            Map.of("expression", WAIT_FOR_LOAD, "awaitPromise", true, "returnByValue", true), session),
                    loadBy, "loading the page, its images and fonts");

            long printBy = Pending.deadline(options.printTimeout());
            String stream = Pending.await(tools.send("Page.printToPDF", params, session), printBy, "printing")
                    .path("stream").asText();
            ByteArrayOutputStream pdf = new ByteArrayOutputStream();
            while (true) {
                JsonNode chunk = Pending.await(
                        tools.send("IO.read", Map.of("handle", stream, "size", 1 << 20), session),
                        printBy, "reading the PDF");
                String data = chunk.path("data").asText();
                pdf.writeBytes(chunk.path("base64Encoded").asBoolean()
                        ? Base64.getDecoder().decode(data)
                        : data.getBytes(StandardCharsets.ISO_8859_1));
                if (chunk.path("eof").asBoolean()) {
                    break;
                }
            }
            tools.send("IO.close", Map.of("handle", stream), session);
            if (pdf.size() == 0) {
                throw new PdfException("The browser returned no PDF data");
            }
            return pdf.toByteArray();
        } finally {
            in.closeTab(target);
        }
    }

    private Browser browser() {
        Browser running = browser;
        if (!closed && running != null && running.isOpen()) {
            return running;
        }
        try {
            starting.lockInterruptibly();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PdfException("The PDF call was cancelled while the browser started", e);
        }
        try {
            checkOpen();
            if (browser != null) {
                if (browser.isOpen()) {
                    return browser;
                }
                browser.stop();
                browser = null;
            }
            browser = config.webSocketDebuggerUrl != null
                    ? Browser.connect(config.webSocketDebuggerUrl, config.startTimeout)
                    : Browser.launch(executable(), config.noSandbox, config.args, config.startTimeout, () -> closed);
            return browser;
        } finally {
            starting.unlock();
        }
    }

    private Path executable() {
        return config.executable != null
                ? BrowserLocator.require(config.executable)
                : findExecutable().orElseThrow(() -> new PdfException(
                        BrowserLocator.notFound(System.getProperty("os.name", ""))));
    }

    /** For the tests. */
    Optional<Browser> runningBrowser() {
        return Optional.ofNullable(browser);
    }

    private void checkOpen() {
        if (closed) {
            throw new PdfException("This ChromePdfEngine is closed");
        }
    }

    private PdfException failed(RuntimeException error) {
        return closed && !Thread.currentThread().isInterrupted()
                ? new PdfException("The PDF engine was closed before the print finished", error)
                : Pending.failed(error);
    }

    /**
     * Stops the browser and deletes its profile, also when it is still starting, and returns when
     * both are gone. Prints still running or waiting fail with a {@link PdfException}. Safe to call
     * twice and from any thread.
     */
    @Override
    public void close() {
        closed = true;
        starting.lock();
        try {
            if (browser != null) {
                browser.stop();
                browser = null;
            }
        } finally {
            starting.unlock();
        }
    }

    /** Lone UTF-16 surrogates cannot be sent over a WebSocket: the replacement character instead. */
    private static String wellFormed(String s) {
        StringBuilder out = null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!Character.isSurrogate(c)) {
                continue;
            }
            if (Character.isHighSurrogate(c) && i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1))) {
                i++;
                continue;
            }
            if (out == null) {
                out = new StringBuilder(s);
            }
            out.setCharAt(i, (char) 0xFFFD);
        }
        return out == null ? s : out.toString();
    }

    /** Builds a {@link ChromePdfEngine}. */
    public static final class Builder {
        private Path executable;
        private Boolean noSandbox;
        private List<String> args = List.of();
        private Duration startTimeout = Duration.ofSeconds(30);
        private int maxConcurrency = 4;
        private URI webSocketDebuggerUrl;

        private Builder() {
        }

        /**
         * The browser executable. Default: {@link ChromePdfEngine#findExecutable()}.
         *
         * @param value the path
         * @return this builder
         */
        public Builder executable(Path value) {
            executable = value;
            return this;
        }

        /**
         * Pass {@code --no-sandbox}. Default: only when the JVM runs as root, because Chrome refuses
         * to start as root otherwise (typically in a Docker container).
         *
         * @param value true to switch the sandbox off
         * @return this builder
         */
        public Builder noSandbox(boolean value) {
            noSandbox = value;
            return this;
        }

        /**
         * Extra command-line switches for the browser.
         *
         * @param value the switches
         * @return this builder
         */
        public Builder args(String... value) {
            args = List.of(value);
            return this;
        }

        /**
         * The time allowed for the browser to start. Default 30 seconds.
         *
         * @param value a positive duration
         * @return this builder
         */
        public Builder startTimeout(Duration value) {
            startTimeout = PdfOptions.positive(value, "startTimeout");
            return this;
        }

        /**
         * How many PDFs print at the same time; further calls wait their turn. Default 4.
         *
         * @param value 1 or more
         * @return this builder
         */
        public Builder maxConcurrency(int value) {
            if (value < 1) {
                throw new IllegalArgumentException("maxConcurrency must be at least 1");
            }
            maxConcurrency = value;
            return this;
        }

        /**
         * Use a browser that already runs, instead of starting one (see
         * {@link ChromePdfEngine#connect(String)}).
         *
         * @param value the {@code ws://.../devtools/browser/...} URL
         * @return this builder
         */
        public Builder webSocketDebuggerUrl(String value) {
            URI uri = URI.create(Objects.requireNonNull(value, "webSocketDebuggerUrl"));
            if (!"ws".equalsIgnoreCase(uri.getScheme()) && !"wss".equalsIgnoreCase(uri.getScheme())) {
                throw new IllegalArgumentException("Not a ws:// DevTools URL: " + value);
            }
            webSocketDebuggerUrl = uri;
            return this;
        }

        /**
         * The engine. The browser is not started yet.
         *
         * @return the engine
         */
        public ChromePdfEngine build() {
            Builder copy = new Builder();
            copy.executable = executable;
            copy.noSandbox = noSandbox;
            copy.args = args;
            copy.startTimeout = startTimeout;
            copy.maxConcurrency = maxConcurrency;
            copy.webSocketDebuggerUrl = webSocketDebuggerUrl;
            return new ChromePdfEngine(copy);
        }
    }
}
