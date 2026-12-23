package com.kittyp.vetregistry.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Weekly central veterinary registry sync scheduler (append-only; never deletes missing rows).
 * Disabled by default ({@code app.registry.scheduled-sync-enabled=false}).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RegistrySyncScheduler {

    private final RegistrySyncService registrySyncService;

    @Value("${app.registry.scheduled-sync-enabled:false}")
    private boolean scheduledSyncEnabled;

    @Scheduled(cron = "${app.registry.sync-cron:0 0 2 * * SUN}", zone = "Asia/Kolkata")
    public void runWeeklySync() {
        if (!scheduledSyncEnabled) {
            return;
        }
        log.info("Starting scheduled weekly veterinary registry synchronization");
        registrySyncService.runScheduledSyncs();
    }
}
