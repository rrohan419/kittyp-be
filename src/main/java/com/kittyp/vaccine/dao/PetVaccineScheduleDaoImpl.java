package com.kittyp.vaccine.dao;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import com.kittyp.vaccine.entity.PetVaccineSchedule;
import com.kittyp.vaccine.repository.PetVaccineScheduleRepository;
import com.kittyp.user.models.ParentVaccinationPageModel;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class PetVaccineScheduleDaoImpl implements PetVaccineScheduleDao {

    private final PetVaccineScheduleRepository petVaccineScheduleRepository;

    @Override
    public List<PetVaccineSchedule> findByPetUuid(String petUuid) {
        return petVaccineScheduleRepository.findByPet_UuidAndIsActiveTrue(petUuid);
    }

    @Override
    public List<PetVaccineSchedule> findPetDues(String petUuid, LocalDate today) {
        return petVaccineScheduleRepository.findPetDues(petUuid, today);
    }

    @Override
    public Page<PetVaccineSchedule> findParentPage(String petUuid, boolean completed, String clinic, Pageable pageable) {
        return petVaccineScheduleRepository.findParentPage(petUuid, completed, clinic, pageable);
    }

    @Override
    public List<ParentVaccinationPageModel.ClinicOption> findParentClinics(String petUuid) {
        return petVaccineScheduleRepository.findParentClinics(petUuid).stream()
                .map(c -> c == null ? new ParentVaccinationPageModel.ClinicOption(null, null)
                        : new ParentVaccinationPageModel.ClinicOption(c.getUuid(), c.getName()))
                .toList();
    }

    @Override
    public List<Long> findOverlappingVaccineIds(String petUuid, List<Long> vaccineIds) {
        return petVaccineScheduleRepository.findOverlappingVaccineIds(petUuid, vaccineIds);
    }

    @Override
    public List<PetVaccineSchedule> findDueOnOrBefore(LocalDate date) {
        return petVaccineScheduleRepository.findByCompletedFalseAndDueDateLessThanEqualAndIsActiveTrue(date);
    }

    @Override
    public Page<PetVaccineSchedule> findDueOnOrBefore(LocalDate date, Pageable pageable) {
        return petVaccineScheduleRepository.findPageByCompletedFalseAndDueDateLessThanEqualAndIsActiveTrue(date, pageable);
    }

    @Override
    public PetVaccineSchedule save(PetVaccineSchedule schedule) {
        return petVaccineScheduleRepository.save(schedule);
    }

    @Override
    public Optional<PetVaccineSchedule> findById(Long id) {
        return petVaccineScheduleRepository.findById(id);
    }
}
