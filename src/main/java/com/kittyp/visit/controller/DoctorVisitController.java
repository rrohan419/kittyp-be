package com.kittyp.visit.controller;

import java.time.LocalDate;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.MediaType;

import com.kittyp.common.constants.ApiUrl;
import com.kittyp.common.constants.KeyConstant;
import com.kittyp.common.constants.ResponseMessage;
import com.kittyp.common.dto.ApiResponse;
import com.kittyp.common.dto.SuccessResponse;
import com.kittyp.common.model.PaginationModel;
import com.kittyp.visit.dto.VisitDtos.AttendedPatientModel;
import com.kittyp.visit.dto.VisitDtos.PrescriptionFirstRequest;
import com.kittyp.visit.dto.VisitDtos.VisitChartRequest;
import com.kittyp.visit.dto.VisitDtos.VisitModel;
import com.kittyp.visit.dto.VisitDtos.VisitPrescriptionPhotoModel;
import com.kittyp.visit.service.VisitService;
import com.kittyp.visit.service.VisitPrescriptionPhotoService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping(ApiUrl.BASE_URL)
@RequiredArgsConstructor
public class DoctorVisitController {

    private final VisitService visitService;
    private final VisitPrescriptionPhotoService prescriptionPhotoService;
    private final ApiResponse<?> responseBuilder;

    @GetMapping(ApiUrl.DOCTOR_VISITS_MINE)
    @PreAuthorize(KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<List<VisitModel>>> mine(
            @RequestParam(required = false) LocalDate date,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) String clinicUuid) {
        if (from != null || to != null) {
            return success(visitService.listMyDoctorVisitsRange(from, to, clinicUuid, email()));
        }
        return success(visitService.listMyDoctorVisits(date, clinicUuid, email()));
    }

    @GetMapping(ApiUrl.DOCTOR_ATTENDED_PATIENTS)
    @PreAuthorize(KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<PaginationModel<AttendedPatientModel>>> attendedPatients(
            @RequestParam(required = false) String clinicUuid,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = KeyConstant.PAGE_NUMBER) Integer pageNumber,
            @RequestParam(defaultValue = "20") Integer pageSize) {
        return success(visitService.pageMyAttendedPatients(email(), clinicUuid, q, pageNumber, pageSize));
    }

    @PostMapping(ApiUrl.DOCTOR_VISIT_START)
    @PreAuthorize(KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<VisitModel>> start(@PathVariable String visitUuid) {
        return success(visitService.startVisit(visitUuid, email()));
    }

    @PutMapping(ApiUrl.DOCTOR_VISIT_CHART)
    @PreAuthorize(KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<VisitModel>> chart(@PathVariable String visitUuid,
            @RequestBody VisitChartRequest request) {
        return success(visitService.saveChart(visitUuid, request, email()));
    }

    @PostMapping(ApiUrl.DOCTOR_VISIT_PRESCRIPTION_FIRST)
    @PreAuthorize(KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<VisitModel>> prescriptionFirst(
            @Valid @RequestBody PrescriptionFirstRequest request) {
        return success(visitService.createPrescriptionFirst(request, email()));
    }

    @PostMapping(ApiUrl.DOCTOR_VISIT_COMPLETE)
    @PreAuthorize(KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<VisitModel>> complete(@PathVariable String visitUuid) {
        return success(visitService.completeVisit(visitUuid, email()));
    }

    @PostMapping(ApiUrl.DOCTOR_VISIT_RETURN)
    @PreAuthorize(KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<VisitModel>> returnToReception(@PathVariable String visitUuid) {
        return success(visitService.returnToReception(visitUuid, email()));
    }

    @PostMapping(value = "/doctor/visits/{visitUuid}/prescription-photos",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<List<VisitPrescriptionPhotoModel>>> uploadPrescriptionPhotos(
            @PathVariable String visitUuid,
            @RequestParam("files") List<MultipartFile> files) {
        return success(prescriptionPhotoService.upload(visitUuid, files, email()));
    }

    @GetMapping("/doctor/visits/{visitUuid}/prescription-photos")
    @PreAuthorize(KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<List<VisitPrescriptionPhotoModel>>> prescriptionPhotos(
            @PathVariable String visitUuid) {
        VisitModel visit = visitService.getDoctorVisit(visitUuid, email());
        return success(visit.prescriptionPhotos());
    }

    @DeleteMapping("/doctor/visits/{visitUuid}/prescription-photos/{attachmentUuid}")
    @PreAuthorize(KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<String>> deletePrescriptionPhoto(
            @PathVariable String visitUuid,
            @PathVariable String attachmentUuid) {
        prescriptionPhotoService.delete(visitUuid, attachmentUuid, email());
        return success("Prescription photo deleted");
    }

    private String email() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }

    private <T> ResponseEntity<SuccessResponse<T>> success(T data) {
        return responseBuilder.buildSuccessResponse(data, ResponseMessage.SUCCESS, HttpStatus.OK);
    }
}
