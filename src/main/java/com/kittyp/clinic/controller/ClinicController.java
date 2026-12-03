package com.kittyp.clinic.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.kittyp.clinic.dto.ClinicDtos.AddVaccineDueRequest;
import com.kittyp.clinic.dto.ClinicContactOtpVerifyRequest;
import com.kittyp.clinic.dto.ClinicContactOtpSendRequest;
import com.kittyp.clinic.dto.ClinicDtos.ClinicalRecordRequest;
import com.kittyp.clinic.dto.ClinicDtos.HealthEventModel;
import com.kittyp.clinic.dto.ClinicDtos.MarkVaccineGivenRequest;
import com.kittyp.clinic.dto.ClinicDtos.UpdateVaccineRequest;
import com.kittyp.clinic.dto.ClinicDtos.VaccineCatalogModel;
import com.kittyp.clinic.dto.ClinicDtos.VaccineScheduleModel;
import com.kittyp.clinic.dto.ClinicDtos.AddOwnerPetRequest;
import com.kittyp.clinic.dto.ClinicDtos.AddPatientRequest;
import com.kittyp.clinic.dto.ClinicDtos.ClientAttachSendRequest;
import com.kittyp.clinic.dto.ClinicDtos.ClientAttachVerifyRequest;
import com.kittyp.clinic.dto.ClinicDtos.BookingModel;
import com.kittyp.clinic.dto.ClinicDtos.ClinicDoctorDetailModel;
import com.kittyp.clinic.dto.ClinicDtos.ClinicModel;
import com.kittyp.clinic.dto.ClinicDtos.ClinicOwnerModel;
import com.kittyp.clinic.dto.ClinicDtos.ClinicOwnerProfileModel;
import com.kittyp.clinic.dto.ClinicDtos.ClinicPetListModel;
import com.kittyp.clinic.dto.ClinicDtos.ClinicPetMedicalProfileModel;
import com.kittyp.clinic.dto.ClinicDtos.ClinicRequest;
import com.kittyp.clinic.dto.ClinicDtos.CreateOwnerRequest;
import com.kittyp.clinic.dto.ClinicDtos.DoctorInviteModel;
import com.kittyp.clinic.dto.ClinicDtos.DoctorInvitePreview;
import com.kittyp.clinic.dto.ClinicDtos.DoctorInviteRequest;
import com.kittyp.clinic.dto.ClinicDtos.DoctorLookupModel;
import com.kittyp.clinic.dto.ClinicDtos.DoctorModel;
import com.kittyp.clinic.dto.ClinicDtos.AdmitOwnerPetsRequest;
import com.kittyp.clinic.dto.ClinicDtos.EnsureOwnerFromUserRequest;
import com.kittyp.clinic.dto.ClinicDtos.HealthEventRequest;
import com.kittyp.clinic.dto.ClinicDtos.OwnerEmailLookupModel;
import com.kittyp.clinic.dto.ClinicDtos.PatientDetailModel;
import com.kittyp.clinic.dto.ClinicDtos.PatientModel;
import com.kittyp.clinic.dto.ClinicDtos.PetConsentSendRequest;
import com.kittyp.clinic.dto.ClinicDtos.PetConsentVerifyRequest;
import com.kittyp.clinic.dto.ClinicDtos.PlatformUserSearchModel;
import com.kittyp.clinic.dto.ClinicDtos.RetentionAlertModel;
import com.kittyp.clinic.dto.ClinicDtos.ClinicStatsModel;
import com.kittyp.clinic.dto.ClinicDtos.StaffInviteCompleteRequest;
import com.kittyp.clinic.dto.ClinicDtos.StaffInviteModel;
import com.kittyp.clinic.dto.ClinicDtos.StaffInvitePreview;
import com.kittyp.clinic.dto.ClinicDtos.StaffInventoryAccessRequest;
import com.kittyp.clinic.dto.ClinicDtos.StaffInviteRequest;
import com.kittyp.clinic.dto.ClinicDtos.StaffMemberModel;
import com.kittyp.clinic.dto.ClinicDtos.MessagingAccessRequest;
import com.kittyp.clinic.service.ClinicService;
import com.kittyp.common.constants.ApiUrl;
import com.kittyp.common.constants.KeyConstant;
import com.kittyp.common.constants.ResponseMessage;
import com.kittyp.common.dto.ApiResponse;
import com.kittyp.common.dto.SuccessResponse;
import com.kittyp.visit.dto.VisitDtos.ScheduleBookingCreateRequest;
import com.kittyp.visit.dto.VisitDtos.ScheduleBookingPatchRequest;
import com.kittyp.visit.service.VisitService;
import com.kittyp.common.model.MessageResponse;
import com.kittyp.common.model.PaginationModel;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping(ApiUrl.BASE_URL)
@RequiredArgsConstructor
public class ClinicController {

    private static final String CLINIC_ACCESS = KeyConstant.IS_ROLE_CLINIC_ADMIN + " or "
            + KeyConstant.IS_ROLE_CLINIC_STAFF + " or " + KeyConstant.IS_ROLE_DOCTOR;

    private final ClinicService clinicService;
    private final VisitService visitService;
    private final ApiResponse<?> responseBuilder;

    @GetMapping(ApiUrl.CLINIC_MINE)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<List<ClinicModel>>> mine() {
        return success(clinicService.mine(email()));
    }

    @PostMapping(ApiUrl.CLINIC_BASE_URL)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN)
    public ResponseEntity<SuccessResponse<ClinicModel>> create(@RequestBody @Valid ClinicRequest request) {
        return success(clinicService.create(request, email()));
    }

    @GetMapping(ApiUrl.CLINIC_BY_UUID)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<ClinicModel>> detail(@PathVariable String uuid) {
        return success(clinicService.get(uuid, email()));
    }

    @PatchMapping(ApiUrl.CLINIC_BY_UUID)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN)
    public ResponseEntity<SuccessResponse<ClinicModel>> update(@PathVariable String uuid,
            @RequestBody @Valid ClinicRequest request) {
        return success(clinicService.update(uuid, request, email()));
    }

    @PostMapping(ApiUrl.CLINIC_CONTACT_OTP_SEND)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN)
    public ResponseEntity<SuccessResponse<MessageResponse>> sendClinicContactOtp(@PathVariable String uuid,
            @RequestBody @Valid ClinicContactOtpSendRequest request) {
        return success(clinicService.sendClinicContactOtp(uuid, request, email()));
    }

    @PostMapping(ApiUrl.CLINIC_CONTACT_OTP_VERIFY)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN)
    public ResponseEntity<SuccessResponse<Map<String, Boolean>>> verifyClinicContactOtp(
            @PathVariable String uuid, @RequestBody @Valid ClinicContactOtpVerifyRequest request) {
        return success(clinicService.verifyClinicContactOtp(uuid, request, email()));
    }

    @PostMapping(ApiUrl.CLINIC_REAPPLY)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN)
    public ResponseEntity<SuccessResponse<ClinicModel>> reapply(@PathVariable String uuid) {
        return success(clinicService.reapplyForVerification(uuid, email()));
    }

    @GetMapping(ApiUrl.CLINIC_DOCTORS)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<List<DoctorModel>>> doctors(@PathVariable String uuid) {
        return success(clinicService.doctors(uuid, email()));
    }

    @GetMapping(ApiUrl.CLINIC_DOCTOR_BY_UUID)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<ClinicDoctorDetailModel>> doctorDetail(
            @PathVariable String uuid, @PathVariable String doctorUuid) {
        return success(clinicService.doctorDetail(uuid, doctorUuid, email()));
    }

    @GetMapping(ApiUrl.CLINIC_DOCTOR_BUSY)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<List<BookingModel>>> doctorBusy(
            @PathVariable String uuid,
            @PathVariable String doctorUuid,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        java.time.LocalDateTime fromDt = from == null || from.isBlank() ? null
                : java.time.LocalDateTime.parse(from);
        java.time.LocalDateTime toDt = to == null || to.isBlank() ? null : java.time.LocalDateTime.parse(to);
        return success(visitService.listDoctorBusySlots(uuid, doctorUuid, fromDt, toDt, email()));
    }

    @PostMapping(ApiUrl.CLINIC_DOCTOR_INVITE)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN)
    public ResponseEntity<SuccessResponse<DoctorInviteModel>> inviteDoctor(@PathVariable String uuid,
            @RequestBody @Valid DoctorInviteRequest request) {
        return success(clinicService.inviteDoctor(uuid, request, email()));
    }

    @GetMapping(ApiUrl.CLINIC_DOCTOR_LOOKUP)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN)
    public ResponseEntity<SuccessResponse<DoctorLookupModel>> lookupDoctor(@RequestParam String uuid) {
        return success(clinicService.lookupDoctor(uuid, email()));
    }

    @GetMapping(ApiUrl.CLINIC_DOCTOR_INVITES)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN)
    public ResponseEntity<SuccessResponse<List<DoctorInviteModel>>> doctorInvites(@PathVariable String uuid) {
        return success(clinicService.listDoctorInvites(uuid, email()));
    }

    @PostMapping(ApiUrl.CLINIC_DOCTOR_INVITE_REVOKE)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN)
    public ResponseEntity<SuccessResponse<Void>> revokeDoctorInvite(@PathVariable String uuid,
            @PathVariable String inviteUuid) {
        clinicService.revokeDoctorInvite(uuid, inviteUuid, email());
        return success(null);
    }

    @PostMapping(ApiUrl.CLINIC_DOCTOR_INVITE_REMIND)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN)
    public ResponseEntity<SuccessResponse<DoctorInviteModel>> remindDoctorInvite(@PathVariable String uuid,
            @PathVariable String inviteUuid) {
        return success(clinicService.remindDoctorInvite(uuid, inviteUuid, email()));
    }

    @GetMapping(ApiUrl.CLINIC_MY_INVITES)
    @PreAuthorize(KeyConstant.IS_AUTHENTICATED)
    public ResponseEntity<SuccessResponse<List<DoctorInviteModel>>> myPendingInvites() {
        return success(clinicService.listMyPendingInvites(email()));
    }

    @GetMapping(ApiUrl.CLINIC_INVITE_BY_TOKEN)
    public ResponseEntity<SuccessResponse<DoctorInvitePreview>> previewInvite(@PathVariable String token) {
        return success(clinicService.previewInvite(token));
    }

    @PostMapping(ApiUrl.CLINIC_INVITE_ACCEPT)
    @PreAuthorize(KeyConstant.IS_AUTHENTICATED)
    public ResponseEntity<SuccessResponse<DoctorModel>> acceptInvite(@PathVariable String token) {
        return success(clinicService.acceptInvite(token, email()));
    }

    @PostMapping(ApiUrl.CLINIC_INVITE_REJECT)
    @PreAuthorize(KeyConstant.IS_AUTHENTICATED)
    public ResponseEntity<SuccessResponse<Void>> rejectInvite(@PathVariable String token) {
        clinicService.rejectInvite(token, email());
        return success(null);
    }

    @PostMapping(ApiUrl.CLINIC_STAFF_INVITE)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN)
    public ResponseEntity<SuccessResponse<StaffInviteModel>> inviteStaff(@PathVariable String uuid,
            @RequestBody @Valid StaffInviteRequest request) {
        return success(clinicService.inviteStaff(uuid, request, email()));
    }

    @GetMapping(ApiUrl.CLINIC_STAFF)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN)
    public ResponseEntity<SuccessResponse<List<StaffMemberModel>>> staff(@PathVariable String uuid) {
        return success(clinicService.listStaff(uuid, email()));
    }

    @GetMapping(ApiUrl.CLINIC_STAFF_INVITES)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN)
    public ResponseEntity<SuccessResponse<List<StaffInviteModel>>> staffInvites(@PathVariable String uuid) {
        return success(clinicService.listStaffInvites(uuid, email()));
    }

    @PostMapping(ApiUrl.CLINIC_STAFF_INVITE_REVOKE)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN)
    public ResponseEntity<SuccessResponse<Void>> revokeStaffInvite(@PathVariable String uuid,
            @PathVariable String inviteUuid) {
        clinicService.revokeStaffInvite(uuid, inviteUuid, email());
        return success(null);
    }

    @PostMapping(ApiUrl.CLINIC_STAFF_DISABLE)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN)
    public ResponseEntity<SuccessResponse<Void>> disableStaff(@PathVariable String uuid,
            @PathVariable String userUuid) {
        clinicService.disableStaff(uuid, userUuid, email());
        return success(null);
    }

    @PatchMapping(ApiUrl.CLINIC_STAFF_INVENTORY)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN)
    public ResponseEntity<SuccessResponse<StaffMemberModel>> updateStaffInventoryAccess(@PathVariable String uuid,
            @PathVariable String userUuid, @RequestBody @Valid StaffInventoryAccessRequest request) {
        return success(clinicService.updateStaffInventoryAccess(uuid, userUuid, request.canEditInventory(), email()));
    }

    @PatchMapping(ApiUrl.CLINIC_DOCTOR_INVENTORY)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN)
    public ResponseEntity<SuccessResponse<DoctorModel>> updateDoctorInventoryAccess(@PathVariable String uuid,
            @PathVariable String doctorUuid, @RequestBody @Valid StaffInventoryAccessRequest request) {
        return success(clinicService.updateDoctorInventoryAccess(uuid, doctorUuid, request.canEditInventory(), email()));
    }

    @PatchMapping(ApiUrl.CLINIC_STAFF_MESSAGING)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN)
    public ResponseEntity<SuccessResponse<StaffMemberModel>> updateStaffMessagingAccess(
            @PathVariable String uuid, @PathVariable String userUuid,
            @RequestBody @Valid MessagingAccessRequest request) {
        return success(clinicService.updateStaffMessagingAccess(
                uuid, userUuid, request.canUseMessaging(), email()));
    }

    @PatchMapping(ApiUrl.CLINIC_DOCTOR_MESSAGING)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN)
    public ResponseEntity<SuccessResponse<DoctorModel>> updateDoctorMessagingAccess(
            @PathVariable String uuid, @PathVariable String doctorUuid,
            @RequestBody @Valid MessagingAccessRequest request) {
        return success(clinicService.updateDoctorMessagingAccess(
                uuid, doctorUuid, request.canUseMessaging(), email()));
    }

    @GetMapping(ApiUrl.CLINIC_STAFF_INVITE_BY_TOKEN)
    public ResponseEntity<SuccessResponse<StaffInvitePreview>> previewStaffInvite(@PathVariable String token) {
        return success(clinicService.previewStaffInvite(token));
    }

    @PostMapping(ApiUrl.CLINIC_STAFF_INVITE_COMPLETE)
    public ResponseEntity<SuccessResponse<StaffMemberModel>> completeStaffInvite(@PathVariable String token,
            @RequestBody @Valid StaffInviteCompleteRequest request) {
        return success(clinicService.completeStaffInvite(token, request));
    }

    @GetMapping(ApiUrl.CLINIC_PATIENTS)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<List<PatientModel>>> patients(@PathVariable String uuid) {
        return success(clinicService.patients(uuid, email()));
    }

    @PostMapping(ApiUrl.CLINIC_PATIENTS)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN + " or " + KeyConstant.IS_ROLE_CLINIC_STAFF + " or "
            + KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<PatientDetailModel>> addPatient(@PathVariable String uuid,
            @RequestBody @Valid AddPatientRequest request) {
        return success(clinicService.addPatient(uuid, request, email()));
    }

    @GetMapping(ApiUrl.CLINIC_PATIENT_DETAIL)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<PatientDetailModel>> patient(@PathVariable String uuid,
            @PathVariable String petUuid) {
        return success(clinicService.patientDetail(uuid, petUuid, email()));
    }

    @GetMapping(ApiUrl.CLINIC_OWNERS)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<PaginationModel<ClinicOwnerModel>>> owners(@PathVariable String uuid,
            @RequestParam(required = false) String q, @RequestParam(required = false) String by,
            @RequestParam(defaultValue = "1") Integer pageNumber,
            @RequestParam(defaultValue = "20") Integer pageSize) {
        return success(clinicService.pageOwners(uuid, q, email(), emailOrIdOnly(by), appointmentSearch(by),
                appointmentLocal(by),
                pageNumber, pageSize));
    }

    @GetMapping(ApiUrl.CLINIC_USERS_SEARCH)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<List<PlatformUserSearchModel>>> searchUsers(@PathVariable String uuid,
            @RequestParam(required = false) String q, @RequestParam(required = false) String by) {
        return success(clinicService.searchPlatformUsers(uuid, q, email(), emailOrIdOnly(by), appointmentSearch(by)));
    }

    @PostMapping(ApiUrl.CLINIC_OWNER_FROM_USER)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN + " or " + KeyConstant.IS_ROLE_CLINIC_STAFF + " or "
            + KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<ClinicOwnerModel>> ownerFromUser(@PathVariable String uuid,
            @RequestBody @Valid EnsureOwnerFromUserRequest request) {
        return success(clinicService.ensureOwnerFromUser(uuid, request.userUuid(), email()));
    }

    @PostMapping(ApiUrl.CLINIC_OWNER_ATTACH_CONSENT_SEND)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN + " or " + KeyConstant.IS_ROLE_CLINIC_STAFF + " or "
            + KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<MessageResponse>> sendClientAttach(@PathVariable String uuid,
            @RequestBody @Valid ClientAttachSendRequest request) {
        clinicService.sendClientAttachOtp(uuid, request.userUuid(), email());
        return success(new MessageResponse("Confirmation code sent to the owner's email"));
    }

    @PostMapping(ApiUrl.CLINIC_OWNER_ATTACH_CONSENT_VERIFY)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN + " or " + KeyConstant.IS_ROLE_CLINIC_STAFF + " or "
            + KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<MessageResponse>> verifyClientAttach(@PathVariable String uuid,
            @RequestBody @Valid ClientAttachVerifyRequest request) {
        clinicService.verifyClientAttachOtp(uuid, request.userUuid(), request.code(), email());
        return success(new MessageResponse("Owner confirmed clinic attachment"));
    }

    @GetMapping(ApiUrl.CLINIC_OWNER_LOOKUP)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<OwnerEmailLookupModel>> lookupOwnerByEmail(@PathVariable String uuid,
            @RequestParam("q") String ownerEmail) {
        return success(clinicService.lookupOwnerByEmail(uuid, ownerEmail, email()));
    }

    @PostMapping(ApiUrl.CLINIC_OWNER_PET_CONSENT_SEND)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN + " or " + KeyConstant.IS_ROLE_CLINIC_STAFF + " or "
            + KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<MessageResponse>> sendPetConsent(@PathVariable String uuid,
            @PathVariable String ownerUuid, @RequestBody @Valid PetConsentSendRequest request) {
        clinicService.sendPetConsentOtp(uuid, ownerUuid, request.petName(), email());
        return success(new MessageResponse("Consent code sent to owner email"));
    }

    @PostMapping(ApiUrl.CLINIC_OWNER_PET_CONSENT_VERIFY)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN + " or " + KeyConstant.IS_ROLE_CLINIC_STAFF + " or "
            + KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<MessageResponse>> verifyPetConsent(@PathVariable String uuid,
            @PathVariable String ownerUuid, @RequestBody @Valid PetConsentVerifyRequest request) {
        clinicService.verifyPetConsentOtp(uuid, ownerUuid, request.petName(), request.code(), email());
        return success(new MessageResponse("Owner consent verified"));
    }

    @PostMapping(ApiUrl.CLINIC_OWNERS)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN + " or " + KeyConstant.IS_ROLE_CLINIC_STAFF + " or "
            + KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<ClinicOwnerModel>> createOwner(@PathVariable String uuid,
            @RequestBody @Valid CreateOwnerRequest request) {
        return success(clinicService.createOwner(uuid, request, email()));
    }

    @GetMapping(ApiUrl.CLINIC_OWNER_DETAIL)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<ClinicOwnerProfileModel>> ownerProfile(@PathVariable String uuid,
            @PathVariable String ownerUuid) {
        return success(clinicService.ownerProfile(uuid, ownerUuid, email()));
    }

    @PatchMapping(ApiUrl.CLINIC_OWNER_DETAIL)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN + " or " + KeyConstant.IS_ROLE_CLINIC_STAFF + " or "
            + KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<ClinicOwnerModel>> updateOwner(@PathVariable String uuid,
            @PathVariable String ownerUuid, @RequestBody @Valid com.kittyp.clinic.dto.ClinicDtos.UpdateOwnerRequest request) {
        return success(clinicService.updateOwner(uuid, ownerUuid, request, email()));
    }

    @PostMapping(ApiUrl.CLINIC_OWNER_PETS)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN + " or " + KeyConstant.IS_ROLE_CLINIC_STAFF + " or "
            + KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<ClinicPetListModel>> addPetToOwner(@PathVariable String uuid,
            @PathVariable String ownerUuid, @RequestBody @Valid AddOwnerPetRequest request) {
        return success(clinicService.addPetToOwner(uuid, ownerUuid, request, email()));
    }

    @PostMapping(ApiUrl.CLINIC_OWNER_PETS_ADMIT)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN + " or " + KeyConstant.IS_ROLE_CLINIC_STAFF + " or "
            + KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<ClinicOwnerModel>> admitOwnerPets(@PathVariable String uuid,
            @PathVariable String ownerUuid, @RequestBody @Valid AdmitOwnerPetsRequest request) {
        return success(clinicService.admitOwnerPets(uuid, ownerUuid, request.petUuids(), email()));
    }

    @GetMapping(ApiUrl.CLINIC_PETS)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<PaginationModel<ClinicPetListModel>>> pets(@PathVariable String uuid,
            @RequestParam(required = false) String q, @RequestParam(required = false) String by,
            @RequestParam(defaultValue = "1") Integer pageNumber,
            @RequestParam(defaultValue = "20") Integer pageSize) {
        return success(clinicService.pagePets(uuid, q, email(), emailOrIdOnly(by), appointmentSearch(by),
                appointmentLocal(by),
                pageNumber, pageSize));
    }

    @GetMapping(ApiUrl.CLINIC_PET_DETAIL)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<ClinicPetMedicalProfileModel>> petProfile(@PathVariable String uuid,
            @PathVariable String petUuid) {
        return success(clinicService.petMedicalProfile(uuid, petUuid, email()));
    }

    @PostMapping(ApiUrl.CLINIC_PET_ADMIT)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN + " or " + KeyConstant.IS_ROLE_CLINIC_STAFF + " or "
            + KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<ClinicPetListModel>> admitPet(@PathVariable String uuid,
            @PathVariable String petUuid) {
        return success(clinicService.admitPlatformPet(uuid, petUuid, email()));
    }

    @PatchMapping(ApiUrl.CLINIC_PET_DETAIL)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN + " or " + KeyConstant.IS_ROLE_CLINIC_STAFF + " or "
            + KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<ClinicPetListModel>> updatePet(@PathVariable String uuid,
            @PathVariable String petUuid, @RequestBody @Valid AddOwnerPetRequest request) {
        return success(clinicService.updatePet(uuid, petUuid, request, email()));
    }

    @PostMapping(ApiUrl.CLINIC_PET_HIDE)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN + " or " + KeyConstant.IS_ROLE_CLINIC_STAFF + " or "
            + KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<MessageResponse>> hidePet(@PathVariable String uuid,
            @PathVariable String petUuid) {
        clinicService.hidePet(uuid, petUuid, email());
        return success(new MessageResponse("Pet hidden from clinic lists (records kept)"));
    }

    @PostMapping(ApiUrl.CLINIC_OWNER_HIDE)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN + " or " + KeyConstant.IS_ROLE_CLINIC_STAFF + " or "
            + KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<MessageResponse>> hideOwner(@PathVariable String uuid,
            @PathVariable String ownerUuid) {
        clinicService.hideOwner(uuid, ownerUuid, email());
        return success(new MessageResponse("Client hidden from clinic lists (records kept)"));
    }

    @GetMapping(ApiUrl.CLINIC_BOOKINGS)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<PaginationModel<BookingModel>>> bookings(@PathVariable String uuid,
            @RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return success(clinicService.bookings(uuid, status, page, size, email()));
    }

    @PostMapping(ApiUrl.CLINIC_BOOKINGS)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN + " or " + KeyConstant.IS_ROLE_CLINIC_STAFF + " or "
            + KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<BookingModel>> createBooking(@PathVariable String uuid,
            @RequestBody @Valid ScheduleBookingCreateRequest request) {
        return success(visitService.createScheduledBooking(uuid, request, email()));
    }

    @PatchMapping(ApiUrl.CLINIC_BOOKING_BY_UUID)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN + " or " + KeyConstant.IS_ROLE_CLINIC_STAFF + " or "
            + KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<BookingModel>> updateBooking(@PathVariable String uuid,
            @PathVariable String bookingUuid, @RequestBody ScheduleBookingPatchRequest request) {
        return success(visitService.updateScheduledBooking(uuid, bookingUuid, request, email()));
    }

    @GetMapping(ApiUrl.CLINIC_RETENTION_ALERTS)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<PaginationModel<RetentionAlertModel>>> retentionAlerts(@PathVariable String uuid,
            @RequestParam(defaultValue = KeyConstant.PAGE_NUMBER) Integer pageNumber,
            @RequestParam(defaultValue = KeyConstant.PAGE_SIZE) Integer pageSize,
            @RequestParam(required = false) String status, @RequestParam(required = false) String type) {
        return success(clinicService.retentionAlerts(uuid, pageNumber, pageSize, status, type, email()));
    }

    @PostMapping(ApiUrl.CLINIC_RETENTION_ALERT_NOTIFY)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<Void>> notifyAlert(@PathVariable String uuid, @PathVariable String alertId) {
        clinicService.notifyAlert(uuid, alertId, email());
        return success(null);
    }

    @GetMapping(ApiUrl.CLINIC_PATIENT_HEALTH_EVENTS)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<List<HealthEventModel>>> healthEvents(@PathVariable String uuid,
            @PathVariable String petUuid) {
        return success(clinicService.healthEvents(uuid, petUuid, email()));
    }

    @PostMapping(ApiUrl.CLINIC_PATIENT_HEALTH_EVENTS)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<HealthEventModel>> createHealthEvent(@PathVariable String uuid,
            @PathVariable String petUuid, @RequestBody @Valid HealthEventRequest request) {
        return success(clinicService.createHealthEvent(uuid, petUuid, request, email()));
    }

    @PostMapping(ApiUrl.CLINIC_PET_RECORDS)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<HealthEventModel>> createClinicalRecord(@PathVariable String uuid,
            @PathVariable String petUuid, @RequestBody @Valid ClinicalRecordRequest request) {
        return success(clinicService.createClinicalRecord(uuid, petUuid, request, email()));
    }

    @GetMapping(ApiUrl.CLINIC_VACCINE_CATALOG)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<List<VaccineCatalogModel>>> vaccineCatalog(@PathVariable String uuid,
            @RequestParam(required = false) String species) {
        return success(clinicService.vaccineCatalog(uuid, species, email()));
    }

    @PostMapping(ApiUrl.CLINIC_PET_VACCINES)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<VaccineScheduleModel>> addVaccineDue(@PathVariable String uuid,
            @PathVariable String petUuid, @RequestBody @Valid AddVaccineDueRequest request) {
        return success(clinicService.addVaccineDue(uuid, petUuid, request, email()));
    }

    @PatchMapping(ApiUrl.CLINIC_PET_VACCINE)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<VaccineScheduleModel>> markVaccineGiven(@PathVariable String uuid,
            @PathVariable String petUuid, @PathVariable Long scheduleId,
            @RequestBody(required = false) MarkVaccineGivenRequest request) {
        return success(clinicService.markVaccineGiven(uuid, petUuid, scheduleId,
                request == null ? new MarkVaccineGivenRequest(null, null) : request, email()));
    }

    @PutMapping(ApiUrl.CLINIC_PET_VACCINE)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<VaccineScheduleModel>> updateVaccine(
            @PathVariable String uuid,
            @PathVariable String petUuid,
            @PathVariable Long scheduleId,
            @RequestBody @Valid UpdateVaccineRequest request) {
        return success(clinicService.updateVaccine(uuid, petUuid, scheduleId, request, email()));
    }

    @DeleteMapping(ApiUrl.CLINIC_PET_VACCINE)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<String>> deleteVaccine(
            @PathVariable String uuid,
            @PathVariable String petUuid,
            @PathVariable Long scheduleId) {
        clinicService.deleteVaccine(uuid, petUuid, scheduleId, email());
        return success("Vaccine schedule deleted");
    }

    @PostMapping(ApiUrl.CLINIC_SHUTDOWN)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN)
    public ResponseEntity<SuccessResponse<ClinicModel>> shutdown(@PathVariable String uuid) {
        return success(clinicService.shutdown(uuid, email()));
    }

    @PostMapping(ApiUrl.CLINIC_REOPEN)
    @PreAuthorize(KeyConstant.IS_ROLE_CLINIC_ADMIN)
    public ResponseEntity<SuccessResponse<ClinicModel>> reopen(@PathVariable String uuid) {
        return success(clinicService.reopen(uuid, email()));
    }

    @GetMapping(ApiUrl.CLINIC_STATS)
    @PreAuthorize(CLINIC_ACCESS)
    public ResponseEntity<SuccessResponse<ClinicStatsModel>> stats(@PathVariable String uuid) {
        return success(clinicService.stats(uuid, email()));
    }

    private String email() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }

    private static boolean emailOrIdOnly(String by) {
        return "emailOrId".equalsIgnoreCase(by);
    }

    private static boolean appointmentSearch(String by) {
        return "appointment".equalsIgnoreCase(by);
    }

    private static boolean appointmentLocal(String by) {
        return "appointmentLocal".equalsIgnoreCase(by);
    }

    private <T> ResponseEntity<SuccessResponse<T>> success(T data) {
        return responseBuilder.buildSuccessResponse(data, ResponseMessage.SUCCESS, HttpStatus.OK);
    }
}
