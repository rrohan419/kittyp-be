package com.kittyp.vetregistry.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.kittyp.vetregistry.entity.VeterinaryRegistryRecordHistory;

public interface VeterinaryRegistryRecordHistoryRepository
        extends JpaRepository<VeterinaryRegistryRecordHistory, Long> {

    List<VeterinaryRegistryRecordHistory> findByRegistryRecord_IdOrderByDetectedAtDescIdDesc(Long registryRecordId);
}
