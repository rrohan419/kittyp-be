package com.kittyp.notification.controller;

import java.security.Principal;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.kittyp.common.constants.ApiUrl;
import com.kittyp.common.constants.ResponseMessage;
import com.kittyp.common.dto.ApiResponse;
import com.kittyp.common.dto.SuccessResponse;
import com.kittyp.notification.model.NotificationDtos.InboxNotification;
import com.kittyp.notification.model.NotificationDtos.InboxPage;
import com.kittyp.notification.model.NotificationDtos.PreferenceModel;
import com.kittyp.notification.model.NotificationDtos.PreferenceRequest;
import com.kittyp.notification.model.NotificationDtos.UnreadCount;
import com.kittyp.notification.service.InAppNotificationService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping(ApiUrl.BASE_URL + "/notifications")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class NotificationController {
    private final InAppNotificationService notificationService;
    private final ApiResponse<?> response;

    @GetMapping
    public ResponseEntity<SuccessResponse<InboxPage>> inbox(
            Principal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "false") boolean unreadOnly) {
        return response.buildSuccessResponse(
                notificationService.inbox(principal.getName(), page, size, unreadOnly),
                ResponseMessage.SUCCESS, HttpStatus.OK);
    }

    @GetMapping("/unread-count")
    public ResponseEntity<SuccessResponse<UnreadCount>> unreadCount(Principal principal) {
        return response.buildSuccessResponse(
                notificationService.unreadCount(principal.getName()), ResponseMessage.SUCCESS, HttpStatus.OK);
    }

    @PatchMapping("/{id}/read")
    public ResponseEntity<SuccessResponse<InboxNotification>> markRead(
            Principal principal, @PathVariable Long id) {
        return response.buildSuccessResponse(
                notificationService.markRead(principal.getName(), id), ResponseMessage.SUCCESS, HttpStatus.OK);
    }

    @PatchMapping("/read-all")
    public ResponseEntity<SuccessResponse<UnreadCount>> markAllRead(Principal principal) {
        return response.buildSuccessResponse(
                notificationService.markAllRead(principal.getName()), ResponseMessage.SUCCESS, HttpStatus.OK);
    }

    @GetMapping("/preferences")
    public ResponseEntity<SuccessResponse<List<PreferenceModel>>> preferences(Principal principal) {
        return response.buildSuccessResponse(
                notificationService.preferences(principal.getName()), ResponseMessage.SUCCESS, HttpStatus.OK);
    }

    @PutMapping("/preferences")
    public ResponseEntity<SuccessResponse<List<PreferenceModel>>> putPreferences(
            Principal principal, @Valid @RequestBody List<@Valid PreferenceRequest> requests) {
        return response.buildSuccessResponse(
                notificationService.putPreferences(principal.getName(), requests),
                ResponseMessage.SUCCESS, HttpStatus.OK);
    }
}
