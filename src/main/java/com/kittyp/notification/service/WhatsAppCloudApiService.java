package com.kittyp.notification.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kittyp.common.exception.CustomException;
import com.kittyp.common.constants.ApiUrl;
import com.kittyp.common.constants.KeyConstant;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@ConditionalOnProperty(name = "whatsapp.enabled", havingValue = "true")
public class WhatsAppCloudApiService implements WhatsAppService {

    private final ObjectMapper objectMapper;
    private final String apiVersion;
    private final String defaultCountryCode;

    public WhatsAppCloudApiService(
            ObjectMapper objectMapper,
            @Value("${whatsapp.api-version:v26.0}") String apiVersion,
            @Value("${whatsapp.default-country-code:91}") String defaultCountryCode) {
        this.objectMapper = objectMapper;
        this.apiVersion = apiVersion == null || apiVersion.isBlank() ? "v26.0" : apiVersion.trim();
        this.defaultCountryCode = defaultCountryCode == null || defaultCountryCode.isBlank()
                ? "91"
                : defaultCountryCode.replace("+", "").trim();
    }

    @Override
    public boolean isConfigured(WhatsAppSenderCredentials sender) {
        return sender != null && sender.isConfigured();
    }

    @Override
    public String toE164Digits(String rawPhone) {
        return WhatsAppPhones.toE164Digits(rawPhone, defaultCountryCode);
    }

    @Override
    public String uploadDocumentPdf(WhatsAppSenderCredentials sender, byte[] pdfBytes, String filename) {
        WhatsAppSenderCredentials creds = requireSender(sender);
        if (pdfBytes == null || pdfBytes.length == 0) {
            throw new CustomException("Invoice PDF is empty", HttpStatus.BAD_REQUEST);
        }
        String safeName = (filename == null || filename.isBlank()) ? "invoice.pdf" : filename;
        MultipartBodyBuilder body = new MultipartBodyBuilder();
        body.part(KeyConstant.WHATSAPP_MESSAGE_PRODUCT, KeyConstant.WHATSAPP);
        body.part(KeyConstant.WHATSAPP_MESSAGE_TYPE, "application/pdf");
        body.part(KeyConstant.WHATSAPP_MESSAGE_FILE, new ByteArrayResource(pdfBytes) {
            @Override
            public String getFilename() {
                return safeName;
            }
        }).contentType(MediaType.APPLICATION_PDF);

        try {
            String response = client(creds).post()
                    .uri("/{phoneNumberId}/media", creds.phoneNumberId())
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body.build())
                    .retrieve()
                    .body(String.class);
            JsonNode node = objectMapper.readTree(response == null ? "{}" : response);
            String id = node.path("id").asText(null);
            if (!StringUtils.hasText(id)) {
                throw new CustomException("WhatsApp media upload did not return an id", HttpStatus.BAD_GATEWAY);
            }
            return id;
        } catch (RestClientResponseException e) {
            log.error("WhatsApp media upload failed: status={} body={}",
                    e.getStatusCode().value(), e.getResponseBodyAsString());
            throw metaFailure("WhatsApp media upload failed", e);
        } catch (CustomException e) {
            throw e;
        } catch (Exception e) {
            throw new CustomException("WhatsApp media upload failed", HttpStatus.BAD_GATEWAY, e);
        }
    }

    @Override
    public void sendDocumentTemplate(
            WhatsAppSenderCredentials sender,
            String toE164Digits,
            String templateName,
            String languageCode,
            String mediaId,
            String filename,
            List<String> bodyParams) {
        sendDocumentTemplateWithId(sender, toE164Digits, templateName, languageCode,
                mediaId, filename, bodyParams);
    }

    @Override
    public String sendDocumentTemplateWithId(
            WhatsAppSenderCredentials sender,
            String toE164Digits,
            String templateName,
            String languageCode,
            String mediaId,
            String filename,
            List<String> bodyParams) {
        WhatsAppSenderCredentials creds = requireSender(sender);
        Map<String, Object> headerParam = new LinkedHashMap<>();
        headerParam.put(KeyConstant.WHATSAPP_MESSAGE_TYPE, "document");
        Map<String, Object> document = new LinkedHashMap<>();
        document.put("id", mediaId);
        document.put("filename", filename == null || filename.isBlank() ? "invoice.pdf" : filename);
        headerParam.put("document", document);

        Map<String, Object> headerComponent = new LinkedHashMap<>();
        headerComponent.put(KeyConstant.WHATSAPP_MESSAGE_TYPE, "header");
        headerComponent.put("parameters", List.of(headerParam));

        List<Map<String, Object>> components = new ArrayList<>();
        components.add(headerComponent);
        if (bodyParams != null && !bodyParams.isEmpty()) {
            List<Map<String, Object>> params = new ArrayList<>();
            for (String p : bodyParams) {
                Map<String, Object> tp = new LinkedHashMap<>();
                tp.put(KeyConstant.WHATSAPP_MESSAGE_TYPE, "text");
                tp.put("text", WhatsAppPhones.sanitizeTemplateText(p));
                params.add(tp);
            }
            Map<String, Object> bodyComponent = new LinkedHashMap<>();
            bodyComponent.put(KeyConstant.WHATSAPP_MESSAGE_TYPE, "body");
            bodyComponent.put("parameters", params);
            components.add(bodyComponent);
        }

        Map<String, Object> language = Map.of("code", languageCode == null || languageCode.isBlank() ? "en" : languageCode);
        Map<String, Object> template = new LinkedHashMap<>();
        template.put("name", templateName);
        template.put("language", language);
        template.put("components", components);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put(KeyConstant.WHATSAPP_MESSAGE_PRODUCT, "whatsapp");
        payload.put("to", toE164Digits);
        payload.put(KeyConstant.WHATSAPP_MESSAGE_TYPE, "template");
        payload.put("template", template);

        return postMessage(creds, payload);
    }

    @Override
    public void sendTextTemplate(
            WhatsAppSenderCredentials sender,
            String toE164Digits,
            String templateName,
            String languageCode,
            List<String> bodyParams) {
        sendTextTemplateWithId(sender,toE164Digits,templateName,languageCode,bodyParams);
    }

    @Override
    public String sendTextTemplateWithId(
            WhatsAppSenderCredentials sender,
            String toE164Digits,
            String templateName,
            String languageCode,
            List<String> bodyParams) {
        WhatsAppSenderCredentials creds = requireSender(sender);
        List<Map<String, Object>> components = new ArrayList<>();
        if (bodyParams != null && !bodyParams.isEmpty()) {
            List<Map<String, Object>> params = new ArrayList<>();
            for (String p : bodyParams) {
                Map<String, Object> tp = new LinkedHashMap<>();
                tp.put(KeyConstant.WHATSAPP_MESSAGE_TYPE, "text");
                tp.put("text", WhatsAppPhones.sanitizeTemplateText(p));
                params.add(tp);
            }
            Map<String, Object> bodyComponent = new LinkedHashMap<>();
            bodyComponent.put(KeyConstant.WHATSAPP_MESSAGE_TYPE, "body");
            bodyComponent.put("parameters", params);
            components.add(bodyComponent);
        }

        Map<String, Object> language = Map.of("code", languageCode == null || languageCode.isBlank() ? "en" : languageCode);
        Map<String, Object> template = new LinkedHashMap<>();
        template.put("name", templateName);
        template.put("language", language);
        if (!components.isEmpty()) {
            template.put("components", components);
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put(KeyConstant.WHATSAPP_MESSAGE_PRODUCT, "whatsapp");
        payload.put("to", toE164Digits);
        payload.put(KeyConstant.WHATSAPP_MESSAGE_TYPE, "template");
        payload.put("template", template);

        return postMessage(creds, payload);
    }

    @Override
    public void sendAuthenticationTemplate(
            WhatsAppSenderCredentials sender,
            String toE164Digits,
            String templateName,
            String languageCode,
            String code) {
        WhatsAppSenderCredentials creds = requireSender(sender);
        String safeCode = WhatsAppPhones.sanitizeTemplateText(code);

        Map<String, Object> bodyParameter = Map.of(KeyConstant.WHATSAPP_MESSAGE_TYPE, "text", "text", safeCode);
        Map<String, Object> body = Map.of(
                KeyConstant.WHATSAPP_MESSAGE_TYPE, "body",
                "parameters", List.of(bodyParameter));

        Map<String, Object> buttonParameter = Map.of(KeyConstant.WHATSAPP_MESSAGE_TYPE, "text", "text", safeCode);
        Map<String, Object> button = Map.of(
                KeyConstant.WHATSAPP_MESSAGE_TYPE, "button",
            "sub_type", "url",
                "index", "0",
                "parameters", List.of(buttonParameter));

        Map<String, Object> template = new LinkedHashMap<>();
        template.put("name", templateName);
        template.put("language", Map.of("code", languageCode == null || languageCode.isBlank() ? "en" : languageCode));
        template.put("components", List.of(body, button));

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put(KeyConstant.WHATSAPP_MESSAGE_PRODUCT, "whatsapp");
        payload.put("to", toE164Digits);
        payload.put(KeyConstant.WHATSAPP_MESSAGE_TYPE, "template");
        payload.put("template", template);

        postMessage(creds, payload);
    }

    private String postMessage(WhatsAppSenderCredentials creds, Map<String, Object> payload) {
        try {
            String response=client(creds).post()
                    .uri("/{phoneNumberId}/messages", creds.phoneNumberId())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(String.class);
            JsonNode ids=objectMapper.readTree(response==null?"{}":response).path("messages");
            return ids.isArray()&&ids.size()>0?ids.get(0).path("id").asText(null):null;
        } catch (RestClientResponseException e) {
            log.error("WhatsApp send failed: status={}",e.getStatusCode().value());
            throw metaFailure("WhatsApp send failed", e);
        } catch (Exception e) {
            throw new CustomException("WhatsApp send failed", HttpStatus.BAD_GATEWAY, e);
        }
    }

    private RestClient client(WhatsAppSenderCredentials creds) {
        return RestClient.builder()
                .baseUrl(ApiUrl.FACEBOOK_BASE_URL + apiVersion)
                .defaultHeader("Authorization", "Bearer " + creds.token())
                .build();
    }

    private WhatsAppSenderCredentials requireSender(WhatsAppSenderCredentials sender) {
        if (sender == null || !sender.isConfigured()) {
            throw new CustomException(
                    "WhatsApp is not configured for this account. Add Meta Phone Number ID and token in settings.",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
        return sender;
    }

    private CustomException metaFailure(String prefix, RestClientResponseException e) {
        int status = e.getStatusCode().value();
        return new CustomException(prefix + " (Meta HTTP " + status + ")",
                HttpStatus.BAD_GATEWAY, e);
    }

    private String extractMetaError(String responseBody) {
        try {
            JsonNode err = objectMapper.readTree(responseBody == null ? "{}" : responseBody).path("error");
            String message = err.path("message").asText(null);
            String code = err.path("code").asText(null);
            String subcode = err.path("error_subcode").asText(null);
            if (!StringUtils.hasText(message)) {
                return null;
            }
            StringBuilder sb = new StringBuilder(message);
            if (StringUtils.hasText(code)) {
                sb.append(" [code=").append(code);
                if (StringUtils.hasText(subcode)) {
                    sb.append(", subcode=").append(subcode);
                }
                sb.append(']');
            }
            String out = sb.toString();
            return out.length() > 280 ? out.substring(0, 280) + "…" : out;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String metaHint(int httpStatus, String detail) {
        String lower = detail == null ? "" : detail.toLowerCase();
        if (httpStatus == 404 || lower.contains("does not exist") || lower.contains("object with id")) {
            return "Check Phone Number ID (not the display phone or WABA ID) in Clinic WhatsApp settings";
        }
        if (lower.contains("template") || lower.contains("translation")) {
            return "Check that the configured invoice DOCUMENT template is approved and its language matches WhatsApp Manager";
        }
        if (httpStatus == 401 || httpStatus == 403 || lower.contains("access token") || lower.contains("permission")) {
            return "Token needs whatsapp_business_messaging on this WABA; regenerate a permanent token if needed";
        }
        return null;
    }
}
