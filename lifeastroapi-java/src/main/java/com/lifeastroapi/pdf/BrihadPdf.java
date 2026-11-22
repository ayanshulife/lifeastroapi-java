package com.lifeastroapi.pdf;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * The Brihad kundli PDF: running header and footer, a table of contents with the real pages (read
 * from a first print in which every section marker is a link) and bookmarks. Short sections share a
 * page, so two rows or bookmarks with the same page are right.
 */
final class BrihadPdf {

    static final String MARKER_URL = "https://toc.lifeastroapi.invalid/T";

    private static final Pattern MARKER =
            Pattern.compile("<span style=\"color:#fff;font-size:1px;\">⟦T([0-9]+)⟧</span>");

    private static final Pattern LOCATOR = Pattern.compile("⟦T[0-9]+⟧");

    private BrihadPdf() {
    }

    static byte[] print(Object data, Branding branding, PdfOptions options, PdfEngine engine) {
        PdfOptions withChrome = options(data, branding, options);
        String base = Report.KUNDLI_BRIHAD.render(data, branding);
        Object tagged = BrihadSections.tagBrihadSectionsForToc(base);
        String html = Js.s(Js.get(tagged, "html"));
        Object titles = Js.get(tagged, "titles");
        int count = (int) Js.len(titles);
        if (count == 0) {
            return engine.htmlToPdf(base, withChrome);
        }
        String heading = heading(Js.get(data, "Locale"));

        // Print 1: a table of contents of the final height, and links that tell each section's page.
        List<Object> placeholder = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            placeholder.add(Js.obj("title", Js.at(titles, i), "page", (double) (i + 1)));
        }
        byte[] first = engine.htmlToPdf(insertAfterCover(linkMarkers(html), toc(placeholder, heading)), withChrome);

        List<Object> entries = new ArrayList<>(count);
        List<PdfOutline.Item> bookmarks = new ArrayList<>(count);
        for (Map.Entry<Integer, Integer> found : pagesInOrder(first, count).entrySet()) {
            String title = Js.s(Js.at(titles, found.getKey()));
            int page = found.getValue();
            entries.add(Js.obj("title", title, "page", (double) page));
            boolean part = Locales.PART_PREFIX_RE.test(Js.trim(title));
            bookmarks.add(new PdfOutline.Item(title, page, part ? 1 : 2));
        }
        if (entries.isEmpty()) {
            return engine.htmlToPdf(base, withChrome); // no table of contents rather than a wrong one
        }

        // Print 2: the real page numbers, then the bookmarks from the same numbers.
        byte[] pdf = engine.htmlToPdf(insertAfterCover(withoutLocators(html), toc(entries, heading)), withChrome);
        try {
            return PdfOutline.add(pdf, bookmarks);
        } catch (PdfException e) {
            return pdf; // an engine whose PDF cannot take bookmarks
        }
    }

    private static Map<Integer, Integer> pagesInOrder(byte[] pdf, int count) {
        Map<Integer, Integer> out = new TreeMap<>();
        try {
            PdfFile.parse(pdf).numberedLinkPages(MARKER_URL).forEach((marker, page) -> {
                if (marker < count) {
                    out.put(marker, page);
                }
            });
        } catch (PdfException e) {
            out.clear(); // unreadable: handled as no pages found
        }
        return out;
    }

    /**
     * The options of both prints. The templates take both brandings and resolve them themselves:
     * the palette needs to know which colours the caller gave.
     */
    static PdfOptions options(Object data, Branding branding, PdfOptions given) {
        Object report = Js.get(data, "Branding");
        Object caller = branding == null ? null : branding.toJs();
        String header = given.headerTemplateOption();
        String footer = given.footerTemplateOption();
        Boolean show = given.displayHeaderFooterOption();
        return given.toBuilder()
                .displayHeaderFooter(show == null || show)
                .headerTemplate(header != null && !header.isEmpty()
                        ? header : Js.s(BrihadSections.brihadHeaderTemplate(report, caller)))
                .footerTemplate(footer != null && !footer.isEmpty()
                        ? footer : Js.s(BrihadSections.brihadFooterTemplate(report, caller)))
                .margin(margin().mergedWith(given.margin()))
                .build();
    }

    static String heading(Object locale) {
        Object heading = Locales.own(Locales.TOC_HEADING, Js.nn(Shared.safeLocale(locale), "en"));
        return Js.s(Js.nn(heading, Js.get(Locales.TOC_HEADING, "en")));
    }

    private static String toc(List<Object> entries, String heading) {
        return Js.s(BrihadSections.buildBrihadToc(entries, heading));
    }

    static String linkMarkers(String html) {
        return MARKER.matcher(html).replaceAll("<span style=\"color:#fff;font-size:1px;\"><a href=\"" + MARKER_URL
                + "$1\" style=\"color:#fff;text-decoration:none;\">⟦T$1⟧</a></span>");
    }

    /**
     * The markers are invisible but selectable text, and did their job in the first print. A no-break
     * space keeps the same line box, so the pages found there still hold.
     */
    static String withoutLocators(String html) {
        return LOCATOR.matcher(html).replaceAll("&nbsp;");
    }

    static String insertAfterCover(String html, String toc) {
        int coverEnd = html.indexOf("</section>");
        if (coverEnd < 0) {
            return toc + html;
        }
        int at = coverEnd + "</section>".length();
        return html.substring(0, at) + "\n" + toc + "\n" + html.substring(at);
    }

    static PdfMargin margin() {
        Object m = BrihadSections.BRIHAD_PDF_MARGIN;
        return new PdfMargin(Js.s(Js.get(m, "top")), Js.s(Js.get(m, "right")),
                Js.s(Js.get(m, "bottom")), Js.s(Js.get(m, "left")));
    }
}
