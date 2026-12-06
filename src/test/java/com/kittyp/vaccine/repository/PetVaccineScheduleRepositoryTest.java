package com.kittyp.vaccine.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.PageRequest;

import com.kittyp.clinic.entity.Clinic;
import com.kittyp.clinic.enums.ClinicStatus;
import com.kittyp.user.entity.Pet;
import com.kittyp.vaccine.entity.PetVaccineSchedule;
import com.kittyp.vaccine.entity.VaccineMaster;

import jakarta.persistence.EntityManager;

@DataJpaTest(properties = {
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.datasource.url=jdbc:h2:mem:vaccine-reminders;MODE=PostgreSQL;NON_KEYWORDS=DAY",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password="
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class PetVaccineScheduleRepositoryTest {
    @Autowired private PetVaccineScheduleRepository repository;
    @Autowired private EntityManager entityManager;

    @Test
    void selectsOnlyActiveIncompleteUnsentSchedulesInWindow() {
        LocalDate today = LocalDate.of(2026, 11, 10);
        Pet pet = Pet.builder().uuid("PET001").name("Milo").build();
        pet.setCreatedAt(LocalDateTime.now());
        entityManager.persist(pet);
        VaccineMaster vaccine = VaccineMaster.builder().name("Rabies").build();
        vaccine.setCreatedAt(LocalDateTime.now());
        entityManager.persist(vaccine);

        PetVaccineSchedule dueToday = save(pet, vaccine, today, false, false, true);
        PetVaccineSchedule dueInSeven = save(pet, vaccine, today.plusDays(7), false, false, true);
        save(pet, vaccine, today.minusDays(1), false, false, true);
        save(pet, vaccine, today.plusDays(8), false, false, true);
        save(pet, vaccine, today.plusDays(1), true, false, true);
        save(pet, vaccine, today.plusDays(1), false, true, true);
        save(pet, vaccine, today.plusDays(1), false, false, false);
        entityManager.flush();
        entityManager.clear();

        List<PetVaccineSchedule> pending = repository.findPendingReminders(today, today.plusDays(7));

        assertEquals(List.of(dueToday.getId(), dueInSeven.getId()),
                pending.stream().map(PetVaccineSchedule::getId).toList());
    }

    @Test
    void parentPagesFilterBeforePagingAndFindOverlapsAcrossClinics() {
        Pet pet = Pet.builder().uuid("PAGED-PET").name("Milo").build();
        pet.setCreatedAt(LocalDateTime.now());
        entityManager.persist(pet);
        Pet otherPet = Pet.builder().uuid("OTHER-PET").name("Other").build();
        otherPet.setCreatedAt(LocalDateTime.now());
        entityManager.persist(otherPet);
        Clinic a = Clinic.builder().uuid("clinic-a").name("A").status(ClinicStatus.VERIFIED).build();
        Clinic b = Clinic.builder().uuid("clinic-b").name("B").status(ClinicStatus.VERIFIED).build();
        a.setCreatedAt(LocalDateTime.now());
        b.setCreatedAt(LocalDateTime.now());
        entityManager.persist(a);
        entityManager.persist(b);
        VaccineMaster rabies = VaccineMaster.builder().name("Rabies").build();
        VaccineMaster other = VaccineMaster.builder().name("Other").build();
        rabies.setCreatedAt(LocalDateTime.now());
        other.setCreatedAt(LocalDateTime.now());
        entityManager.persist(rabies);
        entityManager.persist(other);
        PetVaccineSchedule first = save(pet, rabies, LocalDate.of(2026, 1, 1), false, false, true);
        first.setClinic(a);
        PetVaccineSchedule second = save(pet, rabies, LocalDate.of(2026, 2, 1), false, false, true);
        second.setClinic(b);
        PetVaccineSchedule unknown = save(pet, other, null, false, false, true);
        PetVaccineSchedule completed = save(pet, rabies, LocalDate.of(2026, 1, 1), true, false, true);
        completed.setClinic(a);
        completed.setCompletedDate(LocalDate.of(2026, 3, 1));
        PetVaccineSchedule olderCompleted = save(pet, other, null, true, false, true);
        olderCompleted.setCompletedDate(LocalDate.of(2026, 2, 1));
        save(pet, other, LocalDate.of(2025, 1, 1), false, false, false);
        PetVaccineSchedule unrelated = save(otherPet, other, LocalDate.of(2026, 1, 1), false, false, true);
        unrelated.setClinic(b);
        entityManager.flush();
        entityManager.clear();

        var firstPage = repository.findParentPage("PAGED-PET", false, "all", PageRequest.of(0, 1));
        assertEquals(3, firstPage.getTotalElements());
        assertEquals(first.getId(), firstPage.getContent().get(0).getId());
        assertEquals(second.getId(), repository.findParentPage("PAGED-PET", false, "all",
                PageRequest.of(1, 1)).getContent().get(0).getId());
        assertEquals(unknown.getId(), repository.findParentPage("PAGED-PET", false, "__unknown__",
                PageRequest.of(0, 1)).getContent().get(0).getId());
        assertEquals(List.of(first.getId()), repository.findParentPage("PAGED-PET", false, "clinic-a",
                PageRequest.of(0, 10)).stream().map(PetVaccineSchedule::getId).toList());
        assertEquals(List.of(completed.getId(), olderCompleted.getId()), repository.findParentPage("PAGED-PET", true, "all",
                PageRequest.of(0, 10)).stream().map(PetVaccineSchedule::getId).toList());
        assertEquals(List.of(rabies.getId()), repository.findOverlappingVaccineIds(
                "PAGED-PET", List.of(rabies.getId(), other.getId())));
        assertEquals(3, repository.findParentClinics("PAGED-PET").size());
        assertEquals(List.of(first.getId()), repository.findPetDues("PAGED-PET", LocalDate.of(2026, 1, 1))
                .stream().map(PetVaccineSchedule::getId).toList());
    }

    private PetVaccineSchedule save(Pet pet, VaccineMaster vaccine, LocalDate dueDate,
            boolean completed, boolean reminderSent, boolean active) {
        PetVaccineSchedule schedule = PetVaccineSchedule.builder().pet(pet).vaccine(vaccine).dueDate(dueDate)
                .completed(completed).reminderSent(reminderSent).build();
        schedule.setIsActive(active);
        schedule.setCreatedAt(LocalDateTime.now());
        return repository.save(schedule);
    }
}
