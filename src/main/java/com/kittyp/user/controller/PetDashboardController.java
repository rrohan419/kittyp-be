package com.kittyp.user.controller;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.transaction.annotation.Transactional;

import com.kittyp.ai.dao.NutritionPlanDao;
import com.kittyp.common.constants.ApiUrl;
import com.kittyp.common.constants.KeyConstant;
import com.kittyp.common.constants.ResponseMessage;
import com.kittyp.common.dto.ApiResponse;
import com.kittyp.common.dto.SuccessResponse;
import com.kittyp.common.exception.CustomException;
import com.kittyp.common.service.S3StorageService;
import com.kittyp.common.util.ClinicalObjectKeys;
import com.kittyp.nutrition.dao.PetFeedingLogDao;
import com.kittyp.nutrition.enums.FeedingStatus;
import com.kittyp.user.dao.PetDao;
import com.kittyp.user.dao.UserDao;
import com.kittyp.user.dto.PetWeightLogRequest;
import com.kittyp.user.entity.Pet;
import com.kittyp.user.entity.PetWeightLog;
import com.kittyp.user.entity.User;
import com.kittyp.user.models.PetDashboardModel;
import com.kittyp.user.models.ParentVaccinationModel;
import com.kittyp.user.models.ParentVaccinationPageModel;
import com.kittyp.user.models.PetModel;
import com.kittyp.user.models.PetWeightLogModel;
import com.kittyp.user.repository.PetWeightLogRepository;
import com.kittyp.vaccine.dao.PetVaccineScheduleDao;
import com.kittyp.vaccine.entity.PetVaccineSchedule;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping(ApiUrl.BASE_URL)
@RequiredArgsConstructor
public class PetDashboardController {

    private static final List<String> DAILY_TIPS = List.of(
            "Keep fresh water available and wash the bowl daily.",
            "A short daily play session supports a healthy weight and reduces stress.",
            "Use treats sparingly and include their calories in your pet's daily food allowance.",
            "Check your pet's coat, ears, and paws during regular grooming.",
            "Sudden changes in appetite, thirst, or energy are worth discussing with a veterinarian.");

    private final ApiResponse<?> responseBuilder;
    private final UserDao userDao;
    private final PetDao petDao;
    private final PetWeightLogRepository petWeightLogRepository;
    private final PetVaccineScheduleDao petVaccineScheduleDao;
    private final NutritionPlanDao nutritionPlanDao;
    private final PetFeedingLogDao petFeedingLogDao;
    private final S3StorageService s3StorageService;

    @PostMapping(ApiUrl.PET_WEIGHT)
    @PreAuthorize(KeyConstant.IS_AUTHENTICATED)
    public ResponseEntity<SuccessResponse<PetWeightLogModel>> logWeight(
            @PathVariable String uuid,
            @RequestBody @Valid PetWeightLogRequest request) {
        Pet pet = ownedPet(uuid);
        LocalDateTime recordedAt = request.recordedAt() == null ? LocalDateTime.now() : request.recordedAt();
        Optional<PetWeightLog> latest = petWeightLogRepository.findFirstByPet_UuidOrderByRecordedAtDesc(uuid);
        PetWeightLog saved = petWeightLogRepository.save(PetWeightLog.builder()
                .pet(pet)
                .weight(request.weight())
                .recordedAt(recordedAt)
                .note(request.note())
                .build());
        if (latest.isEmpty() || !recordedAt.isBefore(latest.get().getRecordedAt())) {
            pet.setWeight(String.valueOf(request.weight()));
            petDao.savePets(pet);
        }
        return responseBuilder.buildSuccessResponse(toWeightModel(saved), ResponseMessage.SUCCESS, HttpStatus.CREATED);
    }

    @GetMapping(ApiUrl.PET_WEIGHT_HISTORY)
    @PreAuthorize(KeyConstant.IS_AUTHENTICATED)
    public ResponseEntity<SuccessResponse<List<PetWeightLogModel>>> weightHistory(@PathVariable String uuid) {
        ownedPet(uuid);
        List<PetWeightLogModel> history = petWeightLogRepository.findByPet_UuidOrderByRecordedAtDesc(uuid).stream()
                .map(this::toWeightModel)
                .toList();
        return responseBuilder.buildSuccessResponse(history, ResponseMessage.SUCCESS, HttpStatus.OK);
    }

    @GetMapping(ApiUrl.PET_DASHBOARD)
    @PreAuthorize(KeyConstant.IS_AUTHENTICATED)
    public ResponseEntity<SuccessResponse<PetDashboardModel>> dashboard(@PathVariable String uuid) {
        Pet pet = ownedPet(uuid);
        LocalDate today = LocalDate.now();
        PetDashboardModel response = new PetDashboardModel(
                toPetModel(pet),
                petWeightLogRepository.findFirstByPet_UuidOrderByRecordedAtDesc(uuid).map(this::toWeightModel).orElse(null),
                vaccineDues(uuid, today),
                activeNutritionPlan(uuid),
                completedFeedingsToday(uuid, today),
                tipFor(uuid, today));
        return responseBuilder.buildSuccessResponse(response, ResponseMessage.SUCCESS, HttpStatus.OK);
    }

    @GetMapping(ApiUrl.PET_VACCINATIONS)
    @PreAuthorize(KeyConstant.IS_AUTHENTICATED)
    @Transactional(readOnly = true)
    public ResponseEntity<SuccessResponse<List<ParentVaccinationModel>>> vaccinations(@PathVariable String uuid) {
        ownedPet(uuid);
        List<ParentVaccinationModel> vaccines = petVaccineScheduleDao.findByPetUuid(uuid).stream()
                .map(schedule -> new ParentVaccinationModel(
                        schedule.getId(),
                        schedule.getVaccine() == null ? null : schedule.getVaccine().getId(),
                        schedule.getVaccine() == null ? null : schedule.getVaccine().getName(),
                        schedule.getDueDate(),
                        Boolean.TRUE.equals(schedule.getCompleted()),
                        schedule.getCompletedDate(),
                        schedule.getClinic() == null ? null : schedule.getClinic().getUuid(),
                        schedule.getClinic() == null ? null : schedule.getClinic().getName(),
                        schedule.getCertificateUrl() != null && !schedule.getCertificateUrl().isBlank(),
                        null))
                .toList();
        return responseBuilder.buildSuccessResponse(vaccines, ResponseMessage.SUCCESS, HttpStatus.OK);
    }

    @GetMapping(ApiUrl.PET_VACCINATIONS_PAGE)
    @PreAuthorize(KeyConstant.IS_AUTHENTICATED)
    @Transactional(readOnly = true)
    public ResponseEntity<SuccessResponse<ParentVaccinationPageModel>> vaccinationPage(
            @PathVariable String uuid, @RequestParam boolean completed,
            @RequestParam(defaultValue = "all") String clinic,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        ownedPet(uuid);
        if (page < 1 || size < 1 || size > 50 || (long) (page - 1) * size > Integer.MAX_VALUE
                || clinic.isBlank()) {
            throw new CustomException("Invalid pagination or clinic filter", HttpStatus.BAD_REQUEST);
        }
        Page<PetVaccineSchedule> schedules = petVaccineScheduleDao.findParentPage(
                uuid, completed, clinic, PageRequest.of(page - 1, size));
        List<Long> vaccineIds = schedules.getContent().stream()
                .filter(s -> !completed && s.getClinic() != null && s.getVaccine() != null)
                .map(s -> s.getVaccine().getId()).distinct().toList();
        Set<Long> overlaps = vaccineIds.isEmpty() ? Set.of()
                : Set.copyOf(petVaccineScheduleDao.findOverlappingVaccineIds(uuid, vaccineIds));
        List<ParentVaccinationModel> records = schedules.getContent().stream()
                .map(s -> new ParentVaccinationModel(
                        s.getId(), s.getVaccine() == null ? null : s.getVaccine().getId(),
                        s.getVaccine() == null ? null : s.getVaccine().getName(), s.getDueDate(),
                        Boolean.TRUE.equals(s.getCompleted()), s.getCompletedDate(),
                        s.getClinic() == null ? null : s.getClinic().getUuid(),
                        s.getClinic() == null ? null : s.getClinic().getName(),
                        s.getCertificateUrl() != null && !s.getCertificateUrl().isBlank(),
                        !completed && s.getClinic() != null && s.getVaccine() != null
                                && overlaps.contains(s.getVaccine().getId())))
                .toList();
        List<ParentVaccinationPageModel.ClinicOption> clinics = petVaccineScheduleDao.findParentClinics(uuid);
        ParentVaccinationPageModel result = new ParentVaccinationPageModel(
                records, page, schedules.getTotalPages(), schedules.getTotalElements(), clinics);
        return responseBuilder.buildSuccessResponse(result, ResponseMessage.SUCCESS, HttpStatus.OK);
    }

    @GetMapping(ApiUrl.PET_VACCINATION_CERTIFICATE)
    @PreAuthorize(KeyConstant.IS_AUTHENTICATED)
    @Transactional(readOnly = true)
    public ResponseEntity<SuccessResponse<String>> vaccinationCertificate(
            @PathVariable String uuid, @PathVariable Long scheduleId) {
        Pet pet = ownedPet(uuid);
        PetVaccineSchedule schedule = petVaccineScheduleDao.findById(scheduleId)
                .orElseThrow(() -> new CustomException("Vaccination not found", HttpStatus.NOT_FOUND));
        if (!Boolean.TRUE.equals(schedule.getIsActive()) || schedule.getPet() == null
                || !pet.getUuid().equals(schedule.getPet().getUuid())
                || !Boolean.TRUE.equals(schedule.getCompleted())
                || schedule.getCertificateUrl() == null || schedule.getCertificateUrl().isBlank()) {
            throw new CustomException("Vaccination certificate not found", HttpStatus.NOT_FOUND);
        }
        String key = s3StorageService.userObjectKeyFromUrl(schedule.getCertificateUrl());
        String[] parts = key.split("/");
        if (parts.length < 7 || !"clinical".equals(parts[0])
                || !ClinicalObjectKeys.safePublicId(uuid).equals(parts[2])
                || !"vaccines".equals(parts[3])
                || java.util.Arrays.stream(parts).anyMatch(part -> part.isBlank() || ".".equals(part) || "..".equals(part))
                || (schedule.getClinic() != null
                        && !ClinicalObjectKeys.safePublicId(schedule.getClinic().getUuid()).equals(parts[1]))) {
            throw new CustomException("Certificate location is not supported", HttpStatus.BAD_REQUEST);
        }
        String url = s3StorageService.presignedUserObjectUrl(key, Duration.ofMinutes(10)).toString();
        return responseBuilder.buildSuccessResponse(url, ResponseMessage.SUCCESS, HttpStatus.OK);
    }

    private Pet ownedPet(String petUuid) {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User authenticatedUser = userDao.userByEmail(email);
        Pet pet = petDao.petByUuid(petUuid);
        if (pet == null) {
            throw new CustomException("Pet not found by uuid: " + petUuid, HttpStatus.NOT_FOUND);
        }
        User petOwner = userDao.userByPetUuid(petUuid);
        if (petOwner == null) {
            throw new CustomException("Pet owner not found for pet: " + petUuid, HttpStatus.NOT_FOUND);
        }
        if (!authenticatedUser.getUuid().equals(petOwner.getUuid())) {
            throw new CustomException("You are not authorized to access this pet", HttpStatus.FORBIDDEN);
        }
        return pet;
    }

    private List<PetDashboardModel.VaccineDueModel> vaccineDues(String petUuid, LocalDate today) {
        return petVaccineScheduleDao.findPetDues(petUuid, today).stream()
                .map(schedule -> new PetDashboardModel.VaccineDueModel(schedule.getVaccine().getName(), schedule.getDueDate()))
                .toList();
    }

    private PetDashboardModel.ActiveNutritionPlanModel activeNutritionPlan(String petUuid) {
        return nutritionPlanDao.getNutritionPlansByPetUuidAndIsActiveTrue(petUuid)
                .map(plan -> new PetDashboardModel.ActiveNutritionPlanModel(
                        plan.getUuid(), plan.getPlanName(), plan.getGenerationTimestamp()))
                .orElse(null);
    }

    private int completedFeedingsToday(String petUuid, LocalDate today) {
        return (int) petFeedingLogDao.findForDay(petUuid, today.atStartOfDay(), today.plusDays(1).atStartOfDay()).stream()
                .filter(log -> log.getStatus() == FeedingStatus.COMPLETED)
                .count();
    }

    private PetDashboardModel.TipOfTheDay tipFor(String petUuid, LocalDate today) {
        int index = Math.floorMod((petUuid + today).hashCode(), DAILY_TIPS.size());
        return new PetDashboardModel.TipOfTheDay(DAILY_TIPS.get(index), today);
    }

    private PetWeightLogModel toWeightModel(PetWeightLog log) {
        return new PetWeightLogModel(log.getId(), log.getWeight(), log.getRecordedAt(), log.getNote());
    }

    private PetModel toPetModel(Pet pet) {
        return new PetModel(pet.getUuid(), pet.getName(), pet.getProfilePicture(), pet.getType(), pet.getBreed(),
                pet.getDateOfBirth(), pet.getWeight(), pet.getActivityLevel(), pet.getGender(), pet.isNeutered(),
                pet.getCurrentFoodBrand(), pet.getHealthConditions(), pet.getAllergies(), pet.getMicrochipNumber());
    }
}
