package com.kittyp.email.emailsender;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static org.mockito.ArgumentMatchers.anyString;

import java.io.IOException;

import org.junit.jupiter.api.Test;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;
import com.kittyp.common.exception.CustomException;
import com.kittyp.email.dto.ZeptoMailDto;
import com.kittyp.notification.entity.PracticeMessage;
import com.kittyp.notification.service.MessagingLifecycleService;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;

class ZeptoMailSenderTest {
    @Test
    void onlyDirectClinicEmailsNeedUnifiedLifecycleReservation() {
        ZeptoMailDto direct = new ZeptoMailDto();
        direct.setClinicAccountId(9L);
        ZeptoMailDto walletFunded = new ZeptoMailDto();
        walletFunded.setClinicAccountId(9L);
        walletFunded.setMessagingWalletFunded(true);
        ZeptoMailDto systemEmail = new ZeptoMailDto();

        assertTrue(ZeptoMailSender.usesUnifiedClinicMessaging(direct));
        assertFalse(ZeptoMailSender.usesUnifiedClinicMessaging(walletFunded));
        assertFalse(ZeptoMailSender.usesUnifiedClinicMessaging(systemEmail));
    }

    @Test
    void blocksProviderCallWhenPracticeHasNoEmailCreditsLeft() {
        RestClient restClient = mock(RestClient.class);
        Environment environment = mock(Environment.class);
        MessagingLifecycleService lifecycle = mock(MessagingLifecycleService.class);
        PracticeMessage attempt = new PracticeMessage();
        when(lifecycle.beginTransactionalEmail(9L, "owner@example.com", null, null, null, "invoice"))
                .thenReturn(new MessagingLifecycleService.TransactionalEmailReservation(false, attempt));
        ZeptoMailSender sender = new ZeptoMailSender(restClient, environment, lifecycle);
        ZeptoMailDto email = new ZeptoMailDto();
        email.setClinicAccountId(9L);
        email.setRecipientEmail("owner@example.com");
        email.setType("invoice");

        CustomException exception = assertThrows(CustomException.class, () -> sender.sendEmail(email));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, exception.getHttpStatus());
        verify(lifecycle).beginTransactionalEmail(
                9L, "owner@example.com", null, null, null, "invoice");
        verifyNoMoreInteractions(lifecycle);
        verifyNoInteractions(restClient);
    }

    @Test
    void providerAcceptanceSettlesTheExistingClinicHistoryExactlyOnce() throws IOException {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setResponseCode(202)
                    .addHeader("Content-Type", "application/json")
                    .setBody("{\"request_id\":\"provider-1\",\"data\":[],\"message\":\"accepted\"}"));
            server.start();
            Environment environment = mock(Environment.class);
            when(environment.getProperty(anyString()))
                    .thenReturn(server.url("/email").toString());
            MessagingLifecycleService lifecycle = mock(MessagingLifecycleService.class);
            PracticeMessage attempt = new PracticeMessage();
            when(lifecycle.beginTransactionalEmail(
                    9L, "owner@example.com", "Owner", null, "template-1", "invoice"))
                    .thenReturn(new MessagingLifecycleService.TransactionalEmailReservation(true, attempt));
            ZeptoMailSender sender = new ZeptoMailSender(RestClient.create(), environment, lifecycle);
            ZeptoMailDto email = clinicEmail();

            var response = sender.sendEmail(email);

            assertEquals("provider-1", response.getRequestId());
            verify(lifecycle).completeTransactionalEmail(attempt, "provider-1");
            verify(lifecycle, org.mockito.Mockito.never())
                    .failTransactionalEmail(org.mockito.Mockito.any(), org.mockito.Mockito.anyString());
        }
    }

    @Test
    void providerFailureReleasesTheSameClinicReservationAndKeepsHistory() throws IOException {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setResponseCode(400)
                    .addHeader("Content-Type", "application/json")
                    .setBody("{\"message\":\"unavailable\"}"));
            server.start();
            Environment environment = mock(Environment.class);
            when(environment.getProperty(anyString()))
                    .thenReturn(server.url("/email").toString());
            MessagingLifecycleService lifecycle = mock(MessagingLifecycleService.class);
            PracticeMessage attempt = new PracticeMessage();
            when(lifecycle.beginTransactionalEmail(
                    9L, "owner@example.com", "Owner", null, "template-1", "invoice"))
                    .thenReturn(new MessagingLifecycleService.TransactionalEmailReservation(true, attempt));
            ZeptoMailSender sender = new ZeptoMailSender(RestClient.create(), environment, lifecycle);

            assertThrows(RuntimeException.class, () -> sender.sendEmail(clinicEmail()));

            verify(lifecycle).failTransactionalEmail(attempt, "PROVIDER_REJECTED");
            verify(lifecycle, org.mockito.Mockito.never())
                    .completeTransactionalEmail(org.mockito.Mockito.any(), org.mockito.Mockito.anyString());
        }
    }

    private static ZeptoMailDto clinicEmail() {
        ZeptoMailDto email = new ZeptoMailDto();
        email.setClinicAccountId(9L);
        email.setRecipientEmail("owner@example.com");
        email.setRecipientName("Owner");
        email.setType("invoice");
        email.setTemplateKey("template-1");
        return email;
    }
}
