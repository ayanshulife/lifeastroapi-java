package example;

import com.lifeastroapi.pdf.Branding;
import com.lifeastroapi.pdf.ReportPdf;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * A saved report as a branded PDF, rendered by this application (no API call, no credits).
 *
 * <pre>
 * curl -o kundli.pdf localhost:8081/api/reports/1/pdf
 * </pre>
 */
@RestController
public class ReportPdfController {

    private static final Branding BRANDING = Branding.builder().companyName("Acme Astro").build();

    private final ReportPdf pdf;
    private final SavedReportRepository reports;

    public ReportPdfController(ReportPdf pdf, SavedReportRepository reports) {
        this.pdf = pdf;
        this.reports = reports;
    }

    @GetMapping(value = "/api/reports/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> report(@PathVariable long id) {
        SavedReport saved = reports.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"kundli-" + id + ".pdf\"")
                .body(pdf.kundliLite(saved.getJson(), BRANDING));
    }
}
