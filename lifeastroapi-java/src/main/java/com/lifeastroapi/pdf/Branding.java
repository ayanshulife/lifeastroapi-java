package com.lifeastroapi.pdf;

import java.util.Map;
import java.util.Objects;

/**
 * Your branding on a report: company name, logo, colours, footer line and watermark. Every field is
 * optional. A field you set wins over the branding inside the report JSON, which wins over the
 * defaults; a blank one counts as not set. Immutable.
 *
 * <pre>{@code
 * Branding branding = Branding.builder()
 *         .companyName("Acme Astro")
 *         .logoUrl("https://cdn.example/logo.png")
 *         .primaryColor("#6b21a8")
 *         .build();
 * }</pre>
 */
public final class Branding {

    private final String companyName;
    private final String logoUrl;
    private final String primaryColor;
    private final String secondaryColor;
    private final String footerText;
    private final String watermarkText;

    private Branding(Builder b) {
        companyName = b.companyName;
        logoUrl = b.logoUrl;
        primaryColor = b.primaryColor;
        secondaryColor = b.secondaryColor;
        footerText = b.footerText;
        watermarkText = b.watermarkText;
    }

    /**
     * A new builder.
     *
     * @return the builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Shown on the cover and in the Brihad running header, as you wrote it.
     *
     * @return the value, or null when not set
     */
    public String companyName() {
        return companyName;
    }

    /**
     * The logo at the top of the cover: an http(s) URL ({@code //host/path} becomes https), a {@code data:image/...} URI or a relative URL. Anything else is left out.
     *
     * @return the value, or null when not set
     */
    public String logoUrl() {
        return logoUrl;
    }

    /**
     * The accent colour of headings and table headers, and of the Brihad kundli's whole design, for example {@code #6b21a8}. Any CSS hex, name, rgb or hsl colour; one too pale to read is darkened.
     *
     * @return the value, or null when not set
     */
    public String primaryColor() {
        return primaryColor;
    }

    /**
     * The colour of the meta text and the footer, and of the Brihad kundli's details. Read like the primary colour.
     *
     * @return the value, or null when not set
     */
    public String secondaryColor() {
        return secondaryColor;
    }

    /**
     * The footer line of every page, as you wrote it. Default: {@code Generated using LifeAstroAPI}.
     *
     * @return the value, or null when not set
     */
    public String footerText() {
        return footerText;
    }

    /**
     * A diagonal watermark behind the content of every page, for example {@code SAMPLE}. Long text prints smaller.
     *
     * @return the value, or null when not set
     */
    public String watermarkText() {
        return watermarkText;
    }

    /** As the templates read it: camelCase keys, only the fields that are set. */
    Map<String, Object> toJs() {
        Map<String, Object> out = Js.obj();
        if (companyName != null) {
            out.put("companyName", companyName);
        }
        if (logoUrl != null) {
            out.put("logoUrl", logoUrl);
        }
        if (primaryColor != null) {
            out.put("primaryColor", primaryColor);
        }
        if (secondaryColor != null) {
            out.put("secondaryColor", secondaryColor);
        }
        if (footerText != null) {
            out.put("footerText", footerText);
        }
        if (watermarkText != null) {
            out.put("watermarkText", watermarkText);
        }
        return out;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Branding b && toJs().equals(b.toJs());
    }

    @Override
    public int hashCode() {
        return Objects.hash(companyName, logoUrl, primaryColor, secondaryColor, footerText, watermarkText);
    }

    @Override
    public String toString() {
        return "Branding" + toJs();
    }

    /** Builds a {@link Branding}. */
    public static final class Builder {
        private String companyName;
        private String logoUrl;
        private String primaryColor;
        private String secondaryColor;
        private String footerText;
        private String watermarkText;

        private Builder() {
        }

        /**
         * Shown on the cover and in the Brihad running header, as you wrote it.
         *
         * @param value the value
         * @return this builder
         */
        public Builder companyName(String value) {
            companyName = value;
            return this;
        }

        /**
         * The logo at the top of the cover: an http(s) URL ({@code //host/path} becomes https), a {@code data:image/...} URI or a relative URL. Anything else is left out.
         *
         * @param value the value
         * @return this builder
         */
        public Builder logoUrl(String value) {
            logoUrl = value;
            return this;
        }

        /**
         * The accent colour of headings and table headers, and of the Brihad kundli's whole design, for example {@code #6b21a8}. Any CSS hex, name, rgb or hsl colour; one too pale to read is darkened.
         *
         * @param value the value
         * @return this builder
         */
        public Builder primaryColor(String value) {
            primaryColor = value;
            return this;
        }

        /**
         * The colour of the meta text and the footer, and of the Brihad kundli's details. Read like the primary colour.
         *
         * @param value the value
         * @return this builder
         */
        public Builder secondaryColor(String value) {
            secondaryColor = value;
            return this;
        }

        /**
         * The footer line of every page, as you wrote it. Default: {@code Generated using LifeAstroAPI}.
         *
         * @param value the value
         * @return this builder
         */
        public Builder footerText(String value) {
            footerText = value;
            return this;
        }

        /**
         * A diagonal watermark behind the content of every page, for example {@code SAMPLE}. Long text prints smaller.
         *
         * @param value the value
         * @return this builder
         */
        public Builder watermarkText(String value) {
            watermarkText = value;
            return this;
        }

        /**
         * The branding.
         *
         * @return the branding
         */
        public Branding build() {
            return new Branding(this);
        }
    }
}
