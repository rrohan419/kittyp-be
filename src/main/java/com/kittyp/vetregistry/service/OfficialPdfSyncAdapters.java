package com.kittyp.vetregistry.service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;

import com.kittyp.common.exception.CustomException;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncCandidateRow;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncMode;
import com.kittyp.vetregistry.entity.VeterinaryCouncil;
import com.kittyp.vetregistry.util.RegistryFileParser;

/**
 * One-click official PDF sync adapters for Rajasthan (RJ_SVC), Gujarat (GJ_VC),
 * and All-India VCI (VCI_IVPR). Disabled by default ({@code app.registry.pdf-sources-enabled=false}).
 * Strips all PII inside {@link RegistryFileParser#parsePdf}.
 */
@Configuration
public class OfficialPdfSyncAdapters {

    private static final int MAX_PDF_BYTES = 20 * 1024 * 1024;

    @Bean
    CouncilRegistrySourceAdapter rsvcPdfAdapter(
            @Value("${app.registry.pdf-sources-enabled:false}") boolean enabled,
            @Value("${app.registry.rsvc.pdf-url:https://www.rajvetcouncil.in/content/downloads/Provisional%20Electoral%20Roll.pdf}") String url) {
        return new PdfUrlAdapter("RJ_SVC", url, enabled);
    }

    @Bean
    CouncilRegistrySourceAdapter gvcPdfAdapter(
            @Value("${app.registry.pdf-sources-enabled:false}") boolean enabled,
            @Value("${app.registry.gvc.pdf-url:https://gvc.org.in/upload_image/Final_Electoral_Roll_19_10_2026.pdf}") String url) {
        return new PdfUrlAdapter("GJ_VC", url, enabled);
    }

    @Bean
    CouncilRegistrySourceAdapter ivprPdfAdapter(
            @Value("${app.registry.pdf-sources-enabled:false}") boolean enabled,
            @Value("${app.registry.ivpr.pdf-url:https://gvc.org.in/upload_image/IVPR_2023.pdf}") String url) {
        return new PdfUrlAdapter("VCI_IVPR", url, enabled);
    }

    private static final class PdfUrlAdapter implements CouncilRegistrySourceAdapter {
        private final String councilCode;
        private final String pdfUrl;
        private final boolean enabled;
        private final HttpClient client;

        private PdfUrlAdapter(String councilCode, String pdfUrl, boolean enabled) {
            this.councilCode = councilCode;
            this.pdfUrl = pdfUrl;
            this.enabled = enabled;
            this.client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();
        }

        @Override
        public String councilCode() {
            return councilCode;
        }

        @Override
        public SyncMode syncMode() {
            return SyncMode.API_LISTING;
        }

        @Override
        public boolean isEnabled() {
            return enabled;
        }

        @Override
        public List<SyncCandidateRow> fetchAll(VeterinaryCouncil council) {
            if (!enabled) {
                throw new CustomException(
                        "Automated PDF sync for " + councilCode + " is disabled. Enable app.registry.pdf-sources-enabled or upload the PDF/CSV manually.",
                        HttpStatus.CONFLICT);
            }
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(pdfUrl))
                        .timeout(Duration.ofSeconds(45))
                        .GET()
                        .build();
                HttpResponse<InputStream> res = client.send(req, HttpResponse.BodyHandlers.ofInputStream());
                if (res.statusCode() < 200 || res.statusCode() >= 300) {
                    throw new IllegalStateException("HTTP " + res.statusCode() + " fetching PDF for " + councilCode);
                }
                byte[] pdfBytes;
                try (InputStream in = res.body(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                    byte[] buf = new byte[8192];
                    int total = 0;
                    int read;
                    while ((read = in.read(buf)) != -1) {
                        total += read;
                        if (total > MAX_PDF_BYTES) {
                            throw new IllegalStateException("PDF exceeded 20 MB safety limit for " + councilCode);
                        }
                        out.write(buf, 0, read);
                    }
                    pdfBytes = out.toByteArray();
                }
                return RegistryFileParser.parsePdf(new ByteArrayInputStream(pdfBytes), councilCode);
            } catch (CustomException e) {
                throw e;
            } catch (Exception e) {
                throw new IllegalStateException("Failed to fetch/parse PDF for " + councilCode + ": " + e.getMessage(), e);
            }
        }
    }
}
