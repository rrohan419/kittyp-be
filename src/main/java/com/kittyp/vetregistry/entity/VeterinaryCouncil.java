package com.kittyp.vetregistry.entity;

import java.time.LocalDateTime;

import com.kittyp.common.entity.BaseEntity;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncMode;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "veterinary_councils")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(callSuper = true)
public class VeterinaryCouncil extends BaseEntity {

    @Column(name = "council_code", nullable = false, unique = true, length = 32)
    private String councilCode;

    @Column(name = "state_ut_code", nullable = false, length = 16)
    private String stateUtCode;

    @Column(name = "state_ut_name", nullable = false, length = 100)
    private String stateUtName;

    @Column(name = "council_name", nullable = false, length = 200)
    private String councilName;

    @Column(name = "official_website", length = 300)
    private String officialWebsite;

    @Builder.Default
    @Column(name = "coverage_category", nullable = false, length = 1)
    private String coverageCategory = "D";

    @Builder.Default
    @Column(name = "integration_enabled", nullable = false)
    private boolean integrationEnabled = false;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "sync_mode", nullable = false, length = 32)
    private SyncMode syncMode = SyncMode.MANUAL_ONLY;

    @Column(name = "sync_cron", length = 64)
    private String syncCron;

    @Builder.Default
    @Column(name = "freshness_days", nullable = false)
    private int freshnessDays = 45;

    /** Optional council-specific prefix (e.g. {@code MSVC}). Null when council has no prefix. */
    @Column(name = "reg_no_prefix", length = 20)
    private String regNoPrefix;

    /** Optional regex matching valid normalized registration numbers for this council. */
    @Column(name = "reg_no_format_regex", length = 160)
    private String regNoFormatRegex;

    @Column(name = "last_successful_sync_at")
    private LocalDateTime lastSuccessfulSyncAt;

    public boolean isStaleAt(LocalDateTime now) {
        return lastSuccessfulSyncAt == null
                || lastSuccessfulSyncAt.plusDays(Math.max(1, freshnessDays)).isBefore(now);
    }
}
