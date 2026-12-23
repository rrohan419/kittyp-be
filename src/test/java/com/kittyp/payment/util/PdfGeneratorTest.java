package com.kittyp.payment.util;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import com.kittyp.payment.model.InvoiceData;

class PdfGeneratorTest {

	@Test
	void generateInvoicePdfProducesValidPdfBytesWithoutUnusedPdfLibraries() {
		ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
		resolver.setPrefix("templates/");
		resolver.setSuffix("");
		resolver.setTemplateMode("HTML");
		resolver.setCharacterEncoding("UTF-8");

		SpringTemplateEngine engine = new SpringTemplateEngine();
		engine.setTemplateResolver(resolver);

		PdfGenerator generator = new PdfGenerator(engine);

		InvoiceData data = new InvoiceData();
		data.setInvoiceNumber("INV-TEST-001");
		data.setDate("2026-12-23");
		data.setCustomerName("Test Customer");
		data.setItems(List.of(new InvoiceData.Item("Consultation", 1, new BigDecimal("500.00"), new BigDecimal("500.00"))));
		data.setSubtotal(new BigDecimal("500.00"));
		data.setShippingCost(BigDecimal.ZERO);
		data.setTax(BigDecimal.ZERO);
		data.setServiceCharges(BigDecimal.ZERO);
		data.setTotal(new BigDecimal("500.00"));

		byte[] first = generator.generateInvoicePdf(data);
		byte[] second = generator.generateInvoicePdf(data);

		assertTrue(first.length > 100, "PDF should be non-empty");
		assertTrue(new String(first, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-"), "Expected %PDF- header");
		assertTrue(second.length > 100, "Repeated PDF generation should succeed");
	}
}
