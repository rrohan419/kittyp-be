package com.kittyp.notification.service;

import java.util.List;

/**
 * Meta WhatsApp Cloud API delivery for business-initiated messages (templates + media).
 */
public interface WhatsAppService {

    /**
     * True when this bean can deliver to Meta (Cloud API active).
     * False for the local/disabled stub even if tenant credentials exist.
     */
    default boolean isDeliveryEnabled() {
        return true;
    }

    /**
     * True when the supplied sender has a Phone Number ID + token.
     * Does not imply {@link #isDeliveryEnabled()}.
     */
    boolean isConfigured(WhatsAppSenderCredentials sender);

    /**
     * Normalize to digits-only E.164 without leading '+', e.g. 919876543210.
     * 10-digit numbers get the default country code prepended.
     */
    String toE164Digits(String rawPhone);

    /**
     * Upload a PDF and return Meta media id using the given sender credentials.
     */
    String uploadDocumentPdf(WhatsAppSenderCredentials sender, byte[] pdfBytes, String filename);

    /**
     * Send an approved template with DOCUMENT header (media id) and body text params.
     */
    void sendDocumentTemplate(
            WhatsAppSenderCredentials sender,
            String toE164Digits,
            String templateName,
            String languageCode,
            String mediaId,
            String filename,
            List<String> bodyParams);

    /** Same document-template send with the provider message id when supported. */
    default String sendDocumentTemplateWithId(
            WhatsAppSenderCredentials sender,
            String toE164Digits,
            String templateName,
            String languageCode,
            String mediaId,
            String filename,
            List<String> bodyParams) {
        sendDocumentTemplate(sender, toE164Digits, templateName, languageCode,
                mediaId, filename, bodyParams);
        return null;
    }

    /**
     * Send an approved text-only template (vaccine / checkup / offers).
     */
    void sendTextTemplate(
            WhatsAppSenderCredentials sender,
            String toE164Digits,
            String templateName,
            String languageCode,
            List<String> bodyParams);

    /** Same approved-template send with provider message id when supported. */
    default String sendTextTemplateWithId(
            WhatsAppSenderCredentials sender, String toE164Digits, String templateName,
            String languageCode, List<String> bodyParams) {
        sendTextTemplate(sender,toE164Digits,templateName,languageCode,bodyParams);
        return null;
    }

    /**
     * Send an approved authentication template with a copy-code button.
     */
    void sendAuthenticationTemplate(
            WhatsAppSenderCredentials sender,
            String toE164Digits,
            String templateName,
            String languageCode,
            String code);
}
