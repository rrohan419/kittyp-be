package com.kittyp.notification.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kittyp.notification.service.WhatsAppConnectionService;

@ExtendWith(MockitoExtension.class)
class WhatsAppWebhookControllerTest {

	private static final String VERIFY_TOKEN = "verify-token-secret";
	private static final String APP_SECRET = "meta-app-secret";

	@Mock
	private WhatsAppConnectionService connectionService;

	private WhatsAppWebhookController controller;

	@BeforeEach
	void setUp() {
		controller = new WhatsAppWebhookController(new ObjectMapper(), connectionService);
		ReflectionTestUtils.setField(controller, "verifyToken", VERIFY_TOKEN);
		ReflectionTestUtils.setField(controller, "metaAppSecret", APP_SECRET);
	}

	@Test
	void verifyReturnsChallengeForMatchingToken() {
		ResponseEntity<String> response = controller.verify("subscribe", VERIFY_TOKEN, "12345");
		assertEquals(HttpStatus.OK, response.getStatusCode());
		assertEquals("12345", response.getBody());
	}

	@Test
	void verifyRejectsMismatchedToken() {
		ResponseEntity<String> response = controller.verify("subscribe", "wrong", "12345");
		assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
	}

	@Test
	void receiveFailsClosedWhenSecretMissing() throws Exception {
		ReflectionTestUtils.setField(controller, "metaAppSecret", "");
		byte[] payload = "{\"entry\":[]}".getBytes(StandardCharsets.UTF_8);
		ResponseEntity<Map<String, String>> response = controller.receive(sign(payload), payload);
		assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
		verifyNoInteractions(connectionService);
	}

	@Test
	void receiveRejectsMissingOrInvalidSignature() {
		byte[] payload = "{\"entry\":[{\"id\":\"waba-1\",\"changes\":[{\"field\":\"message_template_status_update\",\"value\":{\"message_template_name\":\"invoice\",\"event\":\"APPROVED\"}}]}]}".getBytes(StandardCharsets.UTF_8);
		assertEquals(HttpStatus.UNAUTHORIZED, controller.receive(null, payload).getStatusCode());
		assertEquals(HttpStatus.UNAUTHORIZED, controller.receive("sha256=deadbeef", payload).getStatusCode());
		verifyNoInteractions(connectionService);
	}

	@Test
	void receiveAcceptsValidSignatureAndUpdatesStatus() throws Exception {
		byte[] payload = "{\"entry\":[{\"id\":\"waba-1\",\"changes\":[{\"field\":\"message_template_status_update\",\"value\":{\"message_template_name\":\"invoice\",\"event\":\"APPROVED\"}}]}]}".getBytes(StandardCharsets.UTF_8);
		ResponseEntity<Map<String, String>> response = controller.receive(sign(payload), payload);
		assertEquals(HttpStatus.OK, response.getStatusCode());
		verify(connectionService).updateInvoiceTemplateStatusForWaba("waba-1", "invoice", "APPROVED");
	}

	private String sign(byte[] payload) throws Exception {
		Mac mac = Mac.getInstance("HmacSHA256");
		mac.init(new SecretKeySpec(APP_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
		return "sha256=" + HexFormat.of().formatHex(mac.doFinal(payload));
	}
}
