package com.kittyp.user.models;

import java.time.LocalDate;

public record ParentVaccinationModel(
        Long id,
        Long vaccineMasterId,
        String vaccineName,
        LocalDate dueDate,
        boolean completed,
        LocalDate completedDate,
        String clinicUuid,
        String clinicName,
        boolean hasCertificate,
        Boolean hasOverlap) {
}
