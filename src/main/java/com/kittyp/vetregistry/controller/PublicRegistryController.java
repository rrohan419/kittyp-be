package com.kittyp.vetregistry.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.kittyp.common.constants.ApiUrl;
import com.kittyp.common.constants.ResponseMessage;
import com.kittyp.common.dto.ApiResponse;
import com.kittyp.common.dto.SuccessResponse;
import com.kittyp.vetregistry.dto.VetRegistryModels.CouncilPublicDto;
import com.kittyp.vetregistry.service.RegistrySyncService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping(ApiUrl.BASE_URL)
@RequiredArgsConstructor
public class PublicRegistryController {

    private final RegistrySyncService registrySyncService;
    private final ApiResponse<?> responseBuilder;

    @GetMapping(ApiUrl.PUBLIC_VETERINARY_COUNCILS)
    public ResponseEntity<SuccessResponse<List<CouncilPublicDto>>> listCouncils() {
        return responseBuilder.buildSuccessResponse(
                registrySyncService.listPublicCouncils(),
                ResponseMessage.SUCCESS,
                HttpStatus.OK);
    }
}
