package com.kittyp.vetregistry.controller;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.kittyp.common.constants.ApiUrl;
import com.kittyp.common.constants.KeyConstant;
import com.kittyp.common.constants.ResponseMessage;
import com.kittyp.common.dto.ApiResponse;
import com.kittyp.common.dto.SuccessResponse;
import com.kittyp.user.dao.UserDao;
import com.kittyp.user.entity.User;
import com.kittyp.vetregistry.dto.VetRegistryModels.CouncilAdminDto;
import com.kittyp.vetregistry.dto.VetRegistryModels.OfficialStatus;
import com.kittyp.vetregistry.dto.VetRegistryModels.RecordHistoryDto;
import com.kittyp.vetregistry.dto.VetRegistryModels.RegistryRecordDto;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncRunDto;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncRunStatus;
import com.kittyp.vetregistry.service.RegistrySyncService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping(ApiUrl.BASE_URL)
@RequiredArgsConstructor
public class AdminRegistryController {

    private static final int MAX_PAGE_SIZE = 100;

    private final RegistrySyncService registrySyncService;
    private final UserDao userDao;
    private final ApiResponse<?> responseBuilder;

    @GetMapping(ApiUrl.ADMIN_REGISTRY_COUNCILS)
    @PreAuthorize(KeyConstant.IS_ROLE_ADMIN_OR_MODERATOR)
    public ResponseEntity<SuccessResponse<List<CouncilAdminDto>>> listCouncils() {
        return responseBuilder.buildSuccessResponse(
                registrySyncService.listAdminCouncils(),
                ResponseMessage.SUCCESS,
                HttpStatus.OK);
    }

    @GetMapping(ApiUrl.ADMIN_REGISTRY_RECORDS)
    @PreAuthorize(KeyConstant.IS_ROLE_ADMIN_OR_MODERATOR)
    public ResponseEntity<SuccessResponse<Page<RegistryRecordDto>>> searchRecords(
            @RequestParam(required = false) String councilCode,
            @RequestParam(required = false) OfficialStatus status,
            @RequestParam(defaultValue = "false") boolean conflictsOnly,
            @RequestParam(defaultValue = "false") boolean presentOnly,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(
                Math.max(0, page),
                Math.max(1, Math.min(size, MAX_PAGE_SIZE)),
                Sort.by(Sort.Direction.ASC, "registrationNumberNormalized"));
        return responseBuilder.buildSuccessResponse(
                registrySyncService.searchRecords(councilCode, status, conflictsOnly, presentOnly, search, pageable),
                ResponseMessage.SUCCESS,
                HttpStatus.OK);
    }

    @GetMapping(ApiUrl.ADMIN_REGISTRY_RECORD_HISTORY)
    @PreAuthorize(KeyConstant.IS_ROLE_ADMIN_OR_MODERATOR)
    public ResponseEntity<SuccessResponse<List<RecordHistoryDto>>> getRecordHistory(@PathVariable Long id) {
        return responseBuilder.buildSuccessResponse(
                registrySyncService.getRecordHistory(id),
                ResponseMessage.SUCCESS,
                HttpStatus.OK);
    }

    @GetMapping(ApiUrl.ADMIN_REGISTRY_SYNC_RUNS)
    @PreAuthorize(KeyConstant.IS_ROLE_ADMIN_OR_MODERATOR)
    public ResponseEntity<SuccessResponse<Page<SyncRunDto>>> listSyncRuns(
            @RequestParam(required = false) String councilCode,
            @RequestParam(required = false) SyncRunStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(
                Math.max(0, page),
                Math.max(1, Math.min(size, MAX_PAGE_SIZE)),
                Sort.by(Sort.Direction.DESC, "startedAt", "id"));
        return responseBuilder.buildSuccessResponse(
                registrySyncService.searchSyncRuns(councilCode, status, pageable),
                ResponseMessage.SUCCESS,
                HttpStatus.OK);
    }

    @PostMapping(ApiUrl.ADMIN_REGISTRY_COUNCIL_SYNC)
    @PreAuthorize(KeyConstant.IS_ROLE_ADMIN)
    public ResponseEntity<SuccessResponse<SyncRunDto>> triggerManualSync(@PathVariable String councilCode) {
        return responseBuilder.buildSuccessResponse(
                registrySyncService.triggerManualSync(councilCode, currentAdmin()),
                ResponseMessage.SUCCESS,
                HttpStatus.OK);
    }

    @PostMapping(value = ApiUrl.ADMIN_REGISTRY_COUNCIL_IMPORT, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(KeyConstant.IS_ROLE_ADMIN)
    public ResponseEntity<SuccessResponse<SyncRunDto>> importRegistryFile(
            @PathVariable String councilCode,
            @RequestParam("file") MultipartFile file) {
        return responseBuilder.buildSuccessResponse(
                registrySyncService.importFile(councilCode, file, currentAdmin()),
                ResponseMessage.SUCCESS,
                HttpStatus.OK);
    }

    private User currentAdmin() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userDao.userByEmail(email);
    }
}
