package com.kittyp.vetregistry.entity;

import java.time.LocalDateTime;

import com.kittyp.common.entity.BaseEntity;
import com.kittyp.vetregistry.dto.VetRegistryModels.HistoryChangeType;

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
@Table(name = "veterinary_registry_record_history")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(callSuper = true)
public class VeterinaryRegistryRecordHistory extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "registry_record_id", nullable = false)
    private VeterinaryRegistryRecord registryRecord;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sync_run_id")
    private VeterinaryRegistrySyncRun syncRun;

    @Enumerated(EnumType.STRING)
    @Column(name = "change_type", nullable = false, length = 32)
    private HistoryChangeType changeType;

    @Column(name = "previous_name_raw", length = 255)
    private String previousNameRaw;

    @Column(name = "new_name_raw", length = 255)
    private String newNameRaw;

    @Column(name = "previous_status_raw", length = 64)
    private String previousStatusRaw;

    @Column(name = "new_status_raw", length = 64)
    private String newStatusRaw;

    @Column(name = "previous_category", length = 40)
    private String previousCategory;

    @Column(name = "new_category", length = 40)
    private String newCategory;

    @Column(name = "previous_present_flag")
    private Boolean previousPresentFlag;

    @Column(name = "new_present_flag")
    private Boolean newPresentFlag;

    @Column(name = "details", columnDefinition = "TEXT")
    private String details;

    @Column(name = "detected_at", nullable = false)
    private LocalDateTime detectedAt;
}
