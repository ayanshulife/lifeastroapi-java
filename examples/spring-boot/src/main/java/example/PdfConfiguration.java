package example;

import com.lifeastroapi.pdf.ReportPdf;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** One PDF renderer for the application. Its browser starts with the first PDF; Spring closes it. */
@Configuration
public class PdfConfiguration {

    @Bean
    public ReportPdf reportPdf() {
        return ReportPdf.create();
    }
}
