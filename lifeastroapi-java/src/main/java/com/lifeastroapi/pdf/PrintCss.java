package com.lifeastroapi.pdf;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Node.js SDK's {@code printOptionsCss}. A document's own print CSS wins over Chrome's print
 * parameters (the reports set their margins, paper and exact colours), so the options the caller
 * set travel as CSS that wins over it.
 */
final class PrintCss {

    /** A CSS length as Puppeteer reads it; no unit is pixels. */
    static final Pattern LENGTH = Pattern.compile("([0-9]++(?:\\.[0-9]++)?|\\.[0-9]++)(px|in|cm|mm)?",
            Pattern.CASE_INSENSITIVE);

    private static final String NO_BACKGROUNDS =
            // Economy printing paints a see-through fill solid white, which cuts the watermark into strips.
            "body *, body *::before, body *::after { background: transparent !important; box-shadow: none !important; }\n"
            + "html { -webkit-print-color-adjust: economy !important; print-color-adjust: economy !important; }\n"
            + "th, .part-banner .part-h2, .toc-banner, .summary-card, .num-chip, .number-block .number, .moon-sign-badge, "
            + ".year-badge, .remedy-block .category, .dosha-block .severity, .yoga-block .name::before "
            + "{ color: #1a1a1a !important; }\n";

    private PrintCss() {
    }

    /** The length with its unit in lower case, or null when there is none. */
    static String length(String value) {
        if (value == null) {
            return null;
        }
        Matcher m = LENGTH.matcher(Js.trim(value));
        if (!m.matches()) {
            return null;
        }
        return m.group(1) + (m.group(2) == null ? "px" : m.group(2).toLowerCase(Locale.ROOT));
    }

    /** The CSS for these options, empty when none is needed. */
    static String of(PdfOptions options) {
        List<String> page = new ArrayList<>();
        PdfMargin margin = options.margin();
        if (margin != null) {
            side(page, "top", margin.top());
            side(page, "right", margin.right());
            side(page, "bottom", margin.bottom());
            side(page, "left", margin.left());
        }
        // An explicit preferCssPageSize keeps its meaning. Portrait A4 is the default, so it never
        // overrides a document's own size.
        if (options.preferCssPageSizeOption() == null
                && (options.format() != PaperFormat.A4 || options.landscape())) {
            page.add("size: " + options.format().cssSize(options.landscape()) + " !important;");
        }
        if (options.displayHeaderFooter() && options.footerTemplateOption() != null) {
            page.add("@bottom-center { content: none !important; }");
        }
        String css = page.isEmpty() ? "" : "@page { " + String.join(" ", page) + " }\n";
        // The reports ask for exact colours, which prints backgrounds anyway; without them white text needs ink.
        return options.printBackground() ? css : css + NO_BACKGROUNDS;
    }

    private static void side(List<String> page, String name, String value) {
        String length = length(value);
        if (length != null) {
            page.add("margin-" + name + ": " + length + " !important;");
        }
    }

    /** The document to print: untouched when the options need no CSS. */
    static String appliedTo(String html, PdfOptions options) {
        String css = of(options);
        return css.isEmpty() ? html : html + "\n<style>" + css + "</style>";
    }
}
