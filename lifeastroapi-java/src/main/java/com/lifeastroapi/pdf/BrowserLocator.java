package com.lifeastroapi.pdf;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

/** Finds Chrome, Chromium or Microsoft Edge on Windows, macOS and Linux. */
final class BrowserLocator {

    static final List<String> ENV = List.of("LIFEASTRO_CHROME", "CHROME_PATH", "PUPPETEER_EXECUTABLE_PATH");

    private BrowserLocator() {
    }

    static Optional<Path> find(Function<String, String> env, String osName) {
        List<String> all = new ArrayList<>();
        for (String name : ENV) {
            String value = env.apply(name);
            if (value != null && !value.isBlank()) {
                all.add(value);
            }
        }
        all.addAll(installLocations(env, osName));
        for (String candidate : all) {
            try {
                Path path = Path.of(candidate);
                if (Files.isRegularFile(path)) {
                    return Optional.of(path);
                }
            } catch (InvalidPathException e) {
                continue;
            }
        }
        return Optional.empty();
    }

    static List<String> installLocations(Function<String, String> env, String osName) {
        List<String> out = new ArrayList<>();
        String os = osName.toLowerCase(Locale.ROOT);
        if (os.startsWith("windows")) {
            for (String variable : List.of("PROGRAMFILES", "PROGRAMFILES(X86)", "PROGRAMW6432", "LOCALAPPDATA")) {
                String root = env.apply(variable);
                if (root != null && !root.isEmpty()) {
                    out.add(root + "\\Google\\Chrome\\Application\\chrome.exe");
                    out.add(root + "\\Chromium\\Application\\chrome.exe");
                    out.add(root + "\\Microsoft\\Edge\\Application\\msedge.exe");
                }
            }
        } else if (os.startsWith("mac")) {
            List<String> roots = new ArrayList<>(List.of("/Applications"));
            String home = env.apply("HOME");
            if (home != null && !home.isEmpty()) {
                roots.add(home + "/Applications");
            }
            for (String root : roots) {
                out.add(root + "/Google Chrome.app/Contents/MacOS/Google Chrome");
                out.add(root + "/Chromium.app/Contents/MacOS/Chromium");
                out.add(root + "/Microsoft Edge.app/Contents/MacOS/Microsoft Edge");
            }
        } else {
            String path = env.apply("PATH");
            List<String> names = List.of("google-chrome-stable", "google-chrome", "chromium", "chromium-browser",
                    "microsoft-edge-stable", "microsoft-edge");
            for (String name : names) {
                for (String dir : (path == null ? "" : path).split(":")) {
                    if (!dir.isEmpty()) {
                        out.add(dir + "/" + name);
                    }
                }
            }
            out.add("/usr/bin/chromium");
            out.add("/opt/google/chrome/chrome");
            out.add("/opt/microsoft/msedge/msedge");
            out.add("/snap/bin/chromium");
        }
        return out;
    }

    static Path require(Path executable) {
        if (!Files.isRegularFile(executable)) {
            throw new PdfException("No browser at " + executable
                    + ". Give ChromePdfEngine.builder().executable(...) the path of a Chrome, Chromium or Edge executable.");
        }
        return executable;
    }

    static String notFound(String osName) {
        String os = osName.toLowerCase(Locale.ROOT);
        String install;
        if (os.startsWith("windows")) {
            install = "install Google Chrome (https://www.google.com/chrome/) or Microsoft Edge";
        } else if (os.startsWith("mac")) {
            install = "install Google Chrome (https://www.google.com/chrome/ or `brew install --cask google-chrome`)";
        } else {
            install = "install Chromium and the Noto fonts (Debian: `apt install chromium fonts-noto-core`)"
                    + " or Google Chrome";
        }
        return "LifeAstroAPI PDF: no Chrome, Chromium or Microsoft Edge found. To fix it, " + install
                + ", or set LIFEASTRO_CHROME (or CHROME_PATH) to the browser's executable, or pass"
                + " ChromePdfEngine.builder().executable(...). Without a browser on this machine, use"
                + " GotenbergPdfEngine.";
    }
}
