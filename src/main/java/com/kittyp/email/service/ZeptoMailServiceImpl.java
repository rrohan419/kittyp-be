/**
 * @author rrohan419@gmail.com
 */
package com.kittyp.email.service;

import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Transactional;

import com.kittyp.common.constants.AppConstant;
import com.kittyp.common.constants.TemplateConstant;
import com.kittyp.common.exception.CustomException;
import com.kittyp.common.util.PiiMasker;
import com.kittyp.common.util.VerificationCodeService;
import com.kittyp.email.dto.EmailAttachment;
import com.kittyp.email.dto.EmailAuditDto;
import com.kittyp.email.dto.ZeptoMailDto;
import com.kittyp.email.emailsender.ZeptoMailSender;
import com.kittyp.email.model.ZeptoMailResponseModel;
import com.kittyp.order.dao.OrderDao;
import com.kittyp.order.entity.Order;
import com.kittyp.order.entity.OrderItem;
import com.kittyp.product.entity.Product;
import com.kittyp.user.dao.UserDao;
import com.kittyp.user.entity.User;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * @author rrohan419@gmail.com
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ZeptoMailServiceImpl implements ZeptoMailService {

	private final ZeptoMailSender zeptoMailSender;
	private final EmailAuditService emailAuditService;
	private final UserDao userDao;
	private final VerificationCodeService verificationCodeService;
	private final OrderDao orderDao;
	private final Environment env;

	/**
	 * @author rrohan419@gmail.com
	 */
	@Async
	@Override
	public void sendWelcomeEmailforParent(String firstName, String recipientEmail) {
		// User user = userDao.userByEmail(recipientEmail);

		ZeptoMailDto mailDto = new ZeptoMailDto();
		mailDto.setMergeInfo(
				Map.of("Customer_Name", firstName));
		mailDto.setRecipientEmail(recipientEmail);
		mailDto.setRecipientName(firstName);
		mailDto.setTemplateKey(env.getProperty(TemplateConstant.ZOHO_PARENT_WELCOME_EMAIL_TEMPLATE_ID));
		// mailDto.setProvider("Zepto Mail");

		ZeptoMailResponseModel responseModel = zeptoMailSender.sendEmail(mailDto);
		log.info("welcome email sent for email : " + recipientEmail);
		addEmailAuditLog(responseModel, recipientEmail);

	}

	@Override
	public void sendWelcomeEmailforDoctor(String recipientEmail) {
		User user = userDao.userByEmail(recipientEmail);
		ZeptoMailDto mailDto = new ZeptoMailDto();
		mailDto.setMergeInfo(
				Map.of("Customer_Name", user.getFirstName(), "logo_url", AppConstant.KITTYP_EMAIL_TEMPLATE_LOGO));
		mailDto.setRecipientEmail(recipientEmail);
		mailDto.setRecipientName(user.getFirstName());
		mailDto.setTemplateKey(env.getProperty(TemplateConstant.ZOHO_DOCTOR_WELCOME_EMAIL_TEMPLATE_ID));

		ZeptoMailResponseModel responseModel = zeptoMailSender.sendEmail(mailDto);
		log.info("welcome email sent for email : " + recipientEmail);
		addEmailAuditLog(responseModel, recipientEmail);
	}

	@Override
	public void sendWelcomeEmailforClinicAdmin(String recipientEmail) {
		User user = userDao.userByEmail(recipientEmail);
		ZeptoMailDto mailDto = new ZeptoMailDto();
		mailDto.setMergeInfo(Map.of("Customer_Name", user.getFirstName()));
		mailDto.setRecipientEmail(recipientEmail);
		mailDto.setRecipientName(user.getFirstName());
		mailDto.setTemplateKey(env.getProperty(TemplateConstant.ZOHO_CLINIC_ADMIN_WELCOME_EMAIL_TEMPLATE_ID));
	}

	/**
	 * @author rrohan419@gmail.com
	 */
	@Override
	public void sendPasswordResetCode(String email) {
		User user = userDao.userByEmail(email);
		String code = verificationCodeService.generateCode(user.getUuid());
		System.out.println("code = " + code);

		ZeptoMailDto mailDto = new ZeptoMailDto();
		mailDto.setMergeInfo(Map.of("customer_name", user.getFirstName(), "reset_code",
				code));
		mailDto.setRecipientEmail(email);
		mailDto.setRecipientName(user.getFirstName());
		mailDto.setTemplateKey(env.getProperty(TemplateConstant.ZEPTO_RESET_PASSWORD_CODE_EMAIL_TEMPLATE_ID));

		try {
			ZeptoMailResponseModel responseModel = zeptoMailSender.sendEmail(mailDto);
			log.info("password reset code sent for email : " + email);
			addEmailAuditLog(responseModel, email);
		} catch (Exception e) {
			log.warn("Failed to send password reset email to {}: {}", email, e.getMessage());
		}

	}

	@Override
	public void sendSignupOtpEmail(String recipientEmail, String code, String purpose, String phoneHint) {
		log.info("Signup OTP [{}] requested for email={} phoneHint={}", purpose, recipientEmail, phoneHint);
		try {
			ZeptoMailDto mailDto = new ZeptoMailDto();
			String name = "PHONE".equalsIgnoreCase(purpose) && phoneHint != null
					? "Phone verify (" + phoneHint + ")"
					: "Kittyp Applicant";
			mailDto.setMergeInfo(Map.of(
					"Customer_Name", name,
					"OTP", code));
			mailDto.setRecipientEmail(recipientEmail);
			mailDto.setRecipientName(name);
			mailDto.setTemplateKey(env.getProperty(TemplateConstant.ZEPTO_SIGNUP_OTP_EMAIL_TEMPLATE_ID));
			ZeptoMailResponseModel responseModel = zeptoMailSender.sendEmail(mailDto);
			addEmailAuditLog(responseModel, recipientEmail);
		} catch (Exception e) {
			// OTP is still in cache / logs — don't fail signup OTP in local if mail
			// provider is down
			log.warn("Failed to send signup OTP email to {}: {}", recipientEmail, e.getMessage());
		}
	}

	@Override
	public void sendUpdateOtpEmail(String recipientEmail, String code, String name, String accountType,
			String newEmail, Long clinicId) {
		String customerName = name == null || name.isBlank() ? "Kittyp user" : name.trim();
		ZeptoMailDto mailDto = new ZeptoMailDto();
		mailDto.setMergeInfo(Map.of(
				"account_type", accountType,
				"expiry_minutes", "10",
				"otp", code,
				"customer_name", customerName,
				"new_email", newEmail));
		mailDto.setRecipientEmail(recipientEmail);
		mailDto.setRecipientName(customerName);
		mailDto.setType(TemplateConstant.ZEPTO_EMAIL_CHANGE_OTP_TEMPLATE_ID);
		mailDto.setTemplateKey(env.getProperty(TemplateConstant.ZEPTO_EMAIL_CHANGE_OTP_TEMPLATE_ID));
		mailDto.setClinicAccountId(clinicId);
		ZeptoMailResponseModel responseModel = zeptoMailSender.sendEmail(mailDto);
		addEmailAuditLog(responseModel, recipientEmail);
	}

	@Override
	public void sendClinicPetConsentOtpEmail(String recipientEmail, String ownerName, String clinicName, String petName,
			String code, Long clinicId) {
		String clinic = clinicName == null || clinicName.isBlank() ? "Clinic" : clinicName.trim();
		String pet = petName == null || petName.isBlank() ? "pet" : petName.trim();
		String name = ownerName == null || ownerName.isBlank() ? "Pet parent" : ownerName.trim();
		log.info("Clinic pet-consent OTP to email={} clinic={} pet={}", recipientEmail, clinic, pet);
		try {
			ZeptoMailDto mailDto = new ZeptoMailDto();
			mailDto.setMergeInfo(Map.of(
					"customer_name", name,
					"otp", code,
					"clinic_name", clinic,
					"pet_name", pet));
			mailDto.setRecipientEmail(recipientEmail);
			mailDto.setRecipientName(name);
			mailDto.setType(TemplateConstant.ZEPTO_CLINIC_PET_CONSENT_OTP_EMAIL_TEMPLATE_ID);
			mailDto.setClinicAccountId(clinicId);
			String templateKey = env.getProperty(TemplateConstant.ZEPTO_CLINIC_PET_CONSENT_OTP_EMAIL_TEMPLATE_ID);
			if (templateKey == null || templateKey.isBlank()) {
				templateKey = env.getProperty(TemplateConstant.ZEPTO_SIGNUP_OTP_EMAIL_TEMPLATE_ID);
			}
			mailDto.setTemplateKey(templateKey);
			ZeptoMailResponseModel responseModel = zeptoMailSender.sendEmail(mailDto);
			addEmailAuditLog(responseModel, recipientEmail);
		} catch (Exception e) {
			rethrowIfQuotaExceeded(e);
			log.warn("Failed to send clinic pet-consent OTP to {}: {} (OTP remains in cache)", recipientEmail,
					e.getMessage());
		}
	}

	@Override
	public void sendClinicClientAttachOtpEmail(String recipientEmail, String ownerName, String clinicName,
			String code, Long clinicId) {
		String clinic = clinicName == null || clinicName.isBlank() ? "Clinic" : clinicName.trim();
		String name = ownerName == null || ownerName.isBlank() ? "Pet parent" : ownerName.trim();
		log.info("Clinic pet-consent OTP to email={} clinic={}", recipientEmail, clinic);
		try {
			ZeptoMailDto mailDto = new ZeptoMailDto();
			mailDto.setMergeInfo(Map.of(
					"customer_name", name,
					"otp", code,
					"clinic_name", clinic));
			mailDto.setRecipientEmail(recipientEmail);
			mailDto.setRecipientName(name);
			mailDto.setType(TemplateConstant.ZEPTO_CLINIC_CLIENT_CONSENT_EMAIL_TEMPLATE_ID);
			mailDto.setClinicAccountId(clinicId);
			String templateKey = env.getProperty(TemplateConstant.ZEPTO_CLINIC_CLIENT_CONSENT_EMAIL_TEMPLATE_ID);

			mailDto.setTemplateKey(templateKey);
			ZeptoMailResponseModel responseModel = zeptoMailSender.sendEmail(mailDto);
			addEmailAuditLog(responseModel, recipientEmail);
		} catch (Exception e) {
			rethrowIfQuotaExceeded(e);
			log.warn("Failed to send clinic pet-consent OTP to {}: {} (OTP remains in cache)", recipientEmail,
					e.getMessage());
		}
	}

	@Override
	public void sendClinicPetParentInviteEmail(String recipientEmail, String customerName, String petName,
			String clinicName, String inviteUrl, Long clinicId) {
		String name = blankToDefault(customerName, "Pet parent");
		sendDedicated(recipientEmail, name, TemplateConstant.ZEPTO_CLINIC_PET_PARENT_INVITE_EMAIL_TEMPLATE_ID,
				Map.of(
						"customer_name", name,
						"pet_name", blankToDefault(petName, "your pet"),
						"clinic_name", blankToDefault(clinicName, "Clinic"),
						"invite_url", blankToDefault(inviteUrl, "")), clinicId);
	}

	@Override
	public void sendClinicDoctorInviteEmail(String recipientEmail, String doctorName, String clinicName,
			String acceptUrl, Long clinicId) {
		log.info("Clinic doctor invite to email={} clinic={} acceptUrl={}", recipientEmail, clinicName, acceptUrl);
		try {
			ZeptoMailDto mailDto = new ZeptoMailDto();
			String name = doctorName == null || doctorName.isBlank() ? "Doctor" : doctorName;
			mailDto.setMergeInfo(Map.of(
					"doctor_name", name,
					"clinic_name", clinicName,
					"acceptUrl", acceptUrl));
			mailDto.setRecipientEmail(recipientEmail);
			mailDto.setRecipientName(name);
			mailDto.setClinicAccountId(clinicId);
			mailDto.setType(TemplateConstant.ZEPTO_CLINIC_DOCTOR_INVITE_EMAIL_TEMPLATE_ID);
			mailDto.setTemplateKey(env.getProperty(TemplateConstant.ZEPTO_CLINIC_DOCTOR_INVITE_EMAIL_TEMPLATE_ID));
			ZeptoMailResponseModel responseModel = zeptoMailSender.sendEmail(mailDto);
			addEmailAuditLog(responseModel, recipientEmail);
		} catch (Exception e) {
			rethrowIfQuotaExceeded(e);
			log.warn("Failed to send clinic invite email to {}: {} (acceptUrl logged above)", recipientEmail,
					e.getMessage());
		}
	}

	@Override
	public void sendClinicStaffInviteEmail(String recipientEmail, String staffName, String clinicName,
			String acceptUrl, Long clinicId) {
		log.info("Clinic staff invite to email={} clinic={} acceptUrl={}", recipientEmail, clinicName, acceptUrl);
		try {
			ZeptoMailDto mailDto = new ZeptoMailDto();
			String name = staffName == null || staffName.isBlank() ? "Staff" : staffName;
			mailDto.setMergeInfo(Map.of(
					"clinic_name", clinicName,
					"acceptUrl", acceptUrl,
					"staff_name", name));
			mailDto.setRecipientEmail(recipientEmail);
			mailDto.setRecipientName(name);
			mailDto.setClinicAccountId(clinicId);
			mailDto.setType(TemplateConstant.ZEPTO_CLINIC_STAFF_INVITE_EMAIL_TEMPLATE_ID);
			mailDto.setTemplateKey(env.getProperty(TemplateConstant.ZEPTO_CLINIC_STAFF_INVITE_EMAIL_TEMPLATE_ID));
			ZeptoMailResponseModel responseModel = zeptoMailSender.sendEmail(mailDto);
			addEmailAuditLog(responseModel, recipientEmail);
		} catch (Exception e) {
			rethrowIfQuotaExceeded(e);
			log.warn("Failed to send clinic staff invite email to {}: {} (acceptUrl logged above)", recipientEmail,
					e.getMessage());
		}
	}

	@Override
	public void sendClinicDoctorInviteReminderEmail(String recipientEmail, String doctorName, String clinicName,
			String acceptUrl, Long clinicId) {
		log.info("Clinic doctor invite REMINDER to email={} clinic={} acceptUrl={}", recipientEmail, clinicName,
				acceptUrl);
		sendClinicDoctorInviteEmail(recipientEmail, doctorName, clinicName, acceptUrl, clinicId);
	}

	@Override
	public void sendClinicDoctorInviteResponseEmail(String recipientEmail, String clinicName, String doctorName,
			String doctorEmail, boolean accepted, Long clinicId) {
		String status = accepted ? "accepted" : "declined";
		log.info("Clinic invite {} — notify clinicEmail={} clinic={} doctor={} <{}>", status, recipientEmail,
				clinicName, doctorName, doctorEmail);
		if (recipientEmail == null || recipientEmail.isBlank()) {
			return;
		}
		try {
			ZeptoMailDto mailDto = new ZeptoMailDto();
			String name = clinicName == null || clinicName.isBlank() ? "Clinic" : clinicName;

			mailDto.setMergeInfo(Map.of(
					"doctor_name", doctorName,
					"doctor_email", doctorEmail,
					"clinic_name", name,
					"status", status));
			mailDto.setRecipientEmail(recipientEmail);
			mailDto.setRecipientName(name);
			mailDto.setClinicAccountId(clinicId);
			mailDto.setType(TemplateConstant.ZEPTO_CLINIC_DOCTOR_INVITE_RESPONSE_EMAIL_TEMPLATE_ID);
			mailDto.setTemplateKey(
					env.getProperty(TemplateConstant.ZEPTO_CLINIC_DOCTOR_INVITE_RESPONSE_EMAIL_TEMPLATE_ID));
			ZeptoMailResponseModel responseModel = zeptoMailSender.sendEmail(mailDto);
			addEmailAuditLog(responseModel, recipientEmail);
		} catch (Exception e) {
			rethrowIfQuotaExceeded(e);
			log.warn("Failed to send clinic invite response email to {}: {}", recipientEmail, e.getMessage());
		}
	}

	@Transactional
	@Override
	public void sendOrderConfirmationEmail(String recipientEmail, String orderNumber) {
		User user = userDao.userByEmail(recipientEmail);
		Order order = orderDao.orderByOrderNumber(orderNumber);

		ZeptoMailDto mailDto = new ZeptoMailDto();
		mailDto.setRecipientEmail(recipientEmail);
		mailDto.setRecipientName(user.getFirstName());
		mailDto.setTemplateKey(env.getProperty(TemplateConstant.ZEPTO_ORDER_CONFIRMATION_EMAIL_TEMPLATE_ID));

		// Create the products array
		List<Map<String, Object>> productsList = new ArrayList<>();

		for (OrderItem orderItem : order.getOrderItems()) {
			Product productEntity = orderItem.getProduct();
			Map<String, Object> product = new HashMap<>();

			product.put("quantity", String.valueOf(orderItem.getQuantity()));
			product.put("name", productEntity.getName());
			product.put("price", String.valueOf(productEntity.getPrice()));

			// Add image URL
			Set<String> imageUrls = productEntity.getProductImageUrls();
			product.put("image_url", imageUrls.stream().findFirst().orElse(""));

			// Add color and size as nested objects (not under "this")
			if (productEntity.getAttributes() != null) {
				if (productEntity.getAttributes().getColor() != null
						&& !productEntity.getAttributes().getColor().isEmpty()) {
					product.put("color", Map.of("color", productEntity.getAttributes().getColor()));
				}
				if (productEntity.getAttributes().getSize() != null
						&& !productEntity.getAttributes().getSize().isEmpty()) {
					product.put("size", Map.of("size", productEntity.getAttributes().getSize()));
				}
				if (productEntity.getAttributes().getMaterial() != null
						&& !productEntity.getAttributes().getMaterial().isEmpty()) {
					product.put("material", Map.of("material", productEntity.getAttributes().getMaterial()));
				}
			}

			productsList.add(product);
		}

		// Create the root map with all required fields
		Map<String, Object> root = new HashMap<>();
		root.put("facebook_url", "facebook_url_value");
		root.put("tracking_url", "tracking_url_value");
		root.put("twitter_url", "twitter_url_value");
		root.put("order_number", order.getOrderNumber());
		root.put("tax", order.getTaxes().getOtherTax().add(order.getTaxes().getServiceCharge()).toString());
		root.put("billing_address", order.getBillingAddress().getFormattedAddress());
		root.put("products", productsList); // Pass the list directly
		root.put("total", order.getTotalAmount().toString());
		root.put("shipping", order.getTaxes().getShippingCharges().toString());
		root.put("instagram_url", "instagram_url_value");
		root.put("subtotal", order.getSubTotal().toString());
		root.put("customer_name", user.getFirstName());
		root.put("shipping_address", order.getShippingAddress().getFormattedAddress());

		// Set merge info directly as a map (no JSON serialization/deserialization)
		mailDto.setMergeInfo(root);
		log.info("ZeptoMail Merge Info: {}", root);

		ZeptoMailResponseModel responseModel = zeptoMailSender.sendEmail(mailDto);
		log.info("Order confirmation email sent to: {}", recipientEmail);
		addEmailAuditLog(responseModel, recipientEmail);
	}

	private void addEmailAuditLog(ZeptoMailResponseModel responseModel, String recipientEmail) {
		EmailAuditDto emailAudit = new EmailAuditDto();
		emailAudit.setRecipientEmail(recipientEmail);
		emailAudit.setMessage(responseModel.getMessage());
		emailAudit.setMessageStatus(responseModel.getData().get(0).getMessage());
		emailAudit.setStatusCode(responseModel.getData().get(0).getCode());
		emailAudit.setRequestId(responseModel.getRequestId());
		emailAudit.setEventName("email_Sent");
		emailAudit.setProvider("ZeptoMail");

		emailAuditService.saveEmailAudit(emailAudit);
		log.info("email audit added for email: " + recipientEmail + " request id : " + responseModel.getRequestId());
	}

	@Override
	public void sendDoctorProfileVerified(String email, String doctorName, String dashboardUrl) {
		String name = blankToDefault(doctorName, "Doctor");
		sendDedicated(email, name, TemplateConstant.ZOHO_DOCTOR_PROFILE_VERIFIED_TEMPLATE_ID, Map.of(
				"customer_name", name,
				"doctor_url", blankToDefault(dashboardUrl, "")));
	}

	@Override
	public void sendDoctorProfileRejected(String email, String doctorName, String rejectionReason) {
		String name = blankToDefault(doctorName, "Doctor");
		sendDedicated(email, name, TemplateConstant.ZOHO_DOCTOR_PROFILE_REJECTED_TEMPLATE_ID, Map.of(
				"customer_name", name,
				"rejection_reason", rejectionReason));
	}

	@Override
	public void sendClinicProfileVerified(String email, String customerName, String clinicName, String clinicUrl,
			Long clinicId) {
		String name = blankToDefault(customerName, "there");
		sendDedicated(email, name, TemplateConstant.ZOHO_CLINIC_PROFILE_VERIFIED_TEMPLATE_ID, Map.of(
				"customer_name", name,
				"clinic_name", blankToDefault(clinicName, "Clinic"),
				"clinic_url", blankToDefault(clinicUrl, "")), clinicId);
	}

	@Override
	public void sendClinicProfileRejected(String email, String customerName, String clinicName,
			String rejectionReason, Long clinicId) {
		String name = blankToDefault(customerName, "there");
		sendDedicated(email, name, TemplateConstant.ZOHO_CLINIC_PROFILE_REJECTED_TEMPLATE_ID, Map.of(
				"customer_name", name,
				"clinic_name", blankToDefault(clinicName, "Clinic"),
				"rejection_reason", rejectionReason), clinicId);
	}

	@Override
	public boolean sendPetReminderEmail(boolean vaccine, String recipientEmail, String customerName, String petName,
			String clinicName, String clinicPhone, String clinicAddress, String doctorName, String reminderName,
			String reminderTitle, String reminderMessage, String reminderDate, String reminderTime, Long clinicId) {
		return sendPetReminderEmail(vaccine, recipientEmail, customerName, petName, clinicName, clinicPhone,
				clinicAddress, doctorName, reminderName, reminderTitle, reminderMessage, reminderDate, reminderTime,
				clinicId, false);
	}

	@Override
	public boolean sendPetReminderEmail(boolean vaccine, String recipientEmail, String customerName, String petName,
			String clinicName, String clinicPhone, String clinicAddress, String doctorName, String reminderName,
			String reminderTitle, String reminderMessage, String reminderDate, String reminderTime, Long clinicId,
			boolean messagingLifecycleManaged) {
		if (recipientEmail == null || recipientEmail.isBlank()) {
			log.warn("Skipping pet reminder email: recipient is blank");
			return false;
		}
		String name = blankToDefault(customerName, "there");
		Map<String, Object> merge = new HashMap<>();
		merge.put("customer_name", name);
		merge.put("pet_name", blankToDefault(petName, "your pet"));
		merge.put("clinic_name", blankToDefault(clinicName, "KittyP"));
		merge.put("clinic_phone", blankToDefault(clinicPhone, ""));
		merge.put("doctor_name", blankToDefault(doctorName, "your veterinarian"));
		merge.put("reminder_date", blankToDefault(reminderDate, ""));
		if (vaccine) {
			merge.put("vaccine_name", blankToDefault(reminderName, "reminder"));
		} else {
			merge.put("clinic_address", blankToDefault(clinicAddress, ""));
			merge.put("reminder_title", blankToDefault(reminderTitle, "Reminder"));
			merge.put("reminder_message", blankToDefault(reminderMessage, ""));
			merge.put("reminder_time", blankToDefault(reminderTime, ""));
		}
		ZeptoMailDto mailDto = new ZeptoMailDto();
		mailDto.setMergeInfo(merge);
		mailDto.setRecipientEmail(recipientEmail.trim());
		mailDto.setRecipientName(name);
		mailDto.setClinicAccountId(clinicId);
		mailDto.setMessagingWalletFunded(messagingLifecycleManaged);
		return dispatch(mailDto, vaccine ? TemplateConstant.ZEPTO_PET_VACCINE_REMINDER_EMAIL_TEMPLATE_ID
				: TemplateConstant.ZEPTO_PET_GENERIC_REMINDER_EMAIL_TEMPLATE_ID);
	}

	@Override
	public void sendInvoiceEmail(String email, String customerName, String clinicName, String petName,
			String invoiceNumber, String amount, String invoiceUrl, byte[] pdfBytes, String filename, Long clinicId) {
		if (email == null || email.isBlank()) {
			log.warn("Skipping invoice email: recipient is blank");
			return;
		}
		String name = blankToDefault(customerName, "there");
		ZeptoMailDto mailDto = new ZeptoMailDto();
		mailDto.setMergeInfo(Map.of(
				"customer_name", name,
				"clinic_name", blankToDefault(clinicName, "KittyP Clinic"),
				"pet_name", blankToDefault(petName, "your pet"),
				"invoice_number", blankToDefault(invoiceNumber, ""),
				"amount", blankToDefault(amount, "0.00"),
				"invoice_url", blankToDefault(invoiceUrl, "")));
		mailDto.setRecipientEmail(email.trim());
		mailDto.setRecipientName(name);
		mailDto.setClinicAccountId(clinicId);
		if (pdfBytes != null && pdfBytes.length > 0) {
			String attachName = filename == null || filename.isBlank() ? "invoice.pdf" : filename;
			if (!attachName.toLowerCase().endsWith(".pdf")) {
				attachName = attachName + ".pdf";
			}
			mailDto.setAttachments(List.of(new EmailAttachment(
					Base64.getEncoder().encodeToString(pdfBytes),
					"application/pdf",
					attachName)));
		}
		try {
			if (!dispatch(mailDto, TemplateConstant.ZOHO_TREATMENT_INVOICE_EMAIL_TEMPLATE_ID)) {
				throw new IllegalStateException("Invoice email template is not configured");
			}
			log.info("Invoice email sent to {} invoice={}", PiiMasker.maskEmail(email), invoiceNumber);
		} catch (Exception e) {
			log.warn("Failed to send invoice email to {}: {}", PiiMasker.maskEmail(email), e.getMessage());
			if (e instanceof RuntimeException re) {
				throw re;
			}
			throw new IllegalStateException(e.getMessage(), e);
		}
	}

	private static String blankToDefault(String value, String fallback) {
		return value == null || value.isBlank() ? fallback : value;
	}

	private void sendDedicated(String recipientEmail, String recipientName, String templateProperty,
			Map<String, Object> mergeInfo) {
		sendDedicated(recipientEmail, recipientName, templateProperty, mergeInfo, null);
	}

	private void sendDedicated(String recipientEmail, String recipientName, String templateProperty,
			Map<String, Object> mergeInfo, Long clinicId) {
		if (recipientEmail == null || recipientEmail.isBlank()) {
			return;
		}
		ZeptoMailDto mailDto = new ZeptoMailDto();
		mailDto.setMergeInfo(mergeInfo);
		mailDto.setRecipientEmail(recipientEmail.trim());
		mailDto.setRecipientName(recipientName);
		mailDto.setClinicAccountId(clinicId);
		try {
			if (dispatch(mailDto, templateProperty)) {
				log.info("Dedicated template email sent to {} using {}", PiiMasker.maskEmail(recipientEmail),
						templateProperty);
			}
		} catch (Exception e) {
			rethrowIfQuotaExceeded(e);
			log.warn("Failed to send dedicated template email to {}: {}", PiiMasker.maskEmail(recipientEmail),
					e.getMessage());
		}
	}

	private String resolveTemplateKey(String templateProperty) {
		String templateKey = env.getProperty(templateProperty);
		if (templateKey == null || templateKey.isBlank()) {
			log.warn("Skipping email: template key not configured for {}", templateProperty);
			return null;
		}
		return templateKey.trim();
	}

	private boolean dispatch(ZeptoMailDto mailDto, String templateProperty) {
		String templateKey = resolveTemplateKey(templateProperty);
		if (templateKey == null) {
			return false;
		}
		mailDto.setTemplateKey(templateKey);
		if (mailDto.getType() == null || mailDto.getType().isBlank()) {
			mailDto.setType(templateProperty);
		}
		ZeptoMailResponseModel responseModel = zeptoMailSender.sendEmail(mailDto);
		addEmailAuditLog(responseModel, mailDto.getRecipientEmail());
		return true;
	}

	private static void rethrowIfQuotaExceeded(Exception exception) {
		if (exception instanceof CustomException customException
				&& customException.getHttpStatus() == HttpStatus.TOO_MANY_REQUESTS) {
			throw customException;
		}
	}

}
