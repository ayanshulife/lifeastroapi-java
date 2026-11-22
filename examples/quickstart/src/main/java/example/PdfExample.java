package example;

import com.fasterxml.jackson.databind.JsonNode;
import com.lifeastroapi.BirthInput;
import com.lifeastroapi.Lang;
import com.lifeastroapi.LifeAstro;
import com.lifeastroapi.errors.LifeAstroException;
import com.lifeastroapi.params.ReportsKundliLiteParams;
import com.lifeastroapi.pdf.Branding;
import com.lifeastroapi.pdf.PdfException;
import com.lifeastroapi.pdf.ReportHtml;
import com.lifeastroapi.pdf.ReportPdf;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A branded kundli PDF in Punjabi, made on this machine with Chrome, Chromium or Edge.
 *
 * <pre>
 * export LIFEASTRO_API_KEY=dv_live_...
 * mvn -q compile exec:java -Dexec.mainClass=example.PdfExample
 * # from report JSON you already have (no API call):
 * mvn -q compile exec:java -Dexec.mainClass=example.PdfExample -Dexec.args=kundli-lite.json
 * </pre>
 */
public final class PdfExample {

    public static void main(String[] args) throws IOException {
        try {
            String report = args.length > 0 ? Files.readString(Path.of(args[0])) : fetch();
            Branding branding = Branding.builder().companyName("Acme Astro").primaryColor("#6b21a8").build();

            Files.writeString(Path.of("kundli.html"), ReportHtml.kundliLite(report, branding)); // needs no browser
            try (ReportPdf pdf = ReportPdf.create()) {
                Files.write(Path.of("kundli.pdf"), pdf.kundliLite(report, branding));
            }
            System.out.println("Wrote kundli.html and kundli.pdf");
        } catch (LifeAstroException | PdfException e) {
            System.err.println(e.getMessage());
            System.exit(1);
        }
    }

    private static String fetch() {
        try (LifeAstro client = LifeAstro.create()) { // the key comes from LIFEASTRO_API_KEY
            JsonNode report = client.reports().kundliLite(ReportsKundliLiteParams.builder()
                    .birth(BirthInput.of("1990-01-15", "10:30", "Asia/Kolkata", 19.076, 72.8777))
                    .name("Arjun Mehta")
                    .lang(Lang.PA)
                    .build());
            return report.toString(); // a JsonNode works as well; text is what you would store
        }
    }
}
