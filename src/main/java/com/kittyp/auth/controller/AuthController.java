/**
 * @author rrohan419@gmail.com
 */
package com.kittyp.auth.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

import com.kittyp.auth.dto.SignupOtpSendRequest;
import com.kittyp.auth.dto.SignupOtpVerifyRequest;
import com.kittyp.auth.dto.SocialSso;
import com.kittyp.auth.service.AuthService;
import com.kittyp.auth.util.RefreshTokenCookie;
import com.kittyp.common.exception.CustomException;
import com.kittyp.common.constants.ApiUrl;
import com.kittyp.common.constants.ResponseMessage;
import com.kittyp.common.dto.ApiResponse;
import com.kittyp.common.dto.LoginRequestDto;
import com.kittyp.common.dto.PublicSignupRequestDto;
import com.kittyp.common.dto.SignupClinicRequestDto;
import com.kittyp.common.dto.SignupDoctorRequestDto;
import com.kittyp.common.dto.SuccessResponse;
import com.kittyp.common.model.JwtResponseModel;
import com.kittyp.common.util.ClientIp;
import com.kittyp.common.model.MessageResponse;
import com.kittyp.vetregistry.dto.VetRegistryModels;
import com.kittyp.vetregistry.service.VeterinaryRegistrationVerificationService;
import com.kittyp.user.dto.UpdatePasswordDto;
import com.kittyp.user.service.UserService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * @author rrohan419@gmail.com
 */
@RestController
@RequestMapping(ApiUrl.BASE_URL)
@RequiredArgsConstructor
public class AuthController {

	private final AuthService authService;
	private final ApiResponse<?> responseBuilder;
	private final UserService userService;
	private final RefreshTokenCookie refreshTokenCookie;
	private final VeterinaryRegistrationVerificationService veterinaryRegistrationVerificationService;

	@PostMapping(ApiUrl.SIGNIN)
	public ResponseEntity<SuccessResponse<JwtResponseModel>> authenticateUser(
			@Valid @RequestBody LoginRequestDto loginRequest,
			HttpServletRequest request,
			HttpServletResponse httpResponse) {

		JwtResponseModel response = authService.loginUser(loginRequest, ClientIp.from(request));
		refreshTokenCookie.write(httpResponse, response.getRefreshToken());

		return responseBuilder.buildSuccessResponse(response, ResponseMessage.SUCCESS, HttpStatus.OK);
	}

	@PostMapping(ApiUrl.SIGNUP)
	public ResponseEntity<SuccessResponse<MessageResponse>> registerUser(
			@Valid @RequestBody PublicSignupRequestDto signUpRequest) {
		MessageResponse response = authService.register(signUpRequest);

		return responseBuilder.buildSuccessResponse(response, ResponseMessage.SUCCESS, HttpStatus.OK);
	}

	@PostMapping(ApiUrl.SIGNUP_DOCTOR)
	public ResponseEntity<SuccessResponse<MessageResponse>> registerDoctor(
			@Valid @RequestBody SignupDoctorRequestDto signUpRequest) {
		MessageResponse response = authService.registerDoctor(signUpRequest);

		return responseBuilder.buildSuccessResponse(response, ResponseMessage.SUCCESS, HttpStatus.OK);
	}

	@PostMapping(ApiUrl.SIGNUP_DOCTOR_VERIFY_REGISTRATION)
	public ResponseEntity<SuccessResponse<VetRegistryModels.VerificationResult>> verifyDoctorRegistrationOnSignup(
			@Valid @RequestBody VetRegistryModels.VerifyRequest request,
			HttpServletRequest httpRequest) {
		veterinaryRegistrationVerificationService.enforceSignupRateLimit(ClientIp.from(httpRequest));
		return responseBuilder.buildSuccessResponse(
				veterinaryRegistrationVerificationService.previewForSignup(request),
				ResponseMessage.SUCCESS, HttpStatus.OK);
	}

	@PostMapping(ApiUrl.SIGNUP_CLINIC)
	public ResponseEntity<SuccessResponse<MessageResponse>> registerClinic(
			@Valid @RequestBody SignupClinicRequestDto signUpRequest) {
		MessageResponse response = authService.registerClinic(signUpRequest);

		return responseBuilder.buildSuccessResponse(response, ResponseMessage.SUCCESS, HttpStatus.OK);
	}

	@PostMapping(ApiUrl.SIGNUP_OTP_SEND)
	public ResponseEntity<SuccessResponse<MessageResponse>> sendSignupOtp(
			@Valid @RequestBody SignupOtpSendRequest request) {
		return responseBuilder.buildSuccessResponse(authService.sendSignupOtp(request), ResponseMessage.SUCCESS,
				HttpStatus.OK);
	}

	@PostMapping(ApiUrl.SIGNUP_OTP_VERIFY)
	public ResponseEntity<SuccessResponse<Map<String, Boolean>>> verifySignupOtp(
			@Valid @RequestBody SignupOtpVerifyRequest request) {
		return responseBuilder.buildSuccessResponse(authService.verifySignupOtp(request), ResponseMessage.SUCCESS,
				HttpStatus.OK);
	}

	@GetMapping(ApiUrl.SIGNUP_INVITE_VALIDATE)
	public ResponseEntity<SuccessResponse<Map<String, String>>> validatePetParentSignupInvite(
			@RequestParam String token) {
		return responseBuilder.buildSuccessResponse(authService.validatePetParentSignupInvite(token),
				ResponseMessage.SUCCESS, HttpStatus.OK);
	}

	@PostMapping(ApiUrl.SOCIAL_SSO)
	public ResponseEntity<SuccessResponse<JwtResponseModel>> socialSso(@RequestBody SocialSso socialSso,
			HttpServletResponse httpResponse) {
		JwtResponseModel response = authService.googleUserSignin(socialSso);
		refreshTokenCookie.write(httpResponse, response.getRefreshToken());
		return responseBuilder.buildSuccessResponse(response, ResponseMessage.SUCCESS, HttpStatus.OK);
	}

	@GetMapping(ApiUrl.VERIFY_CODE)
	public ResponseEntity<SuccessResponse<Boolean>> verifyRestCode(@RequestParam String code,
			@RequestParam String email) {
		Boolean response = userService.verifyResetPasswordCode(code, email);

		return responseBuilder.buildSuccessResponse(response, ResponseMessage.SUCCESS, HttpStatus.OK);
	}

	@PostMapping(ApiUrl.USER_PASSWORD_RESET)
	public ResponseEntity<SuccessResponse<Boolean>> updatePassword(
			@Valid @RequestBody UpdatePasswordDto updatePasswordDto) {

		Boolean response = userService.updatePassword(updatePasswordDto);
		return responseBuilder.buildSuccessResponse(response, ResponseMessage.SUCCESS, HttpStatus.OK);
	}

	@GetMapping(ApiUrl.SEND_CODE)
	public ResponseEntity<SuccessResponse<Boolean>> sendResetPasswordCode(@RequestParam String email) {
		// Always return success to prevent email enumeration
		userService.sendResetPasswordCode(email);
		return responseBuilder.buildSuccessResponse(true, ResponseMessage.SUCCESS, HttpStatus.OK);
	}

	@PostMapping(ApiUrl.REFRESH_CODE)
	public ResponseEntity<SuccessResponse<JwtResponseModel>> refreshToken(
			@CookieValue(name = RefreshTokenCookie.NAME, required = false) String refreshToken,
			HttpServletResponse httpResponse) {

		JwtResponseModel response;
		try {
			response = authService.refreshAccessToken(refreshToken);
		} catch (CustomException ex) {
			refreshTokenCookie.clear(httpResponse);
			throw ex;
		}

		// Null when a concurrent refresh already delivered the new cookie.
		if (response.getRefreshToken() != null) {
			refreshTokenCookie.write(httpResponse, response.getRefreshToken());
		}

		return responseBuilder.buildSuccessResponse(
				response,
				ResponseMessage.SUCCESS,
				HttpStatus.OK);
	}

	@PostMapping(ApiUrl.LOGOUT)
	public ResponseEntity<SuccessResponse<Boolean>> logout(
			@CookieValue(name = RefreshTokenCookie.NAME, required = false) String refreshToken,
			HttpServletResponse httpResponse) {
		authService.logout(refreshToken);
		refreshTokenCookie.clear(httpResponse);
		return responseBuilder.buildSuccessResponse(true, ResponseMessage.SUCCESS, HttpStatus.OK);
	}
}
