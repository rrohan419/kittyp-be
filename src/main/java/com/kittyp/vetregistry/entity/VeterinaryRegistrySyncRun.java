package com.kittyp.vetregistry.entity;

import java.time.LocalDateTime;

import com.kittyp.common.entity.BaseEntity;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncRunStatus;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncTriggerType;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "veterinary_registry_sync_runs")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(callSuper = true)
public class VeterinaryRegistrySyncRun extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "council_id", nullable = false)
    private VeterinaryCouncil council;

    @Enumerated(EnumType.STRING)
    @Column(name = "trigger_type", nullable = false, length = 24)
    private SyncTriggerType triggerType;

    @Column(name = "triggered_by_user_id")
    private Long triggeredByUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private SyncRunStatus status;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Builder.Default
    @Column(name = "records_fetched", nullable = false)
    private int recordsFetched = 0;

    @Builder.Default
    @Column(name = "records_inserted", nullable = false)
    private int recordsInserted = 0;

    @Builder.Default
    @Column(name = "records_updated", nullable = false)
    private int recordsUpdated = 0;

    @Builder.Default
    @Column(name = "records_unchanged", nullable = false)
    private int recordsUnchanged = 0;

    @Builder.Default
    @Column(name = "records_missing", nullable = false)
    private int recordsMissing = 0;

    @Builder.Default
    @Column(name = "records_conflicts", nullable = false)
    private int recordsConflicts = 0;

    @Builder.Default
    @Column(name = "records_skipped_junk", nullable = false)
    private int recordsSkippedJunk = 0;

    @Column(name = "error_summary", columnDefinition = "TEXT")
    private String errorSummary;
}
