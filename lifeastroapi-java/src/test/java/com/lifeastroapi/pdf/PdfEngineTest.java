package com.lifeastroapi.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The parts of the engines that need no browser. */
class PdfEngineTest {

    @TempDir
    Path temp;

    @Test
    void theEnvironmentChoosesTheBrowserInOrder() throws IOException {
        Path first = Files.createFile(temp.resolve("first browser"));
        Path second = Files.createFile(temp.resolve("second"));
        Path third = Files.createFile(temp.resolve("third"));
        Map<String, String> all = Map.of("LIFEASTRO_CHROME", first.toString(), "CHROME_PATH", second.toString(),
                "PUPPETEER_EXECUTABLE_PATH", third.toString());
        assertEquals(Optional.of(first), BrowserLocator.find(all::get, "Linux"));
        Map<String, String> gone = Map.of("LIFEASTRO_CHROME", temp.resolve("gone").toString(),
                "CHROME_PATH", second.toString());
        assertEquals(Optional.of(second), BrowserLocator.find(gone::get, "Linux"));
        Map<String, String> last = Map.of("PUPPETEER_EXECUTABLE_PATH", third.toString());
        assertEquals(Optional.of(third), BrowserLocator.find(last::get, "Linux"));
    }

    @Test
    void knowsTheInstallLocationsOfEachSystem() {
        Map<String, String> windows = Map.of("PROGRAMFILES", "C:\\Program Files", "LOCALAPPDATA", "C:\\L");
        List<String> win = BrowserLocator.installLocations(windows::get, "Windows 11");
        assertTrue(win.contains("C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe"));
        assertTrue(win.contains("C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe"));
        assertTrue(win.contains("C:\\L\\Chromium\\Application\\chrome.exe"));

        List<String> mac = BrowserLocator.installLocations(Map.of("HOME", "/Users/me")::get, "Mac OS X");
        assertTrue(mac.contains("/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"));
        assertTrue(mac.contains("/Users/me/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge"));
        assertTrue(mac.contains("/Applications/Chromium.app/Contents/MacOS/Chromium"));

        List<String> linux = BrowserLocator.installLocations(Map.of("PATH", "/usr/local/bin:/usr/bin")::get, "Linux");
        assertTrue(linux.contains("/usr/bin/google-chrome"));
        assertTrue(linux.contains("/usr/bin/chromium"));
        assertTrue(linux.contains("/usr/local/bin/microsoft-edge-stable"));
    }

    @Test
    void aMissingBrowserSaysWhatToInstall() {
        String linux = BrowserLocator.notFound("Linux");
        assertTrue(linux.contains("apt install chromium fonts-noto-core"), linux);
        assertTrue(linux.contains("LIFEASTRO_CHROME") && linux.contains("GotenbergPdfEngine"), linux);
        assertTrue(BrowserLocator.notFound("Windows 11").contains("Microsoft Edge"));
        assertTrue(BrowserLocator.notFound("Mac OS X").contains("Google Chrome"));

        try (ChromePdfEngine engine = ChromePdfEngine.builder().executable(temp.resolve("no-chrome")).build()) {
            PdfException e = assertThrows(PdfException.class, () -> engine.htmlToPdf("<p>x</p>"));
            assertTrue(e.getMessage().contains("no-chrome"), e.getMessage());
        }
    }

    @Test
    void theSandboxStaysOnUnlessTheJvmIsRootOrTheCallerSaysSo() {
        Path exe = Path.of("chrome");
        List<String> on = Browser.command(exe, temp, false, List.of());
        assertFalse(on.contains("--no-sandbox"));
        assertTrue(on.contains("--user-data-dir=" + temp));
        assertEquals("about:blank", on.get(on.size() - 1));
        assertTrue(Browser.command(exe, temp, true, List.of()).contains("--no-sandbox"));
        if (!"root".equals(System.getProperty("user.name"))) {
            assertFalse(Browser.runsAsRoot());
        }
    }

    @Test
    void aBrowserThatExitsOrHangsIsReportedAndItsProfileDeleted() throws IOException {
        assumeFalse(System.getProperty("os.name").startsWith("Windows"), "needs a POSIX shell");
        Path exits = script("exits", "echo 'cannot run here' >&2; exit 7");
        Path hangs = script("hangs", "exec sleep 30");
        Set<Path> before = profiles();
        try (ChromePdfEngine engine = ChromePdfEngine.builder().executable(exits).build()) {
            PdfException e = assertThrows(PdfException.class, engine::start);
            assertTrue(e.getMessage().contains("exited while starting") && e.getMessage().contains("cannot run here"),
                    e.getMessage());
        }
        try (ChromePdfEngine engine = ChromePdfEngine.builder().executable(hangs)
                .startTimeout(Duration.ofMillis(400)).build()) {
            PdfException e = assertThrows(PdfException.class, engine::start);
            assertTrue(e.getMessage().contains("did not start in time"), e.getMessage());
        }
        assertEquals(before, profiles());
    }

    private Path script(String name, String body) throws IOException {
        Path file = Files.writeString(temp.resolve(name), "#!/bin/sh\n" + body + "\n");
        assertTrue(file.toFile().setExecutable(true));
        return file;
    }

    private static Set<Path> profiles() throws IOException {
        try (Stream<Path> all = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return all.filter(p -> p.getFileName().toString().startsWith("lifeastro-pdf-"))
                    .collect(Collectors.toSet());
        }
    }

    @Test
    void options() {
        PdfOptions o = PdfOptions.defaults();
        assertEquals(PaperFormat.A4, o.format());
        assertTrue(o.printBackground() && o.preferCssPageSize());
        assertEquals(Duration.ofSeconds(30), o.timeout());
        assertEquals(Duration.ofSeconds(120), o.printTimeout());
        assertFalse(o.toBuilder().displayHeaderFooter(true).preferCssPageSize(true).build().preferCssPageSize());
        assertEquals(1.0, PdfMargin.inches("25.4mm"));
        assertEquals(1.0, PdfMargin.inches("2.54CM"));
        assertEquals(0.5, PdfMargin.inches(" 0.5in "));
        assertEquals(0.25, PdfMargin.inches("24"));
        assertEquals(0.0, PdfMargin.inches(null));
        assertThrows(IllegalArgumentException.class, () -> PdfMargin.all("1em"));
        assertThrows(IllegalArgumentException.class, () -> PdfOptions.builder().scale(3));
        assertThrows(IllegalArgumentException.class, () -> PdfOptions.builder().timeout(Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> ChromePdfEngine.connect("http://127.0.0.1:9222"));
    }

    @Test
    void creatingAnEngineOrRendererStartsNoBrowser() {
        try (ChromePdfEngine engine = ChromePdfEngine.create(); ReportPdf pdf = ReportPdf.create()) {
            assertTrue(engine.runningBrowser().isEmpty());
            assertTrue(((ChromePdfEngine) pdf.engine()).runningBrowser().isEmpty());
        }
    }
}
