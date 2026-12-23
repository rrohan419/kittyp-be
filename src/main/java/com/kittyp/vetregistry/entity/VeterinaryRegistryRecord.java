package com.kittyp.vetregistry.entity;

import java.time.LocalDateTime;

import com.kittyp.common.entity.BaseEntity;
import com.kittyp.vetregistry.dto.VetRegistryModels.OfficialStatus;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

@Entity
@Table(
        name = "veterinary_registry_records",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_vet_registry_council_reg_norm",
                columnNames = { "council_id", "registration_number_normalized" }))
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(callSuper = true)
public class VeterinaryRegistryRecord extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "council_id", nullable = false)
    private VeterinaryCouncil council;

    @Column(name = "registration_number_raw", nullable = false, length = 100)
    private String registrationNumberRaw;

    @Column(name = "registration_number_normalized", nullable = false, length = 100)
    private String registrationNumberNormalized;

    @Column(name = "registered_name_raw", nullable = false, length = 255)
    private String registeredNameRaw;

    @Column(name = "registered_name_normalized", nullable = false, length = 255)
    private String registeredNameNormalized;

    @Column(name = "registration_category", length = 40)
    private String registrationCategory;

    @Column(name = "official_status_raw", length = 64)
    private String officialStatusRaw;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "official_status_normalized", nullable = false, length = 32)
    private OfficialStatus officialStatusNormalized = OfficialStatus.UNKNOWN;

    @Column(name = "source_record_id", length = 64)
    private String sourceRecordId;

    @Builder.Default
    @Column(name = "present_in_latest_sync", nullable = false)
    private boolean presentInLatestSync = true;

    @Builder.Default
    @Column(name = "has_source_conflict", nullable = false)
    private boolean hasSourceConflict = false;

    @Column(name = "conflict_details", columnDefinition = "TEXT")
    private String conflictDetails;

    @Column(name = "first_imported_at", nullable = false)
    private LocalDateTime firstImportedAt;

    @Column(name = "last_seen_at", nullable = false)
    private LocalDateTime lastSeenAt;

    @Column(name = "last_source_verified_at")
    private LocalDateTime lastSourceVerifiedAt;

    @Column(name = "last_change_detected_at")
    private LocalDateTime lastChangeDetectedAt;
}
