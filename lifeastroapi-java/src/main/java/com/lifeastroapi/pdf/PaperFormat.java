package com.lifeastroapi.pdf;

/** Paper sizes, as Puppeteer defines them. The report templates use A4. */
public enum PaperFormat {
    /** ISO A3. */
    A3(11.6929, 16.5354, "297mm", "420mm"),
    /** ISO A4 (the default). */
    A4(8.2677, 11.6929, "210mm", "297mm"),
    /** ISO A5. */
    A5(5.8268, 8.2677, "148mm", "210mm"),
    /** US Letter. */
    LETTER(8.5, 11, "8.5in", "11in"),
    /** US Legal. */
    LEGAL(8.5, 14, "8.5in", "14in"),
    /** Tabloid. */
    TABLOID(11, 17, "11in", "17in");

    private final double width;
    private final double height;
    private final String cssWidth;
    private final String cssHeight;

    PaperFormat(double width, double height, String cssWidth, String cssHeight) {
        this.width = width;
        this.height = height;
        this.cssWidth = cssWidth;
        this.cssHeight = cssHeight;
    }

    /** The value of a CSS {@code size}. */
    String cssSize(boolean landscape) {
        return landscape ? cssHeight + " " + cssWidth : cssWidth + " " + cssHeight;
    }

    /**
     * The portrait width.
     *
     * @return inches
     */
    public double widthInches() {
        return width;
    }

    /**
     * The portrait height.
     *
     * @return inches
     */
    public double heightInches() {
        return height;
    }
}
