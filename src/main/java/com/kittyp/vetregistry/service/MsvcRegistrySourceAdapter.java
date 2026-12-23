package com.kittyp.vetregistry.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kittyp.common.exception.CustomException;
import com.kittyp.vetregistry.dto.VetRegistryModels.OfficialStatus;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncCandidateRow;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncMode;
import com.kittyp.vetregistry.entity.VeterinaryCouncil;

import lombok.extern.slf4j.Slf4j;

/**
 * Permission-gated adapter for Maharashtra State Veterinary Council (MSVC).
 * <ul>
 *   <li>Disabled by default ({@code app.registry.msvc.source-enabled=false}) until official
 *       automated collection permission is confirmed with MSVC Nagpur.</li>
 *   <li>NEVER calls {@code /api/export-list-data}.</li>
 *   <li>Immediately discards all PII (email, mobile, address, certificates, ID cards, renewal dates).</li>
 *   <li>Optionally includes {@code /api/provdoctordetails} tagged explicitly as {@code PROVISIONAL}.</li>
 * </ul>
 */
@Slf4j
@Component
public class MsvcRegistrySourceAdapter implements CouncilRegistrySourceAdapter {

    public static final String COUNCIL_CODE = "MH_MSVC";
    private static final String LIST_OF_NEW_PATH = "/api/listofnew";
    private static final String PROVISIONAL_PATH = "/api/provdoctordetails";
    private static final int MAX_RESPONSE_BYTES = 4 * 1024 * 1024;
    private static final int MAX_ALLOWED_PAGE_SIZE = 100;
    private static final int PROVISIONAL_PAGE_SIZE = 10;
    private static final int MAX_ALLOWED_PAGES = 250;
    private static final int MAX_RETRIES = 2;
    private static final long PAGE_DELAY_MS = 150L;

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final boolean sourceEnabled;
    private final boolean includeProvisional;
    private final int pageSize;
    private final int maxPages;

    public MsvcRegistrySourceAdapter(
            @Qualifier("msvcRestClient") RestClient restClient,
            ObjectMapper objectMapper,
            @Value("${app.registry.msvc.base-url:${app.msvc.base-url:https://msvc.maharashtra.gov.in}}") String baseUrl,
            @Value("${app.registry.msvc.source-enabled:false}") boolean sourceEnabled,
            @Value("${app.registry.msvc.include-provisional:true}") boolean includeProvisional,
            @Value("${app.registry.msvc.page-size:100}") int pageSize,
            @Value("${app.registry.msvc.max-pages:150}") int maxPages) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        this.baseUrl = trimTrailingSlash(baseUrl);
        this.sourceEnabled = sourceEnabled;
        this.includeProvisional = includeProvisional;
        this.pageSize = Math.max(1, Math.min(pageSize, MAX_ALLOWED_PAGE_SIZE));
        this.maxPages = Math.max(1, Math.min(maxPages, MAX_ALLOWED_PAGES));
    }

    @Override
    public String councilCode() {
        return COUNCIL_CODE;
    }

    @Override
    public SyncMode syncMode() {
        return SyncMode.API_LISTING;
    }

    @Override
    public boolean isEnabled() {
        return sourceEnabled;
    }

    @Override
    public List<SyncCandidateRow> fetchAll(VeterinaryCouncil council) {
        if (!sourceEnabled) {
            throw new CustomException(
                    "Automated MSVC API ingestion is disabled until official access permission is confirmed. Use authorized CSV/Excel import instead.",
                    HttpStatus.CONFLICT);
        }
        List<SyncCandidateRow> rows = new ArrayList<>();
        fetchListing(LIST_OF_NEW_PATH, false, rows);
        if (includeProvisional) {
            fetchListing(PROVISIONAL_PATH, true, rows);
        }
        log.info("MSVC source adapter fetched {} candidate row(s) (includeProvisional={})",
                rows.size(), includeProvisional);
        return rows;
    }

    private void fetchListing(String path, boolean provisional, List<SyncCandidateRow> out) {
        int fetchedThisListing = 0;
        Integer totalReported = null;
        int effectivePageSize = provisional ? Math.min(pageSize, PROVISIONAL_PAGE_SIZE) : pageSize;

        for (int page = 1; page <= maxPages; page++) {
            if (page > 1) {
                sleepQuietly(PAGE_DELAY_MS);
            }
            URI uri = URI.create(baseUrl + path + "?page=" + page + "&pageSize=" + effectivePageSize);
            JsonNode root = fetchJsonWithRetry(uri);
            if (root == null || (root.has("status") && !"success".equalsIgnoreCase(textOrNull(root, "status")))) {
                throw new IllegalStateException("Unexpected MSVC response status from " + path + " (page=" + page + ")");
            }
            JsonNode dataNode = root.get("data");
            if (dataNode == null || !dataNode.isArray()) {
                throw new IllegalStateException("Unexpected MSVC response schema from " + path + " (page=" + page + ")");
            }
            if (root.hasNonNull("total") && root.get("total").isNumber()) {
                totalReported = root.get("total").intValue();
            }
            if (dataNode.isEmpty()) {
                break;
            }
            for (JsonNode item : dataNode) {
                // Only extract verification-relevant fields; discard all PII and renewal_date immediately.
                String regNo = provisional
                        ? firstNonBlank(textOrNull(item, "provisionalRegistrationNo"), textOrNull(item, "registrationNo"))
                        : textOrNull(item, "registrationNo");
                String fullName = textOrNull(item, "fullName");
                String category = provisional ? "PROVISIONAL" : normalizeCategory(textOrNull(item, "regType"));
                String statusRaw = textOrNull(item, "Registration_status");
                String sourceId = textOrNull(item, "id");
                OfficialStatus override = provisional ? OfficialStatus.PROVISIONAL : null;
                out.add(new SyncCandidateRow(regNo, fullName, category, statusRaw, override, sourceId));
            }
            fetchedThisListing += dataNode.size();
            // MSVC's /api/provdoctordetails ignores page/pageSize and returns the full list on page 1.
            if (provisional) {
                break;
            }
            if (totalReported != null && fetchedThisListing >= totalReported) {
                break;
            }
            if (totalReported == null && dataNode.size() < effectivePageSize) {
                break;
            }
        }
        if (totalReported != null && fetchedThisListing < totalReported) {
            throw new IllegalStateException(
                    "Incomplete MSVC pagination from " + path + ": fetched " + fetchedThisListing + " of " + totalReported);
        }
    }

    private JsonNode fetchJsonWithRetry(URI uri) {
        RuntimeException last = null;
        for (int attempt = 0; attempt <= MAX_RETRIES; attempt++) {
            try {
                return fetchJson(uri);
            } catch (RetryableHttpException e) {
                last = e;
                if (attempt < MAX_RETRIES) {
                    log.warn("Transient {} on {}, retrying ({}/{})",
                            e.getMessage(), uri.getPath(), attempt + 1, MAX_RETRIES);
                    sleepQuietly(500L * (attempt + 1));
                }
            }
        }
        throw last;
    }

    private JsonNode fetchJson(URI uri) {
        return restClient.get().uri(uri).exchange((req, res) -> {
            int status = res.getStatusCode().value();
            if (status == 502 || status == 503 || status == 504) {
                throw new RetryableHttpException(
                        "MSVC HTTP " + status + " on " + uri.getPath() + "?" + uri.getQuery());
            }
            if (status < 200 || status >= 300) {
                throw new IllegalStateException(
                        "MSVC HTTP " + status + " on " + uri.getPath() + "?" + uri.getQuery());
            }
            return objectMapper.readTree(readBounded(res.getBody()));
        });
    }

    private static void sleepQuietly(long ms) {
        if (ms <= 0) {
            return;
        }
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class RetryableHttpException extends RuntimeException {
        private RetryableHttpException(String message) {
            super(message);
        }
    }

    private static byte[] readBounded(InputStream input) throws IOException {
        if (input == null) {
            return new byte[0];
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int read;
        while ((read = input.read(buffer)) != -1) {
            total += read;
            if (total > MAX_RESPONSE_BYTES) {
                throw new IllegalStateException("MSVC response exceeded safety limit");
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private static String normalizeCategory(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String upper = raw.trim().toUpperCase(java.util.Locale.ROOT);
        return switch (upper) {
            case "NEW" -> "NEW";
            case "RENEW", "RENEWAL" -> "RENEW";
            case "UPGRADEDEGREE", "UPGRADE" -> "UPGRADE";
            case "PROVISIONAL" -> "PROVISIONAL";
            default -> upper.length() <= 40 ? upper : upper.substring(0, 40);
        };
    }

    private static String textOrNull(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) {
            return null;
        }
        JsonNode value = node.get(field);
        String text = value.isTextual() ? value.asText() : value.toString();
        return text == null ? null : text.trim();
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) {
            return a;
        }
        return (b != null && !b.isBlank()) ? b : null;
    }

    private static String trimTrailingSlash(String url) {
        String trimmed = url == null ? "https://msvc.maharashtra.gov.in" : url.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }
}
