package com.lifeastroapi.pdf;

import java.util.Locale;
import java.util.regex.Matcher;

/**
 * Page margins as CSS lengths ({@code 10mm}, {@code 1cm}, {@code 0.5in}, {@code 20px}), in CSS
 * order. A side you set wins over the page's own CSS {@code @page} margin. A null or blank side
 * keeps the page's own (0 for HTML without one, the Brihad kundli's own for that report); {@code 0}
 * is no margin.
 *
 * @param top    the top margin
 * @param right  the right margin
 * @param bottom the bottom margin
 * @param left   the left margin
 */
public record PdfMargin(String top, String right, String bottom, String left) {

    /**
     * Creates the margins.
     *
     * @param top    the top margin
     * @param right  the right margin
     * @param bottom the bottom margin
     * @param left   the left margin
     * @throws IllegalArgumentException when a side is not a CSS length
     */
    public PdfMargin {
        inches(top);
        inches(right);
        inches(bottom);
        inches(left);
    }

    /**
     * The same margin on every side.
     *
     * @param all a CSS length
     * @return the margins
     */
    public static PdfMargin all(String all) {
        return new PdfMargin(all, all, all, all);
    }

    /** Not set: null, or white space as JavaScript's trim sees it. */
    private static boolean isBlank(String side) {
        return side == null || Js.trim(side).isEmpty();
    }

    /** These margins, side by side replaced by what {@code given} sets (the Node.js SDK's mergeMargin). */
    PdfMargin mergedWith(PdfMargin given) {
        if (given == null) {
            return this;
        }
        return new PdfMargin(
                isBlank(given.top) ? top : given.top,
                isBlank(given.right) ? right : given.right,
                isBlank(given.bottom) ? bottom : given.bottom,
                isBlank(given.left) ? left : given.left);
    }

    /** A CSS length in inches, as Puppeteer reads it (no unit is pixels). */
    static double inches(String length) {
        if (isBlank(length)) {
            return 0;
        }
        Matcher m = PrintCss.LENGTH.matcher(Js.trim(length));
        if (!m.matches()) {
            throw new IllegalArgumentException("Not a CSS length (10mm, 1cm, 0.5in, 20px): " + length);
        }
        double n = Double.parseDouble(m.group(1));
        String unit = m.group(2) == null ? "px" : m.group(2).toLowerCase(Locale.ROOT);
        return switch (unit) {
            case "in" -> n;
            case "cm" -> n / 2.54;
            case "mm" -> n / 25.4;
            default -> n / 96;
        };
    }
}
