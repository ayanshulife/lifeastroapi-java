package com.lifeastroapi.pdf;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One running browser: started with a profile of its own, or one that was already running. */
final class Browser {

    private static final Pattern LISTENING = Pattern.compile("DevTools listening on (ws://\\S+)\\s");
    /** How long close() waits for a connected browser to confirm that the tabs are closed. */
    private static final long TAB_CLEANUP_SECONDS = 10;
    private static final boolean WINDOWS =
            System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");

    private final Thread atExit; // null for a browser that was already running
    private final Set<String> openTabs = ConcurrentHashMap.newKeySet();
    private final Set<CompletableFuture<JsonNode>> openingTabs = ConcurrentHashMap.newKeySet();
    private final Set<CompletableFuture<JsonNode>> closingTabs = ConcurrentHashMap.newKeySet();
    private final Object tabLock = new Object(); // sending a tab command and recording it are one step
    private volatile Process process; // both null for a browser that was already running
    private volatile Path directory;  // holds the profile and the log
    private volatile DevTools tools;
    private volatile boolean stopped;
    private boolean cleanedUp; // guarded by this

    private Browser(boolean startedHere) {
        this.atExit = startedHere ? new Thread(this::stop, "lifeastro-pdf-browser-stop") : null;
    }

    static Browser connect(URI url, Duration timeout) {
        Browser browser = new Browser(false);
        browser.tools = DevTools.connect(url, Pending.deadline(timeout));
        return browser;
    }

    /**
     * Starts a browser.
     *
     * @param abandoned true once nobody wants this browser any more (the engine was closed)
     */
    static Browser launch(Path executable, Boolean noSandbox, List<String> extraArgs, Duration timeout,
            BooleanSupplier abandoned) {
        Pending.checkNotCancelled();
        long deadline = Pending.deadline(timeout);
        Browser browser = new Browser(true);
        try {
            // Before the profile and the process exist: once they do, a JVM exit always cleans them up.
            Runtime.getRuntime().addShutdownHook(browser.atExit);
        } catch (IllegalStateException e) {
            throw new PdfException("Cannot start a browser while the JVM shuts down", e);
        }
        try {
            browser.startProcess(executable, noSandbox != null ? noSandbox : runsAsRoot(), extraArgs);
            browser.tools = DevTools.connect(browser.awaitDevTools(deadline, abandoned), deadline);
            return browser;
        } catch (IOException e) {
            browser.stop();
            throw new PdfException("Cannot start the browser " + executable + ": " + e.getMessage(), e);
        } catch (RuntimeException e) {
            browser.stop();
            throw e;
        }
    }

    /** Synchronized with {@link #stop()}, so there is never a process that stop() does not know. */
    private synchronized void startProcess(Path executable, boolean noSandbox, List<String> extraArgs)
            throws IOException {
        if (stopped) {
            throw new PdfException("The browser was stopped before it started");
        }
        Path root = Files.createTempDirectory("lifeastro-pdf-");
        directory = root;
        Path profile = Files.createDirectory(root.resolve("profile"));
        // To a file, not a pipe: nothing would drain a pipe while the browser runs.
        Process started = new ProcessBuilder(command(executable, profile, noSandbox, extraArgs))
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(root.resolve("browser.log").toFile())
                .start();
        process = started;
        started.getOutputStream().close();
    }

    static List<String> command(Path executable, Path profile, boolean noSandbox, List<String> extraArgs) {
        List<String> command = new ArrayList<>(List.of(
                executable.toString(),
                "--headless=new",
                "--remote-debugging-port=0",
                "--user-data-dir=" + profile,
                "--no-first-run",
                "--no-default-browser-check",
                "--disable-background-networking",
                "--disable-extensions",
                "--disable-sync",
                "--disable-dev-shm-usage",
                "--hide-scrollbars",
                "--mute-audio"));
        if (noSandbox) {
            command.add("--no-sandbox");
        }
        command.addAll(extraArgs);
        command.add("about:blank");
        return command;
    }

    static boolean runsAsRoot() {
        if (WINDOWS) {
            return false;
        }
        try {
            Path self = Path.of("/proc/self");
            if (Files.exists(self)) {
                // The numeric id: a container's root need not be called "root".
                return ((Number) Files.getAttribute(self, "unix:uid")).intValue() == 0;
            }
        } catch (IOException | UnsupportedOperationException | IllegalArgumentException e) {
            // No readable /proc: fall back to the user's name.
        }
        return "root".equals(System.getProperty("user.name"));
    }

    private URI awaitDevTools(long deadline, BooleanSupplier abandoned) {
        Path portFile = directory.resolve("profile").resolve("DevToolsActivePort");
        Path log = directory.resolve("browser.log");
        while (true) {
            if (stopped || abandoned.getAsBoolean()) {
                throw new PdfException("The PDF engine was closed while the browser started");
            }
            String port = read(portFile);
            String[] lines = port.split("\\R");
            if (lines.length >= 2 && lines[0].matches("[0-9]{1,5}") && lines[1].startsWith("/devtools/browser/")
                    && lines[1].length() >= 54) { // the whole id: the file may still be being written
                return URI.create("ws://127.0.0.1:" + lines[0] + lines[1]);
            }
            String output = read(log);
            Matcher m = LISTENING.matcher(output);
            if (m.find()) {
                return URI.create(m.group(1));
            }
            // On Windows the started process may hand over to another one and exit with 0.
            boolean gone = !process.isAlive() && (!WINDOWS || process.exitValue() != 0);
            if (gone || System.nanoTime() > deadline) {
                String tail = output.substring(Math.max(0, output.length() - 2000)).strip();
                throw new PdfException((gone
                        ? "The browser exited while starting"
                        : "The browser did not start in time (ChromePdfEngine.builder().startTimeout)")
                        + (tail.isEmpty() ? "" : ": " + tail));
            }
            try {
                Thread.sleep(25);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new PdfException("The PDF call was cancelled while the browser started", e);
            }
        }
    }

    private static String read(Path file) {
        try {
            return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return ""; // not written yet
        }
    }

    boolean isOpen() {
        DevTools connection = tools;
        return !stopped && connection != null && connection.isOpen();
    }

    DevTools tools() {
        return tools;
    }

    long pid() {
        return process == null ? -1 : process.pid();
    }

    Path directory() {
        return directory;
    }

    /**
     * Opens a tab, remembered so that stop() also closes one that is still opening: none opens once
     * stop() began, and the future completes only when the tab is recorded.
     */
    CompletableFuture<JsonNode> openTab() {
        synchronized (tabLock) {
            if (stopped) {
                throw new PdfException("The browser was stopped before the tab opened");
            }
            CompletableFuture<JsonNode> recorded = tools
                    .send("Target.createTarget", Map.of("url", "about:blank"), null)
                    .whenComplete((tab, error) -> {
                        if (error == null) {
                            openTabs.add(tab.path("targetId").asText());
                        }
                    });
            openingTabs.add(recorded);
            recorded.whenComplete((tab, error) -> openingTabs.remove(recorded));
            return recorded;
        }
    }

    /** Does not wait, so that it also works for an interrupted caller; stop() waits for it. */
    void closeTab(String target) {
        synchronized (tabLock) {
            if (tools.isOpen()) { // also while stopping: a browser that keeps running must not keep the tab
                CompletableFuture<JsonNode> sent = tools.send("Target.closeTarget", Map.of("targetId", target), null);
                closingTabs.add(sent);
                sent.whenComplete((done, error) -> closingTabs.remove(sent));
            }
            openTabs.remove(target);
        }
    }

    /** For a browser that hangs: its connection stays open, so {@link #isOpen()} cannot tell. */
    void stopIfUnresponsive() {
        if (!isOpen()) {
            return;
        }
        try {
            tools.send("Browser.getVersion", Map.of(), null).get(5, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            stop();
        } catch (ExecutionException e) {
            return; // it answered, or the connection is gone and isOpen() says so
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Stops the browser and returns when it is gone. A second caller (close(), the JVM's exit hook)
     * waits for the first, so the JVM cannot exit with the browser half stopped.
     */
    void stop() {
        synchronized (tabLock) {
            stopped = true; // before waiting for the monitor: new work and a start in progress give up
        }
        synchronized (this) {
            if (cleanedUp) {
                return;
            }
            cleanedUp = true;
            boolean interrupted = Thread.interrupted();
            DevTools open = tools;
            try {
                if (atExit == null) {
                    leaveRunning(open);
                } else if (process != null) {
                    kill(open);
                }
            } finally {
                if (open != null) {
                    open.close();
                }
                if (directory != null) {
                    delete(directory);
                }
                removeExitHook();
                if (interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private void leaveRunning(DevTools open) {
        if (open == null || !open.isOpen()) {
            return;
        }
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(TAB_CLEANUP_SECONDS);
        waitForAll(openingTabs, until); // no new one can start, and a finished one is in openTabs
        for (String tab : openTabs) {
            closeTab(tab);
        }
        waitForAll(closingTabs, until); // all of them: aborting the connection drops what is still unsent
    }

    private static void waitForAll(Set<CompletableFuture<JsonNode>> futures, long until) {
        for (CompletableFuture<JsonNode> future : List.copyOf(futures)) {
            waitQuietly(future, Math.max(1, TimeUnit.NANOSECONDS.toMillis(until - System.nanoTime())));
        }
    }

    /** Stops only the process started here and the children it started. */
    private void kill(DevTools open) {
        Process own = process;
        Set<ProcessHandle> children = new HashSet<>(descendants(own));
        if (open != null && open.isOpen()) {
            open.send("Browser.close", Map.of(), null);
            waitQuietly(own.onExit(), 5000);
        }
        if (own.isAlive()) {
            children.addAll(descendants(own)); // also those started meanwhile
            own.destroyForcibly();
        }
        for (ProcessHandle child : children) {
            if (child.isAlive()) {
                child.destroyForcibly();
            }
        }
        waitQuietly(own.onExit(), 5000);
        // They write into the profile until they are gone, and would bring a deleted directory back.
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (children.stream().anyMatch(ProcessHandle::isAlive) && System.nanoTime() < until) {
            pause(25);
        }
    }

    private static List<ProcessHandle> descendants(Process of) {
        try {
            return of.descendants().toList();
        } catch (RuntimeException e) {
            return List.of(); // the process table could not be read: the browser itself is still stopped
        }
    }

    /** A pause that an interrupt does not cut short: cleaning up must finish. */
    private static void pause(long millis) {
        long until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
        boolean interrupted = false;
        for (long left = millis; left > 0; left = TimeUnit.NANOSECONDS.toMillis(until - System.nanoTime())) {
            try {
                Thread.sleep(left);
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /** Best effort. An interrupt does not cut it short: cleaning up must finish. */
    private static void waitQuietly(CompletableFuture<?> future, long millis) {
        long until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
        boolean interrupted = false;
        try {
            while (true) {
                try {
                    future.get(Math.max(1, until - System.nanoTime()), TimeUnit.NANOSECONDS);
                    return;
                } catch (InterruptedException e) {
                    interrupted = true;
                } catch (ExecutionException | CancellationException | TimeoutException e) {
                    return;
                }
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void removeExitHook() {
        if (atExit == null || Thread.currentThread() == atExit) {
            return;
        }
        try {
            Runtime.getRuntime().removeShutdownHook(atExit);
        } catch (IllegalStateException e) {
            return; // the JVM is shutting down
        }
    }

    /** Deletes a directory this class created. Links are removed, never followed. */
    private static void delete(Path directory) {
        for (int attempt = 0; attempt < 25 && Files.exists(directory); attempt++) {
            try {
                Files.walkFileTree(directory, new SimpleFileVisitor<Path>() {
                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                        Files.deleteIfExists(file);
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFileFailed(Path file, IOException error) {
                        return FileVisitResult.CONTINUE; // removed by the browser meanwhile
                    }

                    @Override
                    public FileVisitResult postVisitDirectory(Path dir, IOException error) throws IOException {
                        Files.deleteIfExists(dir);
                        return FileVisitResult.CONTINUE;
                    }
                });
            } catch (IOException e) {
                pause(200); // the browser's children are still letting go of their files: try again
            }
        }
    }
}
