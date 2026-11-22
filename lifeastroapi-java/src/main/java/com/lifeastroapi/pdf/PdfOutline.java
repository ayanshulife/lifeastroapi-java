package com.lifeastroapi.pdf;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Adds bookmarks to a PDF printed by Chromium, as an incremental update: the original bytes stay
 * as they are, and so do the document's title and other information. Titles may be in any script.
 * The same as the Node.js SDK's {@code addPdfOutline}; {@link ReportPdf} uses it for the Brihad
 * kundli.
 */
public final class PdfOutline {

    /**
     * One bookmark.
     *
     * @param title the label
     * @param page  the 1-based page it opens
     * @param level the 1-based depth: an item nests under the last one of a smaller level
     */
    public record Item(String title, int page, int level) {
        /**
         * Creates the bookmark.
         *
         * @param title the label
         * @param page  the 1-based page it opens
         * @param level the 1-based depth
         */
        public Item {
            Objects.requireNonNull(title, "title");
        }
    }

    private static final Pattern EXISTING_OUTLINES = Pattern.compile("/Outlines\\s+[0-9]+\\s+0\\s+R");
    private static final Pattern EXISTING_PAGE_MODE = Pattern.compile("/PageMode\\s*/[A-Za-z0-9_]+");

    private PdfOutline() {
    }

    /**
     * Appends an outline.
     *
     * @param pdf   a PDF with a cross-reference table, as Chromium writes
     * @param items the bookmarks in order; pages are clamped to the document, blank titles dropped
     * @return the new PDF, or {@code pdf} itself when there is nothing to add
     * @throws PdfException when the PDF cannot be read
     */
    public static byte[] add(byte[] pdf, List<Item> items) {
        Objects.requireNonNull(pdf, "pdf");
        if (items.isEmpty()) {
            return pdf;
        }
        PdfFile file = PdfFile.parse(pdf);
        List<Item> valid = new ArrayList<>();
        for (Item item : items) {
            if (!Js.trim(item.title()).isEmpty()) {
                int page = Math.min(Math.max(1, item.page()), file.pages().size());
                valid.add(new Item(item.title(), page, Math.max(1, item.level())));
            }
        }
        if (valid.isEmpty()) {
            return pdf;
        }

        int n = valid.size();
        int outlineRoot = file.maxObject() + 1;
        int firstItem = outlineRoot + 1;
        int[] parent = new int[n];
        List<List<Integer>> children = new ArrayList<>();
        List<Integer> top = new ArrayList<>();
        Deque<Integer> path = new ArrayDeque<>();
        for (int i = 0; i < n; i++) {
            children.add(new ArrayList<>());
            int level = valid.get(i).level();
            while (!path.isEmpty() && valid.get(path.peek()).level() >= level) {
                path.pop();
            }
            if (path.isEmpty()) {
                parent[i] = -1;
                top.add(i);
            } else {
                parent[i] = path.peek();
                children.get(parent[i]).add(i);
            }
            path.push(i);
        }
        // All open: /Count is the number of descendants. A child always follows its parent.
        int[] descendants = new int[n];
        for (int i = n - 1; i >= 0; i--) {
            for (int child : children.get(i)) {
                descendants[i] += 1 + descendants[child];
            }
        }

        Map<Integer, String> bodies = new TreeMap<>();
        bodies.put(outlineRoot, "<< /Type /Outlines /First " + ref(firstItem + top.get(0))
                + " /Last " + ref(firstItem + top.get(top.size() - 1)) + " /Count " + n + " >>");
        for (int i = 0; i < n; i++) {
            List<Integer> siblings = parent[i] < 0 ? top : children.get(parent[i]);
            List<Integer> kids = children.get(i);
            int at = siblings.indexOf(i);
            StringBuilder body = new StringBuilder("<< /Title ").append(text(valid.get(i).title()))
                    .append(" /Parent ").append(ref(parent[i] < 0 ? outlineRoot : firstItem + parent[i]));
            if (at > 0) {
                body.append(" /Prev ").append(ref(firstItem + siblings.get(at - 1)));
            }
            if (at < siblings.size() - 1) {
                body.append(" /Next ").append(ref(firstItem + siblings.get(at + 1)));
            }
            if (!kids.isEmpty()) {
                body.append(" /First ").append(ref(firstItem + kids.get(0)))
                        .append(" /Last ").append(ref(firstItem + kids.get(kids.size() - 1)))
                        .append(" /Count ").append(descendants[i]);
            }
            body.append(" /Dest [").append(ref(file.pages().get(valid.get(i).page() - 1))).append(" /Fit] >>");
            bodies.put(firstItem + i, body.toString());
        }
        bodies.put(file.root(), catalog(file, outlineRoot));

        StringBuilder update = new StringBuilder("\n");
        Map<Integer, Long> offsets = new TreeMap<>();
        bodies.forEach((object, body) -> {
            offsets.put(object, (long) pdf.length + update.length());
            update.append(object).append(" 0 obj\n").append(body).append("\nendobj\n");
        });
        long xref = (long) pdf.length + update.length();
        update.append("xref\n");
        List<Integer> objects = new ArrayList<>(offsets.keySet());
        for (int i = 0; i < objects.size(); ) {
            int j = i;
            while (j + 1 < objects.size() && objects.get(j + 1) == objects.get(j) + 1) {
                j++;
            }
            update.append(objects.get(i)).append(' ').append(j - i + 1).append('\n');
            for (; i <= j; i++) {
                // Not String.format: the default locale may use other digits.
                String offset = Long.toString(offsets.get(objects.get(i)));
                update.append("0".repeat(Math.max(0, 10 - offset.length()))).append(offset).append(" 00000 n \n");
            }
        }
        update.append("trailer\n<< /Size ").append(objects.get(objects.size() - 1) + 1)
                .append(" /Root ").append(ref(file.root()));
        if (file.info() >= 0) {
            // The last trailer replaces the earlier ones: without this the document loses its title.
            update.append(" /Info ").append(ref(file.info()));
        }
        update.append(" /Prev ").append(file.startXref())
                .append(" >>\nstartxref\n").append(xref).append("\n%%EOF\n");

        byte[] tail = update.toString().getBytes(StandardCharsets.ISO_8859_1); // one byte per char
        byte[] out = new byte[pdf.length + tail.length];
        System.arraycopy(pdf, 0, out, 0, pdf.length);
        System.arraycopy(tail, 0, out, pdf.length, tail.length);
        return out;
    }

    private static String catalog(PdfFile file, int outlineRoot) {
        String inner = Js.trim(file.object(file.root()));
        inner = EXISTING_OUTLINES.matcher(inner).replaceAll("");
        inner = EXISTING_PAGE_MODE.matcher(inner).replaceAll("");
        int close = inner.lastIndexOf(">>");
        if (close < 0) {
            throw new PdfException("PDF outline: the /Root object is not a dictionary");
        }
        return inner.substring(0, close) + " /Outlines " + ref(outlineRoot) + " /PageMode /UseOutlines "
                + inner.substring(close);
    }

    private static String ref(int object) {
        return object + " 0 R";
    }

    /** A literal string of UTF-16BE bytes with a BOM, one char per byte. */
    private static String text(String s) {
        StringBuilder out = new StringBuilder("(").append((char) 0xFE).append((char) 0xFF);
        for (int i = 0; i < s.length(); i++) {
            escaped(out, (char) (s.charAt(i) >> 8));
            escaped(out, (char) (s.charAt(i) & 0xFF));
        }
        return out.append(')').toString();
    }

    private static void escaped(StringBuilder out, char b) {
        switch (b) {
            case '(', ')', '\\' -> out.append('\\').append(b);
            // A reader turns a bare CR in a literal string into LF: every Malayalam letter (U+0Dxx) has one.
            case '\r' -> out.append("\\r");
            case '\n' -> out.append("\\n");
            default -> out.append(b);
        }
    }
}
