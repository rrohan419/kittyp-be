package com.kittyp.clinic.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
public class ClinicDailyDigestScheduler {
    private final ClinicDailyDigestService dailyDigestService;

    @Scheduled(
            cron = "${kittyp.clinic-digests.cron:0 0 10 * * *}",
            zone = "${kittyp.clinic-digests.scheduler-zone:Asia/Kolkata}")
    public void processDaily() {
        int delivered = dailyDigestService.processDailyDigests();
        log.info("Clinic daily digest run delivered {} in-app/push digests", delivered);
    }
}
