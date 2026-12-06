package com.kittyp.clinic.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.util.UriComponentsBuilder;

import com.kittyp.booking.dao.BookingDao;
import com.kittyp.booking.entity.Booking;
import com.kittyp.booking.enums.BookingStatus;
import com.kittyp.clinic.dao.ClinicDao;
import com.kittyp.clinic.dao.ClinicStaffDao;
import com.kittyp.clinic.dto.ClinicContactOtpVerifyRequest;
import com.kittyp.clinic.dto.ClinicContactOtpSendRequest;
import com.kittyp.clinic.dto.ClinicDtos.AddVaccineDueRequest;
import com.kittyp.clinic.dto.ClinicDtos.ClinicalRecordModel;
import com.kittyp.clinic.dto.ClinicDtos.ClinicalRecordRequest;
import com.kittyp.clinic.dto.ClinicDtos.MarkVaccineGivenRequest;
import com.kittyp.clinic.dto.ClinicDtos.VaccineCatalogModel;
import com.kittyp.clinic.dto.ClinicDtos.AddOwnerPetRequest;
import com.kittyp.clinic.dto.ClinicDtos.AddPatientRequest;
import com.kittyp.clinic.dto.ClinicDtos.BookingModel;
import com.kittyp.clinic.dto.ClinicDtos.ClinicDoctorDetailModel;
import com.kittyp.clinic.dto.ClinicDtos.ClinicDoctorPatientModel;
import com.kittyp.clinic.dto.ClinicDtos.ClinicModel;
import com.kittyp.clinic.dto.ClinicDtos.ClinicOwnerModel;
import com.kittyp.clinic.dto.ClinicDtos.ClinicOwnerPetModel;
import com.kittyp.clinic.dto.ClinicDtos.ClinicOwnerProfileModel;
import com.kittyp.clinic.dto.ClinicDtos.ClinicPetListModel;
import com.kittyp.clinic.dto.ClinicDtos.ClinicPetMedicalProfileModel;
import com.kittyp.clinic.dto.ClinicDtos.ClinicRequest;
import com.kittyp.clinic.dto.ClinicDtos.ClinicStatsModel;
import com.kittyp.clinic.dto.ClinicDtos.CreateOwnerRequest;
import com.kittyp.clinic.dto.ClinicDtos.DoctorInviteModel;
import com.kittyp.clinic.dto.ClinicDtos.DoctorInvitePreview;
import com.kittyp.notification.service.WhatsAppSettingsSupport;
import com.kittyp.clinic.dto.ClinicDtos.DoctorInviteRequest;
import com.kittyp.clinic.dto.ClinicDtos.DoctorLookupModel;
import com.kittyp.clinic.dto.ClinicDtos.DoctorModel;
import com.kittyp.clinic.dto.ClinicDtos.HealthEventModel;
import com.kittyp.clinic.dto.ClinicDtos.HealthEventRequest;
import com.kittyp.clinic.dto.ClinicDtos.InvoiceSummaryModel;
import com.kittyp.clinic.dto.ClinicDtos.OwnerEmailLookupModel;
import com.kittyp.clinic.dto.ClinicDtos.OwnerSummaryModel;
import com.kittyp.clinic.dto.ClinicDtos.PatientDetailModel;
import com.kittyp.clinic.dto.ClinicDtos.PatientModel;
import com.kittyp.clinic.dto.ClinicDtos.PatientPetModel;
import com.kittyp.clinic.dto.ClinicDtos.PlatformUserSearchModel;
import com.kittyp.clinic.dto.ClinicDtos.RetentionAlertModel;
import com.kittyp.clinic.dto.ClinicDtos.StaffInviteCompleteRequest;
import com.kittyp.clinic.dto.ClinicDtos.StaffInviteModel;
import com.kittyp.clinic.dto.ClinicDtos.StaffInvitePreview;
import com.kittyp.clinic.dto.ClinicDtos.StaffInviteRequest;
import com.kittyp.clinic.dto.ClinicDtos.StaffMemberModel;
import com.kittyp.clinic.dto.ClinicDtos.VaccineScheduleModel;
import com.kittyp.clinic.dto.ClinicDtos.UpdateVaccineRequest;
import com.kittyp.clinic.entity.Clinic;
import com.kittyp.clinic.entity.ClinicDoctor;
import com.kittyp.clinic.entity.ClinicDoctorInvite;
import com.kittyp.clinic.entity.ClinicPetEnrollment;
import com.kittyp.clinic.entity.ClinicPetOwner;
import com.kittyp.clinic.entity.ClinicStaff;
import com.kittyp.clinic.entity.ClinicStaffInvite;
import com.kittyp.clinic.enums.ClinicDoctorInviteStatus;
import com.kittyp.clinic.enums.ClinicStaffInviteStatus;
import com.kittyp.clinic.enums.ClinicStatus;
import com.kittyp.clinic.enums.PracticeModel;
import com.kittyp.clinic.repository.ClinicDoctorInviteRepository;
import com.kittyp.clinic.repository.ClinicDoctorRepository;
import com.kittyp.clinic.repository.ClinicPetEnrollmentRepository;
import com.kittyp.clinic.repository.ClinicPetOwnerRepository;
import com.kittyp.clinic.repository.ClinicStaffInviteRepository;
import com.kittyp.common.constants.KeyConstant;
import com.kittyp.common.exception.CustomException;
import com.kittyp.common.exception.ResourceNotFoundException;
import com.kittyp.common.model.MessageResponse;
import com.kittyp.common.util.SafePhotoUrl;
import com.kittyp.common.model.PaginationModel;
import com.kittyp.common.util.PaginationSupport;
import com.kittyp.common.util.VerificationCodeService;
import com.kittyp.doctor.dao.DoctorProfileDao;
import com.kittyp.doctor.entity.ConsultationInvoice;
import com.kittyp.doctor.entity.DoctorPatientEnrollment;
import com.kittyp.doctor.entity.DoctorProfile;
import com.kittyp.doctor.enums.DoctorStatus;
import com.kittyp.doctor.repository.ConsultationInvoiceRepository;
import com.kittyp.doctor.repository.DoctorPatientEnrollmentRepository;
import com.kittyp.email.service.ZeptoMailService;
import com.kittyp.health.dao.HealthEventDao;
import com.kittyp.health.entity.HealthEvent;
import com.kittyp.health.enums.HealthEventStatus;
import com.kittyp.health.enums.HealthEventType;
import com.kittyp.notification.entity.NotificationLog;
import com.kittyp.notification.enums.NotificationType;
import com.kittyp.notification.repository.NotificationLogRepository;
import com.kittyp.notification.service.Msg91OtpVerifyService;
import com.kittyp.notification.service.WhatsappOtpService;
import com.kittyp.notification.service.AutomationMessageBridge;
import com.kittyp.notification.enums.MessageChannel;
import com.kittyp.notification.enums.MessageTenantType;
import com.kittyp.user.dao.PetDao;
import com.kittyp.user.dao.RoleDao;
import com.kittyp.user.dao.UserDao;
import com.kittyp.user.entity.Address;
import com.kittyp.user.entity.Pet;
import com.kittyp.user.entity.Role;
import com.kittyp.user.entity.User;
import com.kittyp.user.entity.UserRole;
import com.kittyp.user.enums.ERole;
import com.kittyp.user.repository.PetsRepository;
import com.kittyp.user.repository.UserRepository;
import com.kittyp.user.service.PlatformUserSearchSpecification;
import com.kittyp.user.service.PlatformUserSearchSpecification.SearchMode;
import com.kittyp.vaccine.dao.PetVaccineScheduleDao;
import com.kittyp.vaccine.entity.PetVaccineSchedule;
import com.kittyp.vaccine.entity.VaccineMaster;
import com.kittyp.vaccine.repository.VaccineMasterRepository;
import com.kittyp.visit.dao.VisitDao;
import com.kittyp.visit.entity.Visit;
import com.kittyp.visit.enums.VisitStatus;
import com.kittyp.visit.service.ParentBookingEnrollmentService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ClinicServiceImpl implements ClinicService {

    private static final ERole CLINIC_ADMIN_ROLE = ERole.ROLE_CLINIC_ADMIN;

    private final ClinicDao clinicDao;
    private final ClinicStaffDao clinicStaffDao;
    private final ClinicDoctorRepository clinicDoctorRepository;
    private final ClinicDoctorInviteRepository clinicDoctorInviteRepository;
    private final ClinicPetOwnerRepository clinicPetOwnerRepository;
    private final ClinicPetEnrollmentRepository clinicPetEnrollmentRepository;
    private final DoctorPatientEnrollmentRepository doctorPatientEnrollmentRepository;
    private final PetsRepository petsRepository;
    private final DoctorProfileDao doctorProfileDao;
    private final BookingDao bookingDao;
    private final HealthEventDao healthEventDao;
    private final PetVaccineScheduleDao petVaccineScheduleDao;
    private final VaccineMasterRepository vaccineMasterRepository;
    private final NotificationLogRepository notificationLogRepository;
    private final UserDao userDao;
    private final PetDao petDao;
    private final ZeptoMailService zeptoMailService;
    private final WhatsappOtpService whatsappOtpService;
    private final Msg91OtpVerifyService msg91OtpVerifyService;
    private final AutomationMessageBridge automationMessageBridge;
    private final ClinicPetParentSignupInviteService clinicPetParentSignupInviteService;
    private final ClinicOwnerUserLinkService clinicOwnerUserLinkService;
    private final ConsultationInvoiceRepository consultationInvoiceRepository;
    private final VisitDao visitDao;
    private final UserRepository userRepository;
    private final ClinicStaffInviteRepository clinicStaffInviteRepository;
    private final PasswordEncoder passwordEncoder;
    private final RoleDao roleDao;
    private final ParentBookingEnrollmentService parentBookingEnrollmentService;
    private final VerificationCodeService verificationCodeService;

    @Value("${app.frontend.base-url:https://kittyp.in}")
    private String frontendBaseUrl;

    @Override
    @Transactional
    public List<ClinicModel> mine(String email) {
        User user = userDao.userByEmail(email);
        DoctorProfile profile = doctorProfileDao.findByUserId(user.getId());
        if (profile != null) {
            ensurePersonalPractice(user, profile);
        }
        Map<Long, Clinic> clinics = new HashMap<>();
        clinicDao.findAllByOwnerUserId(user.getId()).forEach(clinic -> clinics.put(clinic.getId(), clinic));
        clinicStaffDao.findActiveByUserId(user.getId())
                .forEach(staff -> clinics.put(staff.getClinic().getId(), staff.getClinic()));
        clinicDoctorRepository.findByDoctor_User_IdAndIsActiveTrue(user.getId())
                .forEach(affiliation -> clinics.put(affiliation.getClinic().getId(), affiliation.getClinic()));
        return clinics.values().stream()
                .sorted(Comparator.comparing(clinic -> clinic.getName() == null ? "" : clinic.getName(),
                        String.CASE_INSENSITIVE_ORDER))
                .map(this::clinicModel)
                .toList();
    }

    @Override
    public List<ClinicModel> listAllClinics() {
        // Admin clinics tab: organization clinics only (personal practices stay on
        // Doctors).
        return clinicDao.findAllOrganizationFetchOwner().stream()
                .sorted(Comparator.comparing(clinic -> clinic.getName() == null ? "" : clinic.getName(),
                        String.CASE_INSENSITIVE_ORDER))
                .map(this::clinicModel)
                .toList();
    }

    @Override
    @Transactional
    public ClinicModel create(ClinicRequest request, String email) {
        User owner = userDao.userByEmail(email);
        if (!hasClinicManagerRole(owner)) {
            throw new CustomException("Only a clinic account can register a clinic", HttpStatus.FORBIDDEN);
        }
        Clinic clinic = Clinic.builder().name(request.name())
                .licenseNumber(request.licenseNumber()).address(request.address()).phone(request.phone())
                .email(request.email())
                .timezone(request.timezone()).operatingHours(request.operatingHours()).owner(owner)
                .practiceModel(PracticeModel.ORGANIZATION).status(ClinicStatus.PENDING)
                .city(blankToNull(request.city())).latitude(request.latitude()).longitude(request.longitude())
                .googlePlaceId(blankToNull(request.googlePlaceId()))
                .profileImageUrl(blankToNull(request.profileImageUrl()))
                .build();
        clinic = clinicDao.saveClinic(clinic);
        DoctorProfile doctor = doctorProfileDao.findByUserId(owner.getId());
        if (doctor != null
                && !clinicDoctorRepository.existsByClinic_IdAndDoctor_User_IdAndIsActiveTrue(
                        clinic.getId(), owner.getId())) {
            clinicDoctorRepository.save(ClinicDoctor.builder()
                    .clinic(clinic)
                    .doctor(doctor)
                    .role("doctor")
                    .isActive(true)
                    .canEditInventory(true)
                    .joinedAt(LocalDate.now())
                    .build());
        }
        return clinicModel(clinic);
    }

    @Override
    public ClinicModel get(String clinicUuid, String email) {
        return clinicModel(access(clinicUuid, email));
    }

    @Override
    public ClinicModel getByUuidForAdmin(String clinicUuid) {
        Clinic clinic = clinicDao.findByUuid(clinicUuid);
        if (clinic == null) {
            throw new ResourceNotFoundException("clinic", "uuid", clinicUuid);
        }
        return clinicModel(clinic);
    }

    @Override
    @Transactional
    public ClinicModel updateStatusForAdmin(String clinicUuid, ClinicStatus status, String rejectionReason) {
        if (status != ClinicStatus.VERIFIED && status != ClinicStatus.REJECTED) {
            throw new CustomException("Admin can only set VERIFIED or REJECTED", HttpStatus.BAD_REQUEST);
        }
        String normalizedReason = rejectionReason == null ? null : rejectionReason.trim();
        if (status == ClinicStatus.REJECTED && (normalizedReason == null || normalizedReason.isBlank())) {
            throw new CustomException("A rejection reason is required", HttpStatus.BAD_REQUEST);
        }
        Clinic clinic = clinicDao.findByUuid(clinicUuid);
        if (clinic == null) {
            throw new ResourceNotFoundException("clinic", "uuid", clinicUuid);
        }
        if (clinic.getPracticeModel() != PracticeModel.ORGANIZATION) {
            throw new CustomException("Personal practices do not require clinic verification",
                    HttpStatus.BAD_REQUEST);
        }
        if (clinic.getStatus() == ClinicStatus.SHUTDOWN) {
            throw new CustomException("Reopen the clinic before changing verification status", HttpStatus.BAD_REQUEST);
        }
        ClinicStatus previous = clinic.getStatus();
        clinic.setStatus(status);
        clinic.setRejectionReason(status == ClinicStatus.REJECTED ? normalizedReason : null);
        Clinic saved = clinicDao.saveClinic(clinic);
        if (status == ClinicStatus.VERIFIED && previous != ClinicStatus.VERIFIED) {
            notifyClinicVerified(saved);
        } else if (status == ClinicStatus.REJECTED) {
            notifyClinicRejected(saved, normalizedReason);
        }
        return clinicModel(saved);
    }

    @Override
    @Transactional
    public ClinicModel reapplyForVerification(String clinicUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireClinicManager(clinic, userDao.userByEmail(email));
        if (clinic.getPracticeModel() != PracticeModel.ORGANIZATION) {
            throw new CustomException("Personal practices do not require clinic verification",
                    HttpStatus.BAD_REQUEST);
        }
        if (clinic.getStatus() != ClinicStatus.REJECTED) {
            throw new CustomException("Only rejected clinics can be resubmitted", HttpStatus.BAD_REQUEST);
        }
        clinic.setStatus(ClinicStatus.PENDING);
        return clinicModel(clinicDao.saveClinic(clinic));
    }

    private void notifyClinicVerified(Clinic clinic) {
        User owner = clinic.getOwner();
        String email = owner != null && owner.getEmail() != null && !owner.getEmail().isBlank()
                ? owner.getEmail()
                : clinic.getEmail();
        String customerName = owner != null ? owner.getFirstName() : null;
        String base = frontendBaseUrl == null || frontendBaseUrl.isBlank()
                ? "https://kittyp.in"
                : frontendBaseUrl.replaceAll("/$", "");
        String clinicUrl = base + "/clinic";
        String clinicName = clinic.getName();
        Runnable sendNotification = () -> {
            try {
                zeptoMailService.sendClinicProfileVerified(email, customerName, clinicName, clinicUrl, clinic.getId());
            } catch (RuntimeException e) {
                log.warn("Failed to send clinic verification email for clinic {}: {}",
                        clinic.getUuid(), e.getMessage());
            }
        };
        sendAfterCommit(sendNotification);
    }

    private void notifyClinicRejected(Clinic clinic, String rejectionReason) {
        User owner = clinic.getOwner();
        String email = owner != null && owner.getEmail() != null && !owner.getEmail().isBlank()
                ? owner.getEmail()
                : clinic.getEmail();
        String customerName = owner != null ? owner.getFirstName() : null;
        Runnable sendNotification = () -> {
            try {
                zeptoMailService.sendClinicProfileRejected(email, customerName, clinic.getName(), rejectionReason,
                        clinic.getId());
            } catch (RuntimeException e) {
                log.warn("Failed to send clinic rejection email for clinic {}: {}",
                        clinic.getUuid(), e.getMessage());
            }
        };
        sendAfterCommit(sendNotification);
    }

    private void sendAfterCommit(Runnable sendNotification) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    sendNotification.run();
                }
            });
        } else {
            sendNotification.run();
        }
    }

    @Override
    @Transactional
    public ClinicModel update(String clinicUuid, ClinicRequest request, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireClinicManager(clinic, userDao.userByEmail(email));
        requireOperational(clinic);
        String oldEmail = ClinicOwnerUserLinkService.normalizeEmail(clinic.getEmail());
        String newEmail = ClinicOwnerUserLinkService.normalizeEmail(request.email());
        if (!Objects.equals(oldEmail, newEmail) && newEmail != null) {
            if (!newEmail.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
                throw new CustomException("Enter a valid practice email", HttpStatus.BAD_REQUEST);
            }
            if (!verificationCodeService.isVerified(
                    VerificationCodeService.clinicContactEmailVerifiedKey(clinic.getUuid(), newEmail))) {
                throw new CustomException("Verify the new practice email before saving", HttpStatus.BAD_REQUEST);
            }
        }
        String oldPhone = ClinicOwnerUserLinkService.normalizePhoneDigits(clinic.getPhone());
        String newPhone = ClinicOwnerUserLinkService.normalizePhoneDigits(request.phone());
        if (!Objects.equals(oldPhone, newPhone) && newPhone != null) {
            if (!newPhone.matches("\\d{10}")) {
                throw new CustomException("Practice phone must be a valid 10-digit number", HttpStatus.BAD_REQUEST);
            }
            if (!verificationCodeService.isVerified(
                    VerificationCodeService.clinicContactPhoneVerifiedKey(clinic.getUuid(), newPhone))) {
                throw new CustomException("Verify the new practice phone before saving", HttpStatus.BAD_REQUEST);
            }
        }
        clinic.setName(request.name());
        clinic.setLicenseNumber(request.licenseNumber());
        clinic.setAddress(request.address());
        clinic.setPhone(newPhone);
        clinic.setEmail(newEmail);
        clinic.setTimezone(request.timezone());
        clinic.setOperatingHours(request.operatingHours());
        if (Boolean.TRUE.equals(request.updateLocation())) {
            clinic.setCity(blankToNull(request.city()));
            clinic.setLatitude(request.latitude());
            clinic.setLongitude(request.longitude());
            clinic.setGooglePlaceId(blankToNull(request.googlePlaceId()));
        } else if (request.city() != null) {
            clinic.setCity(blankToNull(request.city()));
        }
        if (!Boolean.TRUE.equals(request.updateLocation()) && request.latitude() != null) {
            clinic.setLatitude(request.latitude());
        }
        if (!Boolean.TRUE.equals(request.updateLocation()) && request.longitude() != null) {
            clinic.setLongitude(request.longitude());
        }
        if (request.profileImageUrl() != null) {
            clinic.setProfileImageUrl(blankToNull(request.profileImageUrl()));
        }
        Clinic savedClinic = clinicDao.saveClinic(clinic);
        if (!Objects.equals(oldEmail, newEmail) && newEmail != null) {
            verificationCodeService.clearVerified(
                    VerificationCodeService.clinicContactEmailVerifiedKey(clinic.getUuid(), newEmail));
        }
        if (!Objects.equals(oldPhone, newPhone) && newPhone != null) {
            verificationCodeService.clearVerified(
                    VerificationCodeService.clinicContactPhoneVerifiedKey(clinic.getUuid(), newPhone));
        }
        return clinicModel(savedClinic);
    }

    @Override
    public MessageResponse sendClinicContactOtp(String clinicUuid, ClinicContactOtpSendRequest request, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireClinicManager(clinic, userDao.userByEmail(email));
        requireOperational(clinic);
        String channel = request.channel() == null ? "" : request.channel().trim().toUpperCase(Locale.ROOT);
        if ("EMAIL".equals(channel)) {
            String newEmail = ClinicOwnerUserLinkService.normalizeEmail(request.email());
            if (newEmail == null || !newEmail.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
                throw new CustomException("Enter a valid practice email", HttpStatus.BAD_REQUEST);
            }
            if (newEmail.equals(ClinicOwnerUserLinkService.normalizeEmail(clinic.getEmail()))) {
                throw new CustomException("New practice email must be different", HttpStatus.BAD_REQUEST);
            }
            String key = VerificationCodeService.clinicContactEmailOtpKey(clinic.getUuid(), newEmail);
            String code = verificationCodeService.generateCode(key);
            User owner = clinic.getOwner();
            String customerName = owner == null ? null : owner.getFirstName();
            zeptoMailService.sendUpdateOtpEmail(newEmail, code, customerName, "Clinic", newEmail, clinic.getId());
            return new MessageResponse("OTP sent to the new practice email");
        }
        if ("WHATSAPP".equals(channel)) {
            String phone = ClinicOwnerUserLinkService.normalizePhoneDigits(request.phone());
            if (phone == null || !phone.matches("\\d{10}")) {
                throw new CustomException("Practice phone must be a valid 10-digit number", HttpStatus.BAD_REQUEST);
            }
            if (phone.equals(ClinicOwnerUserLinkService.normalizePhoneDigits(clinic.getPhone()))) {
                throw new CustomException("New practice phone must be different", HttpStatus.BAD_REQUEST);
            }
            String key = VerificationCodeService.clinicContactPhoneOtpKey(clinic.getUuid(), phone);
            String code = verificationCodeService.generateCode(key);
            whatsappOtpService.sendOtp(phone, code);
            return new MessageResponse("WhatsApp OTP sent to the new practice phone");
        }
        throw new CustomException("channel must be EMAIL or WHATSAPP", HttpStatus.BAD_REQUEST);
    }

    @Override
    public Map<String, Boolean> verifyClinicContactOtp(
            String clinicUuid, ClinicContactOtpVerifyRequest request, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireClinicManager(clinic, userDao.userByEmail(email));
        requireOperational(clinic);
        String channel = request.channel() == null ? "" : request.channel().trim().toUpperCase(Locale.ROOT);
        boolean verified;
        if ("EMAIL".equals(channel)) {
            String newEmail = ClinicOwnerUserLinkService.normalizeEmail(request.email());
            if (newEmail == null || !newEmail.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
                throw new CustomException("Enter a valid practice email", HttpStatus.BAD_REQUEST);
            }
            verified = verificationCodeService.verifyCode(
                    VerificationCodeService.clinicContactEmailOtpKey(clinic.getUuid(), newEmail),
                    request.code(), true);
            if (verified) {
                verificationCodeService.markVerified(
                        VerificationCodeService.clinicContactEmailVerifiedKey(clinic.getUuid(), newEmail));
            }
        } else if ("WHATSAPP".equals(channel)) {
            String phone = ClinicOwnerUserLinkService.normalizePhoneDigits(request.phone());
            if (phone == null || !phone.matches("\\d{10}")) {
                throw new CustomException("Practice phone must be a valid 10-digit number", HttpStatus.BAD_REQUEST);
            }
            verified = verificationCodeService.verifyCode(
                    VerificationCodeService.clinicContactPhoneOtpKey(clinic.getUuid(), phone),
                    request.code(), true);
            if (verified) {
                verificationCodeService.markVerified(
                        VerificationCodeService.clinicContactPhoneVerifiedKey(clinic.getUuid(), phone));
            }
        } else if ("PHONE".equals(channel)) {
            String phone = ClinicOwnerUserLinkService.normalizePhoneDigits(request.phone());
            if (phone == null || !phone.matches("\\d{10}")) {
                throw new CustomException("Practice phone must be a valid 10-digit number", HttpStatus.BAD_REQUEST);
            }
            verified = msg91OtpVerifyService.verifyOtp(request.accessToken());
            if (verified) {
                verificationCodeService.markVerified(
                        VerificationCodeService.clinicContactPhoneVerifiedKey(clinic.getUuid(), phone));
            }
        } else {
            throw new CustomException("channel must be EMAIL, WHATSAPP, or PHONE", HttpStatus.BAD_REQUEST);
        }
        if (!verified) {
            throw new CustomException("Invalid or expired OTP", HttpStatus.BAD_REQUEST);
        }
        return Map.of("verified", true);
    }

    @Override
    public void requireClinicManager(String clinicUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireClinicManager(clinic, userDao.userByEmail(email));
    }

    @Override
    public boolean isClinicManager(String clinicUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        return isClinicManager(clinic, userDao.userByEmail(email));
    }

    @Override
    public void requireMessagingAccess(String clinicUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        User user = userDao.userByEmail(email);
        requireOrganizationClinic(clinic);
        if (clinic.getOwner() != null && clinic.getOwner().getId().equals(user.getId())) {
            return;
        }
        boolean staffAllowed = clinicStaffDao.findLatestByClinicAndUser(clinic.getId(), user.getId())
                .filter(ClinicStaff::getIsActive)
                .map(ClinicStaff::isCanUseMessaging)
                .orElse(false);
        boolean doctorAllowed = clinicDoctorRepository.findFirstByClinic_IdAndDoctor_User_IdAndIsActiveTrue(
                clinic.getId(), user.getId())
                .map(ClinicDoctor::isCanUseMessaging)
                .orElse(false);
        if (!staffAllowed && !doctorAllowed) {
            throw new CustomException("You do not have messaging access for this clinic", HttpStatus.FORBIDDEN);
        }
    }

    @Override
    public void requireMessagingBillingAccess(String clinicUuid, String email) {
        requireMessagingAccess(clinicUuid, email);
    }

    @Override
    public ClinicModel switchClinic(String clinicUuid, String email) {
        return clinicModel(access(clinicUuid, email));
    }

    @Override
    @Transactional
    public ClinicModel shutdown(String clinicUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireClinicManager(clinic, userDao.userByEmail(email));
        if (clinic.getStatus() == ClinicStatus.SHUTDOWN) {
            return clinicModel(clinic);
        }
        clinic.setStatus(ClinicStatus.SHUTDOWN);
        return clinicModel(clinicDao.saveClinic(clinic));
    }

    @Override
    @Transactional
    public ClinicModel reopen(String clinicUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireClinicManager(clinic, userDao.userByEmail(email));
        if (clinic.getStatus() != ClinicStatus.SHUTDOWN) {
            return clinicModel(clinic);
        }
        clinic.setStatus(clinic.getPracticeModel() == PracticeModel.PERSONAL_PRACTICE
                ? ClinicStatus.NOT_REQUIRED
                : ClinicStatus.VERIFIED);
        return clinicModel(clinicDao.saveClinic(clinic));
    }

    @Override
    public ClinicStatsModel stats(String clinicUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        long diagnosed = healthEventDao.countDistinctPetsByClinic(clinic.getId());
        long patients = patientMap(clinic).size();
        List<ClinicDoctor> affiliations = clinicDoctorRepository.findByClinic_IdAndIsActiveTrue(clinic.getId());
        double weightedSum = 0;
        long weight = 0;
        for (ClinicDoctor affiliation : affiliations) {
            DoctorProfile d = affiliation.getDoctor();
            if (d == null || d.getRating() == null || d.getReviewsCount() == null || d.getReviewsCount() <= 0) {
                continue;
            }
            weightedSum += d.getRating() * d.getReviewsCount();
            weight += d.getReviewsCount();
        }
        Double clinicRating = weight == 0 ? null : Math.round((weightedSum / weight) * 10.0) / 10.0;
        String label = ratingLabel(clinicRating);
        return new ClinicStatsModel(diagnosed, patients, clinicRating, weight, label);
    }

    @Override
    public List<DoctorModel> doctors(String clinicUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        return clinicDoctorRepository.findByClinic_IdAndIsActiveTrue(clinic.getId()).stream().map(this::doctorModel)
                .toList();
    }

    @Override
    @Transactional
    public ClinicDoctorDetailModel doctorDetail(String clinicUuid, String doctorUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        User viewer = userDao.userByEmail(email);
        ClinicDoctor affiliation = clinicDoctorRepository.findByClinic_IdAndDoctor_Uuid(clinic.getId(), doctorUuid)
                .orElseThrow(() -> new ResourceNotFoundException("doctor", "uuid", doctorUuid));
        DoctorProfile doctor = affiliation.getDoctor();
        User user = doctor.getUser();
        // Full dossier (documents, KYC checks, patients) vs clinic directory card
        // (name, specialty, contact).
        boolean includeCredentials = canViewDoctorCertificates(clinic, viewer, doctor);

        List<ClinicDoctorPatientModel> patientList = includeCredentials
                ? treatedPatientsForDoctor(clinic, doctor)
                : List.of();

        return new ClinicDoctorDetailModel(
                doctor.getUuid(),
                user.getUuid(),
                fullName(user),
                user.getFirstName(),
                user.getLastName(),
                user.getEmail(),
                doctor.getPhoneNumber() != null ? doctor.getPhoneNumber() : user.getPhoneNumber(),
                doctor.getSpecialization() == null ? null : doctor.getSpecialization().name(),
                doctor.getRegistrationNumber(),
                includeCredentials ? doctor.getLicenseNumber() : null,
                doctor.getBio(),
                doctor.getPhotoUrl(),
                doctor.getExperienceYears(),
                affiliation.getRole(),
                affiliation.getIsActive(),
                affiliation.getJoinedAt() == null ? null : affiliation.getJoinedAt().toString(),
                includeCredentials && doctor.getStatus() != null ? doctor.getStatus().name() : null,
                includeCredentials ? doctor.getDegreeCertificateUrl() : null,
                includeCredentials ? doctor.getRegistrationCertificateUrl() : null,
                includeCredentials ? doctor.getGovernmentIdUrl() : null,
                includeCredentials ? doctor.getLicenseDocumentUrl() : null,
                includeCredentials ? doctor.getClinicPhotosUrls() : null,
                includeCredentials && doctor.isEmailOtpVerified(),
                includeCredentials && doctor.isPhoneOtpVerified(),
                includeCredentials && doctor.isCheckMobileOtp(),
                includeCredentials && doctor.isCheckEmailOtp(),
                includeCredentials && doctor.isCheckGovernmentId(),
                includeCredentials && doctor.isCheckDegree(),
                includeCredentials && doctor.isCheckRegistrationCertificate(),
                includeCredentials && doctor.isCheckClinicAddress(),
                includeCredentials && doctor.isCheckRegistrationNumber(),
                includeCredentials && doctor.isCheckGoogleMapsMatch(),
                includeCredentials && doctor.isCheckClinicPhotos(),
                includeCredentials && doctor.getSubmittedAt() != null ? doctor.getSubmittedAt().toString() : null,
                includeCredentials && doctor.getReviewedAt() != null ? doctor.getReviewedAt().toString() : null,
                includeCredentials ? doctor.getReviewNotes() : null,
                doctor.getRating(),
                doctor.getReviewsCount(),
                ratingLabel(doctor.getRating()),
                patientList);
    }

    /** Pets this doctor treated at this clinic (not waitlist / bookings-only). */
    private List<ClinicDoctorPatientModel> treatedPatientsForDoctor(Clinic clinic, DoctorProfile doctor) {
        Map<String, ClinicDoctorPatientModel> patients = new HashMap<>();
        Set<VisitStatus> treated = EnumSet.of(
                VisitStatus.IN_PROGRESS, VisitStatus.CHECKING_OUT, VisitStatus.COMPLETED);
        for (Visit visit : visitDao.findByClinicAndDoctor(clinic.getId(), doctor.getId())) {
            if (!treated.contains(visit.getStatus())) {
                continue;
            }
            Pet pet = visit.getPet();
            ClinicPetOwner owner = visit.getClinicOwner();
            if (pet == null) {
                continue;
            }
            owner = clinicPetEnrollmentRepository
                    .findByClinic_IdAndPet_UuidAndIsActiveTrue(clinic.getId(), pet.getUuid())
                    .map(ClinicPetEnrollment::getClinicOwner)
                    .orElse(owner);
            if (owner == null) {
                continue;
            }
            LocalDateTime when = visit.getCompletedAt() != null ? visit.getCompletedAt()
                    : visit.getStartedAt() != null ? visit.getStartedAt()
                            : visit.getCheckedInAt() != null ? visit.getCheckedInAt() : visit.getCreatedAt();
            patients.merge(pet.getUuid(),
                    new ClinicDoctorPatientModel(toAppointmentPetModel(clinic, pet), ownerSummary(owner), 1, when),
                    (existing, added) -> new ClinicDoctorPatientModel(existing.pet(), existing.owner(),
                            existing.appointmentCount() + 1,
                            laterOf(existing.lastAppointment(), added.lastAppointment())));
        }
        return patients.values().stream()
                .sorted(Comparator
                        .comparing(ClinicDoctorPatientModel::lastAppointment,
                                Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(p -> p.pet().name(), Comparator.nullsLast(String::compareToIgnoreCase)))
                .toList();
    }

    @Override
    @Transactional
    public DoctorInviteModel inviteDoctor(String clinicUuid, DoctorInviteRequest request, String email) {
        User inviter = userDao.userByEmail(email);
        requireCanInviteDoctors(inviter);
        Clinic clinic = access(clinicUuid, email);
        requireActivated(clinic);
        requireClinicManager(clinic, inviter);

        long invitesLastHour = clinicDoctorInviteRepository.countByClinic_IdAndCreatedAtAfter(
                clinic.getId(), LocalDateTime.now().minusHours(1));
        if (invitesLastHour >= 20) {
            throw new CustomException("Too many doctor invites sent recently. Try again later.",
                    HttpStatus.TOO_MANY_REQUESTS);
        }

        boolean hasEmail = request.email() != null && !request.email().isBlank();
        boolean hasDoctorUuid = request.doctorUuid() != null && !request.doctorUuid().isBlank();
        if (hasEmail == hasDoctorUuid) {
            throw new CustomException("Provide either doctor email or doctor ID (not both)", HttpStatus.BAD_REQUEST);
        }

        String inviteEmail;
        String doctorName;

        if (hasDoctorUuid) {
            DoctorProfile profile = doctorProfileDao.findByUuid(request.doctorUuid().trim());
            DoctorLookupModel lookup = new DoctorLookupModel(profile.getUuid(), fullName(profile.getUser()),
                    profile.getUser().getEmail());
            boolean isDoctor = profile.getUser().getUserRoles().stream()
                    .anyMatch(ur -> ERole.ROLE_DOCTOR.equals(ur.getRole().getName()));
            if (!isDoctor) {
                throw new CustomException("User is not a doctor on KittyP", HttpStatus.BAD_REQUEST);
            }
            inviteEmail = lookup.email().toLowerCase();
            doctorName = request.name() != null && !request.name().isBlank() ? request.name().trim() : lookup.name();
            if (inviteEmail.equalsIgnoreCase(inviter.getEmail())) {
                throw new CustomException("You cannot invite your own account to this clinic", HttpStatus.BAD_REQUEST);
            }
            requirePracticeReady(profile);
            if (clinicDoctorRepository.existsByClinic_IdAndDoctor_User_IdAndIsActiveTrue(clinic.getId(),
                    profile.getUser().getId())) {
                throw new CustomException(
                        "This doctor is already on your clinic roster — open Doctors to see them. No new invite is needed.",
                        HttpStatus.CONFLICT);
            }
        } else {
            inviteEmail = request.email().trim().toLowerCase();
            if (!inviteEmail.contains("@") || inviteEmail.length() < 5) {
                throw new CustomException("Enter a valid doctor email", HttpStatus.BAD_REQUEST);
            }
            if (request.name() == null || request.name().isBlank()) {
                throw new CustomException("Doctor name is required when inviting by email", HttpStatus.BAD_REQUEST);
            }
            doctorName = request.name().trim();
            if (inviteEmail.equalsIgnoreCase(inviter.getEmail())) {
                throw new CustomException("You cannot invite your own account to this clinic", HttpStatus.BAD_REQUEST);
            }
            if (userDao.userPresentByEmail(inviteEmail)) {
                User existingUser = userDao.userByEmail(inviteEmail);
                if (clinicDoctorRepository.existsByClinic_IdAndDoctor_User_IdAndIsActiveTrue(clinic.getId(),
                        existingUser.getId())) {
                    throw new CustomException(
                            "This doctor is already on your clinic roster — open Doctors to see them. No new invite is needed.",
                            HttpStatus.CONFLICT);
                }
                DoctorProfile existingProfile = doctorProfileDao.findByUserId(existingUser.getId());
                if (existingProfile != null) {
                    requirePracticeReady(existingProfile);
                }
            }
        }

        // Refresh an existing pending invite (same clinic + email) instead of failing.
        ClinicDoctorInvite invite = clinicDoctorInviteRepository
                .findByClinic_IdAndEmailIgnoreCaseAndStatus(clinic.getId(), inviteEmail,
                        ClinicDoctorInviteStatus.PENDING)
                .orElse(null);

        String token = UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "");
        LocalDateTime expiresAt = LocalDateTime.now().plusDays(7);

        if (invite == null) {
            invite = ClinicDoctorInvite.builder()
                    .uuid(UUID.randomUUID().toString())
                    .clinic(clinic)
                    .email(inviteEmail)
                    .doctorName(doctorName)
                    .token(token)
                    .status(ClinicDoctorInviteStatus.PENDING)
                    .invitedByUserId(inviter.getId())
                    .expiresAt(expiresAt)
                    .build();
        } else {
            invite.setDoctorName(doctorName);
            invite.setToken(token);
            invite.setExpiresAt(expiresAt);
            invite.setInvitedByUserId(inviter.getId());
        }
        invite = clinicDoctorInviteRepository.save(invite);

        String acceptUrl = frontendBaseUrl.replaceAll("/$", "") + "/clinic-invite/accept?token=" + invite.getToken();
        // Email may fail locally (missing Zepto template); invite is still stored and
        // returned with token.
        zeptoMailService.sendClinicDoctorInviteEmail(inviteEmail, doctorName, clinic.getName(), acceptUrl,
                clinic.getId());

        // Include token so the clinic UI can show a shareable accept link when email is
        // delayed.
        return inviteModel(invite, true);
    }

    @Override
    public DoctorLookupModel lookupDoctor(String doctorUuid, String email) {
        User caller = userDao.userByEmail(email);
        requireCanInviteDoctors(caller);
        return resolveDoctorLookup(doctorUuid);
    }

    private DoctorLookupModel resolveDoctorLookup(String doctorUuid) {
        if (doctorUuid == null || doctorUuid.isBlank()) {
            throw new CustomException("Doctor ID is required", HttpStatus.BAD_REQUEST);
        }
        DoctorProfile profile = doctorProfileDao.findByUuid(doctorUuid.trim());
        User doctorUser = profile.getUser();
        boolean isDoctor = doctorUser.getUserRoles().stream()
                .anyMatch(ur -> ERole.ROLE_DOCTOR.equals(ur.getRole().getName()));
        if (!isDoctor) {
            throw new CustomException("User is not a doctor on KittyP", HttpStatus.BAD_REQUEST);
        }
        return new DoctorLookupModel(profile.getUuid(), fullName(doctorUser), doctorUser.getEmail());
    }

    @Override
    @Transactional
    public List<DoctorInviteModel> listDoctorInvites(String clinicUuid, String email) {
        requireCanInviteDoctors(userDao.userByEmail(email));
        Clinic clinic = access(clinicUuid, email);
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime recentCutoff = now.minusDays(14);
        return clinicDoctorInviteRepository.findByClinic_IdOrderByCreatedAtDesc(clinic.getId()).stream()
                .map(invite -> {
                    if (invite.getStatus() == ClinicDoctorInviteStatus.PENDING
                            && invite.getExpiresAt().isBefore(now)) {
                        invite.setStatus(ClinicDoctorInviteStatus.EXPIRED);
                        clinicDoctorInviteRepository.save(invite);
                    }
                    return invite;
                })
                .filter(invite -> {
                    if (invite.getStatus() == ClinicDoctorInviteStatus.PENDING) {
                        return true;
                    }
                    // Surface accept/reject/revoke responses in the clinic notification inbox for
                    // 14 days.
                    LocalDateTime stamp = invite.getUpdatedAt() != null ? invite.getUpdatedAt() : invite.getCreatedAt();
                    return stamp != null && !stamp.isBefore(recentCutoff)
                            && (invite.getStatus() == ClinicDoctorInviteStatus.ACCEPTED
                                    || invite.getStatus() == ClinicDoctorInviteStatus.REJECTED
                                    || invite.getStatus() == ClinicDoctorInviteStatus.REVOKED
                                    || invite.getStatus() == ClinicDoctorInviteStatus.EXPIRED);
                })
                .map(this::inviteModel)
                .toList();
    }

    @Override
    @Transactional
    public List<DoctorInviteModel> listMyPendingInvites(String email) {
        User user = userDao.userByEmail(email);
        return clinicDoctorInviteRepository
                .findByEmailIgnoreCaseAndStatus(user.getEmail(), ClinicDoctorInviteStatus.PENDING)
                .stream()
                .map(invite -> {
                    if (invite.getExpiresAt().isBefore(LocalDateTime.now())) {
                        invite.setStatus(ClinicDoctorInviteStatus.EXPIRED);
                        clinicDoctorInviteRepository.save(invite);
                        return null;
                    }
                    // Include token so the doctor can open/accept from the notification inbox.
                    return inviteModel(invite, true);
                })
                .filter(Objects::nonNull)
                .toList();
    }

    @Override
    @Transactional
    public void revokeDoctorInvite(String clinicUuid, String inviteUuid, String email) {
        User caller = userDao.userByEmail(email);
        requireCanInviteDoctors(caller);
        Clinic clinic = access(clinicUuid, email);
        requireClinicManager(clinic, caller);
        ClinicDoctorInvite invite = clinicDoctorInviteRepository.findByUuid(inviteUuid)
                .orElseThrow(() -> new ResourceNotFoundException("invite", "uuid", inviteUuid));
        if (!invite.getClinic().getId().equals(clinic.getId())) {
            throw new AccessDeniedException("Invite does not belong to this clinic");
        }
        if (invite.getStatus() != ClinicDoctorInviteStatus.PENDING) {
            throw new CustomException("Only pending invites can be revoked", HttpStatus.BAD_REQUEST);
        }
        invite.setStatus(ClinicDoctorInviteStatus.REVOKED);
        clinicDoctorInviteRepository.save(invite);
    }

    @Override
    @Transactional
    public DoctorInviteModel remindDoctorInvite(String clinicUuid, String inviteUuid, String email) {
        User caller = userDao.userByEmail(email);
        requireCanInviteDoctors(caller);
        Clinic clinic = access(clinicUuid, email);
        requireActivated(clinic);
        requireClinicManager(clinic, caller);
        ClinicDoctorInvite invite = clinicDoctorInviteRepository.findByUuid(inviteUuid)
                .orElseThrow(() -> new ResourceNotFoundException("invite", "uuid", inviteUuid));
        if (!invite.getClinic().getId().equals(clinic.getId())) {
            throw new AccessDeniedException("Invite does not belong to this clinic");
        }
        if (invite.getStatus() != ClinicDoctorInviteStatus.PENDING) {
            throw new CustomException("Only pending invites can be reminded", HttpStatus.BAD_REQUEST);
        }
        if (invite.getExpiresAt().isBefore(LocalDateTime.now())) {
            invite.setStatus(ClinicDoctorInviteStatus.EXPIRED);
            clinicDoctorInviteRepository.save(invite);
            throw new CustomException("This invite has expired — send a new invite", HttpStatus.BAD_REQUEST);
        }
        if (!canRemindInvite(invite)) {
            throw new CustomException(
                    "Reminder available 24 hours after the invite (or last reminder). Try again later.",
                    HttpStatus.TOO_MANY_REQUESTS);
        }

        String acceptUrl = frontendBaseUrl.replaceAll("/$", "") + "/clinic-invite/accept?token=" + invite.getToken();
        zeptoMailService.sendClinicDoctorInviteReminderEmail(invite.getEmail(), invite.getDoctorName(),
                clinic.getName(), acceptUrl, clinic.getId());
        invite.setLastRemindedAt(LocalDateTime.now());
        invite = clinicDoctorInviteRepository.save(invite);
        return inviteModel(invite, true);
    }

    @Override
    public DoctorInvitePreview previewInvite(String token) {
        ClinicDoctorInvite invite = requireInviteByToken(token);
        boolean expired = invite.getExpiresAt().isBefore(LocalDateTime.now())
                || invite.getStatus() == ClinicDoctorInviteStatus.EXPIRED;
        boolean accepted = invite.getStatus() == ClinicDoctorInviteStatus.ACCEPTED;
        return new DoctorInvitePreview(invite.getClinic().getName(), invite.getDoctorName(),
                maskEmail(invite.getEmail()), expired, accepted, invite.getStatus().name(),
                invite.getClinic().getUuid());
    }

    private static String maskEmail(String email) {
        if (email == null || email.isBlank() || !email.contains("@")) {
            return null;
        }
        String[] parts = email.trim().split("@", 2);
        String local = parts[0];
        String domain = parts[1];
        String maskedLocal = local.length() <= 1 ? "*" : local.charAt(0) + "***";
        return maskedLocal + "@" + domain;
    }

    @Override
    @Transactional
    public DoctorModel acceptInvite(String token, String email) {
        ClinicDoctorInvite invite = requireInviteByToken(token);
        if (invite.getStatus() != ClinicDoctorInviteStatus.PENDING) {
            throw new CustomException("This invite is no longer valid", HttpStatus.BAD_REQUEST);
        }
        if (invite.getExpiresAt().isBefore(LocalDateTime.now())) {
            invite.setStatus(ClinicDoctorInviteStatus.EXPIRED);
            clinicDoctorInviteRepository.save(invite);
            throw new CustomException("This invite has expired", HttpStatus.BAD_REQUEST);
        }

        User user = userDao.userByEmail(email);
        if (user == null || !invite.getEmail().equalsIgnoreCase(user.getEmail())) {
            throw new CustomException("Sign in with the invited email (" + invite.getEmail() + ") to accept",
                    HttpStatus.FORBIDDEN);
        }

        boolean isDoctor = user.getUserRoles().stream()
                .anyMatch(ur -> ERole.ROLE_DOCTOR.equals(ur.getRole().getName()));
        if (!isDoctor) {
            throw new CustomException("Only doctor accounts can accept clinic invitations", HttpStatus.FORBIDDEN);
        }

        Clinic clinic = invite.getClinic();
        requireActivated(clinic);

        DoctorProfile profile = doctorProfileDao.findByUserId(user.getId());
        if (profile == null) {
            profile = doctorProfileDao.save(DoctorProfile.builder()
                    .user(user)
                    .phoneNumber(user.getPhoneNumber())
                    .status(DoctorStatus.REGISTERED)
                    .build());
        }
        requirePracticeReady(profile);

        if (clinicDoctorRepository.existsByClinic_IdAndDoctor_User_IdAndIsActiveTrue(clinic.getId(), user.getId())) {
            invite.setStatus(ClinicDoctorInviteStatus.ACCEPTED);
            clinicDoctorInviteRepository.save(invite);
            notifyClinicOfInviteResponse(invite, true);
            ClinicDoctor existing = clinicDoctorRepository.findByClinic_IdAndIsActiveTrue(clinic.getId()).stream()
                    .filter(a -> a.getDoctor().getUser().getId().equals(user.getId()))
                    .findFirst()
                    .orElseThrow();
            return doctorModel(existing);
        }

        ClinicDoctor affiliation = ClinicDoctor.builder()
                .clinic(clinic)
                .doctor(profile)
                .role("doctor")
                .isActive(true)
                .joinedAt(LocalDate.now())
                .build();
        affiliation = clinicDoctorRepository.save(affiliation);

        invite.setStatus(ClinicDoctorInviteStatus.ACCEPTED);
        clinicDoctorInviteRepository.save(invite);
        notifyClinicOfInviteResponse(invite, true);

        return doctorModel(affiliation);
    }

    @Override
    @Transactional
    public void rejectInvite(String token, String email) {
        ClinicDoctorInvite invite = requireInviteByToken(token);
        if (invite.getStatus() != ClinicDoctorInviteStatus.PENDING) {
            throw new CustomException("This invite is no longer valid", HttpStatus.BAD_REQUEST);
        }
        if (invite.getExpiresAt().isBefore(LocalDateTime.now())) {
            invite.setStatus(ClinicDoctorInviteStatus.EXPIRED);
            clinicDoctorInviteRepository.save(invite);
            throw new CustomException("This invite has expired", HttpStatus.BAD_REQUEST);
        }

        User user = userDao.userByEmail(email);
        if (user == null || !invite.getEmail().equalsIgnoreCase(user.getEmail())) {
            throw new CustomException("Sign in with the invited email (" + invite.getEmail() + ") to respond",
                    HttpStatus.FORBIDDEN);
        }

        invite.setStatus(ClinicDoctorInviteStatus.REJECTED);
        clinicDoctorInviteRepository.save(invite);
        notifyClinicOfInviteResponse(invite, false);
    }

    @Override
    @Transactional
    public StaffInviteModel inviteStaff(String clinicUuid, StaffInviteRequest request, String email) {
        User inviter = userDao.userByEmail(email);
        Clinic clinic = access(clinicUuid, email);
        requireClinicManager(clinic, inviter);
        requireActivated(clinic);

        long invitesLastHour = clinicStaffInviteRepository.countByClinic_IdAndCreatedAtAfter(
                clinic.getId(), LocalDateTime.now().minusHours(1));
        if (invitesLastHour >= 20) {
            throw new CustomException("Too many staff invites sent recently. Try again later.",
                    HttpStatus.TOO_MANY_REQUESTS);
        }

        if (request.name() == null || request.name().isBlank()) {
            throw new CustomException("Staff name is required", HttpStatus.BAD_REQUEST);
        }
        if (request.email() == null || request.email().isBlank()) {
            throw new CustomException("Staff email is required", HttpStatus.BAD_REQUEST);
        }
        String inviteEmail = request.email().trim().toLowerCase();
        if (!inviteEmail.contains("@") || inviteEmail.length() < 5) {
            throw new CustomException("Enter a valid staff email", HttpStatus.BAD_REQUEST);
        }
        if (inviteEmail.equalsIgnoreCase(inviter.getEmail())) {
            throw new CustomException("You cannot invite your own account as staff", HttpStatus.BAD_REQUEST);
        }

        userRepository.findByEmailIgnoreCase(inviteEmail).ifPresent(existing -> {
            if (!isStaffOnly(existing)) {
                throw new CustomException(
                        "This email already has a KittyP account. Invite a dedicated staff work email.",
                        HttpStatus.CONFLICT);
            }
            if (clinicStaffDao.existsActiveByUserId(existing.getId())) {
                throw new CustomException(
                        "This person is already active staff at a clinic. Disable them there first.",
                        HttpStatus.CONFLICT);
            }
        });

        ClinicStaffInvite invite = clinicStaffInviteRepository
                .findByClinic_IdAndEmailIgnoreCaseAndStatus(clinic.getId(), inviteEmail,
                        ClinicStaffInviteStatus.PENDING)
                .orElse(null);

        String token = UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "");
        LocalDateTime expiresAt = LocalDateTime.now().plusDays(7);
        String staffName = request.name().trim();

        if (invite == null) {
            invite = ClinicStaffInvite.builder()
                    .uuid(UUID.randomUUID().toString())
                    .clinic(clinic)
                    .email(inviteEmail)
                    .staffName(staffName)
                    .token(token)
                    .status(ClinicStaffInviteStatus.PENDING)
                    .invitedByUserId(inviter.getId())
                    .expiresAt(expiresAt)
                    .build();
        } else {
            invite.setStaffName(staffName);
            invite.setToken(token);
            invite.setExpiresAt(expiresAt);
            invite.setInvitedByUserId(inviter.getId());
        }
        invite = clinicStaffInviteRepository.save(invite);

        String acceptUrl = frontendBaseUrl.replaceAll("/$", "") + "/staff-invite/accept?token=" + invite.getToken();
        log.info("Sending staff invite email to {} for clinic {}", inviteEmail, clinic.getName());
        log.info("Accept URL: {}", acceptUrl);
        zeptoMailService.sendClinicStaffInviteEmail(inviteEmail, staffName, clinic.getName(), acceptUrl,
                clinic.getId());
        return staffInviteModel(invite, true);
    }

    @Override
    @Transactional
    public List<StaffInviteModel> listStaffInvites(String clinicUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireClinicManager(clinic, userDao.userByEmail(email));
        LocalDateTime now = LocalDateTime.now();
        return clinicStaffInviteRepository.findByClinic_IdOrderByCreatedAtDesc(clinic.getId()).stream()
                .map(invite -> {
                    if (invite.getStatus() == ClinicStaffInviteStatus.PENDING
                            && invite.getExpiresAt().isBefore(now)) {
                        invite.setStatus(ClinicStaffInviteStatus.EXPIRED);
                        clinicStaffInviteRepository.save(invite);
                    }
                    return invite;
                })
                .filter(invite -> invite.getStatus() == ClinicStaffInviteStatus.PENDING
                        || invite.getStatus() == ClinicStaffInviteStatus.ACCEPTED)
                .map(invite -> staffInviteModel(invite, true))
                .toList();
    }

    @Override
    public List<StaffMemberModel> listStaff(String clinicUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireClinicManager(clinic, userDao.userByEmail(email));
        return clinicStaffDao.findActiveByClinicId(clinic.getId()).stream()
                .map(this::staffMemberModel)
                .toList();
    }

    @Override
    @Transactional
    public void revokeStaffInvite(String clinicUuid, String inviteUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireClinicManager(clinic, userDao.userByEmail(email));
        ClinicStaffInvite invite = clinicStaffInviteRepository.findByUuid(inviteUuid)
                .orElseThrow(() -> new ResourceNotFoundException("staff invite", "uuid", inviteUuid));
        if (!invite.getClinic().getId().equals(clinic.getId())) {
            throw new CustomException("Invite does not belong to this clinic", HttpStatus.FORBIDDEN);
        }
        if (invite.getStatus() != ClinicStaffInviteStatus.PENDING) {
            throw new CustomException("Only pending invites can be revoked", HttpStatus.BAD_REQUEST);
        }
        invite.setStatus(ClinicStaffInviteStatus.REVOKED);
        clinicStaffInviteRepository.save(invite);
    }

    @Override
    @Transactional
    public void disableStaff(String clinicUuid, String userUuid, String email) {
        User actor = userDao.userByEmail(email);
        Clinic clinic = access(clinicUuid, email);
        requireClinicManager(clinic, actor);
        User staffUser = userDao.userByUuid(userUuid);
        if (staffUser.getId().equals(actor.getId())) {
            throw new CustomException("You cannot disable your own staff account", HttpStatus.BAD_REQUEST);
        }
        ClinicStaff membership = clinicStaffDao.findLatestByClinicAndUser(clinic.getId(), staffUser.getId())
                .filter(row -> Boolean.TRUE.equals(row.getIsActive()))
                .orElseThrow(() -> new CustomException("This person is not active staff at this clinic",
                        HttpStatus.NOT_FOUND));
        if (!isStaffOnly(staffUser)) {
            throw new CustomException("Only dedicated staff accounts can be disabled from here",
                    HttpStatus.BAD_REQUEST);
        }
        membership.setIsActive(false);
        clinicStaffDao.save(membership);
        staffUser.setEnabled(false);
        staffUser.setIsActive(false);
        userDao.saveUser(staffUser);
    }

    @Override
    @Transactional
    public StaffMemberModel updateStaffInventoryAccess(String clinicUuid, String userUuid, boolean canEditInventory,
            String email) {
        Clinic clinic = access(clinicUuid, email);
        requireClinicManager(clinic, userDao.userByEmail(email));
        User staffUser = userDao.userByUuid(userUuid);
        ClinicStaff membership = clinicStaffDao.findLatestByClinicAndUser(clinic.getId(), staffUser.getId())
                .filter(row -> Boolean.TRUE.equals(row.getIsActive()))
                .orElseThrow(() -> new CustomException("This person is not active staff at this clinic",
                        HttpStatus.NOT_FOUND));
        if (!isStaffOnly(staffUser)) {
            throw new CustomException("Only staff accounts can be given inventory edit access", HttpStatus.BAD_REQUEST);
        }
        membership.setCanEditInventory(canEditInventory);
        return staffMemberModel(clinicStaffDao.save(membership));
    }

    @Override
    @Transactional
    public DoctorModel updateDoctorInventoryAccess(String clinicUuid, String doctorUuid, boolean canEditInventory,
            String email) {
        Clinic clinic = access(clinicUuid, email);
        requireClinicManager(clinic, userDao.userByEmail(email));
        ClinicDoctor affiliation = clinicDoctorRepository.findByClinic_IdAndDoctor_Uuid(clinic.getId(), doctorUuid)
                .filter(row -> Boolean.TRUE.equals(row.getIsActive()))
                .orElseThrow(() -> new ResourceNotFoundException("doctor", "uuid", doctorUuid));
        if (isClinicOwnerDoctor(clinic, affiliation)) {
            affiliation.setCanEditInventory(true);
            return doctorModel(clinicDoctorRepository.save(affiliation));
        }
        affiliation.setCanEditInventory(canEditInventory);
        return doctorModel(clinicDoctorRepository.save(affiliation));
    }

    @Override
    @Transactional
    public StaffMemberModel updateStaffMessagingAccess(
            String clinicUuid, String userUuid, boolean canUseMessaging, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireOrganizationClinicOwner(clinic, userDao.userByEmail(email));
        User staffUser = userDao.userByUuid(userUuid);
        ClinicStaff membership = clinicStaffDao.findLatestByClinicAndUser(clinic.getId(), staffUser.getId())
                .filter(ClinicStaff::getIsActive)
                .orElseThrow(() -> new CustomException("This person is not active staff at this clinic",
                        HttpStatus.NOT_FOUND));
        if (!isStaffOnly(staffUser)) {
            throw new CustomException("Only staff accounts can be given messaging access", HttpStatus.BAD_REQUEST);
        }
        membership.setCanUseMessaging(canUseMessaging);
        return staffMemberModel(clinicStaffDao.save(membership));
    }

    @Override
    @Transactional
    public DoctorModel updateDoctorMessagingAccess(
            String clinicUuid, String doctorUuid, boolean canUseMessaging, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireOrganizationClinicOwner(clinic, userDao.userByEmail(email));
        ClinicDoctor affiliation = clinicDoctorRepository.findByClinic_IdAndDoctor_Uuid(clinic.getId(), doctorUuid)
                .filter(row -> Boolean.TRUE.equals(row.getIsActive()))
                .orElseThrow(() -> new ResourceNotFoundException("doctor", "uuid", doctorUuid));
        if (isClinicOwnerDoctor(clinic, affiliation)) {
            affiliation.setCanUseMessaging(true);
        } else {
            affiliation.setCanUseMessaging(canUseMessaging);
        }
        return doctorModel(clinicDoctorRepository.save(affiliation));
    }

    @Override
    public StaffInvitePreview previewStaffInvite(String token) {
        ClinicStaffInvite invite = requireStaffInviteByToken(token);
        boolean expired = invite.getExpiresAt() != null && invite.getExpiresAt().isBefore(LocalDateTime.now());
        boolean accepted = invite.getStatus() == ClinicStaffInviteStatus.ACCEPTED;
        ClinicStaffInviteStatus status = invite.getStatus();
        if (expired && status == ClinicStaffInviteStatus.PENDING) {
            status = ClinicStaffInviteStatus.EXPIRED;
        }
        return new StaffInvitePreview(invite.getClinic().getName(), invite.getStaffName(), invite.getEmail(), expired,
                accepted, status.name());
    }

    @Override
    @Transactional
    public StaffMemberModel completeStaffInvite(String token, StaffInviteCompleteRequest request) {
        ClinicStaffInvite invite = requireStaffInviteByToken(token);
        if (invite.getStatus() != ClinicStaffInviteStatus.PENDING) {
            throw new CustomException("This invite is no longer valid", HttpStatus.BAD_REQUEST);
        }
        if (invite.getExpiresAt().isBefore(LocalDateTime.now())) {
            invite.setStatus(ClinicStaffInviteStatus.EXPIRED);
            clinicStaffInviteRepository.save(invite);
            throw new CustomException("This invite has expired", HttpStatus.BAD_REQUEST);
        }
        Clinic clinic = invite.getClinic();
        requireActivated(clinic);

        User user = userRepository.findByEmailIgnoreCase(invite.getEmail()).orElse(null);
        if (user == null) {
            user = User.builder()
                    .email(invite.getEmail())
                    .password(passwordEncoder.encode(request.password()))
                    .firstName(request.firstName().trim())
                    .lastName(request.lastName() == null ? null : request.lastName().trim())
                    .enabled(true)
                    .build();
            user.setIsActive(true);
            user.addRole(roleDao.roleByName(ERole.ROLE_CLINIC_STAFF));
            user = userDao.saveUser(user);
        } else {
            if (!isStaffOnly(user)) {
                throw new CustomException(
                        "This email already has a KittyP account. Invite a dedicated staff work email.",
                        HttpStatus.CONFLICT);
            }
            if (clinicStaffDao.existsActiveByUserId(user.getId())
                    && !clinicStaffDao.isActiveMember(clinic.getId(), user.getId())) {
                throw new CustomException(
                        "This person is already active staff at a clinic. Disable them there first.",
                        HttpStatus.CONFLICT);
            }
            user.setPassword(passwordEncoder.encode(request.password()));
            user.setFirstName(request.firstName().trim());
            user.setLastName(request.lastName() == null ? null : request.lastName().trim());
            user.setEnabled(true);
            user.setIsActive(true);
            user = userDao.saveUser(user);
        }

        ClinicStaff membership = clinicStaffDao.findLatestByClinicAndUser(clinic.getId(), user.getId()).orElse(null);
        if (membership == null) {
            membership = ClinicStaff.builder()
                    .clinic(clinic)
                    .user(user)
                    .role("staff")
                    .joinedAt(LocalDateTime.now())
                    .build();
            membership.setIsActive(true);
        } else {
            membership.setIsActive(true);
            membership.setRole("staff");
            membership.setJoinedAt(LocalDateTime.now());
        }
        membership = clinicStaffDao.save(membership);

        invite.setStatus(ClinicStaffInviteStatus.ACCEPTED);
        clinicStaffInviteRepository.save(invite);
        return staffMemberModel(membership);
    }

    private ClinicStaffInvite requireStaffInviteByToken(String token) {
        return clinicStaffInviteRepository.findByToken(token)
                .orElseThrow(() -> new ResourceNotFoundException("staff invite", "token", token));
    }

    private StaffInviteModel staffInviteModel(ClinicStaffInvite invite, boolean includeToken) {
        String createdAt = invite.getCreatedAt() != null ? invite.getCreatedAt().toString() : null;
        return new StaffInviteModel(invite.getUuid(), invite.getEmail(), invite.getStaffName(),
                invite.getStatus().name(), invite.getExpiresAt().toString(), invite.getClinic().getUuid(),
                invite.getClinic().getName(), includeToken ? invite.getToken() : null, createdAt);
    }

    private StaffMemberModel staffMemberModel(ClinicStaff membership) {
        User user = membership.getUser();
        boolean enabled = user.isEnabled() && (user.getIsActive() == null || Boolean.TRUE.equals(user.getIsActive()));
        return new StaffMemberModel(user.getUuid(), user.getEmail(), fullName(user), membership.getRole(),
                membership.getJoinedAt() == null ? null : membership.getJoinedAt().toString(), enabled,
                membership.isCanEditInventory(), membership.isCanUseMessaging());
    }

    private static boolean isStaffOnly(User user) {
        if (user.getUserRoles() == null || user.getUserRoles().isEmpty()) {
            return false;
        }
        return user.getUserRoles().stream().allMatch(userRole -> userRole.getRole() != null
                && userRole.getRole().getName() == ERole.ROLE_CLINIC_STAFF);
    }

    private void notifyClinicOfInviteResponse(ClinicDoctorInvite invite, boolean accepted) {
        Clinic clinic = invite.getClinic();
        String action = accepted ? "accepted" : "declined";
        String payload = String.format("%s (%s) %s the invite to join %s.", invite.getDoctorName(), invite.getEmail(),
                action, clinic.getName());

        User notifyUser = clinic.getOwner();
        if (notifyUser != null) {
            Runnable persist = () -> {
                try {
                    notificationLogRepository.save(NotificationLog.builder()
                            .user(notifyUser)
                            .type(NotificationType.CLINIC_DOCTOR_INVITE_RESPONSE)
                            .payload(payload)
                            .sentAt(LocalDateTime.now())
                            .build());
                } catch (Exception e) {
                    log.warn("Failed to log clinic invite response notification: {}", e.getMessage());
                }
            };
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        persist.run();
                    }
                });
            } else {
                persist.run();
            }
        }

        String clinicEmail = clinic.getEmail();
        if ((clinicEmail == null || clinicEmail.isBlank()) && clinic.getOwner() != null) {
            clinicEmail = clinic.getOwner().getEmail();
        }
        zeptoMailService.sendClinicDoctorInviteResponseEmail(clinicEmail, clinic.getName(), invite.getDoctorName(),
                invite.getEmail(), accepted, clinic.getId());
    }

    private static boolean canRemindInvite(ClinicDoctorInvite invite) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime created = invite.getCreatedAt() != null ? invite.getCreatedAt() : now;
        if (ChronoUnit.HOURS.between(created, now) < 24) {
            return false;
        }
        if (invite.getLastRemindedAt() == null) {
            return true;
        }
        return ChronoUnit.HOURS.between(invite.getLastRemindedAt(), now) >= 24;
    }

    private ClinicDoctorInvite requireInviteByToken(String token) {
        return clinicDoctorInviteRepository.findByToken(token)
                .orElseThrow(() -> new ResourceNotFoundException("invite", "token", token));
    }

    private DoctorInviteModel inviteModel(ClinicDoctorInvite invite) {
        return inviteModel(invite, false);
    }

    private DoctorInviteModel inviteModel(ClinicDoctorInvite invite, boolean includeToken) {
        String createdAt = invite.getCreatedAt() != null ? invite.getCreatedAt().toString() : null;
        String lastRemindedAt = invite.getLastRemindedAt() != null ? invite.getLastRemindedAt().toString() : null;
        Boolean canRemind = invite.getStatus() == ClinicDoctorInviteStatus.PENDING && canRemindInvite(invite);
        return new DoctorInviteModel(invite.getUuid(), invite.getEmail(), invite.getDoctorName(),
                invite.getStatus().name(), invite.getExpiresAt().toString(), invite.getClinic().getUuid(),
                invite.getClinic().getName(), includeToken ? invite.getToken() : null, createdAt, lastRemindedAt,
                canRemind);
    }

    @Override
    @Transactional
    public List<PatientModel> patients(String clinicUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        Map<String, PatientModel> activity = patientMap(clinic);
        Map<String, PatientModel> patients = new HashMap<>();
        for (ClinicPetEnrollment enrollment : clinicPetEnrollmentRepository
                .findByClinic_IdAndIsActiveTrue(clinic.getId())) {
            Pet pet = enrollment.getPet();
            if (pet == null || !Boolean.TRUE.equals(pet.getIsActive()) || isLegacyDoctorImport(pet)
                    || enrollment.getClinicOwner() == null) {
                continue;
            }
            PatientModel clinicPet = toClinicPatientModel(pet, enrollment.getClinicOwner());
            PatientModel prior = activity.get(pet.getUuid());
            LocalDateTime last = laterOf(clinicPet.lastVisit(), prior == null ? null : prior.lastVisit());
            patients.put(pet.getUuid(), withLastVisit(clinicPet, last));
        }
        return patients.values().stream()
                .sorted(Comparator.comparing(PatientModel::lastVisit, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    @Override
    public PatientDetailModel patientDetail(String clinicUuid, String petUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        AccessiblePet access = resolveAccessiblePet(clinic, petUuid, email);

        if (access.clinicOwner() != null) {
            return clinicRegisteredPatientDetail(clinic, access.pet(), access.clinicOwner());
        }
        if (access.platformOwner() != null) {
            return platformOwnerPatientDetail(clinic, access.pet(), access.platformOwner());
        }
        throw new CustomException("Pet is not a patient of this clinic.", HttpStatus.NOT_FOUND);
    }

    @Override
    @Transactional
    public PatientDetailModel addPatient(String clinicUuid, AddPatientRequest request, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireOperational(clinic);

        String ownerEmail = ClinicOwnerUserLinkService.normalizeEmail(request.ownerEmail());
        String phoneDigits = ClinicOwnerUserLinkService.normalizePhoneDigits(request.ownerPhone());
        if (phoneDigits != null && !phoneDigits.matches("\\d{10}")) {
            throw new CustomException("Owner phone must be a valid 10-digit number", HttpStatus.BAD_REQUEST);
        }
        rejectUnattachedKittypContact(clinic, ownerEmail, phoneDigits);

        ClinicPetOwner owner = clinicPetOwnerRepository
                .findByClinic_IdAndEmailIgnoreCaseAndIsActiveTrue(clinic.getId(), ownerEmail)
                .orElse(null);
        boolean newClinicClient = owner == null;
        if (owner != null && owner.getLinkedUser() != null) {
            requirePetConsentVerified(clinic, owner, request.petName());
        }

        if (owner == null) {
            owner = ClinicPetOwner.builder()
                    .clinic(clinic)
                    .firstName(request.ownerFirstName().trim())
                    .lastName(request.ownerLastName() == null ? "" : request.ownerLastName().trim())
                    .email(ownerEmail)
                    .phone(phoneDigits)
                    .alternatePhone(blankToNull(request.ownerAlternatePhone()) == null ? null
                            : ClinicOwnerUserLinkService.normalizePhoneDigits(request.ownerAlternatePhone()))
                    .address(request.ownerAddress() == null || request.ownerAddress().isBlank()
                            ? null
                            : request.ownerAddress().trim())
                    .notes(blankToNull(request.ownerNotes()))
                    .build();
        } else {
            owner.setFirstName(request.ownerFirstName().trim());
            if (request.ownerLastName() != null) {
                owner.setLastName(request.ownerLastName().trim());
            }
            if (phoneDigits != null) {
                owner.setPhone(phoneDigits);
            }
            if (request.ownerAlternatePhone() != null && !request.ownerAlternatePhone().isBlank()) {
                owner.setAlternatePhone(ClinicOwnerUserLinkService.normalizePhoneDigits(request.ownerAlternatePhone()));
            }
            if (request.ownerAddress() != null && !request.ownerAddress().isBlank()) {
                owner.setAddress(request.ownerAddress().trim());
            }
            if (request.ownerNotes() != null) {
                owner.setNotes(blankToNull(request.ownerNotes()));
            }
        }
        owner = clinicPetOwnerRepository.save(owner);
        if (owner.getLinkedUser() != null) {
            owner = clinicOwnerUserLinkService.linkOwnerIfUserExists(owner);
        }

        Pet pet = saveClinicPet(clinic, owner, request.petName().trim(), blankToNull(request.petType()),
                blankToNull(request.petBreed()), blankToNull(request.petGender()), request.petDateOfBirth(),
                blankToNull(request.petWeight()), blankToNull(request.petMicrochipNumber()),
                blankToNull(request.petPhotoUrl()), null);
        if (newClinicClient) {
            String inviteToken = clinicPetParentSignupInviteService.createInvite(ownerEmail);
            String signupUrl = UriComponentsBuilder
                    .fromUriString(frontendBaseUrl.replaceAll("/$", "") + "/signup")
                    .queryParam("role", "USER")
                    .queryParam("inviteToken", inviteToken)
                    .build()
                    .encode()
                    .toUriString();
            String ownerName = clinicOwnerName(owner);
            String petName = pet.getName();
            String clinicName = clinic.getName();
            Long clinicId = clinic.getId();
            sendAfterCommit(() -> zeptoMailService.sendClinicPetParentInviteEmail(ownerEmail, ownerName, petName,
                    clinicName, signupUrl, clinicId));
        }
        if (owner.getLinkedUser() != null) {
            clinicOwnerUserLinkService.linkOwnerIfUserExists(owner);
        }

        return clinicRegisteredPatientDetail(clinic, pet, owner);
    }

    @Override
    @Transactional
    public List<ClinicOwnerModel> listOwners(String clinicUuid, String q, String email, boolean emailOrIdOnly,
            boolean appointmentSearch, boolean appointmentLocal) {
        Clinic clinic = access(clinicUuid, email);
        List<ClinicPetOwner> owners;
        if (q == null || q.isBlank()) {
            owners = emailOrIdOnly || appointmentSearch || appointmentLocal
                    ? List.of()
                    : clinicPetOwnerRepository.findByClinic_IdAndIsActiveTrue(clinic.getId());
        } else if (appointmentSearch || appointmentLocal) {
            String query = appointmentSearchQuery(q);
            owners = query.length() < 3
                    ? List.of()
                    : clinicPetOwnerRepository.findAll(ClinicOwnerSpecification.search(
                            clinic.getId(), query, ClinicOwnerSpecification.SearchMode.APPOINTMENT));
        } else if (emailOrIdOnly) {
            owners = clinicPetOwnerRepository.findAll(ClinicOwnerSpecification.search(
                    clinic.getId(), q.trim(), ClinicOwnerSpecification.SearchMode.EMAIL_OR_ID));
        } else {
            owners = clinicPetOwnerRepository.findAll(ClinicOwnerSpecification.search(
                    clinic.getId(), q.trim(), ClinicOwnerSpecification.SearchMode.GENERAL));
        }
        return owners.stream()
                .map(owner -> toOwnerModel(owner, appointmentLocal))
                .filter(o -> appointmentLocal || o.petCount() > 0)
                .sorted(Comparator.comparing(ClinicOwnerModel::lastVisit,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    @Override
    @Transactional
    public PaginationModel<ClinicOwnerModel> pageOwners(String clinicUuid, String q, String email,
            boolean emailOrIdOnly, boolean appointmentSearch, boolean appointmentLocal, Integer pageNumber,
            Integer pageSize) {
        return PaginationSupport.slice(
                listOwners(clinicUuid, q, email, emailOrIdOnly, appointmentSearch, appointmentLocal), pageNumber,
                pageSize);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PlatformUserSearchModel> searchPlatformUsers(String clinicUuid, String q, String email,
            boolean emailOrIdOnly, boolean appointmentSearch) {
        Clinic clinic = access(clinicUuid, email);
        if (q == null || q.isBlank()) {
            return List.of();
        }
        String raw = q.trim();
        // Block broad enumeration (single-letter harvest of the entire user table).
        if (raw.length() < 3) {
            return List.of();
        }
        // Strip LIKE wildcards — never let callers broaden the pattern.
        String query = raw.replace("%", "").replace("_", "").trim();
        if (query.length() < 3) {
            return List.of();
        }
        // Fresh DB read — ROLE_USER only; includes accounts created moments ago.
        LinkedHashMap<String, User> byUuid = new LinkedHashMap<>();
        SearchMode searchMode = appointmentSearch ? SearchMode.APPOINTMENT
                : emailOrIdOnly ? SearchMode.EMAIL_OR_ID : SearchMode.GENERAL;
        List<User> users = searchActivePlatformUsers(query, searchMode);
        for (User u : users) {
            byUuid.put(u.getUuid(), u);
        }
        if (emailOrIdOnly && !appointmentSearch) {
            userRepository.findByUuidIgnoreCase(query).ifPresent(u -> byUuid.putIfAbsent(u.getUuid(), u));
            petsRepository.findByUuidIgnoreCase(query).ifPresent(pet -> userDao
                    .findOptionalByPetUuid(pet.getUuid())
                    .ifPresent(u -> byUuid.putIfAbsent(u.getUuid(), u)));
        }
        return byUuid.values().stream().map(u -> {
            ClinicPetOwner existing = clinicPetOwnerRepository
                    .findByClinic_IdAndLinkedUser_IdAndIsActiveTrue(clinic.getId(), u.getId())
                    .or(() -> {
                        String ownerEmail = ClinicOwnerUserLinkService.normalizeEmail(u.getEmail());
                        if (ownerEmail == null) {
                            return Optional.empty();
                        }
                        return clinicPetOwnerRepository.findByClinic_IdAndEmailIgnoreCaseAndIsActiveTrue(
                                clinic.getId(), ownerEmail);
                    })
                    .orElse(null);
            String name = Stream.of(u.getFirstName(), u.getLastName())
                    .filter(s -> s != null && !s.isBlank())
                    .collect(Collectors.joining(" "));
            if (name.isBlank()) {
                name = u.getEmail();
            }
            return new PlatformUserSearchModel(
                    u.getUuid(),
                    name,
                    u.getEmail(),
                    formatClinicPhone(u.getPhoneNumber()),
                    existing == null ? null : existing.getUuid(),
                    existing != null && (!appointmentSearch || (existing.getLinkedUser() != null
                            && existing.getLinkedUser().getId().equals(u.getId()))),
                    appointmentSearch ? platformAppointmentPets(clinic, u) : List.of());
        }).toList();
    }

    private List<ClinicOwnerPetModel> platformAppointmentPets(Clinic clinic, User owner) {
        return petsRepository.findPlatformPetsOfUser(owner.getUuid()).stream()
                .filter(ClinicServiceImpl::platformPetSelectableForAppointment)
                .filter(pet -> !isLegacyDoctorImport(pet))
                .map(pet -> new ClinicOwnerPetModel(
                        pet.getUuid(),
                        pet.resolveGlobalPetId(),
                        pet.getName(),
                        pet.getType(),
                        pet.getBreed(),
                        pet.getGender(),
                        pet.getDateOfBirth(),
                        pet.getWeight(),
                        pet.getMicrochipNumber(),
                        pet.getProfilePicture(),
                        pet.getPatientNumber(),
                        pet.getRegisteredAt() == null ? null : pet.getRegisteredAt().atStartOfDay(),
                        petAtClinic(clinic, pet)))
                .toList();
    }

    @Override
    @Transactional
    public ClinicOwnerModel ensureOwnerFromUser(String clinicUuid, String userUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireOperational(clinic);
        if (userUuid == null || userUuid.isBlank() || userUuid.length() > 64) {
            throw new CustomException("Invalid user id", HttpStatus.BAD_REQUEST);
        }
        User platformUser = userRepository.findByUuid(userUuid.trim())
                .orElseThrow(() -> new ResourceNotFoundException("user", "uuid", userUuid));
        if (Boolean.FALSE.equals(platformUser.getIsActive()) || !platformUser.isEnabled()) {
            throw new CustomException("User account is not active", HttpStatus.BAD_REQUEST);
        }
        boolean isPetParent = platformUser.getUserRoles() != null && platformUser.getUserRoles().stream()
                .anyMatch(ur -> ur.getRole() != null && ERole.ROLE_USER.equals(ur.getRole().getName()));
        if (!isPetParent) {
            throw new CustomException("Only pet-parent KittyP accounts can be added as clients",
                    HttpStatus.BAD_REQUEST);
        }

        ClinicPetOwner owner = clinicPetOwnerRepository
                .findByClinic_IdAndLinkedUser_IdAndIsActiveTrue(clinic.getId(), platformUser.getId())
                .orElse(null);
        if (owner == null) {
            String ownerEmail = ClinicOwnerUserLinkService.normalizeEmail(platformUser.getEmail());
            if (ownerEmail != null) {
                owner = clinicPetOwnerRepository
                        .findByClinic_IdAndEmailIgnoreCaseAndIsActiveTrue(clinic.getId(), ownerEmail)
                        .orElse(null);
            }
        }
        boolean alreadyLinked = owner != null && owner.getLinkedUser() != null
                && owner.getLinkedUser().getId().equals(platformUser.getId());
        if (!alreadyLinked) {
            requireClientAttachVerified(clinic, platformUser.getUuid());
        }
        if (owner == null) {
            String phone = ClinicOwnerUserLinkService.normalizePhoneDigits(platformUser.getPhoneNumber());
            if (phone == null || !phone.matches("\\d{10}")) {
                phone = KeyConstant.PLACEHOLDER_PHONE;
            }
            owner = ClinicPetOwner.builder()
                    .clinic(clinic)
                    .firstName(platformUser.getFirstName() == null || platformUser.getFirstName().isBlank()
                            ? "Client"
                            : platformUser.getFirstName().trim())
                    .lastName(platformUser.getLastName() == null ? "" : platformUser.getLastName().trim())
                    .email(ClinicOwnerUserLinkService.normalizeEmail(platformUser.getEmail()))
                    .phone(phone)
                    .linkedUser(platformUser)
                    .build();
            owner = clinicPetOwnerRepository.save(owner);
            log.info("Created clinic owner {} linked to user {} (pets not force-attached)", owner.getUuid(),
                    platformUser.getUuid());
        } else if (owner.getLinkedUser() == null) {
            owner.setLinkedUser(platformUser);
            owner = clinicPetOwnerRepository.save(owner);
        }
        owner = clinicOwnerUserLinkService.linkOwnerIfUserExists(owner);
        attachSolePlatformPet(clinic, owner);
        return toOwnerModel(owner);
    }

    @Override
    @Transactional
    public void sendClientAttachOtp(String clinicUuid, String userUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireOperational(clinic);
        User platformUser = requireActivePetParent(userUuid);
        if (isAlreadyLinkedClient(clinic, platformUser)) {
            throw new CustomException("This KittyP user is already a client of this clinic", HttpStatus.CONFLICT);
        }
        String ownerEmail = ClinicOwnerUserLinkService.normalizeEmail(platformUser.getEmail());
        if (ownerEmail == null || ownerEmail.isBlank()) {
            throw new CustomException("User has no email on file for confirmation OTP", HttpStatus.BAD_REQUEST);
        }
        String otpKey = VerificationCodeService.clinicClientAttachOtpKey(clinic.getUuid(), platformUser.getUuid());
        String code = verificationCodeService.generateCode(otpKey);
        String name = Stream.of(platformUser.getFirstName(), platformUser.getLastName())
                .filter(s -> s != null && !s.isBlank())
                .collect(Collectors.joining(" "));
        if (name.isBlank()) {
            name = ownerEmail;
        }
        log.info("Clinic client-attach OTP generated clinic={} user={}", clinic.getUuid(), platformUser.getUuid());
        zeptoMailService.sendClinicClientAttachOtpEmail(ownerEmail, name, clinic.getName(), code, clinic.getId());
    }

    @Override
    @Transactional
    public void verifyClientAttachOtp(String clinicUuid, String userUuid, String code, String email) {
        Clinic clinic = access(clinicUuid, email);
        User platformUser = requireActivePetParent(userUuid);
        String otpKey = VerificationCodeService.clinicClientAttachOtpKey(clinic.getUuid(), platformUser.getUuid());
        boolean ok = verificationCodeService.verifyCode(otpKey, code, true);
        if (!ok) {
            throw new CustomException("Invalid or expired confirmation code", HttpStatus.BAD_REQUEST);
        }
        verificationCodeService.markVerified(
                VerificationCodeService.clinicClientAttachVerifiedKey(clinic.getUuid(), platformUser.getUuid()));
    }

    @Override
    @Transactional
    public ClinicPetListModel admitPlatformPet(String clinicUuid, String petUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireOperational(clinic);
        if (petUuid == null || petUuid.isBlank()) {
            throw new CustomException("Pet id is required", HttpStatus.BAD_REQUEST);
        }
        String key = petUuid.trim();
        Pet pet = petsRepository.findByUuidIgnoreCase(key)
                .orElseThrow(() -> new ResourceNotFoundException("pet", "uuid", key));
        if (!Boolean.TRUE.equals(pet.getIsActive()) || Boolean.TRUE.equals(pet.getHiddenFromParent())) {
            throw new CustomException("Pet is not available to admit", HttpStatus.BAD_REQUEST);
        }
        if (petAtClinic(clinic, pet)) {
            return toAppointmentPetModel(clinic, pet);
        }
        ClinicPetOwner linkedOwner = clinicOwnerForPlatformPet(clinic, pet);
        if (linkedOwner != null && linkedOwner.getLinkedUser() != null
                && clinicPatientCount(clinic, linkedOwner) > 0) {
            requirePetConsentVerified(clinic, linkedOwner, pet.getName());
        }
        parentBookingEnrollmentService.admitPetToClinic(clinic, pet);
        pet = petsRepository.findByUuidIgnoreCase(key).orElse(pet);
        return toAppointmentPetModel(clinic, pet);
    }

    @Override
    public OwnerEmailLookupModel lookupOwnerByEmail(String clinicUuid, String ownerEmail, String email) {
        Clinic clinic = access(clinicUuid, email);
        String normalizedEmail = ClinicOwnerUserLinkService.normalizeEmail(ownerEmail);
        if (normalizedEmail == null || normalizedEmail.isBlank() || !normalizedEmail.contains("@")) {
            return new OwnerEmailLookupModel(false, null, null, null);
        }
        return lookupOwnerContact(clinic, normalizedEmail);
    }

    private OwnerEmailLookupModel lookupOwnerContact(Clinic clinic, String normalizedEmail) {
        ClinicPetOwner clinicOwner = clinicPetOwnerRepository
                .findByClinic_IdAndEmailIgnoreCaseAndIsActiveTrue(clinic.getId(), normalizedEmail)
                .orElse(null);
        User platformUser = userRepository.findByEmailIgnoreCase(normalizedEmail).orElse(null);
        if (platformUser != null && (Boolean.FALSE.equals(platformUser.getIsActive()) || !platformUser.isEnabled())) {
            platformUser = null;
        }
        if (platformUser != null) {
            boolean isPetParent = platformUser.getUserRoles() != null && platformUser.getUserRoles().stream()
                    .anyMatch(ur -> ur.getRole() != null && ERole.ROLE_USER.equals(ur.getRole().getName()));
            if (!isPetParent) {
                platformUser = null;
            }
        }
        if (clinicOwner == null && platformUser == null) {
            return new OwnerEmailLookupModel(false, null, null, null);
        }
        String source;
        if (clinicOwner != null && platformUser != null) {
            source = "BOTH";
        } else if (clinicOwner != null) {
            source = "CLINIC";
        } else {
            source = "PLATFORM";
        }
        ClinicOwnerModel ownerModel = clinicOwner == null ? null : toOwnerModel(clinicOwner);
        PlatformUserSearchModel platformModel = null;
        if (platformUser != null) {
            String name = Stream.of(platformUser.getFirstName(), platformUser.getLastName())
                    .filter(s -> s != null && !s.isBlank())
                    .collect(Collectors.joining(" "));
            if (name.isBlank()) {
                name = platformUser.getEmail();
            }
            platformModel = new PlatformUserSearchModel(
                    platformUser.getUuid(),
                    name,
                    platformUser.getEmail(),
                    formatClinicPhone(platformUser.getPhoneNumber()),
                    clinicOwner == null ? null : clinicOwner.getUuid(),
                    clinicOwner != null,
                    List.of());
        }
        return new OwnerEmailLookupModel(true, source, ownerModel, platformModel);
    }

    @Override
    @Transactional
    public void sendPetConsentOtp(String clinicUuid, String ownerUuid, String petName, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireOperational(clinic);
        ClinicPetOwner owner = clinicPetOwnerRepository.findByUuidAndClinic_IdAndIsActiveTrue(ownerUuid, clinic.getId())
                .orElseThrow(() -> new ResourceNotFoundException("owner", "uuid", ownerUuid));
        String ownerEmail = ClinicOwnerUserLinkService.normalizeEmail(owner.getEmail());
        if (ownerEmail == null || ownerEmail.isBlank()) {
            throw new CustomException("Owner has no email on file for consent OTP", HttpStatus.BAD_REQUEST);
        }
        String name = petName == null ? "" : petName.trim();
        if (name.isBlank()) {
            throw new CustomException("Pet name is required for consent", HttpStatus.BAD_REQUEST);
        }
        String otpKey = VerificationCodeService.clinicPetConsentOtpKey(clinic.getUuid(), ownerEmail, name);
        String code = verificationCodeService.generateCode(otpKey);
        log.info("Clinic pet-consent OTP generated clinic={} ownerEmail={} pet={}", clinic.getUuid(), ownerEmail, name);
        zeptoMailService.sendClinicPetConsentOtpEmail(ownerEmail, clinicOwnerName(owner), clinic.getName(), name, code,
                clinic.getId());
    }

    @Override
    @Transactional
    public void verifyPetConsentOtp(String clinicUuid, String ownerUuid, String petName, String code, String email) {
        Clinic clinic = access(clinicUuid, email);
        ClinicPetOwner owner = clinicPetOwnerRepository.findByUuidAndClinic_IdAndIsActiveTrue(ownerUuid, clinic.getId())
                .orElseThrow(() -> new ResourceNotFoundException("owner", "uuid", ownerUuid));
        String ownerEmail = ClinicOwnerUserLinkService.normalizeEmail(owner.getEmail());
        if (ownerEmail == null || ownerEmail.isBlank()) {
            throw new CustomException("Owner has no email on file for consent OTP", HttpStatus.BAD_REQUEST);
        }
        String name = petName == null ? "" : petName.trim();
        if (name.isBlank()) {
            throw new CustomException("Pet name is required for consent", HttpStatus.BAD_REQUEST);
        }
        String otpKey = VerificationCodeService.clinicPetConsentOtpKey(clinic.getUuid(), ownerEmail, name);
        boolean ok = verificationCodeService.verifyCode(otpKey, code, true);
        if (!ok) {
            throw new CustomException("Invalid or expired consent code", HttpStatus.BAD_REQUEST);
        }
        verificationCodeService.markVerified(
                VerificationCodeService.clinicPetConsentVerifiedKey(clinic.getUuid(), ownerEmail, name));
    }

    /**
     * Staff adding a pet to an existing owner (schedule / CRM) requires one-pet
     * email consent.
     * Walk-in does not use this path for OTP.
     */
    void requirePetConsentVerified(Clinic clinic, ClinicPetOwner owner, String petName) {
        String ownerEmail = ClinicOwnerUserLinkService.normalizeEmail(owner.getEmail());
        String name = petName == null ? "" : petName.trim();
        String verifiedKey = VerificationCodeService.clinicPetConsentVerifiedKey(clinic.getUuid(), ownerEmail, name);
        if (!verificationCodeService.isVerified(verifiedKey)) {
            throw new CustomException(
                    "Owner consent required: send and verify the email OTP before adding this pet",
                    HttpStatus.BAD_REQUEST);
        }
        verificationCodeService.clearVerified(verifiedKey);
    }

    @Override
    public void requirePetConsentForEmail(String clinicUuid, String ownerEmail, String petName) {
        String verifiedKey = VerificationCodeService.clinicPetConsentVerifiedKey(clinicUuid, ownerEmail, petName);
        if (!verificationCodeService.isVerified(verifiedKey)) {
            throw new CustomException(
                    "Owner consent required: send and verify the email OTP before adding this pet",
                    HttpStatus.BAD_REQUEST);
        }
        verificationCodeService.clearVerified(verifiedKey);
    }

    @Override
    @Transactional
    public ClinicOwnerModel createOwner(String clinicUuid, CreateOwnerRequest request, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireOperational(clinic);

        String ownerEmail = ClinicOwnerUserLinkService.normalizeEmail(request.email());
        String phoneDigits = ClinicOwnerUserLinkService.normalizePhoneDigits(request.phone());
        if (phoneDigits == null || !phoneDigits.matches("\\d{10}")) {
            throw new CustomException("Owner phone must be a valid 10-digit number", HttpStatus.BAD_REQUEST);
        }
        rejectUnattachedKittypContact(clinic, ownerEmail, phoneDigits);
        if (clinicPetOwnerRepository.findByClinic_IdAndEmailIgnoreCaseAndIsActiveTrue(clinic.getId(), ownerEmail)
                .isPresent()) {
            throw new CustomException("An owner with this email already exists at this clinic", HttpStatus.CONFLICT);
        }

        ClinicPetOwner owner = ClinicPetOwner.builder()
                .clinic(clinic)
                .firstName(request.firstName().trim())
                .lastName(request.lastName() == null ? "" : request.lastName().trim())
                .email(ownerEmail)
                .phone(phoneDigits)
                .phoneCountryCode("+91")
                .whatsappCountryCode(blankToNull(request.whatsappCountryCode()))
                .whatsappNumber(blankToNull(request.whatsappNumber()) == null ? null
                        : validateOwnerWhatsapp(request.whatsappNumber()))
                .alternatePhone(blankToNull(request.alternatePhone()) == null ? null
                        : ClinicOwnerUserLinkService.normalizePhoneDigits(request.alternatePhone()))
                .address(blankToNull(request.address()))
                .notes(blankToNull(request.notes()))
                .build();
        owner = clinicPetOwnerRepository.save(owner);
        return toOwnerModel(owner);
    }

    @Override
    @Transactional
    public ClinicOwnerModel updateOwner(String clinicUuid, String ownerUuid,
            com.kittyp.clinic.dto.ClinicDtos.UpdateOwnerRequest request, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireOperational(clinic);

        ClinicPetOwner owner = clinicPetOwnerRepository.findByUuidAndClinic_IdAndIsActiveTrue(ownerUuid, clinic.getId())
                .orElseThrow(() -> new ResourceNotFoundException("owner", "uuid", ownerUuid));

        if (owner.getLinkedUser() != null) {
            throw new CustomException("Client is on kittyp platform and cannot be edited by the clinic.",
                    HttpStatus.FORBIDDEN);
        }

        String ownerEmail = ClinicOwnerUserLinkService.normalizeEmail(request.email());
        String phoneDigits = blankToNull(request.phone()) == null ? null
                : ClinicOwnerUserLinkService.normalizePhoneDigits(request.phone());
        if (phoneDigits != null && !phoneDigits.matches("\\d{10}")) {
            throw new CustomException("Owner phone must be a valid 10-digit number", HttpStatus.BAD_REQUEST);
        }

        final Long ownerId = owner.getId();
        if (!ownerEmail.equalsIgnoreCase(owner.getEmail())) {
            rejectUnattachedKittypContact(clinic, ownerEmail, phoneDigits);
            if (clinicPetOwnerRepository.findByClinic_IdAndEmailIgnoreCaseAndIsActiveTrue(clinic.getId(), ownerEmail)
                    .filter(existing -> !existing.getId().equals(ownerId))
                    .isPresent()) {
                throw new CustomException("Another client with this email already exists at this clinic",
                        HttpStatus.CONFLICT);
            }
        } else if (!java.util.Objects.equals(phoneDigits, owner.getPhone())) {
            rejectUnattachedKittypContact(clinic, ownerEmail, phoneDigits);
        }

        owner.setFirstName(request.firstName().trim());
        owner.setLastName(request.lastName() == null ? "" : request.lastName().trim());
        owner.setEmail(ownerEmail);
        owner.setPhone(phoneDigits);
        owner.setWhatsappCountryCode(blankToNull(request.whatsappCountryCode()));
        owner.setWhatsappNumber(blankToNull(request.whatsappNumber()) == null ? null
                : validateOwnerWhatsapp(request.whatsappNumber()));
        owner.setAlternatePhone(blankToNull(request.alternatePhone()) == null ? null
                : ClinicOwnerUserLinkService.normalizePhoneDigits(request.alternatePhone()));
        owner.setAddress(blankToNull(request.address()));
        owner.setNotes(blankToNull(request.notes()));

        owner = clinicPetOwnerRepository.save(owner);
        return toOwnerModel(owner);
    }

    @Override
    @Transactional
    public ClinicOwnerProfileModel ownerProfile(String clinicUuid, String ownerUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        ClinicPetOwner owner = clinicPetOwnerRepository.findByUuidAndClinic_IdAndIsActiveTrue(ownerUuid, clinic.getId())
                .orElseThrow(() -> new ResourceNotFoundException("owner", "uuid", ownerUuid));
        attachSolePlatformPet(clinic, owner);
        ClinicOwnerModel model = toOwnerModel(owner);
        long invoiceCount = 0;
        String billingStatus = "NONE";
        if (owner.getLinkedUser() != null) {
            invoiceCount = consultationInvoiceRepository.countByOwner_IdAndClinic_Id(owner.getLinkedUser().getId(),
                    clinic.getId());
            billingStatus = invoiceCount > 0 ? "HAS_INVOICES" : "LINKED_NO_INVOICES";
        } else {
            billingStatus = "UNLINKED";
        }
        return new ClinicOwnerProfileModel(model, billingStatus, invoiceCount);
    }

    @Override
    @Transactional
    public ClinicPetListModel addPetToOwner(String clinicUuid, String ownerUuid, AddOwnerPetRequest request,
            String email) {
        Clinic clinic = access(clinicUuid, email);
        requireOperational(clinic);

        ClinicPetOwner owner = clinicPetOwnerRepository.findByUuidAndClinic_IdAndIsActiveTrue(ownerUuid, clinic.getId())
                .orElseThrow(() -> new ResourceNotFoundException("owner", "uuid", ownerUuid));

        if (owner.getLinkedUser() != null) {
            requirePetConsentVerified(clinic, owner, request.name());
        }

        Pet pet = saveClinicPet(clinic, owner, request.name().trim(), blankToNull(request.species()),
                blankToNull(request.breed()), blankToNull(request.gender()), request.dateOfBirth(),
                blankToNull(request.weight()), blankToNull(request.microchipNumber()), blankToNull(request.photoUrl()),
                blankToNull(request.patientNumber()));
        if (owner.getLinkedUser() != null) {
            clinicOwnerUserLinkService.linkOwnerIfUserExists(owner);
        }
        return toPetListModel(pet, owner);
    }

    @Override
    @Transactional
    public List<ClinicPetListModel> listPets(String clinicUuid, String q, String email, boolean emailOrIdOnly,
            boolean appointmentSearch, boolean appointmentLocal) {
        Clinic clinic = access(clinicUuid, email);
        List<ClinicPetEnrollment> enrollments = clinicPetEnrollmentRepository
                .findByClinic_IdAndIsActiveTrue(clinic.getId());
        Map<String, ClinicPetOwner> ownersByPetUuid = new HashMap<>();
        List<Pet> pets = new ArrayList<>();
        for (ClinicPetEnrollment enrollment : enrollments) {
            Pet pet = enrollment.getPet();
            if (pet == null || !Boolean.TRUE.equals(pet.getIsActive()) || isLegacyDoctorImport(pet)
                    || (appointmentLocal && (enrollment.getClinicOwner() == null
                            || !Boolean.TRUE.equals(enrollment.getClinicOwner().getIsActive())))) {
                continue;
            }
            ownersByPetUuid.put(pet.getUuid(), enrollment.getClinicOwner());
            pets.add(pet);
        }
        if (q == null || q.isBlank()) {
            if (emailOrIdOnly || appointmentSearch || appointmentLocal) {
                return List.of();
            }
        } else if (emailOrIdOnly) {
            List<Pet> matches = petsMatchingEmailOrId(clinic, q.trim());
            return matches.stream()
                    .filter(p -> !isLegacyDoctorImport(p))
                    .map(p -> toPetListModel(p, ownersByPetUuid.getOrDefault(p.getUuid(),
                            clinicPetEnrollmentRepository.findByClinic_IdAndPet_UuidAndIsActiveTrue(
                                    clinic.getId(), p.getUuid()).map(ClinicPetEnrollment::getClinicOwner)
                                    .orElse(null))))
                    .sorted(Comparator.comparing(ClinicPetListModel::lastVisit,
                            Comparator.nullsLast(Comparator.reverseOrder())))
                    .toList();
        } else if (appointmentSearch || appointmentLocal) {
            String query = appointmentSearchQuery(q).toLowerCase(Locale.ROOT);
            if (query.length() < 3) {
                return List.of();
            }
            pets = pets.stream().filter(p -> petMatchesAppointmentSearch(
                    p, ownersByPetUuid.get(p.getUuid()), query)).toList();
        } else {
            String query = q.trim().toLowerCase(Locale.ROOT);
            pets = pets.stream().filter(p -> petMatchesClinicSearch(
                    p, ownersByPetUuid.get(p.getUuid()), query)).toList();
        }
        return pets.stream()
                .map(p -> toPetListModel(p, ownersByPetUuid.get(p.getUuid())))
                .sorted(Comparator.comparing(ClinicPetListModel::lastVisit,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    private static boolean petMatchesClinicSearch(Pet pet, ClinicPetOwner owner, String query) {
        return containsIgnoreCase(pet.getName(), query)
                || containsIgnoreCase(pet.getBreed(), query)
                || containsIgnoreCase(pet.getType(), query)
                || containsIgnoreCase(pet.getMicrochipNumber(), query)
                || containsIgnoreCase(pet.getUuid(), query)
                || (owner != null && (containsIgnoreCase(owner.getEmail(), query)
                        || containsIgnoreCase(owner.getFirstName(), query)
                        || containsIgnoreCase(owner.getLastName(), query)
                        || containsIgnoreCase(owner.getPhone(), query)
                        || containsIgnoreCase(owner.getAlternatePhone(), query)));
    }

    private boolean petMatchesAppointmentSearch(Pet pet, ClinicPetOwner owner, String query) {
        if (containsIgnoreCase(pet.getName(), query)
                || containsIgnoreCase(pet.getUuid(), query)
                || containsIgnoreCase(pet.getPatientNumber(), query)
                || containsIgnoreCase(pet.getParentUserUuid(), query)
                || appointmentOwnerMatches(owner, query)) {
            return true;
        }
        return owner != null && owner.getLinkedUser() != null
                && (containsIgnoreCase(owner.getLinkedUser().getFirstName(), query)
                        || containsIgnoreCase(owner.getLinkedUser().getLastName(), query)
                        || containsIgnoreCase(fullName(owner.getLinkedUser()), query)
                        || containsIgnoreCase(owner.getLinkedUser().getUuid(), query));
    }

    private boolean appointmentOwnerMatches(ClinicPetOwner owner, String query) {
        return owner != null
                && (containsIgnoreCase(owner.getUuid(), query)
                        || containsIgnoreCase(owner.getEmail(), query)
                        || containsIgnoreCase(owner.getFirstName(), query)
                        || containsIgnoreCase(owner.getLastName(), query)
                        || containsIgnoreCase(clinicOwnerName(owner), query));
    }

    private static boolean containsIgnoreCase(String value, String query) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(query);
    }

    private static String appointmentSearchQuery(String q) {
        return q == null ? "" : q.replace("%", "").replace("_", "").trim();
    }

    @Override
    @Transactional
    public PaginationModel<ClinicPetListModel> pagePets(String clinicUuid, String q, String email,
            boolean emailOrIdOnly, boolean appointmentSearch, boolean appointmentLocal, Integer pageNumber,
            Integer pageSize) {
        return PaginationSupport.slice(
                listPets(clinicUuid, q, email, emailOrIdOnly, appointmentSearch, appointmentLocal), pageNumber,
                pageSize);
    }

    private static boolean isLegacyDoctorImport(Pet pet) {
        String pn = pet.getPatientNumber();
        return pn != null && pn.startsWith("doc:");
    }

    /**
     * Add-appointment search: public pet ID (e.g. 6UP32B), owner email, or owner
     * UUID.
     * Includes pets whose home clinic is elsewhere but who are enrolled here or on
     * the
     * doctor's personal roster.
     */
    private List<Pet> petsMatchingEmailOrId(Clinic clinic, String q) {
        String query = q.replace("%", "").replace("_", "").trim();
        if (query.length() < 3) {
            return List.of();
        }
        String needle = query.toLowerCase(Locale.ROOT);
        LinkedHashMap<String, Pet> found = new LinkedHashMap<>();

        petsRepository.findByUuidIgnoreCase(query).ifPresent(pet -> {
            if (petVisibleForAppointmentSearch(clinic, pet)) {
                found.put(pet.getUuid(), pet);
            }
        });
        for (Pet pet : petsRepository.searchByClinicEmailOrId(clinic.getId(), query)) {
            if (petAtClinic(clinic, pet)) {
                found.putIfAbsent(pet.getUuid(), pet);
            }
        }
        for (ClinicPetEnrollment enrollment : clinicPetEnrollmentRepository
                .findByClinic_IdAndIsActiveTrue(clinic.getId())) {
            Pet pet = enrollment.getPet();
            if (pet != null && appointmentIdMatches(needle, pet, enrollment.getClinicOwner())) {
                found.putIfAbsent(pet.getUuid(), pet);
            }
        }
        for (User platformUser : searchActivePlatformUsers(query, SearchMode.EMAIL_OR_ID)) {
            String ownerEmail = ClinicOwnerUserLinkService.normalizeEmail(platformUser.getEmail());
            if (!containsIgnoreCase(ownerEmail, needle) && !containsIgnoreCase(platformUser.getUuid(), needle)) {
                continue;
            }
            for (Pet pet : platformPetsOf(platformUser)) {
                if (platformPetSelectableForAppointment(pet) && petAtClinic(clinic, pet)) {
                    found.putIfAbsent(pet.getUuid(), pet);
                }
            }
        }
        return new ArrayList<>(found.values());
    }

    private List<User> searchActivePlatformUsers(String query, SearchMode mode) {
        return userRepository.findAll(PlatformUserSearchSpecification.search(query, mode),
                PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt"))).getContent();
    }

    private List<Pet> platformPetsOf(User platformUser) {
        if (platformUser == null) {
            return List.of();
        }
        LinkedHashMap<String, Pet> byUuid = new LinkedHashMap<>();
        for (Pet pet : petsRepository.findByParentUserUuid(platformUser.getUuid())) {
            if (pet != null && pet.getUuid() != null) {
                byUuid.put(pet.getUuid(), pet);
            }
        }
        if (platformUser.getPets() != null) {
            for (Pet pet : platformUser.getPets()) {
                if (pet != null && pet.getUuid() != null) {
                    byUuid.putIfAbsent(pet.getUuid(), pet);
                }
            }
        }
        return new ArrayList<>(byUuid.values());
    }

    private static boolean platformPetSelectableForAppointment(Pet pet) {
        return pet != null
                && Boolean.TRUE.equals(pet.getIsActive())
                && !Boolean.TRUE.equals(pet.getHiddenFromParent());
    }

    private boolean petVisibleForAppointmentSearch(Clinic clinic, Pet pet) {
        if (pet == null || !Boolean.TRUE.equals(pet.getIsActive())) {
            return false;
        }
        return petAtClinic(clinic, pet);
    }

    private static boolean appointmentIdMatches(String needle, Pet pet, ClinicPetOwner owner) {
        if (containsIgnoreCase(pet.getUuid(), needle)
                || containsIgnoreCase(pet.getPatientNumber(), needle)
                || containsIgnoreCase(pet.getParentUserUuid(), needle)) {
            return true;
        }
        if (owner == null) {
            return false;
        }
        return containsIgnoreCase(owner.getUuid(), needle) || containsIgnoreCase(owner.getEmail(), needle);
    }

    private ClinicPetListModel toAppointmentPetModel(Clinic clinic, Pet pet) {
        Optional<ClinicPetEnrollment> enrollment = clinicPetEnrollmentRepository
                .findByClinic_IdAndPet_UuidAndIsActiveTrue(clinic.getId(), pet.getUuid());
        if (enrollment.isPresent() && enrollment.get().getClinicOwner() != null) {
            return toPetListModel(pet, enrollment.get().getClinicOwner());
        }
        throw new CustomException("Pet is not a patient of this clinic.", HttpStatus.NOT_FOUND);
    }

    /** Strip internal import tags from notes shown to clinic staff. */
    private static String sanitizeOwnerNotes(String notes) {
        if (notes == null || notes.isBlank()) {
            return null;
        }
        String cleaned = notes.lines()
                .map(String::trim)
                .filter(line -> !line.isEmpty())
                .filter(line -> !line.startsWith("doctor:"))
                .filter(line -> !line.startsWith("Imported with doctor"))
                .filter(line -> !line.equalsIgnoreCase("Doctor as pet owner"))
                .collect(Collectors.joining("\n"))
                .trim();
        return cleaned.isEmpty() ? null : cleaned;
    }

    @Override
    public ClinicPetMedicalProfileModel petMedicalProfile(String clinicUuid, String petUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        AccessiblePet access = resolveAccessiblePet(clinic, petUuid, email);
        Pet pet = access.pet();

        ClinicPetListModel petModel;
        OwnerSummaryModel ownerSummary;
        User invoiceOwner = null;
        if (access.clinicOwner() != null) {
            ClinicPetOwner owner = access.clinicOwner();
            petModel = toPetListModel(pet, owner);
            ownerSummary = ownerSummary(owner);
            invoiceOwner = owner.getLinkedUser();
        } else if (access.platformOwner() != null) {
            User owner = access.platformOwner();
            petModel = toPetListModel(pet, owner);
            ownerSummary = platformOwnerSummary(owner);
            invoiceOwner = owner;
        } else {
            throw new CustomException("Pet is not a patient of this clinic.", HttpStatus.NOT_FOUND);
        }

        String medicalPetKey = pet.getUuid();
        List<HealthEventModel> timeline = healthEventsFor(clinic.getId(), medicalPetKey);
        List<VaccineScheduleModel> vaccines = petVaccineScheduleDao.findByPetUuid(medicalPetKey).stream()
                .map(this::vaccineModel).toList();

        List<BookingModel> appointments = bookingDao.findByClinic(clinic.getId()).stream()
                .filter(b -> b.getPet() != null && medicalPetKey.equals(b.getPet().getUuid()))
                .sorted(Comparator.comparing(Booking::getSlotStart, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(this::bookingModel)
                .toList();

        List<InvoiceSummaryModel> invoices = invoicesForMedicalProfile(clinic.getId(), medicalPetKey,
                invoiceOwner == null ? null : invoiceOwner.getId());
        List<ClinicalRecordModel> labReports = timeline.stream()
                .filter(ev -> HealthEventType.LAB_REPORT.name().equals(ev.type()))
                .map(this::clinicalRecord)
                .toList();
        List<ClinicalRecordModel> surgeries = timeline.stream()
                .filter(ev -> HealthEventType.SURGERY.name().equals(ev.type()))
                .map(this::clinicalRecord)
                .toList();

        return new ClinicPetMedicalProfileModel(petModel, ownerSummary, timeline, appointments, vaccines,
                List.of(), labReports, surgeries, invoices);
    }

    @Override
    @Transactional
    public ClinicPetListModel updatePet(String clinicUuid, String petUuid, AddOwnerPetRequest request, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireOperational(clinic);
        AccessiblePet access = resolveAccessiblePet(clinic, petUuid, email);
        Pet pet = access.pet();

        pet.setName(request.name().trim());
        pet.setType(blankToNull(request.species()));
        pet.setBreed(blankToNull(request.breed()));
        pet.setGender(blankToNull(request.gender()));
        pet.setDateOfBirth(request.dateOfBirth());
        pet.setWeight(blankToNull(request.weight()));
        User viewer = userDao.userByEmail(email);
        if (hasClinicInviteRole(viewer) || hasClinicStaffRole(viewer)) {
            pet.setMicrochipNumber(blankToNull(request.microchipNumber()));
        }
        pet.setProfilePicture(SafePhotoUrl.requireHttps(blankToNull(request.photoUrl())));

        Pet saved = petsRepository.save(pet);
        if (access.clinicOwner() != null) {
            return toPetListModel(saved, access.clinicOwner());
        }
        if (access.platformOwner() != null) {
            return toPetListModel(saved, access.platformOwner());
        }
        throw new CustomException("Pet is not a patient of this clinic.", HttpStatus.NOT_FOUND);
    }

    @Override
    @Transactional
    public void hidePet(String clinicUuid, String petUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireOperational(clinic);
        AccessiblePet access = resolveAccessiblePet(clinic, petUuid, email);
        Pet pet = access.pet();

        clinicPetEnrollmentRepository.findByClinic_IdAndPet_UuidAndIsActiveTrue(clinic.getId(), pet.getUuid())
                .ifPresent(enr -> {
                    enr.setIsActive(false);
                    clinicPetEnrollmentRepository.save(enr);
                });
        User viewer = userDao.userByEmail(email);
        DoctorProfile doctor = doctorProfileDao.findByUserId(viewer.getId());
        if (doctor != null && clinic.getOwner() != null && clinic.getOwner().getId().equals(viewer.getId())) {
            doctorPatientEnrollmentRepository.findByDoctor_IdAndPet_UuidAndIsActiveTrue(doctor.getId(), pet.getUuid())
                    .ifPresent(enr -> {
                        enr.setIsActive(false);
                        doctorPatientEnrollmentRepository.save(enr);
                    });
        }
        log.info("Removed pet {} membership at clinic {} (other clinic relationships unchanged)", petUuid, clinicUuid);
    }

    @Override
    @Transactional
    public void hideOwner(String clinicUuid, String ownerUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireOperational(clinic);
        ClinicPetOwner owner = clinicPetOwnerRepository.findByUuidAndClinic_IdAndIsActiveTrue(ownerUuid, clinic.getId())
                .orElseThrow(() -> new ResourceNotFoundException("owner", "uuid", ownerUuid));
        owner.setIsActive(false);
        clinicPetOwnerRepository.save(owner);
        for (ClinicPetEnrollment enrollment : clinicPetEnrollmentRepository
                .findByClinic_IdAndIsActiveTrue(clinic.getId())) {
            if (enrollment.getClinicOwner().getId().equals(owner.getId())) {
                enrollment.setIsActive(false);
                clinicPetEnrollmentRepository.save(enrollment);
            }
        }
        log.info("Soft-hid clinic owner {} and their clinic relationships at {}", ownerUuid, clinicUuid);
    }

    private InvoiceSummaryModel invoiceSummary(ConsultationInvoice inv) {
        User doc = inv.getDoctor();
        String doctorName = doc == null ? null
                : ((doc.getFirstName() == null ? "" : doc.getFirstName()) + " "
                        + (doc.getLastName() == null ? "" : doc.getLastName())).trim();
        return new InvoiceSummaryModel(inv.getUuid(), inv.getStatus() == null ? null : inv.getStatus().name(),
                inv.getAmount() == null ? null : inv.getAmount().toPlainString(), inv.getCurrency(), inv.getPetUuid(),
                inv.getCreatedAt(), inv.getInvoiceNumber(), inv.getPaymentStatus(), inv.getPaymentMode(),
                inv.getPaidAmount() == null ? null : inv.getPaidAmount().toPlainString(),
                inv.getBalance() == null ? null : inv.getBalance().toPlainString(),
                inv.getReason(), inv.getDiagnosis(),
                doctorName == null || doctorName.isBlank() ? null : doctorName,
                inv.getConsultationDate(), inv.getVisitUuid());
    }

    List<InvoiceSummaryModel> invoicesForMedicalProfile(Long clinicId, String petUuid, Long ownerUserId) {
        LinkedHashMap<String, InvoiceSummaryModel> byUuid = new LinkedHashMap<>();
        for (ConsultationInvoice inv : consultationInvoiceRepository.findAllByPetUuidOrderByCreatedAtDesc(petUuid)) {
            if (inv.getClinic() != null && clinicId.equals(inv.getClinic().getId())) {
                byUuid.put(inv.getUuid(), invoiceSummary(inv));
            }
        }
        if (ownerUserId != null) {
            for (ConsultationInvoice inv : consultationInvoiceRepository
                    .findAllByOwner_IdAndClinic_IdOrderByCreatedAtDesc(ownerUserId, clinicId)) {
                if (inv.getPetUuid() == null || petUuid.equals(inv.getPetUuid())) {
                    byUuid.putIfAbsent(inv.getUuid(), invoiceSummary(inv));
                }
            }
        }
        return new ArrayList<>(byUuid.values());
    }

    private ClinicalRecordModel clinicalRecord(HealthEventModel event) {
        return new ClinicalRecordModel(event.uuid(), event.title(), event.description(), event.date(),
                event.visitUuid(), event.attachments());
    }

    private String validateVisitLink(Clinic clinic, Pet pet, String visitUuid, HealthEventType type) {
        String trimmed = visitUuid == null || visitUuid.isBlank() ? null : visitUuid.trim();
        if (type == HealthEventType.LAB_REPORT && trimmed == null) {
            List<Visit> visits = visitDao.findByPetAndClinic(pet.getUuid(), clinic.getId());
            if (!visits.isEmpty()) {
                throw new CustomException("Select the visit this lab report belongs to.", HttpStatus.BAD_REQUEST);
            }
        }
        if (trimmed == null) {
            return null;
        }
        Visit visit = visitDao.findByUuidAndClinicId(trimmed, clinic.getId())
                .orElseThrow(() -> new CustomException("Visit not found at this clinic.", HttpStatus.NOT_FOUND));
        if (visit.getPet() == null || !pet.getUuid().equals(visit.getPet().getUuid())) {
            throw new CustomException("Visit does not belong to this pet.", HttpStatus.BAD_REQUEST);
        }
        return trimmed;
    }

    private Pet saveClinicPet(Clinic clinic, ClinicPetOwner owner, String name, String species, String breed,
            String gender, LocalDate dob, String weight, String microchip, String photoUrl, String patientNumber) {
        Pet pet = Pet.builder()
                .name(name)
                .type(species)
                .breed(breed)
                .gender(gender)
                .dateOfBirth(dob)
                .weight(weight)
                .microchipNumber(microchip)
                .profilePicture(photoUrl)
                .patientNumber(patientNumber)
                .registeredAt(LocalDate.now())
                .isNeutered(false)
                .build();
        pet = petsRepository.save(pet);
        ClinicPetEnrollment enrollment = ClinicPetEnrollment.builder()
                .clinic(clinic)
                .pet(pet)
                .clinicOwner(owner)
                .build();
        enrollment.setIsActive(true);
        clinicPetEnrollmentRepository.save(enrollment);
        return pet;
    }

    private ClinicOwnerModel toOwnerModel(ClinicPetOwner owner) {
        return toOwnerModel(owner, false);
    }

    private ClinicOwnerModel toOwnerModel(ClinicPetOwner owner, boolean enrolledOnly) {
        List<Pet> pets = new ArrayList<>();
        Set<String> seenPetUuids = new HashSet<>();
        for (ClinicPetEnrollment enrollment : clinicPetEnrollmentRepository
                .findByClinic_IdAndIsActiveTrue(owner.getClinic().getId())) {
            Pet pet = enrollment.getPet();
            if (enrollment.getClinicOwner() != null && enrollment.getClinicOwner().getId().equals(owner.getId())
                    && pet != null && Boolean.TRUE.equals(pet.getIsActive())
                    && (!enrolledOnly || !isLegacyDoctorImport(pet))
                    && seenPetUuids.add(pet.getUuid())) {
                pets.add(pet);
            }
        }
        if (!enrolledOnly && owner.getLinkedUser() != null) {
            for (Pet pet : platformPetsOf(owner.getLinkedUser())) {
                if (!seenPetUuids.contains(pet.getUuid()) && platformPetSelectableForAppointment(pet)) {
                    pets.add(pet);
                    seenPetUuids.add(pet.getUuid());
                }
            }
        }
        LocalDateTime lastVisit = pets.stream()
                .map(Pet::getRegisteredAt)
                .filter(d -> d != null)
                .max(LocalDate::compareTo)
                .map(LocalDate::atStartOfDay)
                .orElse(null);
        boolean linked = owner.getLinkedUser() != null;
        String linkedUuid = linked ? owner.getLinkedUser().getUuid() : null;
        Clinic clinic = owner.getClinic();
        List<ClinicOwnerPetModel> petModels = pets.stream()
                .sorted(Comparator.comparing(Pet::getName, Comparator.nullsLast(String::compareToIgnoreCase)))
                .map(p -> new ClinicOwnerPetModel(p.getUuid(), p.resolveGlobalPetId(), p.getName(), p.getType(),
                        p.getBreed(), p.getGender(), p.getDateOfBirth(), p.getWeight(), p.getMicrochipNumber(),
                        p.getProfilePicture(), p.getPatientNumber(),
                        p.getRegisteredAt() == null ? null : p.getRegisteredAt().atStartOfDay(),
                        petAtClinic(clinic, p)))
                .toList();
        int patientCount = (int) petModels.stream().filter(ClinicOwnerPetModel::clinicPatient).count();
        return new ClinicOwnerModel(owner.getUuid(), clinicOwnerName(owner), owner.getFirstName(), owner.getLastName(),
                owner.getEmail(), formatClinicPhone(preferredOwnerPhone(owner)),
                formatClinicPhone(owner.getAlternatePhone()),
                owner.getAddress(), sanitizeOwnerNotes(owner.getNotes()), linked,
                linked ? owner.getLinkedUser().getPhoneCountryCode() : owner.getPhoneCountryCode(),
                linked ? owner.getLinkedUser().getWhatsappNumber() : owner.getWhatsappNumber(),
                linked ? owner.getLinkedUser().getWhatsappCountryCode() : owner.getWhatsappCountryCode(),
                linkedUuid, patientCount, lastVisit,
                petModels);
    }

    private String validateOwnerWhatsapp(String value) {
        String digits = ClinicOwnerUserLinkService.normalizePhoneDigits(value);
        if (digits == null || !digits.matches("\\d{10}")) {
            throw new CustomException("Owner WhatsApp number must be a valid 10-digit number",
                    HttpStatus.BAD_REQUEST);
        }
        return digits;
    }

    /**
     * First time a KittyP client is linked and they have exactly one pet, enroll
     * that pet.
     * Several pets stay unattached until staff choose. Pets the owner adds later
     * stay unattached
     * until staff verify a pet-consent OTP.
     */
    private void attachSolePlatformPet(Clinic clinic, ClinicPetOwner owner) {
        if (owner == null || owner.getLinkedUser() == null || clinicPatientCount(clinic, owner) > 0) {
            return;
        }
        List<Pet> pending = pendingPlatformPets(clinic, owner);
        if (pending.size() == 1) {
            parentBookingEnrollmentService.admitPetToClinic(clinic, pending.get(0));
        }
    }

    @Override
    @Transactional
    public ClinicOwnerModel admitOwnerPets(String clinicUuid, String ownerUuid, List<String> petUuids, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireOperational(clinic);
        ClinicPetOwner owner = clinicPetOwnerRepository.findByUuidAndClinic_IdAndIsActiveTrue(ownerUuid, clinic.getId())
                .orElseThrow(() -> new ResourceNotFoundException("owner", "uuid", ownerUuid));
        if (owner.getLinkedUser() == null) {
            throw new CustomException("Only a KittyP-linked client can associate existing pets",
                    HttpStatus.BAD_REQUEST);
        }
        if (petUuids == null || petUuids.isEmpty()) {
            throw new CustomException("Select at least one pet", HttpStatus.BAD_REQUEST);
        }
        Set<String> owned = platformPetsOf(owner.getLinkedUser()).stream()
                .map(Pet::getUuid)
                .collect(Collectors.toSet());
        boolean initialSelection = clinicPatientCount(clinic, owner) == 0;
        for (String raw : petUuids) {
            String petUuid = raw == null ? "" : raw.trim();
            if (!owned.contains(petUuid)) {
                throw new CustomException("Pet does not belong to this client", HttpStatus.BAD_REQUEST);
            }
            Pet pet = petsRepository.findByUuidIgnoreCase(petUuid)
                    .orElseThrow(() -> new ResourceNotFoundException("pet", "uuid", petUuid));
            if (!platformPetSelectableForAppointment(pet)) {
                throw new CustomException("Pet is not available to associate", HttpStatus.BAD_REQUEST);
            }
            if (petAtClinic(clinic, pet)) {
                continue;
            }
            if (!initialSelection) {
                requirePetConsentVerified(clinic, owner, pet.getName());
            }
            parentBookingEnrollmentService.admitPetToClinic(clinic, pet);
        }
        return toOwnerModel(owner);
    }

    private List<Pet> pendingPlatformPets(Clinic clinic, ClinicPetOwner owner) {
        if (owner.getLinkedUser() == null) {
            return List.of();
        }
        return platformPetsOf(owner.getLinkedUser()).stream()
                .filter(ClinicServiceImpl::platformPetSelectableForAppointment)
                .filter(pet -> !petAtClinic(clinic, pet))
                .toList();
    }

    private int clinicPatientCount(Clinic clinic, ClinicPetOwner owner) {
        Set<String> ids = new HashSet<>();
        for (ClinicPetEnrollment enrollment : clinicPetEnrollmentRepository
                .findByClinic_IdAndIsActiveTrue(clinic.getId())) {
            ClinicPetOwner enrolledOwner = enrollment.getClinicOwner();
            Pet pet = enrollment.getPet();
            if (enrolledOwner != null && enrolledOwner.getId().equals(owner.getId())
                    && pet != null && Boolean.TRUE.equals(pet.getIsActive())
                    && !isLegacyDoctorImport(pet) && pet.getUuid() != null) {
                ids.add(pet.getUuid());
            }
        }
        if (owner.getLinkedUser() != null) {
            for (Pet pet : platformPetsOf(owner.getLinkedUser())) {
                if (platformPetSelectableForAppointment(pet) && petAtClinic(clinic, pet) && pet.getUuid() != null) {
                    ids.add(pet.getUuid());
                }
            }
        }
        return ids.size();
    }

    private boolean petAtClinic(Clinic clinic, Pet pet) {
        if (clinic == null || pet == null || pet.getUuid() == null || !Boolean.TRUE.equals(pet.getIsActive())) {
            return false;
        }
        return clinicPetEnrollmentRepository.existsByClinic_IdAndPet_UuidAndIsActiveTrue(clinic.getId(), pet.getUuid());
    }

    private ClinicPetOwner clinicOwnerForPlatformPet(Clinic clinic, Pet pet) {
        if (pet.getClinicOwner() != null && pet.getClinicOwner().getClinic() != null
                && clinic.getId().equals(pet.getClinicOwner().getClinic().getId())) {
            return pet.getClinicOwner();
        }
        User user = null;
        if (pet.getParentUserUuid() != null && !pet.getParentUserUuid().isBlank()) {
            user = userRepository.findByUuidIgnoreCase(pet.getParentUserUuid()).orElse(null);
        }
        if (user == null) {
            user = userDao.findOptionalByPetUuid(pet.getUuid()).orElse(null);
        }
        if (user == null) {
            return null;
        }
        return clinicPetOwnerRepository
                .findByClinic_IdAndLinkedUser_IdAndIsActiveTrue(clinic.getId(), user.getId())
                .orElse(null);
    }

    private ClinicPetListModel toPetListModel(Pet pet, ClinicPetOwner owner) {
        return new ClinicPetListModel(pet.getUuid(), pet.resolveGlobalPetId(), pet.getName(), pet.getType(),
                pet.getBreed(), pet.getGender(), pet.getDateOfBirth(), pet.getWeight(), pet.getMicrochipNumber(),
                pet.getProfilePicture(), pet.getPatientNumber(), owner.getUuid(), clinicOwnerName(owner),
                formatClinicPhone(preferredOwnerPhone(owner)), owner.getEmail(), owner.getLinkedUser() != null,
                pet.getRegisteredAt() == null ? null : pet.getRegisteredAt().atStartOfDay());
    }

    private ClinicPetListModel toPetListModel(Pet pet, User owner) {
        return new ClinicPetListModel(pet.getUuid(), pet.resolveGlobalPetId(), pet.getName(), pet.getType(),
                pet.getBreed(), pet.getGender(), pet.getDateOfBirth(), pet.getWeight(), pet.getMicrochipNumber(),
                pet.getProfilePicture(), pet.getPatientNumber(), owner.getUuid(), fullName(owner),
                formatPhone(owner), owner.getEmail(), true,
                pet.getRegisteredAt() == null ? null : pet.getRegisteredAt().atStartOfDay());
    }

    private OwnerSummaryModel ownerSummary(ClinicPetOwner owner) {
        boolean linked = owner.getLinkedUser() != null;
        return new OwnerSummaryModel(owner.getUuid(), clinicOwnerName(owner), owner.getEmail(),
                formatClinicPhone(preferredOwnerPhone(owner)), owner.getAddress(), linked,
                linked ? owner.getLinkedUser().getUuid() : null, preferredOwnerWhatsapp(owner));
    }

    private OwnerSummaryModel platformOwnerSummary(User owner) {
        return new OwnerSummaryModel(owner.getUuid(), fullName(owner), owner.getEmail(), formatPhone(owner),
                primaryAddress(owner), true, owner.getUuid(),
                owner.getWhatsappNumber());
    }

    private PatientDetailModel platformOwnerPatientDetail(Clinic clinic, Pet selected, User owner) {
        PatientModel patient = patientModelFromPlatformOwner(selected, owner);
        OwnerSummaryModel ownerSummary = platformOwnerSummary(owner);
        List<PatientPetModel> pets = List.of(new PatientPetModel(selected.getUuid(), selected.getName(),
                selected.getType(), selected.getBreed(),
                selected.getRegisteredAt() == null ? null : selected.getRegisteredAt().atStartOfDay(), true,
                selected.resolveGlobalPetId(), selected.getMicrochipNumber()));
        List<HealthEventModel> events = healthEventsFor(clinic.getId(), selected.getUuid());
        List<VaccineScheduleModel> vaccines = petVaccineScheduleDao.findByPetUuid(selected.getUuid()).stream()
                .map(this::vaccineModel).toList();
        return new PatientDetailModel(patient, ownerSummary, pets, events, vaccines);
    }

    private PatientModel patientModelFromPlatformOwner(Pet pet, User owner) {
        return new PatientModel(pet.getUuid(), pet.getName(), fullName(owner), owner.getEmail(),
                pet.getRegisteredAt() == null ? null : pet.getRegisteredAt().atStartOfDay(), owner.getUuid(),
                formatPhone(owner), primaryAddress(owner), pet.getType(), pet.getBreed());
    }

    /**
     * Resolve a pet through this clinic's active relationship; keys may be UUIDs or
     * patient numbers.
     */
    private AccessiblePet resolveAccessiblePet(Clinic clinic, String petUuid, String email) {
        String key = petUuid == null ? "" : petUuid.trim();
        Optional<ClinicPetEnrollment> enrollment = clinicPetEnrollmentRepository
                .findByClinic_IdAndPet_UuidAndIsActiveTrue(clinic.getId(), key);
        if (enrollment.isEmpty()) {
            enrollment = clinicPetEnrollmentRepository.findByClinic_IdAndIsActiveTrue(clinic.getId()).stream()
                    .filter(candidate -> candidate.getPet() != null
                            && candidate.getPet().getPatientNumber() != null
                            && candidate.getPet().getPatientNumber().equalsIgnoreCase(key))
                    .findFirst();
        }
        ClinicPetEnrollment clinicEnrollment = enrollment.orElseThrow(
                () -> new CustomException("Pet is not a patient of this clinic.", HttpStatus.NOT_FOUND));
        User linked = clinicEnrollment.getClinicOwner() == null
                ? null
                : clinicEnrollment.getClinicOwner().getLinkedUser();
        return new AccessiblePet(clinicEnrollment.getPet(), clinicEnrollment.getClinicOwner(), linked);
    }

    private record AccessiblePet(Pet pet, ClinicPetOwner clinicOwner, User platformOwner) {
    }

    private PatientDetailModel clinicRegisteredPatientDetail(Clinic clinic, Pet selected) {
        ClinicPetOwner owner = clinicPetEnrollmentRepository
                .findByClinic_IdAndPet_UuidAndIsActiveTrue(clinic.getId(), selected.getUuid())
                .map(ClinicPetEnrollment::getClinicOwner)
                .orElseThrow(() -> new CustomException("Pet is not a patient of this clinic.", HttpStatus.NOT_FOUND));
        return clinicRegisteredPatientDetail(clinic, selected, owner);
    }

    private PatientDetailModel clinicRegisteredPatientDetail(Clinic clinic, Pet selected, ClinicPetOwner owner) {
        PatientModel patient = toClinicPatientModel(selected, owner);
        OwnerSummaryModel ownerSummary = ownerSummary(owner);

        Map<String, PatientPetModel> petsByUuid = new HashMap<>();
        for (ClinicPetEnrollment enrollment : clinicPetEnrollmentRepository
                .findByClinic_IdAndIsActiveTrue(clinic.getId())) {
            if (enrollment.getClinicOwner() == null || !enrollment.getClinicOwner().getId().equals(owner.getId())) {
                continue;
            }
            Pet p = enrollment.getPet();
            if (p == null || !Boolean.TRUE.equals(p.getIsActive())) {
                continue;
            }
            petsByUuid.putIfAbsent(p.getUuid(),
                    new PatientPetModel(p.getUuid(), p.getName(), p.getType(), p.getBreed(),
                            p.getRegisteredAt() == null ? null : p.getRegisteredAt().atStartOfDay(), true,
                            p.resolveGlobalPetId(), p.getMicrochipNumber()));
        }
        List<PatientPetModel> pets = petsByUuid.values().stream()
                .sorted(Comparator.comparing(PatientPetModel::petName,
                        Comparator.nullsLast(String::compareToIgnoreCase)))
                .toList();

        String medicalKey = selected.getUuid();
        List<HealthEventModel> events = healthEventsFor(clinic.getId(), medicalKey);
        List<VaccineScheduleModel> vaccines = petVaccineScheduleDao.findByPetUuid(medicalKey).stream()
                .map(this::vaccineModel).toList();

        return new PatientDetailModel(patient, ownerSummary, pets, events, vaccines);
    }

    private PatientModel toClinicPatientModel(Pet pet) {
        return toClinicPatientModel(pet, pet.getClinicOwner());
    }

    private PatientModel toClinicPatientModel(Pet pet, ClinicPetOwner owner) {
        LocalDateTime lastVisit = pet.getRegisteredAt() == null ? null : pet.getRegisteredAt().atStartOfDay();
        return new PatientModel(pet.getUuid(), pet.getName(), clinicOwnerName(owner), owner.getEmail(), lastVisit,
                owner.getUuid(), formatClinicPhone(preferredOwnerPhone(owner)), owner.getAddress(), pet.getType(),
                pet.getBreed());
    }

    private String clinicOwnerName(ClinicPetOwner owner) {
        String last = owner.getLastName() == null ? "" : owner.getLastName().trim();
        return (owner.getFirstName() + (last.isEmpty() ? "" : " " + last)).trim();
    }

    private String formatClinicPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return null;
        }
        String digits = phone.replaceAll("\\D", "");
        if (digits.length() == 10) {
            return "+91 " + digits;
        }
        return phone;
    }

    /**
     * Prefer linked parent's verified phone over a stale clinic CRM value.
     */
    private static String preferredOwnerPhone(ClinicPetOwner owner) {
        if (owner == null) {
            return null;
        }
        if (owner.getLinkedUser() != null) {
            String linked = ClinicOwnerUserLinkService.normalizePhoneDigits(owner.getLinkedUser().getPhoneNumber());
            if (linked != null && linked.matches("\\d{10}")) {
                return linked;
            }
        }
        return owner.getPhone();
    }

    private static String preferredOwnerWhatsapp(ClinicPetOwner owner) {
        if (owner == null) {
            return null;
        }
        if (owner.getWhatsappNumber() != null && !owner.getWhatsappNumber().isBlank()) {
            return owner.getWhatsappNumber();
        }
        if (owner.getLinkedUser() != null) {
            return owner.getLinkedUser().getWhatsappNumber();
        }
        return null;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    @Override
    public PaginationModel<BookingModel> bookings(String clinicUuid, String status, int page, int size, String email) {
        Clinic clinic = access(clinicUuid, email);
        BookingStatus bookingStatus = status == null || status.isBlank() ? null
                : BookingStatus.valueOf(status.toUpperCase());
        Page<Booking> bookings = bookingDao.findByClinic(clinic.getId(), bookingStatus,
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "slotStart")));
        return PaginationModel.<BookingModel>builder().models(bookings.map(this::bookingModel).toList())
                .totalPages(bookings.getTotalPages()).totalElements(bookings.getTotalElements())
                .isFirst(bookings.isFirst())
                .isLast(bookings.isLast()).pageNumber(bookings.getNumber()).pageSize(bookings.getSize()).build();
    }

    @Override
    public PaginationModel<RetentionAlertModel> retentionAlerts(String clinicUuid, Integer pageNumber, Integer pageSize,
            String status, String type, String email) {
        List<RetentionAlertModel> alerts = filterAndSortRetentionAlerts(retentionAlertCandidates(clinicUuid, email),
                status, type);
        return PaginationSupport.slice(alerts, pageNumber, pageSize);
    }

    static List<RetentionAlertModel> filterAndSortRetentionAlerts(List<RetentionAlertModel> alerts, String status,
            String type) {
        return alerts.stream()
                .filter(alert -> status == null || status.isBlank() || status.equalsIgnoreCase(alert.status()))
                .filter(alert -> type == null || type.isBlank() || type.equalsIgnoreCase(alert.type()))
                .sorted(Comparator.comparing(RetentionAlertModel::dueInDays)
                        .thenComparing(RetentionAlertModel::type, Comparator.nullsLast(String::compareTo))
                        .thenComparing(RetentionAlertModel::petName, Comparator.nullsLast(String::compareTo))
                        .thenComparing(RetentionAlertModel::id))
                .toList();
    }

    private List<RetentionAlertModel> retentionAlertCandidates(String clinicUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        Map<String, PatientModel> patients = patientMapPaged(clinic);
        Set<String> patientUuids = patients.keySet();
        LocalDate today = LocalDate.now();
        List<RetentionAlertModel> alerts = pagedDueSchedules(today.plusDays(90)).stream()
                .filter(schedule -> patientUuids.contains(schedule.getPet().getUuid()))
                .map(schedule -> vaccineAlert(schedule, today))
                .collect(Collectors.toList());

        patients.values().stream().filter(patient -> patient.lastVisit() != null
                && patient.lastVisit().toLocalDate().isBefore(today.minusDays(180))).forEach(patient -> alerts.add(
                        new RetentionAlertModel("lapsed-" + patient.petUuid(), patient.petUuid(), patient.petName(),
                                patient.ownerName(), "LAPSED_VISIT", "No clinic visit in more than 180 days.",
                                ChronoUnit.DAYS.between(patient.lastVisit().toLocalDate(), today), "LAPSED")));
        return alerts;
    }

    private List<PetVaccineSchedule> pagedDueSchedules(LocalDate dueDate) {
        List<PetVaccineSchedule> schedules = new ArrayList<>();
        Pageable pageable = PageRequest.of(0, PaginationSupport.MAX_SIZE, Sort.by(Sort.Direction.ASC, "dueDate"));
        Page<PetVaccineSchedule> page;
        do {
            page = petVaccineScheduleDao.findDueOnOrBefore(dueDate, pageable);
            schedules.addAll(page.getContent());
            pageable = pageable.next();
        } while (page.hasNext());
        return schedules;
    }

    private Map<String, PatientModel> patientMapPaged(Clinic clinic) {
        Map<String, LocalDateTime> lastVisits = new HashMap<>();
        Pageable pageable = PageRequest.of(0, PaginationSupport.MAX_SIZE, Sort.by(Sort.Direction.ASC, "id"));
        Page<Booking> bookingPage;
        do {
            bookingPage = bookingDao.findByClinic(clinic.getId(), pageable);
            bookingPage.forEach(booking -> {
                if (booking.getPet() != null) {
                    lastVisits.merge(booking.getPet().getUuid(), booking.getSlotStart(),
                            (left, right) -> left.isAfter(right) ? left : right);
                }
            });
            pageable = pageable.next();
        } while (bookingPage.hasNext());

        pageable = PageRequest.of(0, PaginationSupport.MAX_SIZE, Sort.by(Sort.Direction.ASC, "id"));
        Page<HealthEvent> healthPage;
        Set<String> petUuids = new HashSet<>();
        do {
            healthPage = healthEventDao.findByClinic(clinic.getId(), pageable);
            healthPage.forEach(event -> {
                if (event.getPet() != null) {
                    petUuids.add(event.getPet().getUuid());
                    if (event.getDate() != null) {
                        lastVisits.merge(event.getPet().getUuid(), event.getDate().atStartOfDay(),
                                (left, right) -> left.isAfter(right) ? left : right);
                    }
                }
            });
            pageable = pageable.next();
        } while (healthPage.hasNext());

        petUuids.addAll(lastVisits.keySet());
        Map<String, PatientModel> result = new HashMap<>();
        for (String uuid : petUuids) {
            Pet pet = requirePet(uuid);
            result.put(uuid, patientModelForPet(clinic, pet, lastVisits.get(uuid)));
        }
        return result;
    }

    @Override
    @Transactional
    public void notifyAlert(String clinicUuid, String alertId, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireOperational(clinic);
        RetentionAlertModel alert = retentionAlertCandidates(clinic.getUuid(), email).stream()
                .filter(candidate -> candidate.id().equals(alertId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("retention alert", "id", alertId));
        Pet pet = requirePet(alert.petUuid());
        User owner = resolveNotifiableOwner(pet);
        if (owner == null) {
            throw new CustomException("Owner has no KittyP account to notify — share the alert manually",
                    HttpStatus.BAD_REQUEST);
        }
        notificationLogRepository
                .save(NotificationLog.builder().user(owner).pet(pet).type(NotificationType.VACCINATION_DUE)
                        .payload(alert.message()).sentAt(LocalDateTime.now()).build());
    }

    @Override
    public List<HealthEventModel> healthEvents(String clinicUuid, String petUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        requirePatient(clinic, petUuid, email);
        return healthEventsFor(clinic.getId(), petUuid);
    }

    @Override
    @Transactional
    public HealthEventModel createHealthEvent(String clinicUuid, String petUuid, HealthEventRequest request,
            String email) {
        Clinic clinic = access(clinicUuid, email);
        requireOperational(clinic);
        Pet pet = resolveAccessiblePet(clinic, petUuid, email).pet();
        String visitUuid = validateVisitLink(clinic, pet, request.visitUuid(), request.type());
        HealthEvent event = HealthEvent.builder().uuid(UUID.randomUUID().toString()).clinic(clinic).pet(pet)
                .type(request.type()).title(request.title()).description(request.description()).date(request.date())
                .isPast(request.isPast()).status(request.status()).attachments(request.attachments())
                .visitUuid(visitUuid).build();
        return healthEventModel(healthEventDao.save(event));
    }

    @Override
    @Transactional
    public HealthEventModel createClinicalRecord(String clinicUuid, String petUuid, ClinicalRecordRequest request,
            String email) {
        if (request.type() != HealthEventType.LAB_REPORT && request.type() != HealthEventType.SURGERY) {
            throw new CustomException("Record type must be LAB_REPORT or SURGERY", HttpStatus.BAD_REQUEST);
        }
        return createHealthEvent(clinicUuid, petUuid,
                new HealthEventRequest(request.type(), request.title(), request.description(), request.date(), true,
                        HealthEventStatus.COMPLETED, request.attachments(), request.visitUuid()),
                email);
    }

    @Override
    public void assertClinicalUploadAllowed(String clinicUuid, String petUuid, String visitUuid, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireOperational(clinic);
        Pet pet = resolveAccessiblePet(clinic, petUuid, email).pet();
        validateVisitLink(clinic, pet, visitUuid, null);
    }

    @Override
    public List<VaccineCatalogModel> vaccineCatalog(String clinicUuid, String species, String email) {
        access(clinicUuid, email);
        String speciesFilter = species == null ? "" : species.trim();
        List<VaccineCatalogModel> all = vaccineMasterRepository.findAll().stream()
                .map(v -> new VaccineCatalogModel(v.getId(), v.getName(), v.getSpecies(), v.getDescription()))
                .toList();
        if (speciesFilter.isBlank()) {
            return all;
        }
        List<VaccineCatalogModel> filtered = all.stream()
                .filter(v -> v.species() == null || v.species().isBlank()
                        || v.species().equalsIgnoreCase(speciesFilter))
                .toList();
        return filtered.isEmpty() ? all : filtered;
    }

    @Override
    @Transactional
    public VaccineScheduleModel addVaccineDue(String clinicUuid, String petUuid, AddVaccineDueRequest request,
            String email) {
        Clinic clinic = access(clinicUuid, email);
        requireOperational(clinic);
        Pet pet = resolveAccessiblePet(clinic, petUuid, email).pet();
        VaccineMaster vaccine = vaccineMasterRepository.findById(request.vaccineMasterId())
                .orElseThrow(() -> new ResourceNotFoundException("vaccine", "id",
                        String.valueOf(request.vaccineMasterId())));
        PetVaccineSchedule schedule = PetVaccineSchedule.builder()
                .pet(pet)
                .clinic(clinic)
                .vaccine(vaccine)
                .dueDate(request.dueDate())
                .completed(false)
                .build();
        schedule = petVaccineScheduleDao.save(schedule);
        scheduleVaccineAutomation(clinic, pet, schedule, vaccine);
        return vaccineModel(schedule);
    }

    private void scheduleVaccineAutomation(Clinic clinic, Pet pet, PetVaccineSchedule schedule, VaccineMaster vaccine) {
        String sourceUuid = "VACCINE_SCHEDULE_" + schedule.getId();
        String petName = pet.getName() == null || pet.getName().isBlank() ? "your pet" : pet.getName();
        String vaccineName = vaccine.getName() == null ? "vaccination" : vaccine.getName();
        String body = String.format("%s has a %s vaccination due", petName, vaccineName);
        ClinicPetEnrollment enrollment = clinicPetEnrollmentRepository
                .findByClinic_IdAndPet_IdAndIsActiveTrue(clinic.getId(), pet.getId()).orElse(null);
        ClinicPetOwner owner = enrollment == null ? null : enrollment.getClinicOwner();
        User linkedUser = owner == null ? null : owner.getLinkedUser();
        String recipientName = linkedUser != null && linkedUser.getFirstName() != null
                ? linkedUser.getFirstName()
                : owner == null ? "" : owner.getFirstName();
        String email = linkedUser != null && linkedUser.getEmail() != null
                && !linkedUser.getEmail().isBlank()
                ? linkedUser.getEmail()
                : owner == null ? null : owner.getEmail();
        String phone = linkedUser == null ? null
                : preferredPhone(linkedUser.getWhatsappNumber(), linkedUser.getPhoneNumber());
        if ((phone == null || phone.isBlank()) && owner != null) {
            phone = preferredPhone(owner.getWhatsappNumber(), owner.getPhone());
        }
        MessageTenant tenant = messagingTenant(clinic);
        if (tenant == null) return;
        if (enrollment == null || owner == null) {
            log.warn("Cannot schedule vaccine reminder {}: no active owner enrollment for clinic {}",
                    schedule.getId(), clinic.getId());
            return;
        }
        MessageTenantType tenantType = tenant.type();
        Long tenantId = tenant.id();
        java.time.LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        java.time.LocalDateTime sevenAt = schedule.getDueDate().minusDays(7).atStartOfDay();
        if (sevenAt.toLocalDate().isBefore(today)) {
            sevenAt = today.atStartOfDay();
        }
        java.time.LocalDateTime oneAt = schedule.getDueDate().isAfter(today)
                ? schedule.getDueDate().minusDays(1).atStartOfDay()
                : today.atStartOfDay();
        if (email != null && !email.isBlank()) {
            if (schedule.getDueDate().isAfter(today.plusDays(1))) {
                automationMessageBridge.schedule(tenantType, tenantId,
                        "VACCINE_REMINDER", "PET_VACCINE_SCHEDULE", sourceUuid, "SEVEN_DAY",
                        recipientName, petName, MessageChannel.EMAIL, email,
                        "Pet vaccination reminder", body, sevenAt);
            }
            if (!oneAt.toLocalDate().isBefore(today)) {
                automationMessageBridge.schedule(tenantType, tenantId,
                        "VACCINE_REMINDER", "PET_VACCINE_SCHEDULE", sourceUuid, "ONE_DAY",
                        recipientName, petName, MessageChannel.EMAIL, email,
                        "Pet vaccination reminder", body, oneAt);
            }
        }
        if (phone != null && !phone.isBlank()) {
            if (schedule.getDueDate().isAfter(today.plusDays(1))) {
                automationMessageBridge.schedule(tenantType, tenantId,
                        "VACCINE_REMINDER", "PET_VACCINE_SCHEDULE", sourceUuid, "SEVEN_DAY",
                        recipientName, petName, MessageChannel.WHATSAPP, phone,
                        "Pet vaccination reminder", body, sevenAt);
            }
            if (!oneAt.toLocalDate().isBefore(today)) {
                automationMessageBridge.schedule(tenantType, tenantId,
                        "VACCINE_REMINDER", "PET_VACCINE_SCHEDULE", sourceUuid, "ONE_DAY",
                        recipientName, petName, MessageChannel.WHATSAPP, phone,
                        "Pet vaccination reminder", body, oneAt);
            }
        }
        if ((email == null || email.isBlank()) && (phone == null || phone.isBlank())) {
            log.warn("Cannot schedule vaccine reminder {}: no recipient contact for clinic {}",
                    schedule.getId(), clinic.getId());
        } else {
            if (email == null || email.isBlank()) {
                log.warn("Cannot schedule vaccine email reminder {}: no email for clinic {}",
                        schedule.getId(), clinic.getId());
            }
            if (phone == null || phone.isBlank()) {
                log.warn("Cannot schedule vaccine WhatsApp reminder {}: no phone for clinic {}",
                        schedule.getId(), clinic.getId());
            }
        }
    }

    @Override
    @Transactional
    public VaccineScheduleModel markVaccineGiven(String clinicUuid, String petUuid, Long scheduleId,
            MarkVaccineGivenRequest request, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireOperational(clinic);
        Pet pet = resolveAccessiblePet(clinic, petUuid, email).pet();
        PetVaccineSchedule schedule = requireActiveVaccineForPet(scheduleId, pet, clinic);
        schedule.setCompleted(true);
        LocalDate completedDate = request != null && request.completedDate() != null
                ? request.completedDate()
                : LocalDate.now();
        if (completedDate.isAfter(LocalDate.now())) {
            throw new CustomException("Vaccine completion date cannot be in the future.", HttpStatus.BAD_REQUEST);
        }
        schedule.setCompletedDate(completedDate);
        if (request != null && request.certificateUrl() != null && !request.certificateUrl().isBlank()) {
            schedule.setCertificateUrl(request.certificateUrl().trim());
        }
        schedule = petVaccineScheduleDao.save(schedule);
        cancelVaccineAutomation(clinic, schedule);
        return vaccineModel(schedule);
    }

    @Override
    @Transactional
    public VaccineScheduleModel updateVaccine(String clinicUuid, String petUuid, Long scheduleId,
            UpdateVaccineRequest request, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireOperational(clinic);
        Pet pet = resolveAccessiblePet(clinic, petUuid, email).pet();
        PetVaccineSchedule schedule = requireActiveVaccineForPet(scheduleId, pet, clinic);
        requireVaccineEditable(schedule);
        VaccineMaster vaccine = vaccineMasterRepository.findById(request.vaccineMasterId())
                .orElseThrow(() -> new ResourceNotFoundException("vaccine", "id",
                        String.valueOf(request.vaccineMasterId())));
        LocalDate completedDate = request.completedDate();
        boolean completed = Boolean.TRUE.equals(request.completed());
        if (completed && completedDate == null) {
            completedDate = schedule.getCompletedDate() == null ? LocalDate.now() : schedule.getCompletedDate();
        }
        if (completedDate != null && completedDate.isAfter(LocalDate.now())) {
            throw new CustomException("Vaccine completion date cannot be in the future.", HttpStatus.BAD_REQUEST);
        }

        cancelVaccineAutomation(clinic, schedule);
        schedule.setVaccine(vaccine);
        schedule.setDueDate(request.dueDate());
        schedule.setCompleted(completed);
        schedule.setCompletedDate(completed ? completedDate : null);
        if (Boolean.TRUE.equals(request.removeCertificate()) || !completed) {
            schedule.setCertificateUrl(null);
        } else if (request.certificateUrl() != null && !request.certificateUrl().isBlank()) {
            schedule.setCertificateUrl(request.certificateUrl().trim());
        }
        schedule = petVaccineScheduleDao.save(schedule);
        if (!completed) {
            scheduleVaccineAutomation(schedule.getClinic(), pet, schedule, vaccine);
        }
        return vaccineModel(schedule);
    }

    @Override
    @Transactional
    public void deleteVaccine(String clinicUuid, String petUuid, Long scheduleId, String email) {
        Clinic clinic = access(clinicUuid, email);
        requireOperational(clinic);
        Pet pet = resolveAccessiblePet(clinic, petUuid, email).pet();
        PetVaccineSchedule schedule = requireActiveVaccineForPet(scheduleId, pet, clinic);
        requireVaccineEditable(schedule);
        cancelVaccineAutomation(clinic, schedule);
        schedule.setIsActive(false);
        petVaccineScheduleDao.save(schedule);
    }

    private PetVaccineSchedule requireActiveVaccineForPet(Long scheduleId, Pet pet, Clinic clinic) {
        PetVaccineSchedule schedule = petVaccineScheduleDao.findById(scheduleId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "vaccine schedule", "id", String.valueOf(scheduleId)));
        if (!Boolean.TRUE.equals(schedule.getIsActive())
                || schedule.getPet() == null
                || !pet.getUuid().equals(schedule.getPet().getUuid())) {
            throw new CustomException("Vaccine schedule does not belong to this pet.", HttpStatus.NOT_FOUND);
        }
        if (schedule.getClinic() == null) {
            throw new CustomException("This vaccination has no known originating clinic and is read-only.",
                    HttpStatus.CONFLICT);
        }
        if (!clinic.getId().equals(schedule.getClinic().getId())) {
            throw new CustomException("Only the originating clinic can change this vaccination.",
                    HttpStatus.FORBIDDEN);
        }
        return schedule;
    }

    private void requireVaccineEditable(PetVaccineSchedule schedule) {
        if (Boolean.TRUE.equals(schedule.getCompleted())) {
            throw new CustomException(
                    "A vaccine that has been marked given cannot be edited or deleted.",
                    HttpStatus.CONFLICT);
        }
    }

    private void cancelVaccineAutomation(Clinic clinic, PetVaccineSchedule schedule) {
        String sourceUuid = "VACCINE_SCHEDULE_" + schedule.getId();
        Clinic messageClinic = schedule.getClinic() != null ? schedule.getClinic() : clinic;
        MessageTenant tenant = messagingTenant(messageClinic);
        if (tenant == null) {
            return;
        }
        automationMessageBridge.cancelSource(
                tenant.type(), tenant.id(), "PET_VACCINE_SCHEDULE", sourceUuid);
        if (tenant.type() == MessageTenantType.DOCTOR) {
            automationMessageBridge.cancelSource(
                    MessageTenantType.CLINIC, messageClinic.getId(), "PET_VACCINE_SCHEDULE", sourceUuid);
        }
    }

    private MessageTenant messagingTenant(Clinic clinic) {
        if (clinic.getPracticeModel() == PracticeModel.PERSONAL_PRACTICE) return null;
        return new MessageTenant(MessageTenantType.CLINIC, clinic.getId());
    }

    private static String preferredPhone(String whatsappNumber, String phoneNumber) {
        return whatsappNumber != null && !whatsappNumber.isBlank()
                ? whatsappNumber : phoneNumber;
    }

    private record MessageTenant(MessageTenantType type, Long id) {
    }

    private Clinic access(String clinicUuid, String email) {
        Clinic clinic = clinicDao.findByUuid(clinicUuid);
        if (clinic == null) {
            throw new ResourceNotFoundException("clinic", "uuid", clinicUuid);
        }
        User user = userDao.userByEmail(email);
        boolean owner = clinic.getOwner() != null && clinic.getOwner().getId().equals(user.getId());
        boolean staff = clinicStaffDao.isActiveMember(clinic.getId(), user.getId());
        boolean doctor = clinicDoctorRepository.existsByClinic_IdAndDoctor_User_IdAndIsActiveTrue(clinic.getId(),
                user.getId());
        if (!owner && !staff && !doctor) {
            throw new AccessDeniedException("You do not have access to this clinic.");
        }
        return clinic;
    }

    /**
     * Document URLs are tenant-isolated: the doctor themselves, or a clinic admin
     * of
     * this clinic (owner or staff with ROLE_CLINIC_ADMIN). Staff-only and
     * cross-tenant admins affiliated only as doctors do not receive URLs.
     */
    private boolean canViewDoctorCertificates(Clinic clinic, User viewer, DoctorProfile doctor) {
        if (viewer == null || doctor == null) {
            return false;
        }
        User doctorUser = doctor.getUser();
        if (doctorUser != null && doctorUser.getId() != null && doctorUser.getId().equals(viewer.getId())) {
            return true;
        }
        if (!hasClinicAdminRole(viewer)) {
            return false;
        }
        if (clinic.getOwner() != null && clinic.getOwner().getId() != null
                && clinic.getOwner().getId().equals(viewer.getId())) {
            return true;
        }
        return clinicStaffDao.isActiveMember(clinic.getId(), viewer.getId());
    }

    private static boolean hasClinicAdminRole(User user) {
        if (user.getUserRoles() == null || user.getUserRoles().isEmpty()) {
            return false;
        }
        return user.getUserRoles().stream().anyMatch(userRole -> {
            ERole role = userRole.getRole() == null ? null : userRole.getRole().getName();
            return CLINIC_ADMIN_ROLE.equals(role);
        });
    }

    private static boolean hasClinicStaffRole(User user) {
        if (user.getUserRoles() == null || user.getUserRoles().isEmpty()) {
            return false;
        }
        return user.getUserRoles().stream().anyMatch(userRole -> {
            ERole role = userRole.getRole() == null ? null : userRole.getRole().getName();
            return ERole.ROLE_CLINIC_STAFF.equals(role);
        });
    }

    private void requireOperational(Clinic clinic) {
        if (clinic.getStatus() == ClinicStatus.SHUTDOWN) {
            throw new CustomException("This clinic is shut down and is read-only.", HttpStatus.BAD_REQUEST);
        }
    }

    private void requireActivated(Clinic clinic) {
        requireOperational(clinic);
        if (clinic.getStatus() != null && clinic.getStatus().isActivated()) {
            return;
        }
        throw new CustomException(ClinicStatus.NOT_ACTIVATED_MESSAGE, HttpStatus.BAD_REQUEST);
    }

    private void requirePracticeReady(DoctorProfile doctor) {
        if (doctor == null) {
            return;
        }
        DoctorStatus status = doctor.getStatus();
        if (status == null || !status.isPracticeReady()) {
            throw new CustomException(DoctorStatus.PRACTICE_NOT_READY_MESSAGE, HttpStatus.BAD_REQUEST);
        }
    }

    private void requireCanInviteDoctors(User user) {
        if (!hasClinicInviteRole(user)) {
            throw new AccessDeniedException("Only clinic admins can invite doctors");
        }
    }

    private static boolean hasClinicInviteRole(User user) {
        if (user.getUserRoles() == null || user.getUserRoles().isEmpty()) {
            return false;
        }
        return user.getUserRoles().stream().anyMatch(userRole -> {
            ERole role = userRole.getRole() == null ? null : userRole.getRole().getName();
            return ERole.ROLE_CLINIC_ADMIN.equals(role) || ERole.ROLE_ADMIN.equals(role);
        });
    }

    private void requireClinicManager(Clinic clinic, User user) {
        if (isClinicManager(clinic, user)) {
            return;
        }
        throw new CustomException("You do not have permission to manage this clinic",
                HttpStatus.FORBIDDEN);
    }

    private void requireOrganizationClinic(Clinic clinic) {
        if (clinic.getPracticeModel() != PracticeModel.ORGANIZATION) {
            throw new CustomException("Messaging is not available for private practices", HttpStatus.FORBIDDEN);
        }
    }

    private void requireOrganizationClinicOwner(Clinic clinic, User user) {
        requireOrganizationClinic(clinic);
        if (clinic.getOwner() == null || !clinic.getOwner().getId().equals(user.getId())) {
            throw new CustomException("Only the clinic owner can manage messaging access", HttpStatus.FORBIDDEN);
        }
    }

    private boolean isClinicManager(Clinic clinic, User user) {
        boolean owner = clinic.getOwner() != null && clinic.getOwner().getId().equals(user.getId());
        if (owner) {
            return true;
        }
        boolean clinicAdmin = user.getUserRoles().stream()
                .anyMatch(userRole -> CLINIC_ADMIN_ROLE.equals(userRole.getRole().getName()));
        boolean doctorHere = clinicDoctorRepository.existsByClinic_IdAndDoctor_User_IdAndIsActiveTrue(clinic.getId(),
                user.getId());
        return clinicAdmin && doctorHere;
    }

    private void requireClientAttachVerified(Clinic clinic, String userUuid) {
        String verifiedKey = VerificationCodeService.clinicClientAttachVerifiedKey(clinic.getUuid(), userUuid);
        if (!verificationCodeService.isVerified(verifiedKey)) {
            throw new CustomException(
                    "Owner confirmation required: send and verify the email OTP before attaching this KittyP account",
                    HttpStatus.BAD_REQUEST);
        }
        verificationCodeService.clearVerified(verifiedKey);
    }

    private User requireActivePetParent(String userUuid) {
        if (userUuid == null || userUuid.isBlank() || userUuid.length() > 64) {
            throw new CustomException("Invalid user id", HttpStatus.BAD_REQUEST);
        }
        User platformUser = userRepository.findByUuid(userUuid.trim())
                .orElseThrow(() -> new ResourceNotFoundException("user", "uuid", userUuid));
        if (Boolean.FALSE.equals(platformUser.getIsActive()) || !platformUser.isEnabled()) {
            throw new CustomException("User account is not active", HttpStatus.BAD_REQUEST);
        }
        boolean isPetParent = platformUser.getUserRoles() != null && platformUser.getUserRoles().stream()
                .anyMatch(ur -> ur.getRole() != null && ERole.ROLE_USER.equals(ur.getRole().getName()));
        if (!isPetParent) {
            throw new CustomException("Only pet-parent KittyP accounts can be added as clients",
                    HttpStatus.BAD_REQUEST);
        }
        return platformUser;
    }

    private boolean isAlreadyLinkedClient(Clinic clinic, User platformUser) {
        return clinicPetOwnerRepository
                .findByClinic_IdAndLinkedUser_IdAndIsActiveTrue(clinic.getId(), platformUser.getId())
                .isPresent();
    }

    private void rejectUnattachedKittypContact(Clinic clinic, String ownerEmail, String phoneDigits) {
        rejectUnattachedKittypEmail(clinic, ownerEmail);
        if (phoneDigits == null || !phoneDigits.matches("\\d{10}")) {
            return;
        }
        List<User> byPhone = userRepository.findByPhoneDigits(phoneDigits);
        if (byPhone.size() != 1) {
            return;
        }
        User platformUser = byPhone.get(0);
        if (platformUser == null || Boolean.FALSE.equals(platformUser.getIsActive()) || !platformUser.isEnabled()) {
            return;
        }
        boolean isPetParent = platformUser.getUserRoles() != null && platformUser.getUserRoles().stream()
                .anyMatch(ur -> ur.getRole() != null && ERole.ROLE_USER.equals(ur.getRole().getName()));
        if (!isPetParent) {
            return;
        }
        if (isAlreadyLinkedClient(clinic, platformUser)) {
            return;
        }
        throw new CustomException(
                "This phone belongs to a KittyP account. Search and select the user, then verify the OTP sent to them before attaching.",
                HttpStatus.BAD_REQUEST);
    }

    private void rejectUnattachedKittypEmail(Clinic clinic, String ownerEmail) {
        if (ownerEmail == null || ownerEmail.isBlank()) {
            return;
        }
        User platformUser = userRepository.findByEmailIgnoreCase(ownerEmail).orElse(null);
        if (platformUser == null || Boolean.FALSE.equals(platformUser.getIsActive()) || !platformUser.isEnabled()) {
            return;
        }
        boolean isPetParent = platformUser.getUserRoles() != null && platformUser.getUserRoles().stream()
                .anyMatch(ur -> ur.getRole() != null && ERole.ROLE_USER.equals(ur.getRole().getName()));
        if (!isPetParent) {
            return;
        }
        if (isAlreadyLinkedClient(clinic, platformUser)) {
            return;
        }
        throw new CustomException(
                "This email belongs to a KittyP account. Search and select the user, then verify the OTP sent to them before attaching.",
                HttpStatus.BAD_REQUEST);
    }

    private int activePetCount(ClinicPetOwner owner) {
        if (owner == null || owner.getId() == null) {
            return 0;
        }
        return (int) clinicPetEnrollmentRepository.findByClinic_IdAndIsActiveTrue(owner.getClinic().getId()).stream()
                .filter(enrollment -> enrollment.getClinicOwner() != null
                        && enrollment.getClinicOwner().getId().equals(owner.getId()))
                .map(ClinicPetEnrollment::getPet)
                .filter(pet -> pet != null && Boolean.TRUE.equals(pet.getIsActive()))
                .map(Pet::getId)
                .distinct()
                .count();
    }

    private Map<String, PatientModel> patientMap(Clinic clinic) {
        Map<String, LocalDateTime> lastVisits = new HashMap<>();
        List<Booking> bookings = bookingDao.findByClinic(clinic.getId());
        Set<String> petUuids = new HashSet<>();
        bookings.forEach(booking -> {
            petUuids.add(booking.getPet().getUuid());
            lastVisits.merge(booking.getPet().getUuid(), booking.getSlotStart(),
                    (left, right) -> left.isAfter(right) ? left : right);
        });
        healthEventDao.findByClinic(clinic.getId()).forEach(event -> {
            petUuids.add(event.getPet().getUuid());
            if (event.getDate() != null) {
                lastVisits.merge(event.getPet().getUuid(), event.getDate().atStartOfDay(),
                        (left, right) -> left.isAfter(right) ? left : right);
            }
        });
        Map<String, PatientModel> result = new HashMap<>();
        for (String uuid : petUuids) {
            Pet pet = requirePet(uuid);
            result.put(uuid, patientModelForPet(clinic, pet, lastVisits.get(uuid)));
        }
        return result;
    }

    /** Platform parent pets or clinic-registered pets (no KittyP user required). */
    private PatientModel patientModelForPet(Clinic clinic, Pet pet, LocalDateTime lastVisit) {
        Optional<ClinicPetOwner> enrolledOwner = clinicPetEnrollmentRepository
                .findByClinic_IdAndPet_UuidAndIsActiveTrue(clinic.getId(), pet.getUuid())
                .map(ClinicPetEnrollment::getClinicOwner);
        if (enrolledOwner.isPresent()) {
            return withLastVisit(toClinicPatientModel(pet, enrolledOwner.get()), lastVisit);
        }
        if (pet.getClinicOwner() != null && pet.getClinicOwner().getClinic() != null
                && pet.getClinicOwner().getClinic().getId().equals(clinic.getId())) {
            return withLastVisit(toClinicPatientModel(pet, pet.getClinicOwner()), lastVisit);
        }
        User owner = userDao.userByPetUuid(pet.getUuid());
        if (owner == null) {
            throw new CustomException("Pet owner not found for clinic patient.", HttpStatus.NOT_FOUND);
        }
        return new PatientModel(pet.getUuid(), pet.getName(), fullName(owner), owner.getEmail(), lastVisit,
                owner.getUuid(), formatPhone(owner), primaryAddress(owner), pet.getType(), pet.getBreed());
    }

    private PatientModel withLastVisit(PatientModel model, LocalDateTime lastVisit) {
        LocalDateTime last = laterOf(model.lastVisit(), lastVisit);
        if (Objects.equals(last, model.lastVisit())) {
            return model;
        }
        return new PatientModel(model.petUuid(), model.petName(), model.ownerName(), model.ownerEmail(), last,
                model.ownerUuid(), model.ownerPhone(), model.ownerAddress(), model.species(), model.breed());
    }

    private User resolveNotifiableOwner(Pet pet) {
        if (pet.getClinicOwner() != null && pet.getClinicOwner().getLinkedUser() != null) {
            return pet.getClinicOwner().getLinkedUser();
        }
        if (pet.getClinicOwner() != null) {
            return null;
        }
        return userDao.userByPetUuid(pet.getUuid());
    }

    private String formatPhone(User user) {
        if (user.getPhoneNumber() == null || user.getPhoneNumber().isBlank()) {
            return null;
        }
        String code = user.getPhoneCountryCode() == null || user.getPhoneCountryCode().isBlank()
                ? "+91"
                : user.getPhoneCountryCode().trim();
        return code + " " + user.getPhoneNumber().trim();
    }

    private String primaryAddress(User user) {
        if (user.getAddresses() == null || user.getAddresses().isEmpty()) {
            return null;
        }
        return user.getAddresses().stream()
                .map(Address::getFormattedAddress)
                .filter(a -> a != null && !a.isBlank())
                .findFirst()
                .orElse(null);
    }

    private PatientModel requirePatient(Clinic clinic, String petUuid, String email) {
        AccessiblePet access = resolveAccessiblePet(clinic, petUuid, email);
        if (access.clinicOwner() != null) {
            return toClinicPatientModel(access.pet(), access.clinicOwner());
        }
        if (access.platformOwner() != null) {
            return patientModelFromPlatformOwner(access.pet(), access.platformOwner());
        }
        throw new CustomException("Pet is not a patient of this clinic.", HttpStatus.NOT_FOUND);
    }

    private Pet requirePet(String petUuid) {
        Pet pet = petDao.petByUuid(petUuid);
        if (pet == null) {
            throw new ResourceNotFoundException("pet", "uuid", petUuid);
        }
        return pet;
    }

    private ClinicModel clinicModel(Clinic clinic) {
        boolean personal = clinic.getPracticeModel() == PracticeModel.PERSONAL_PRACTICE;
        boolean waConfigured = WhatsAppSettingsSupport.isConfigured(
                clinic.getWhatsappPhoneNumberId(),
                clinic.getWhatsappBusinessAccountId(),
                whatsappTokenOrNull(clinic));
        String status = clinic.getStatus() == null ? ClinicStatus.PENDING.name() : clinic.getStatus().name();
        return new ClinicModel(clinic.getUuid(), clinic.getName(), clinic.getLicenseNumber(), clinic.getAddress(),
                clinic.getPhone(), clinic.getEmail(), clinic.getTimezone(), clinic.getOperatingHours(),
                status, personal, waConfigured,
                clinic.getCity(), clinic.getLatitude(), clinic.getLongitude(), clinic.getProfileImageUrl(),
                clinic.getRejectionReason(),
                clinic.getPracticeModel() == null ? null : clinic.getPracticeModel().name(),
                clinic.getPracticeModel() != PracticeModel.PERSONAL_PRACTICE);
    }

    private static String whatsappTokenOrNull(Clinic clinic) {
        try {
            return clinic.getWhatsappToken();
        } catch (RuntimeException ex) {
            log.warn("Could not read WhatsApp token for clinic {}: {}", clinic.getUuid(), ex.getMessage());
            return null;
        }
    }

    private Clinic ensurePersonalPractice(User user, DoctorProfile profile) {
        if (user == null || profile == null || user.getId() == null) {
            return null;
        }
        for (Clinic owned : clinicDao.findAllByOwnerUserId(user.getId())) {
            if (owned.getPracticeModel() == PracticeModel.PERSONAL_PRACTICE) {
                if (owned.getId() != null && !clinicDoctorRepository
                        .existsByClinic_IdAndDoctor_User_IdAndRoleAndIsActiveTrue(owned.getId(), user.getId(),
                                "owner")) {
                    clinicDoctorRepository.save(ClinicDoctor.builder()
                            .clinic(owned)
                            .doctor(profile)
                            .role("owner")
                            .isActive(true)
                            .canEditInventory(true)
                            .joinedAt(LocalDate.now())
                            .build());
                }
                if (profile.getClinic() == null) {
                    profile.setClinic(owned);
                    doctorProfileDao.save(profile);
                }
                return owned;
            }
        }
        String first = user.getFirstName() == null ? "" : user.getFirstName().trim();
        String last = user.getLastName() == null ? "" : user.getLastName().trim();
        String full = (first + " " + last).trim();
        String name = full.isEmpty() ? "Personal practice" : "Dr. " + full;
        Clinic personal = clinicDao.saveClinic(Clinic.builder()
                .name(name)
                .email(user.getEmail())
                .phone(profile.getPhoneNumber() != null ? profile.getPhoneNumber() : user.getPhoneNumber())
                .owner(user)
                .practiceModel(PracticeModel.PERSONAL_PRACTICE)
                .status(ClinicStatus.NOT_REQUIRED)
                .build());
        clinicDoctorRepository.save(ClinicDoctor.builder()
                .clinic(personal)
                .doctor(profile)
                .role("owner")
                .isActive(true)
                .canEditInventory(true)
                .joinedAt(LocalDate.now())
                .build());
        if (profile.getClinic() == null) {
            profile.setClinic(personal);
            doctorProfileDao.save(profile);
        }
        return personal;
    }

    private static boolean hasClinicManagerRole(User user) {
        if (user == null || user.getUserRoles() == null) {
            return false;
        }
        return user.getUserRoles().stream()
                .map(UserRole::getRole)
                .filter(Objects::nonNull)
                .map(Role::getName)
                .anyMatch(role -> role == ERole.ROLE_CLINIC_ADMIN);
    }

    private DoctorModel doctorModel(ClinicDoctor affiliation) {
        var doctor = affiliation.getDoctor();
        Double rating = doctor.getRating();
        Integer reviews = doctor.getReviewsCount();
        Clinic clinic = affiliation.getClinic();
        boolean clinicOwner = isClinicOwnerDoctor(clinic, affiliation);
        boolean canEditInventory = clinicOwner || affiliation.isCanEditInventory();
        return new DoctorModel(doctor.getUuid(), doctor.getUser().getUuid(), fullName(doctor.getUser()),
                doctor.getUser().getEmail(),
                doctor.getSpecialization() == null ? null : doctor.getSpecialization().name(),
                affiliation.getRole(), affiliation.getIsActive(),
                doctor.getStatus() == null ? null : doctor.getStatus().name(), doctor.getPhotoUrl(),
                rating, reviews, ratingLabel(rating),
                affiliation.getJoinedAt() == null ? null : affiliation.getJoinedAt().toString(),
                doctor.getExperienceYears(),
                doctor.getRegistrationNumber(),
                clinic == null ? null : clinic.getUuid(),
                canEditInventory,
                clinicOwner,
                clinicOwner || affiliation.isCanUseMessaging());
    }

    private static boolean isClinicOwnerDoctor(Clinic clinic, ClinicDoctor affiliation) {
        if (clinic == null || clinic.getOwner() == null || affiliation == null || affiliation.getDoctor() == null
                || affiliation.getDoctor().getUser() == null) {
            return false;
        }
        return clinic.getOwner().getId().equals(affiliation.getDoctor().getUser().getId());
    }

    private static String ratingLabel(Double rating) {
        if (rating == null || rating <= 0) {
            return "Not rated yet";
        }
        int n = (int) Math.round(rating);
        if (n <= 1) {
            return "Still warming up";
        }
        if (n == 2) {
            return "Gentle paws";
        }
        if (n == 3) {
            return "Trusted companion";
        }
        if (n == 4) {
            return "Clinic favorite";
        }
        return "Legend of care";
    }

    private BookingModel bookingModel(Booking booking) {
        String ownerName = booking.getOwner() == null ? null : fullName(booking.getOwner());
        if ((ownerName == null || ownerName.isBlank()) && booking.getPet() != null
                && booking.getPet().getClinicOwner() != null) {
            ClinicPetOwner co = booking.getPet().getClinicOwner();
            String last = co.getLastName() == null ? "" : co.getLastName().trim();
            ownerName = (co.getFirstName() + (last.isEmpty() ? "" : " " + last)).trim();
        }
        return new BookingModel(booking.getUuid(), booking.getPet().getUuid(), booking.getPet().getName(),
                ownerName, booking.getDoctor() == null ? null : booking.getDoctor().getUuid(),
                booking.getSlotStart(), booking.getSlotEnd(), booking.getTimezone(), booking.getStatus(),
                booking.getMode() == null ? null : booking.getMode().name(), booking.getNotes(),
                booking.getClinic() == null ? null : booking.getClinic().getUuid(),
                booking.getClinic() == null ? null : booking.getClinic().getName(),
                doctorDisplayName(booking.getDoctor()),
                booking.getDoctor() == null || booking.getDoctor().getSpecialization() == null ? null
                        : booking.getDoctor().getSpecialization().name(),
                booking.getDoctor() == null ? null : booking.getDoctor().getPhotoUrl(),
                booking.getPet() == null ? null : booking.getPet().getType(),
                booking.getVideoJoinUrl(),
                booking.getUrgency());
    }

    private static String doctorDisplayName(com.kittyp.doctor.entity.DoctorProfile doctor) {
        if (doctor == null || doctor.getUser() == null) {
            return null;
        }
        String name = ((doctor.getUser().getFirstName() == null ? "" : doctor.getUser().getFirstName()) + " "
                + (doctor.getUser().getLastName() == null ? "" : doctor.getUser().getLastName())).trim();
        return name.isBlank() ? null : name;
    }

    private List<HealthEventModel> healthEventsFor(Long clinicId, String petUuid) {
        return healthEventDao.findByClinicAndPet(clinicId, petUuid).stream().map(this::healthEventModel).toList();
    }

    private HealthEventModel healthEventModel(HealthEvent event) {
        return new HealthEventModel(event.getUuid(), event.getType().name(), event.getTitle(), event.getDescription(),
                event.getDate(), event.getIsPast(), event.getStatus() == null ? null : event.getStatus().name(),
                event.getAttachments(), event.getVisitUuid());
    }

    private VaccineScheduleModel vaccineModel(PetVaccineSchedule schedule) {
        return new VaccineScheduleModel(schedule.getId(), schedule.getVaccine().getId(),
                schedule.getVaccine().getName(), schedule.getDueDate(),
                schedule.getCompleted(), schedule.getCompletedDate(), schedule.getCertificateUrl(),
                schedule.getClinic() == null ? null : schedule.getClinic().getUuid(),
                schedule.getClinic() == null ? null : schedule.getClinic().getName());
    }

    private RetentionAlertModel vaccineAlert(PetVaccineSchedule schedule, LocalDate today) {
        Pet pet = schedule.getPet();
        String ownerName;
        if (pet.getClinicOwner() != null) {
            ownerName = clinicOwnerName(pet.getClinicOwner());
        } else {
            ownerName = fullName(userDao.userByPetUuid(pet.getUuid()));
        }
        long days = ChronoUnit.DAYS.between(today, schedule.getDueDate());
        String status = days < 0 ? "OVERDUE" : "DUE_SOON";
        String message = days < 0 ? schedule.getVaccine().getName() + " vaccine is overdue."
                : schedule.getVaccine().getName() + " vaccine is due in " + days + " days.";
        return new RetentionAlertModel("vaccine-" + schedule.getId(), pet.getUuid(), pet.getName(), ownerName,
                "VACCINE", message, days, status);
    }

    private static LocalDateTime laterOf(LocalDateTime a, LocalDateTime b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return a.isAfter(b) ? a : b;
    }

    private String fullName(User user) {
        return String.join(" ", user.getFirstName() == null ? "" : user.getFirstName(),
                user.getLastName() == null ? "" : user.getLastName()).trim();
    }
}
