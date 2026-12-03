package com.kittyp.email.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.core.env.Environment;

import com.kittyp.common.constants.TemplateConstant;
import com.kittyp.common.util.VerificationCodeService;
import com.kittyp.email.dto.EmailAuditDto;
import com.kittyp.email.dto.ZeptoMailDto;
import com.kittyp.email.emailsender.ZeptoMailSender;
import com.kittyp.email.model.ZeptoMailResponseModel;
import com.kittyp.order.dao.OrderDao;
import com.kittyp.user.dao.UserDao;

import org.mockito.ArgumentCaptor;

class ZeptoMailServiceImplTest {

	@Test
	void clinicVerificationEmailAuditsIncludeProvider() {
		ZeptoMailSender sender = mock(ZeptoMailSender.class);
		EmailAuditService auditService = mock(EmailAuditService.class);
		Environment environment = mock(Environment.class);
		when(environment.getProperty(TemplateConstant.ZOHO_CLINIC_PROFILE_VERIFIED_TEMPLATE_ID))
				.thenReturn("clinic-verified-template");
		when(sender.sendEmail(any())).thenReturn(response());
		ZeptoMailServiceImpl service = new ZeptoMailServiceImpl(
				sender,
				auditService,
				mock(UserDao.class),
				mock(VerificationCodeService.class),
				mock(OrderDao.class),
				environment);

		service.sendClinicProfileVerified("clinic@example.com", "Clinic Admin", "Paws Clinic",
				"https://example.com/clinic", 42L);

		ArgumentCaptor<EmailAuditDto> auditCaptor = ArgumentCaptor.forClass(EmailAuditDto.class);
		verify(auditService).saveEmailAudit(auditCaptor.capture());
		assertEquals("ZeptoMail", auditCaptor.getValue().getProvider());
		assertEquals("request-123", auditCaptor.getValue().getRequestId());
		ArgumentCaptor<ZeptoMailDto> mailCaptor = ArgumentCaptor.forClass(ZeptoMailDto.class);
		verify(sender).sendEmail(mailCaptor.capture());
		assertEquals(42L, mailCaptor.getValue().getClinicAccountId());
	}

	@Test
	void emailChangeOtpUsesDedicatedTemplateAndMergeInfo() {
		ZeptoMailSender sender = mock(ZeptoMailSender.class);
		EmailAuditService auditService = mock(EmailAuditService.class);
		Environment environment = mock(Environment.class);
		when(environment.getProperty(TemplateConstant.ZEPTO_EMAIL_CHANGE_OTP_TEMPLATE_ID))
				.thenReturn("email-change-otp-template");
		when(sender.sendEmail(any())).thenReturn(response());
		ZeptoMailServiceImpl service = new ZeptoMailServiceImpl(
				sender,
				auditService,
				mock(UserDao.class),
				mock(VerificationCodeService.class),
				mock(OrderDao.class),
				environment);

		service.sendUpdateOtpEmail("new@example.com", "123456", "Rohan", "Clinic", "new@example.com", null);

		ArgumentCaptor<ZeptoMailDto> mailCaptor = ArgumentCaptor.forClass(ZeptoMailDto.class);
		verify(sender).sendEmail(mailCaptor.capture());
		ZeptoMailDto mail = mailCaptor.getValue();
		assertEquals("email-change-otp-template", mail.getTemplateKey());
		assertEquals("new@example.com", mail.getRecipientEmail());
		assertEquals("Rohan", mail.getRecipientName());
		assertEquals("Clinic", mail.getMergeInfo().get("account_type"));
		assertEquals("10", mail.getMergeInfo().get("expiry_minutes"));
		assertEquals("123456", mail.getMergeInfo().get("otp"));
		assertEquals("Rohan", mail.getMergeInfo().get("customer_name"));
		assertEquals("new@example.com", mail.getMergeInfo().get("new_email"));
	}

	@Test
	void clinicRejectionEmailIncludesExpectedMergeInfo() {
		ZeptoMailSender sender = mock(ZeptoMailSender.class);
		EmailAuditService auditService = mock(EmailAuditService.class);
		Environment environment = mock(Environment.class);
		when(environment.getProperty(TemplateConstant.ZOHO_CLINIC_PROFILE_REJECTED_TEMPLATE_ID))
				.thenReturn("clinic-rejected-template");
		when(sender.sendEmail(any())).thenReturn(response());
		ZeptoMailServiceImpl service = new ZeptoMailServiceImpl(
				sender,
				auditService,
				mock(UserDao.class),
				mock(VerificationCodeService.class),
				mock(OrderDao.class),
				environment);

		service.sendClinicProfileRejected(
				"owner@example.com", "Clinic Admin", "Paws Clinic", "Please upload a valid license.", 42L);

		ArgumentCaptor<ZeptoMailDto> mailCaptor = ArgumentCaptor.forClass(ZeptoMailDto.class);
		verify(sender).sendEmail(mailCaptor.capture());
		assertEquals("clinic-rejected-template", mailCaptor.getValue().getTemplateKey());
		assertEquals("Clinic Admin", mailCaptor.getValue().getMergeInfo().get("customer_name"));
		assertEquals("Paws Clinic", mailCaptor.getValue().getMergeInfo().get("clinic_name"));
		assertEquals("Please upload a valid license.",
				mailCaptor.getValue().getMergeInfo().get("rejection_reason"));
		assertEquals(42L, mailCaptor.getValue().getClinicAccountId());
	}

	@Test
	void clinicPetParentInviteUsesProvidedTemplateAndMergeInfo() {
		ZeptoMailSender sender = mock(ZeptoMailSender.class);
		EmailAuditService auditService = mock(EmailAuditService.class);
		Environment environment = mock(Environment.class);
		when(environment.getProperty(TemplateConstant.ZEPTO_CLINIC_PET_PARENT_INVITE_EMAIL_TEMPLATE_ID))
				.thenReturn("pet-parent-invite-template");
		when(sender.sendEmail(any())).thenReturn(response());
		ZeptoMailServiceImpl service = new ZeptoMailServiceImpl(
				sender,
				auditService,
				mock(UserDao.class),
				mock(VerificationCodeService.class),
				mock(OrderDao.class),
				environment);

		service.sendClinicPetParentInviteEmail("owner@example.com", "Rohan", "Milo", "Happy Paws",
				"https://kittyp.in/signup?role=USER&email=owner%40example.com", 42L);

		ArgumentCaptor<ZeptoMailDto> mailCaptor = ArgumentCaptor.forClass(ZeptoMailDto.class);
		verify(sender).sendEmail(mailCaptor.capture());
		ZeptoMailDto mail = mailCaptor.getValue();
		assertEquals("pet-parent-invite-template", mail.getTemplateKey());
		assertEquals("owner@example.com", mail.getRecipientEmail());
		assertEquals("Rohan", mail.getRecipientName());
		assertEquals("Rohan", mail.getMergeInfo().get("customer_name"));
		assertEquals("Milo", mail.getMergeInfo().get("pet_name"));
		assertEquals("Happy Paws", mail.getMergeInfo().get("clinic_name"));
		assertEquals("https://kittyp.in/signup?role=USER&email=owner%40example.com",
				mail.getMergeInfo().get("invite_url"));
		assertEquals(42L, mail.getClinicAccountId());
	}

	@Test
	void doctorRejectionEmailIncludesExpectedMergeInfo() {
		ZeptoMailSender sender = mock(ZeptoMailSender.class);
		EmailAuditService auditService = mock(EmailAuditService.class);
		Environment environment = mock(Environment.class);
		when(environment.getProperty(TemplateConstant.ZOHO_DOCTOR_PROFILE_REJECTED_TEMPLATE_ID))
				.thenReturn("doctor-rejected-template");
		when(sender.sendEmail(any())).thenReturn(response());
		ZeptoMailServiceImpl service = new ZeptoMailServiceImpl(
				sender,
				auditService,
				mock(UserDao.class),
				mock(VerificationCodeService.class),
				mock(OrderDao.class),
				environment);

		service.sendDoctorProfileRejected(
				"doctor@example.com", "Dr Casey", "Registration certificate is unreadable.");

		ArgumentCaptor<ZeptoMailDto> mailCaptor = ArgumentCaptor.forClass(ZeptoMailDto.class);
		verify(sender).sendEmail(mailCaptor.capture());
		assertEquals("doctor-rejected-template", mailCaptor.getValue().getTemplateKey());
		assertEquals("Dr Casey", mailCaptor.getValue().getMergeInfo().get("customer_name"));
		assertEquals("Registration certificate is unreadable.",
				mailCaptor.getValue().getMergeInfo().get("rejection_reason"));
	}

	@Test
	void automationEmailMarksTheExistingLifecycleAsItsOwner() {
		ZeptoMailSender sender = mock(ZeptoMailSender.class);
		EmailAuditService auditService = mock(EmailAuditService.class);
		Environment environment = mock(Environment.class);
		when(environment.getProperty(TemplateConstant.ZEPTO_PET_VACCINE_REMINDER_EMAIL_TEMPLATE_ID))
				.thenReturn("reminder-template");
		when(sender.sendEmail(any())).thenReturn(response());
		ZeptoMailServiceImpl service = new ZeptoMailServiceImpl(
				sender, auditService, mock(UserDao.class), mock(VerificationCodeService.class),
				mock(OrderDao.class), environment);

		service.sendPetReminderEmail(true, "owner@example.com", "Alex", "Milo",
				"Happy Paws", "123", "", "", "rabies", "Reminder", "Due", "01 Jan 2027",
				"", 42L, true);

		ArgumentCaptor<ZeptoMailDto> mailCaptor = ArgumentCaptor.forClass(ZeptoMailDto.class);
		verify(sender).sendEmail(mailCaptor.capture());
		assertEquals(42L, mailCaptor.getValue().getClinicAccountId());
		assertEquals(true, mailCaptor.getValue().isMessagingWalletFunded());
	}

	private static ZeptoMailResponseModel response() {
		ZeptoMailResponseModel.ZeptoMailData data = new ZeptoMailResponseModel.ZeptoMailData();
		data.setCode("OK");
		data.setMessage("email sent");
		ZeptoMailResponseModel response = new ZeptoMailResponseModel();
		response.setData(List.of(data));
		response.setMessage("success");
		response.setRequestId("request-123");
		return response;
	}
}
