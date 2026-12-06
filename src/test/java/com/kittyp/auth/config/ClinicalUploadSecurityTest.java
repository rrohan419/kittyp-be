package com.kittyp.auth.config;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.userdetails.User;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.kittyp.auth.util.AuthEntryPointJwt;
import com.kittyp.auth.util.AuthenticationFilter;
import com.kittyp.auth.util.JwtUtils;
import com.kittyp.clinic.service.ClinicService;
import com.kittyp.common.controller.FileStorageController;
import com.kittyp.common.dto.ApiResponse;
import com.kittyp.common.dto.FileUploadRequest;
import com.kittyp.common.service.ImageUploadSanitizer;
import com.kittyp.common.service.S3StorageService;
import com.kittyp.common.util.VerificationCodeService;

import jakarta.servlet.DispatcherType;

@SpringJUnitWebConfig(ClinicalUploadSecurityTest.TestConfig.class)
@TestPropertySource(properties = {
        "jwt.secret=test", "jwt.expiration=1000", "jwt.refresh-expiration=1000", "jwt.audience=test"
})
class ClinicalUploadSecurityTest {
    @Autowired WebApplicationContext context;
    @Autowired JwtUtils jwtUtils;
    @Autowired UserDetailServiceImpl users;
    @Autowired ClinicService clinics;
    @Autowired ImageUploadSanitizer sanitizer;
    @Autowired S3StorageService storage;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        reset(jwtUtils, users, clinics, sanitizer, storage);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void errorDispatchIsNotConvertedToUnauthorizedButDirectRequestsRemainProtected() throws Exception {
        mvc.perform(post("/error").with(request -> {
            request.setDispatcherType(DispatcherType.ERROR);
            return request;
        }))
                .andExpect(status().isInternalServerError());
        mvc.perform(post("/error")).andExpect(status().isUnauthorized());
        mvc.perform(multipart("/api/v1/upload/clinical")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/upload/clinical").with(request -> {
            request.setDispatcherType(DispatcherType.ERROR);
            return request;
        })).andExpect(status().isUnauthorized());
    }

    @Test
    void authenticatedMultipartUploadReachesClinicAuthorizationAndStorage() throws Exception {
        when(jwtUtils.validateJwtToken("valid-token")).thenReturn(true);
        when(jwtUtils.getUserNameFromJwtToken("valid-token")).thenReturn("staff@example.test");
        when(users.loadUserByUsername("staff@example.test"))
                .thenReturn(User.withUsername("staff@example.test").password("unused").roles("CLINIC_STAFF").build());
        when(sanitizer.sanitize(anyString(), any(), anyString()))
                .thenReturn(new FileUploadRequest("certificate.png", new byte[] { 1 }, "image/png"));
        when(storage.uploadMultipleFiles(anyString(), anyList())).thenReturn(List.of("uploaded"));

        mvc.perform(multipart("/api/v1/upload/clinical")
                .file(new MockMultipartFile("files", "certificate.png", "image/png", new byte[] { 1 }))
                .param("clinicUuid", "clinic-1").param("petUuid", "pet-1").param("kind", "vaccines")
                .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk());
        verify(clinics).assertClinicalUploadAllowed("clinic-1", "pet-1", null, "staff@example.test");
        verify(storage).uploadMultipleFiles(anyString(), anyList());
    }

    @Configuration
    @EnableWebMvc
    @Import(SecurityConfig.class)
    static class TestConfig {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper().registerModule(new JavaTimeModule()); }
        @Bean AuthEntryPointJwt authEntryPointJwt(ObjectMapper mapper) { return new AuthEntryPointJwt(mapper); }
        @Bean JwtAccessDeniedHandler accessDeniedHandler(ObjectMapper mapper) { return new JwtAccessDeniedHandler(mapper); }
        @Bean JwtUtils jwtUtils() { return mock(JwtUtils.class); }
        @Bean UserDetailServiceImpl users() { return mock(UserDetailServiceImpl.class); }
        @Bean AuthenticationFilter authenticationFilter(JwtUtils jwt, UserDetailServiceImpl users) {
            return new AuthenticationFilter(jwt, users);
        }
        @Bean ClinicService clinics() { return mock(ClinicService.class); }
        @Bean ImageUploadSanitizer sanitizer() { return mock(ImageUploadSanitizer.class); }
        @Bean S3StorageService storage() { return mock(S3StorageService.class); }
        @Bean VerificationCodeService verification() { return mock(VerificationCodeService.class); }
        @Bean ApiResponse<?> apiResponse() { return new ApiResponse<>(); }
        @Bean FileStorageController fileStorageController(ApiResponse<?> response, S3StorageService storage,
                VerificationCodeService verification, ImageUploadSanitizer sanitizer, ClinicService clinics) {
            return new FileStorageController(response, storage, verification, sanitizer, clinics);
        }
        @Bean ErrorController errorController() { return new ErrorController(); }
    }

    @RestController
    static class ErrorController {
        @RequestMapping("/error")
        ResponseEntity<Void> error() { return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build(); }
    }
}
