package com.kittyp.notification.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kittyp.common.exception.CustomException;
import com.kittyp.notification.enums.MessageChannel;
import com.kittyp.notification.model.MessagingDtos.ApprovedTemplate;

class MessagingTemplateCatalogServiceTest {
    private final Environment environment = mock(Environment.class);
    private final KittypWhatsAppMessagingService whatsapp = mock(KittypWhatsAppMessagingService.class);
    private final MessagingTemplateCatalogService service =
            new MessagingTemplateCatalogService(environment, new ObjectMapper(), whatsapp);

    @Test
    void excludesDocumentTemplatesFromMessagingComposeCatalog() {
        when(environment.getProperty("messaging.templates.catalog", "[]")).thenReturn("[]");
        when(environment.getProperty("whatsapp.invoice-template", "invoice")).thenReturn("invoice");
        ApprovedTemplate text = template("reminder__en", false);
        ApprovedTemplate invoice = template("invoice__en", true);
        when(whatsapp.listApprovedTemplates()).thenReturn(List.of(text, invoice));

        assertEquals(List.of(text), service.list());
    }

    @Test
    void excludesConfiguredInvoiceTemplateWhenMetaDoesNotMarkDocumentHeader() {
        when(environment.getProperty("messaging.templates.catalog", "[]")).thenReturn("[]");
        when(environment.getProperty("whatsapp.invoice-template", "invoice")).thenReturn("invoice");
        ApprovedTemplate text = template("reminder__en", false);
        ApprovedTemplate invoice = template("invoice__en", false);
        when(whatsapp.listApprovedTemplates()).thenReturn(List.of(text, invoice));

        assertEquals(List.of(text), service.list());
    }

    @Test
    void rejectsInvoiceTemplateEvenWhenRequestedDirectly() {
        when(environment.getProperty("whatsapp.invoice-template", "invoice")).thenReturn("invoice");
        ApprovedTemplate invoice = template("invoice__en", true);
        when(whatsapp.requireApprovedTemplate(invoice.id())).thenReturn(invoice);

        CustomException exception = assertThrows(CustomException.class,
                () -> service.require(MessageChannel.WHATSAPP, invoice.id()));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
        assertTrue(exception.getMessage().contains("Billing"));
    }

    private ApprovedTemplate template(String id, boolean requiresDocument) {
        return new ApprovedTemplate(id, id.split("__", 2)[0], "WHATSAPP", "Utility",
                "Hello {{1}}", List.of("1"), "en", requiresDocument);
    }
}
