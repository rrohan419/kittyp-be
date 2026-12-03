package com.kittyp.visit.service;

import java.io.IOException;
import java.time.Duration;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.kittyp.clinic.repository.ClinicDoctorRepository;
import com.kittyp.common.exception.CustomException;
import com.kittyp.common.exception.ResourceNotFoundException;
import com.kittyp.common.service.ImageUploadSanitizer;
import com.kittyp.common.service.ImageUploadSanitizer.PrescriptionImage;
import com.kittyp.common.service.S3StorageService;
import com.kittyp.common.util.ClinicalObjectKeys;
import com.kittyp.doctor.entity.DoctorProfile;
import com.kittyp.doctor.dao.DoctorProfileDao;
import com.kittyp.user.dao.UserDao;
import com.kittyp.user.entity.User;
import com.kittyp.visit.dao.VisitDao;
import com.kittyp.visit.dto.VisitDtos.VisitPrescriptionPhotoModel;
import com.kittyp.visit.entity.Visit;
import com.kittyp.visit.entity.VisitPrescriptionAttachment;
import com.kittyp.visit.enums.VisitStatus;
import com.kittyp.visit.repository.VisitPrescriptionAttachmentRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class VisitPrescriptionPhotoService {

    private static final long MAX_UPLOAD_BYTES = 15 * 1024 * 1024;
    private static final int MAX_PHOTOS = 5;
    private static final Set<String> SOURCE_TYPES = Set.of(
            "image/jpeg", "image/jpg", "image/png", "image/webp", "image/heic", "image/heif",
            "image/heic-sequence", "image/heif-sequence");

    private final VisitDao visitDao;
    private final UserDao userDao;
    private final DoctorProfileDao doctorProfileDao;
    private final ClinicDoctorRepository clinicDoctorRepository;
    private final VisitPrescriptionAttachmentRepository attachmentRepository;
    private final ImageUploadSanitizer imageUploadSanitizer;
    private final S3StorageService s3StorageService;

    @Transactional
    public List<VisitPrescriptionPhotoModel> upload(String visitUuid, List<MultipartFile> files, String email) {
        Visit visit = requireEditableDoctorVisit(visitUuid, email);
        validateUploads(files);

        List<VisitPrescriptionAttachment> existing =
                attachmentRepository.findByVisit_IdAndIsActiveTrueOrderByPageNumberAsc(visit.getId());
        if (existing.size() + files.size() > MAX_PHOTOS) {
            throw new CustomException("A visit can have at most 5 prescription photos", HttpStatus.BAD_REQUEST);
        }

        User uploader = userDao.userByEmail(email);
        List<String> uploadedKeys = new ArrayList<>();
        int pageNumber = existing.isEmpty() ? 1 : existing.get(existing.size() - 1).getPageNumber() + 1;
        try {
            for (MultipartFile file : files) {
                String sourceType = file.getContentType() == null ? ""
                        : file.getContentType().toLowerCase(Locale.ROOT);
                if (sourceType.contains("heic") || sourceType.contains("heif")
                        || safeFileName(file.getOriginalFilename()).toLowerCase(Locale.ROOT).endsWith(".heic")
                        || safeFileName(file.getOriginalFilename()).toLowerCase(Locale.ROOT).endsWith(".heif")) {
                    throw new CustomException(
                            "Apple HEIC/HEIF photos must be converted to JPEG before upload.",
                            HttpStatus.BAD_REQUEST);
                }
                PrescriptionImage image;
                try {
                    image = imageUploadSanitizer.compressPrescription(
                            safeFileName(file.getOriginalFilename()), file.getBytes(), file.getContentType());
                } catch (IOException e) {
                    throw new CustomException("Failed to read prescription photo", HttpStatus.BAD_REQUEST, e);
                }

                String id = UUID.randomUUID().toString();
                String key = ClinicalObjectKeys.folder(
                        visit.getClinic().getUuid(), visit.getPet().getUuid(), "prescriptions", YearMonth.now())
                        + "/" + ClinicalObjectKeys.visitAnchor(visit.getUuid()) + "/" + id + ".jpg";
                s3StorageService.uploadUserObject(key, image.data(), "image/jpeg");
                uploadedKeys.add(key);
                VisitPrescriptionAttachment attachment = VisitPrescriptionAttachment.builder()
                        .uuid(id)
                        .visit(visit)
                        .objectKey(key)
                        .pageNumber(pageNumber++)
                        .originalFileName(safeFileName(file.getOriginalFilename()))
                        .contentType("image/jpeg")
                        .originalSizeBytes(file.getSize())
                        .storedSizeBytes((long) image.data().length)
                        .width(image.width())
                        .height(image.height())
                        .uploadedByUserId(uploader.getId())
                        .build();
                attachmentRepository.save(attachment);
            }
            attachmentRepository.flush();
            return modelsFor(visit);
        } catch (RuntimeException failure) {
            for (String key : uploadedKeys) {
                try {
                    s3StorageService.deleteUserFileFromS3(key);
                } catch (RuntimeException cleanupFailure) {
                    log.error("Failed to clean prescription object {}", key, cleanupFailure);
                }
            }
            throw failure;
        }
    }

    @Transactional(readOnly = true)
    public List<VisitPrescriptionPhotoModel> listForVisit(Visit visit) {
        return modelsFor(visit);
    }

    @Transactional
    public void delete(String visitUuid, String attachmentUuid, String email) {
        requireEditableDoctorVisit(visitUuid, email);
        VisitPrescriptionAttachment attachment = attachmentRepository
                .findByUuidAndVisit_UuidAndIsActiveTrue(attachmentUuid, visitUuid)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "prescription photo", "uuid", attachmentUuid));
        attachment.setIsActive(false);
        attachmentRepository.save(attachment);
        s3StorageService.deleteUserFileFromS3(attachment.getObjectKey());
    }

    private Visit requireEditableDoctorVisit(String visitUuid, String email) {
        Visit visit = visitDao.findByUuid(visitUuid)
                .orElseThrow(() -> new ResourceNotFoundException("visit", "uuid", visitUuid));
        DoctorProfile profile = requireDoctorProfile(email);
        if (!clinicDoctorRepository.existsByClinic_IdAndDoctor_User_IdAndIsActiveTrue(
                visit.getClinic().getId(), profile.getUser().getId())) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "You are not a doctor at this clinic");
        }
        if (visit.getDoctor() != null && !visit.getDoctor().getId().equals(profile.getId())) {
            throw new CustomException("This visit is assigned to another doctor", HttpStatus.FORBIDDEN);
        }
        if (visit.getDoctor() == null) {
            visit.setDoctor(profile);
            visitDao.save(visit);
        }
        if (visit.getStatus() != VisitStatus.WAITLIST
                && visit.getStatus() != VisitStatus.CHECKED_IN
                && visit.getStatus() != VisitStatus.IN_PROGRESS) {
            throw new CustomException(
                    "Prescription photos can no longer be changed after treatment is finished.",
                    HttpStatus.BAD_REQUEST);
        }
        return visit;
    }

    private DoctorProfile requireDoctorProfile(String email) {
        User user = userDao.userByEmail(email);
        DoctorProfile profile = doctorProfileDao.findByUserId(user.getId());
        if (profile == null) {
            throw new CustomException("Doctor profile not found", HttpStatus.NOT_FOUND);
        }
        return profile;
    }

    private void validateUploads(List<MultipartFile> files) {
        if (files == null || files.isEmpty()) {
            throw new CustomException("At least one prescription photo is required", HttpStatus.BAD_REQUEST);
        }
        if (files.size() > MAX_PHOTOS) {
            throw new CustomException("Maximum 5 prescription photos allowed", HttpStatus.BAD_REQUEST);
        }
        for (MultipartFile file : files) {
            if (file == null || file.isEmpty() || file.getSize() > MAX_UPLOAD_BYTES) {
                throw new CustomException("Each prescription photo must be non-empty and at most 15MB",
                        HttpStatus.BAD_REQUEST);
            }
            String type = file.getContentType() == null ? ""
                    : file.getContentType().toLowerCase(Locale.ROOT).split(";", 2)[0].trim();
            if (!SOURCE_TYPES.contains(type)) {
                throw new CustomException(
                        "Unsupported photo. Use JPEG, PNG, WebP, HEIC, or HEIF.", HttpStatus.BAD_REQUEST);
            }
        }
    }

    private List<VisitPrescriptionPhotoModel> modelsFor(Visit visit) {
        return attachmentRepository.findByVisit_IdAndIsActiveTrueOrderByPageNumberAsc(visit.getId())
                .stream()
                .map(attachment -> new VisitPrescriptionPhotoModel(
                        attachment.getUuid(),
                        attachment.getPageNumber(),
                        attachment.getOriginalFileName(),
                        attachment.getContentType(),
                        attachment.getStoredSizeBytes(),
                        attachment.getWidth(),
                        attachment.getHeight(),
                        s3StorageService.presignedUserObjectUrl(
                                attachment.getObjectKey(), Duration.ofMinutes(10)).toString(),
                        attachment.getCreatedAt()))
                .toList();
    }

    private static String safeFileName(String name) {
        String base = name == null || name.isBlank() ? "prescription.jpg" : name.trim();
        int slash = Math.max(base.lastIndexOf('/'), base.lastIndexOf('\\'));
        if (slash >= 0) {
            base = base.substring(slash + 1);
        }
        return base.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
