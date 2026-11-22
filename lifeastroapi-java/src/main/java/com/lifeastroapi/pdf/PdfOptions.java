package com.lifeastroapi.pdf;

import java.time.Duration;
import java.util.Objects;

/**
 * Print options, the same as the Node.js SDK's {@code htmlToPdf} options. Immutable.
 *
 * <pre>{@code
 * PdfOptions options = PdfOptions.builder().timeout(Duration.ofSeconds(60)).build();
 * }</pre>
 */
public final class PdfOptions {

    private static final PdfOptions DEFAULTS = new Builder().build();

    private final PaperFormat format;
    private final boolean landscape;
    private final boolean printBackground;
    private final Boolean preferCssPageSize;
    private final PdfMargin margin;
    private final Boolean displayHeaderFooter; // null: not said
    private final String headerTemplate;
    private final String footerTemplate;
    private final double scale;
    private final Duration timeout;
    private final Duration printTimeout;

    private PdfOptions(Builder b) {
        format = b.format;
        landscape = b.landscape;
        printBackground = b.printBackground;
        preferCssPageSize = b.preferCssPageSize;
        margin = b.margin;
        displayHeaderFooter = b.displayHeaderFooter;
        headerTemplate = b.headerTemplate;
        footerTemplate = b.footerTemplate;
        scale = b.scale;
        timeout = b.timeout;
        printTimeout = b.printTimeout;
    }

    /**
     * A4, backgrounds on, the template's own page size and margins, 30 seconds to load and
     * 120 seconds to print.
     *
     * @return the default options
     */
    public static PdfOptions defaults() {
        return DEFAULTS;
    }

    /**
     * A new builder with the defaults.
     *
     * @return the builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * A builder that starts from these options.
     *
     * @return the builder
     */
    public Builder toBuilder() {
        Builder b = new Builder();
        b.format = format;
        b.landscape = landscape;
        b.printBackground = printBackground;
        b.preferCssPageSize = preferCssPageSize;
        b.margin = margin;
        b.displayHeaderFooter = displayHeaderFooter;
        b.headerTemplate = headerTemplate;
        b.footerTemplate = footerTemplate;
        b.scale = scale;
        b.timeout = timeout;
        b.printTimeout = printTimeout;
        return b;
    }

    /**
     * The paper size.
     *
     * @return the format
     */
    public PaperFormat format() {
        return format;
    }

    /**
     * Whether the page is landscape.
     *
     * @return true for landscape
     */
    public boolean landscape() {
        return landscape;
    }

    /**
     * Whether background colours and images are printed.
     *
     * @return true to print them
     */
    public boolean printBackground() {
        return printBackground;
    }

    /**
     * The print parameter {@code preferCSSPageSize}: true unless set, and never with a running
     * header or footer. A {@link #format()} other than A4, or {@link #landscape()}, sets the paper
     * all the same unless the CSS size was asked for ({@link #applyPrintCss(String)}).
     *
     * @return the effective value
     */
    public boolean preferCssPageSize() {
        return !displayHeaderFooter() && (preferCssPageSize == null || preferCssPageSize);
    }

    /** What the caller said, null when nothing. */
    Boolean preferCssPageSizeOption() {
        return preferCssPageSize;
    }

    /**
     * The margins.
     *
     * @return the margins, or null for the document's own
     */
    public PdfMargin margin() {
        return margin;
    }

    /**
     * Whether a running header and footer are printed in the page margins. When not set this is
     * false, except for the Brihad kundli, which prints its own unless this was set to false.
     *
     * @return true to print them
     */
    public boolean displayHeaderFooter() {
        return displayHeaderFooter != null && displayHeaderFooter;
    }

    /** What the caller said, null when nothing. */
    Boolean displayHeaderFooterOption() {
        return displayHeaderFooter;
    }

    /** What the caller gave, null when nothing. */
    String headerTemplateOption() {
        return headerTemplate;
    }

    /** What the caller gave, null when nothing. */
    String footerTemplateOption() {
        return footerTemplate;
    }

    /**
     * The running header.
     *
     * @return the HTML, empty when not set
     */
    public String headerTemplate() {
        return headerTemplate == null ? "<span></span>" : headerTemplate;
    }

    /**
     * The running footer.
     *
     * @return the HTML, empty when not set
     */
    public String footerTemplate() {
        return footerTemplate == null ? "<span></span>" : footerTemplate;
    }

    /**
     * The render scale.
     *
     * @return 0.1 to 2
     */
    public double scale() {
        return scale;
    }

    /**
     * The time allowed for the page, its images and its fonts to load.
     *
     * @return the timeout
     */
    public Duration timeout() {
        return timeout;
    }

    /**
     * The time allowed for printing: four times {@link #timeout()} unless set.
     *
     * @return the timeout
     */
    public Duration printTimeout() {
        return printTimeout != null ? printTimeout : timeout.multipliedBy(4);
    }

    /**
     * The paper width after orientation, for engines.
     *
     * @return inches
     */
    public double paperWidthInches() {
        return landscape ? format.heightInches() : format.widthInches();
    }

    /**
     * The paper height after orientation, for engines.
     *
     * @return inches
     */
    public double paperHeightInches() {
        return landscape ? format.widthInches() : format.heightInches();
    }

    double marginTopInches() {
        return margin == null ? 0 : PdfMargin.inches(margin.top());
    }

    double marginRightInches() {
        return margin == null ? 0 : PdfMargin.inches(margin.right());
    }

    double marginBottomInches() {
        return margin == null ? 0 : PdfMargin.inches(margin.bottom());
    }

    double marginLeftInches() {
        return margin == null ? 0 : PdfMargin.inches(margin.left());
    }

    /**
     * The document to give to a browser. A page's own print CSS wins over the browser's print
     * parameters, so the margins, the paper, {@code printBackground(false)} and the caller's footer
     * in place of the report's travel as a style sheet appended to it. {@link ChromePdfEngine} and
     * {@link GotenbergPdfEngine} do this themselves; call it in a {@link PdfEngine} of your own.
     *
     * @param html a complete HTML document
     * @return the document with that style sheet, or {@code html} itself when these options need none
     */
    public String applyPrintCss(String html) {
        return PrintCss.appliedTo(html, this);
    }

    /** Builds {@link PdfOptions}. */
    public static final class Builder {
        private PaperFormat format = PaperFormat.A4;
        private boolean landscape;
        private boolean printBackground = true;
        private Boolean preferCssPageSize;
        private PdfMargin margin;
        private Boolean displayHeaderFooter;
        private String headerTemplate;
        private String footerTemplate;
        private double scale = 1;
        private Duration timeout = Duration.ofSeconds(30);
        private Duration printTimeout;

        private Builder() {
        }

        /**
         * The paper size. Default A4, which leaves a document's own CSS size alone. Any other
         * format sets the paper, unless {@link #preferCssPageSize(boolean)} was set.
         *
         * @param value the format
         * @return this builder
         */
        public Builder format(PaperFormat value) {
            format = Objects.requireNonNull(value, "format");
            return this;
        }

        /**
         * Landscape orientation. Default false. It sets the paper, unless
         * {@link #preferCssPageSize(boolean)} was set.
         *
         * @param value true for landscape
         * @return this builder
         */
        public Builder landscape(boolean value) {
            landscape = value;
            return this;
        }

        /**
         * Print background colours and images. Default true (the templates are branded). Without
         * them the reports' white-on-colour text prints dark.
         *
         * @param value true to print them
         * @return this builder
         */
        public Builder printBackground(boolean value) {
            printBackground = value;
            return this;
        }

        /**
         * Use the document's own {@code @page} size. Not set, that size holds for portrait A4 and
         * {@link #format(PaperFormat)} or {@link #landscape(boolean)} set the paper otherwise. True
         * keeps the CSS size, false scales it to the paper.
         *
         * @param value true to use it
         * @return this builder
         */
        public Builder preferCssPageSize(boolean value) {
            preferCssPageSize = value;
            return this;
        }

        /**
         * The page margins. Each side you set wins over the document's own CSS {@code @page}
         * margin; the others keep it. The Brihad kundli merges them side by side over its own.
         *
         * @param value the margins
         * @return this builder
         */
        public Builder margin(PdfMargin value) {
            margin = value;
            return this;
        }

        /**
         * Print {@link #headerTemplate(String)} and {@link #footerTemplate(String)} in the page
         * margins; give a margin large enough to hold them. A footer template takes the place of a
         * report's own footer line. The Brihad kundli has a running header and footer unless this
         * is set to false; a template you give replaces that one's.
         *
         * @param value true to print them
         * @return this builder
         */
        public Builder displayHeaderFooter(boolean value) {
            displayHeaderFooter = value;
            return this;
        }

        /**
         * The running header: HTML with inline styles only. Chromium fills spans of the classes
         * {@code pageNumber}, {@code totalPages}, {@code title}, {@code date} and {@code url}.
         *
         * @param value the HTML
         * @return this builder
         */
        public Builder headerTemplate(String value) {
            headerTemplate = value;
            return this;
        }

        /**
         * The running footer: HTML with inline styles only, like the header.
         *
         * @param value the HTML
         * @return this builder
         */
        public Builder footerTemplate(String value) {
            footerTemplate = value;
            return this;
        }

        /**
         * The render scale. Default 1.
         *
         * @param value 0.1 to 2
         * @return this builder
         * @throws IllegalArgumentException outside that range
         */
        public Builder scale(double value) {
            if (!(value >= 0.1 && value <= 2)) {
                throw new IllegalArgumentException("scale must be between 0.1 and 2: " + value);
            }
            scale = value;
            return this;
        }

        /**
         * The time allowed for the page, its images and its fonts to load. Default 30 seconds.
         *
         * @param value a positive duration
         * @return this builder
         */
        public Builder timeout(Duration value) {
            timeout = positive(value, "timeout");
            return this;
        }

        /**
         * The time allowed for printing. Default four times {@link #timeout(Duration)}.
         *
         * @param value a positive duration
         * @return this builder
         */
        public Builder printTimeout(Duration value) {
            printTimeout = positive(value, "printTimeout");
            return this;
        }

        /**
         * The options.
         *
         * @return the options
         */
        public PdfOptions build() {
            return new PdfOptions(this);
        }
    }

    static Duration positive(Duration value, String name) {
        if (value == null || value.isNegative() || value.isZero()) {
            throw new IllegalArgumentException(name + " must be a positive duration");
        }
        return value;
    }
}
