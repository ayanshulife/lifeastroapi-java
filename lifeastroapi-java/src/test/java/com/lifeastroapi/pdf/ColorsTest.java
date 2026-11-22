package com.lifeastroapi.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The colour math: the Node SDK's vectors, and colors.json from its source. */
class ColorsTest {

    @Test
    void readsAndPrintsEveryFormLikeNodeInEveryCulture() {
        JsonNode forms = PdfTestSupport.fixture("colors.json").path("forms");
        assertTrue(forms.size() > 400);
        List<PdfTestSupport.Culture> cultures = new ArrayList<>(PdfTestSupport.CULTURES);
        cultures.add(new PdfTestSupport.Culture("en", "UTC"));
        for (PdfTestSupport.Culture culture : cultures) {
            PdfTestSupport.inCulture(culture, () -> {
                for (JsonNode form : forms) {
                    String value = form.get(0).asText();
                    assertEquals(PdfTestSupport.numbers(form.get(1)), Colors.parseColor(value), value);
                    assertEquals(form.get(2).asText(), Colors.printableColor(value, "#1a1a1a"), value);
                }
            });
        }
    }

    @Test
    void contrastDarkenTintAndSeeThroughAreNodes() {
        List<String> lines = new ArrayList<>();
        for (int r = 0; r < 256; r += 15) {
            for (int g = 0; g < 256; g += 15) {
                for (int b = 0; b < 256; b += 15) {
                    Object rgb = Js.list((double) r, (double) g, (double) b);
                    double contrast = Colors.contrastOnWhite(rgb);
                    lines.add(String.join(" ", Colors.toHex(rgb),
                            (contrast >= 3) + "," + (contrast >= 4.5) + "," + (contrast >= 5.2),
                            Colors.toHex(Colors.darkenToContrast(rgb, 4.5)),
                            Colors.toHex(Colors.darkenToContrast(rgb, 5.2)),
                            Colors.toHex(Colors.tintOnWhite(rgb, 5d)), Colors.toHex(Colors.tintOnWhite(rgb, 3d)),
                            Colors.toHex(Colors.tintOnWhite(rgb, 25d)), Colors.seeThrough(rgb)));
                }
            }
        }
        JsonNode golden = PdfTestSupport.fixture("colors.json");
        for (int c = 0; c < 256; c++) {
            double v = c;
            assertEquals(golden.path("contrasts").get(c).asDouble(), Colors.contrastOnWhite(Js.list(v, v, v)),
                    1e-12, "contrast of grey " + c); // Math.pow's last bit is the platform's
        }
        assertEquals(golden.path("grid").asText(),
                PdfTestSupport.sha256(String.join("\n", lines)));
    }

    @Test
    void readsEveryAcceptedCssForm() {
        assertColour("#0B5CAD", 11, 92, 173);
        assertColour("#05a", 0, 85, 170);
        assertColour("#05af", 0, 85, 170);
        assertColour("#0b5cadff", 11, 92, 173);
        assertColour("RebeccaPurple", 102, 51, 153);
        assertColour("rgb(11, 92, 173)", 11, 92, 173);
        assertColour("rgb(11 92 173)", 11, 92, 173);
        assertColour("rgba(0,0,0,0.5)", 128, 128, 128); // half up, not half to even
        assertColour("hsl(210, 100%, 50%)", 0, 128, 255);
        assertColour("rgb(100%, 0%, 0%)", 255, 0, 0);
        assertColour((char) 0xA0 + "#05a" + (char) 0xFEFF, 0, 85, 170); // JavaScript's white space
    }

    private static void assertColour(String value, double r, double g, double b) {
        assertEquals(List.of(r, g, b), Colors.parseColor(value), value);
    }

    @Test
    void refusesWhatCannotBePrinted() {
        for (String value : List.of("", "  ", "constructor", "toString", "inherit", "transparent", "#0000", "rgb(1,2)",
                "#12345", "rgb(1.2.3, 4, 5)", "hsl(1,2,3)", "rgb(" + (char) 0x967 + ",2,3)", "pin" + (char) 0x212A,
                "rgb(" + " ".repeat(60) + "1,2,3)")) {
            assertNull(Colors.parseColor(value), value);
        }
        assertNull(Colors.parseColor(null));
    }

    @Test
    void printsReadableColoursAsGivenAndDarkensOnlyPaleOnes() {
        assertEquals("rebeccapurple", Colors.printableColor(" rebeccapurple ", "#1a1a1a"));
        assertEquals("#1a1a1a", Colors.printableColor("notacolour", "#1a1a1a"));
        Object darker = Colors.parseColor(Colors.printableColor("#ffe14d", "#1a1a1a"));
        assertTrue(Colors.contrastOnWhite(darker) >= 4.5);
        assertEquals(List.of(0d, 0d, 0d), Colors.darkenToContrast(Js.list(255d, 255d, 255d), 22d));
        assertEquals("transparent", Colors.seeThrough(Js.list(255d, 255d, 255d)));
    }

    @Test
    void aSeeThroughFillLooksTheSameOnWhitePaper() {
        for (String hex : List.of("#fcf3e3", "#fffaf0", "#fafafa", "#f0fdf4", "#fef2f2", "#fefce8", "#f5f3ff", "#fff7e8")) {
            Object wanted = Colors.parseColor(hex);
            Object shown = Colors.parseColor(Colors.seeThrough(wanted));
            for (int i = 0; i < 3; i++) {
                assertTrue(Math.abs(Js.num(Js.at(wanted, i)) - Js.num(Js.at(shown, i))) <= 1, hex);
            }
        }
    }

    @Test
    void theBrihadPaletteStaysReadableForAnyBrandColour() {
        List<Object> fills = new ArrayList<>();
        for (String hex : List.of("#fafafa", "#f0fdf4", "#fef2f2", "#fefce8")) {
            fills.add(Colors.parseColor(hex));
        }
        double worstText = 21;
        double worstBanner = 21;
        for (int r = 0; r < 256; r += 15) {
            for (int g = 0; g < 256; g += 15) {
                for (int b = 0; b < 256; b += 15) {
                    String hex = Colors.toHex(Js.list((double) r, (double) g, (double) b));
                    Object palette = BrihadSections.brihadPalette(null,
                            Js.obj("primaryColor", hex, "secondaryColor", hex));
                    Object primary = Js.get(palette, "primary");
                    List<Object> grounds = new ArrayList<>(fills);
                    grounds.add(Colors.tintOnWhite(primary, 5d));
                    grounds.add(Colors.tintOnWhite(primary, 3d));
                    for (Object ink : List.of(primary, Js.get(palette, "accent"), Js.get(palette, "muted"))) {
                        double onWhite = Colors.contrastOnWhite(ink);
                        worstBanner = Math.min(worstBanner, onWhite);
                        for (Object ground : grounds) {
                            worstText = Math.min(worstText, onWhite / Colors.contrastOnWhite(ground));
                        }
                    }
                }
            }
        }
        assertTrue(worstBanner >= 5.2, "white text on the brand: " + worstBanner);
        assertTrue(worstText >= 4.5, "brand text on a tint: " + worstText);
    }
}
