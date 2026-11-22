package com.lifeastroapi.pdf;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads what the outline and the table of contents need from a PDF that Chromium printed: a
 * cross-reference-table file with uncompressed dictionaries. Patterns stay ASCII and linear, the
 * file can be tens of megabytes of binary data.
 */
final class PdfFile {

    private static final Pattern OBJECT = Pattern.compile("(?<![0-9])([0-9]{1,9})\\s+0\\s+obj(?![A-Za-z0-9_])");
    private static final Pattern ROOT = Pattern.compile("/Root\\s+([0-9]{1,9})\\s+0\\s+R");
    private static final Pattern INFO = Pattern.compile("/Info\\s+([0-9]{1,9})\\s+0\\s+R");
    private static final Pattern START_XREF = Pattern.compile("startxref\\s+([0-9]{1,18})");
    private static final Pattern PAGE = Pattern.compile("/Type\\s*/Page(?![A-Za-z0-9_])");
    private static final Pattern PAGES = Pattern.compile("/Type\\s*/Pages(?![A-Za-z0-9_])");
    private static final Pattern PAGE_TREE = Pattern.compile("/Pages\\s+([0-9]{1,9})\\s+0\\s+R");
    private static final Pattern KIDS = Pattern.compile("/Kids\\s*\\[([^\\]]*+)]");
    private static final Pattern ANNOTS = Pattern.compile("/Annots\\s*(?:\\[([^\\]]*+)]|([0-9]{1,9})\\s+0\\s+R)");
    private static final Pattern REF = Pattern.compile("([0-9]{1,9})\\s+0\\s+R");

    private final Map<Integer, String> objects;
    private final List<Integer> pages;
    private final int maxObject;
    private final int root;
    private final int info;
    private final long startXref;

    private PdfFile(Map<Integer, String> objects, List<Integer> pages, int maxObject, int root, int info,
            long startXref) {
        this.objects = objects;
        this.pages = pages;
        this.maxObject = maxObject;
        this.root = root;
        this.info = info;
        this.startXref = startXref;
    }

    static PdfFile parse(byte[] pdf) {
        String text = new String(pdf, StandardCharsets.ISO_8859_1); // one char per byte
        Map<Integer, String> objects = new HashMap<>();
        List<Integer> inFileOrder = new ArrayList<>();
        int maxObject = 0;
        int after = 0;
        Matcher m = OBJECT.matcher(text);
        while (m.find()) {
            int number = Integer.parseInt(m.group(1));
            maxObject = Math.max(maxObject, number);
            if (m.start() < after) {
                continue; // inside the object before it
            }
            int end = text.indexOf("endobj", m.end());
            if (end < 0) {
                break;
            }
            after = end + "endobj".length();
            int stream = streamStart(text, m.end(), end);
            String body = text.substring(m.end(), stream < 0 ? end : stream); // dictionaries only
            objects.put(number, body);
            if (PAGE.matcher(body).find() && !PAGES.matcher(body).find()) {
                inFileOrder.add(number);
            }
        }
        Matcher r = ROOT.matcher(text);
        if (!r.find()) {
            throw new PdfException("PDF: /Root not found in the trailer");
        }
        int root = Integer.parseInt(r.group(1));
        if (!objects.containsKey(root)) {
            throw new PdfException("PDF: could not read the /Root object");
        }
        if (inFileOrder.isEmpty()) {
            throw new PdfException("PDF: no /Type /Page objects found");
        }
        long startXref = 0;
        int last = text.lastIndexOf("startxref");
        if (last >= 0) {
            Matcher x = START_XREF.matcher(text);
            if (x.find(last)) {
                startXref = Long.parseLong(x.group(1));
            }
        }
        Matcher i = INFO.matcher(text);
        int info = i.find(Math.max(0, text.lastIndexOf("trailer"))) ? Integer.parseInt(i.group(1)) : -1;
        List<Integer> inTreeOrder = pageTree(objects, root);
        List<Integer> pages = inTreeOrder.size() == inFileOrder.size() ? inTreeOrder : inFileOrder;
        return new PdfFile(objects, pages, maxObject, root, info, startXref);
    }

    private static int streamStart(String text, int from, int end) {
        for (int at = from; at < end; at++) {
            // ">>" then white space then "stream": the end of a stream object's dictionary.
            if (text.startsWith(">>", at)) {
                int next = at + 2;
                while (next < end && " \t\r\n".indexOf(text.charAt(next)) >= 0) {
                    next++;
                }
                if (text.startsWith("stream", next)) {
                    return at + 2;
                }
            }
        }
        return -1;
    }

    private static List<Integer> pageTree(Map<Integer, String> objects, int root) {
        List<Integer> out = new ArrayList<>();
        Matcher start = PAGE_TREE.matcher(objects.get(root));
        if (!start.find()) {
            return out;
        }
        Deque<Integer> todo = new ArrayDeque<>(List.of(Integer.parseInt(start.group(1))));
        Set<Integer> seen = new HashSet<>();
        while (!todo.isEmpty()) {
            int number = todo.pop();
            String body = objects.getOrDefault(number, "");
            if (!seen.add(number)) {
                continue;
            }
            if (PAGES.matcher(body).find()) {
                Matcher kids = KIDS.matcher(body);
                if (kids.find()) {
                    List<Integer> children = refs(kids.group(1));
                    for (int i = children.size() - 1; i >= 0; i--) {
                        todo.push(children.get(i));
                    }
                }
            } else if (PAGE.matcher(body).find()) {
                out.add(number);
            }
        }
        return out;
    }

    private static List<Integer> refs(String array) {
        List<Integer> out = new ArrayList<>();
        Matcher m = REF.matcher(array);
        while (m.find()) {
            out.add(Integer.parseInt(m.group(1)));
        }
        return out;
    }

    /**
     * For links to {@code prefix} followed by a number: that number to the 1-based page the link is
     * on (the first page wins).
     */
    Map<Integer, Integer> numberedLinkPages(String prefix) {
        Pattern uri = Pattern.compile("/URI\\s*\\(" + Pattern.quote(prefix) + "([0-9]{1,9})\\)");
        Map<Integer, Integer> out = new HashMap<>();
        for (int i = 0; i < pages.size(); i++) {
            Matcher annots = ANNOTS.matcher(objects.get(pages.get(i)));
            if (!annots.find()) {
                continue;
            }
            String array = annots.group(1) != null
                    ? annots.group(1)
                    : objects.getOrDefault(Integer.parseInt(annots.group(2)), "");
            StringBuilder dictionaries = new StringBuilder(array);
            for (int ref : refs(array)) {
                dictionaries.append(objects.getOrDefault(ref, ""));
            }
            Matcher link = uri.matcher(dictionaries);
            while (link.find()) {
                out.putIfAbsent(Integer.parseInt(link.group(1)), i + 1);
            }
        }
        return out;
    }

    String object(int number) {
        return objects.get(number);
    }

    List<Integer> pages() {
        return pages;
    }

    int maxObject() {
        return maxObject;
    }

    int root() {
        return root;
    }

    /** The object of the document information in the last trailer, -1 when there is none. */
    int info() {
        return info;
    }

    long startXref() {
        return startXref;
    }
}
