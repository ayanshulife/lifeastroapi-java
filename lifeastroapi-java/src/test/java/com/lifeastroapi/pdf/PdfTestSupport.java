package com.lifeastroapi.pdf;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.InflaterInputStream;

/** Fixtures (written by tool/pdf-goldens.mjs) and helpers for the PDF tests. */
final class PdfTestSupport {

    static final ObjectMapper JSON = new ObjectMapper();

    /** Cultures and zones that must not change a byte. */
    record Culture(String languageTag, String zone) {
    }

    static final List<Culture> CULTURES = List.of(
            new Culture("de-DE", "America/St_Johns"),
            new Culture("ar-SA-u-nu-arab", "Asia/Riyadh"),
            new Culture("tr-TR", "Pacific/Chatham"),
            new Culture("hi-IN-u-nu-deva", "Asia/Kolkata"));

    private PdfTestSupport() {
    }

    static JsonNode fixture(String name) {
        try (InputStream in = PdfTestSupport.class.getResourceAsStream(name)) {
            return JSON.readTree(Objects.requireNonNull(in, name));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static Report report(String renderer) {
        return Report.valueOf(renderer.replaceAll("([a-z])([A-Z])", "$1_$2").toUpperCase(Locale.ROOT));
    }

    static Branding branding(JsonNode camelCase) {
        if (camelCase == null || !camelCase.isObject()) {
            return null;
        }
        return Branding.builder()
                .companyName(text(camelCase, "companyName"))
                .logoUrl(text(camelCase, "logoUrl"))
                .primaryColor(text(camelCase, "primaryColor"))
                .secondaryColor(text(camelCase, "secondaryColor"))
                .footerText(text(camelCase, "footerText"))
                .watermarkText(text(camelCase, "watermarkText"))
                .build();
    }

    private static String text(JsonNode node, String field) {
        return node.path(field).isTextual() ? node.path(field).textValue() : null;
    }

    static ObjectNode input(JsonNode fixture, JsonNode oneCase) {
        ObjectNode data = (ObjectNode) fixture.path("inputs").get(oneCase.path("input").asInt()).deepCopy();
        JsonNode set = oneCase.get("set");
        if (set != null) {
            set.fieldNames().forEachRemaining(name -> data.set(name, set.get(name)));
        }
        return data;
    }

    static ObjectNode example(Report report, String locale) {
        JsonNode fixture = fixture("cases.json");
        ObjectNode found = null;
        for (JsonNode c : fixture.path("cases")) {
            if (report(c.path("fn").asText()) == report && !c.has("branding")) {
                ObjectNode data = input(fixture, c);
                if (locale.equals(data.path("Locale").asText(data.path("language").asText()))) {
                    found = data; // the last one is the website's example, the fullest
                }
            }
        }
        return Objects.requireNonNull(found, report + " in " + locale);
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    static String sha256(String text) {
        return sha256(text.getBytes(StandardCharsets.UTF_8));
    }

    static void inCulture(Culture culture, Runnable body) {
        Locale locale = Locale.getDefault();
        TimeZone zone = TimeZone.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag(culture.languageTag()));
            TimeZone.setDefault(TimeZone.getTimeZone(culture.zone()));
            body.run();
        } finally {
            Locale.setDefault(locale);
            TimeZone.setDefault(zone);
        }
    }

    /** The repository root (the directory of the Maven wrapper). */
    static Path repositoryRoot() {
        Path at = Path.of("").toAbsolutePath();
        while (at != null && !Files.exists(at.resolve("mvnw"))) {
            at = at.getParent();
        }
        return at != null ? at : Path.of("").toAbsolutePath();
    }

    static String latin1(byte[] bytes) {
        return new String(bytes, StandardCharsets.ISO_8859_1);
    }

    /** A cross-reference-table PDF as Chromium writes it, with one link annotation per URI. */
    static byte[] syntheticPdf(List<List<String>> urisPerPage) {
        List<String> objects = new ArrayList<>();
        objects.add("<< /Type /Catalog /Pages 2 0 R >>");
        objects.add("");
        StringBuilder kids = new StringBuilder();
        for (List<String> uris : urisPerPage) {
            StringBuilder refs = new StringBuilder();
            for (String uri : uris) {
                objects.add("<< /Type /Annot /Subtype /Link /Rect [0 0 9 9] /A << /S /URI /URI (" + uri + ") >> >>");
                refs.append(objects.size()).append(" 0 R ");
            }
            objects.add("<< /Type /Page /Parent 2 0 R /Annots [" + refs + "] >>");
            kids.append(objects.size()).append(" 0 R ");
        }
        objects.set(1, "<< /Type /Pages /Kids [" + kids + "] /Count " + urisPerPage.size() + " >>");
        StringBuilder out = new StringBuilder("%PDF-1.4\n");
        List<Integer> offsets = new ArrayList<>();
        for (int i = 0; i < objects.size(); i++) {
            offsets.add(out.length());
            out.append(i + 1).append(" 0 obj\n").append(objects.get(i)).append("\nendobj\n");
        }
        int xref = out.length();
        out.append("xref\n0 ").append(objects.size() + 1).append("\n0000000000 65535 f \n");
        for (int offset : offsets) {
            out.append(String.format(Locale.ROOT, "%010d 00000 n \n", offset));
        }
        out.append("trailer\n<< /Size ").append(objects.size() + 1).append(" /Root 1 0 R >>\nstartxref\n")
                .append(xref).append("\n%%EOF\n");
        return out.toString().getBytes(StandardCharsets.ISO_8859_1);
    }

    /** The page number of each table-of-contents row in Brihad HTML. */
    static List<Integer> tocPages(String html) {
        List<Integer> out = new ArrayList<>();
        Matcher m = Pattern.compile("<span class=\"toc-page\"[^>]*>([0-9]+)</span>").matcher(html);
        while (m.find()) {
            out.add(Integer.parseInt(m.group(1)));
        }
        return out;
    }

    /** The final Brihad print with each (blanked) section marker as a link, to find where it landed. */
    static String linkBlankMarkers(String finalHtml) {
        String open = "<span style=\"color:#fff;font-size:1px;\">";
        Matcher m = Pattern.compile(Pattern.quote(open + "&nbsp;</span>")).matcher(finalHtml);
        StringBuilder out = new StringBuilder();
        int index = 0;
        while (m.find()) {
            m.appendReplacement(out, Matcher.quoteReplacement(open + "<a href=\"" + BrihadPdf.MARKER_URL + index++
                    + "\" style=\"color:#fff;text-decoration:none;\">&nbsp;</a></span>"));
        }
        m.appendTail(out);
        return out.toString();
    }

    /** The marker number of the link that {@link #linkLastTocRow} puts on the last row of the contents. */
    static final int LAST_TOC_ROW = 99_999;

    /** The final Brihad print with the last row of the table of contents as a link too. */
    static String linkLastTocRow(String finalHtml) {
        int title = finalHtml.lastIndexOf("<span class=\"toc-title\">");
        int from = title + "<span class=\"toc-title\">".length();
        int to = finalHtml.indexOf("</span>", from);
        return finalHtml.substring(0, from) + "<a href=\"" + BrihadPdf.MARKER_URL + LAST_TOC_ROW
                + "\" style=\"color:inherit;text-decoration:none;\">" + finalHtml.substring(from, to) + "</a>"
                + finalHtml.substring(to);
    }

    /**
     * The bookmark titles as a PDF reader decodes them (ISO 32000-1, 7.3.4.2): escapes, and a bare
     * end of line in a literal string (CR, LF or CR LF) read as one LF.
     */
    static List<String> bookmarkTitles(byte[] pdf) {
        String text = latin1(pdf);
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("<< /Title \\(" + (char) 0xFE + (char) 0xFF).matcher(text);
        while (m.find()) {
            List<Integer> bytes = new ArrayList<>();
            for (int i = m.end(); text.charAt(i) != ')'; i++) {
                char c = text.charAt(i);
                if (c == '\\') {
                    char next = text.charAt(++i);
                    bytes.add(next == 'r' ? 13 : next == 'n' ? 10 : (int) next);
                } else if (c == '\r') {
                    if (text.charAt(i + 1) == '\n') {
                        i++;
                    }
                    bytes.add(10);
                } else {
                    bytes.add((int) c);
                }
            }
            StringBuilder title = new StringBuilder();
            for (int i = 0; i + 1 < bytes.size(); i += 2) {
                title.append((char) (bytes.get(i) << 8 | bytes.get(i + 1)));
            }
            out.add(title.toString());
        }
        return out;
    }

    /**
     * The output of a PDF tool (qpdf, pdfinfo, pdftotext) when it is installed, for a second opinion;
     * empty when it is not. {@code FILE} in the arguments is the PDF.
     */
    static Optional<String> pdfTool(byte[] pdf, String name, String... args) throws IOException, InterruptedException {
        for (String dir : System.getenv().getOrDefault("PATH", "").split(":")) {
            if (dir.isEmpty() || !Files.isExecutable(Path.of(dir, name))) {
                continue;
            }
            Path file = Files.createTempFile("lifeastro-test-", ".pdf");
            Path output = Files.createTempFile("lifeastro-test-", ".txt");
            try {
                Files.write(file, pdf);
                List<String> command = new ArrayList<>(List.of(Path.of(dir, name).toString()));
                for (String arg : args) {
                    command.add("FILE".equals(arg) ? file.toString() : arg);
                }
                Process process = new ProcessBuilder(command).redirectOutput(output.toFile())
                        .redirectError(ProcessBuilder.Redirect.DISCARD).start();
                int exit = process.waitFor();
                String text = new String(Files.readAllBytes(output), StandardCharsets.UTF_8);
                if (exit != 0) {
                    throw new AssertionError(name + " exited with " + exit + ": " + text);
                }
                return Optional.of(text);
            } finally {
                Files.delete(file);
                Files.delete(output);
            }
        }
        return Optional.empty();
    }

    static List<String> qpdfBookmarkTitles(String qpdfJson) throws IOException {
        List<String> out = new ArrayList<>();
        addTitles(JSON.readTree(qpdfJson).path("outlines"), out);
        return out;
    }

    private static void addTitles(JsonNode items, List<String> out) {
        for (JsonNode item : items) {
            out.add(item.path("title").asText());
            addTitles(item.path("kids"), out);
        }
    }

    /**
     * What Brihad HTML draws, without the words: every chart (sign numbers, and each planet's cell and
     * colour) and every planet glyph. The same report in another language draws the same.
     */
    static List<String> drawn(String html) {
        List<String> out = new ArrayList<>();
        Matcher chart = Pattern.compile("<svg viewBox=\"0 0 100 100\".*?</svg>", Pattern.DOTALL).matcher(html);
        while (chart.find()) {
            out.add(chart.group().replaceAll("(<tspan fill=\"[^\"]++\">)[^<]*+", "$1"));
        }
        Matcher glyph = Pattern.compile("<div class=\"graha-glyph\">(.*?)</div>", Pattern.DOTALL).matcher(html);
        while (glyph.find()) {
            out.add(glyph.group(1));
        }
        return out;
    }

    /** A fixture's JSON object as the templates read it; null for JSON null. */
    static Object js(JsonNode node) {
        return node == null || !node.isObject() ? null : ReportData.of(node);
    }

    /** Caller branding as the templates read it, or null. */
    static Object caller(JsonNode camelCase) {
        Branding branding = branding(camelCase);
        return branding == null ? null : branding.toJs();
    }

    static List<Object> numbers(JsonNode array) {
        if (array == null || !array.isArray()) {
            return null;
        }
        List<Object> out = new ArrayList<>();
        array.forEach(n -> out.add(n.asDouble()));
        return out;
    }

    /** What Chromium drew on each page: the pages' content streams, inflated. */
    static List<String> pageContents(byte[] pdf) {
        String text = latin1(pdf);
        Matcher m = Pattern.compile("<<([^>]*+)>>\\s*+stream\\r?\\n").matcher(text);
        Pattern page = Pattern.compile("^[0-9.]+ 0 0 -[0-9.]+ 0 [0-9.]+ cm");
        List<String> out = new ArrayList<>();
        while (m.find()) {
            int end = text.indexOf("endstream", m.end());
            if (end < 0 || !m.group(1).contains("FlateDecode")) {
                continue;
            }
            try (InputStream in = new InflaterInputStream(
                    new ByteArrayInputStream(text.substring(m.end(), end).getBytes(StandardCharsets.ISO_8859_1)))) {
                String content = new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
                if (page.matcher(content).find()) {
                    out.add(content);
                }
            } catch (IOException e) {
                continue; // a font or an image, not deflated text
            }
        }
        return out;
    }

    /** The scale and offset of a page's content: 3.125 is 100%, less means Chrome shrank it. */
    static double[] pageBox(String content) {
        Matcher m = Pattern.compile("([0-9.]+) 0 0 \\1 ([-0-9.]+) ([-0-9.]+) cm").matcher(content);
        if (!m.find()) {
            return null; // nothing drawn
        }
        return new double[] {Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)), Double.parseDouble(m.group(3))};
    }

    static double[] mediaBox(byte[] pdf) {
        Matcher m = Pattern.compile("/MediaBox\\s*\\[\\s*0 0 ([0-9.]+) ([0-9.]+)").matcher(latin1(pdf));
        if (!m.find()) {
            throw new AssertionError("no /MediaBox");
        }
        return new double[] {Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2))};
    }

    static String firstDifference(String id, String expected, String actual) {
        int at = 0;
        int common = Math.min(expected.length(), actual.length());
        while (at < common && expected.charAt(at) == actual.charAt(at)) {
            at++;
        }
        int from = Math.max(0, at - 150);
        return id + " differs from Node at char " + at + "\n--- Node ---\n"
                + expected.substring(from, Math.min(expected.length(), at + 200)) + "\n--- Java ---\n"
                + actual.substring(from, Math.min(actual.length(), at + 200));
    }
}
