package com.kittyp.user.models;

import java.util.List;

public record ParentVaccinationPageModel(
        List<ParentVaccinationModel> records,
        int page,
        int totalPages,
        long totalRecords,
        List<ClinicOption> clinics) {

    public record ClinicOption(String uuid, String name) {}
}
