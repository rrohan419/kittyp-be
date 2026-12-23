package com.kittyp.vetregistry.service;

import java.util.List;

import com.kittyp.vetregistry.dto.VetRegistryModels.SyncCandidateRow;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncMode;
import com.kittyp.vetregistry.entity.VeterinaryCouncil;

/**
 * Source-specific ingestion adapter. Kept strictly separate from verification logic.
 * Each adapter strips unnecessary PII before returning {@link SyncCandidateRow} items.
 */
public interface CouncilRegistrySourceAdapter {

    String councilCode();

    SyncMode syncMode();

    boolean isEnabled();

    List<SyncCandidateRow> fetchAll(VeterinaryCouncil council);
}
