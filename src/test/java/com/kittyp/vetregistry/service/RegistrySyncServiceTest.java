package com.kittyp.vetregistry.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kittyp.common.exception.CustomException;
import com.kittyp.vetregistry.dao.VeterinaryRegistryDao;
import com.kittyp.vetregistry.dto.VetRegistryModels.HistoryChangeType;
import com.kittyp.vetregistry.dto.VetRegistryModels.OfficialStatus;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncCandidateRow;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncRunDto;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncRunStatus;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncTriggerType;
import com.kittyp.vetregistry.entity.VeterinaryCouncil;
import com.kittyp.vetregistry.entity.VeterinaryRegistryRecord;
import com.kittyp.vetregistry.entity.VeterinaryRegistryRecordHistory;
import com.kittyp.vetregistry.entity.VeterinaryRegistrySyncRun;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

class RegistrySyncServiceTest {

    private VeterinaryRegistryDao dao;
    private VeterinaryCouncil council;
    private List<VeterinaryRegistryRecord> storedRecords;
    private List<VeterinaryRegistryRecordHistory> storedHistory;
    private AtomicLong idSeq;
    private RegistrySyncServiceImpl syncService;

    @BeforeEach
    void setUp() {
        dao = mock(VeterinaryRegistryDao.class);
        storedRecords = new ArrayList<>();
        storedHistory = new ArrayList<>();
        idSeq = new AtomicLong(1);
        council = VeterinaryCouncil.builder()
                .councilCode("MH_MSVC")
                .stateUtCode("MH")
                .stateUtName("Maharashtra")
                .councilName("Maharashtra State Veterinary Council")
                .integrationEnabled(true)
                .freshnessDays(45)
                .regNoPrefix("MSVC")
                .regNoFormatRegex("^MSVC\\d+$")
                .build();
        council.setId(1L);

        when(dao.findCouncilByCode("MH_MSVC")).thenReturn(Optional.of(council));
        when(dao.findAllActiveCouncils()).thenReturn(List.of(council));
        when(dao.findAllRecordsByCouncil(1L)).thenAnswer(inv -> new ArrayList<>(storedRecords));
        when(dao.hasRunningSync(1L)).thenReturn(false);
        when(dao.saveCouncil(any())).thenAnswer(inv -> inv.getArgument(0));
        when(dao.saveSyncRun(any())).thenAnswer(inv -> {
            VeterinaryRegistrySyncRun run = inv.getArgument(0);
            if (run.getId() == null) {
                run.setId(idSeq.getAndIncrement());
            }
            return run;
        });
        when(dao.saveRecord(any())).thenAnswer(inv -> {
            VeterinaryRegistryRecord rec = inv.getArgument(0);
            if (rec.getId() == null) {
                rec.setId(idSeq.getAndIncrement());
                storedRecords.add(rec);
            }
            return rec;
        });
        when(dao.saveAllRecords(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(dao.saveAllHistory(anyList())).thenAnswer(inv -> {
            List<VeterinaryRegistryRecordHistory> h = inv.getArgument(0);
            storedHistory.addAll(h);
            return h;
        });

        syncService = new RegistrySyncServiceImpl(dao, List.of());
    }

    @Test
    void ingestsValidRowsSkipsJunkAndPreservesHistoryAcrossUpdatesMissingAndReappear() {
        List<SyncCandidateRow> batch1 = List.of(
                new SyncCandidateRow("MSVC-101", "John Doe", "new", "Valid", "1"),
                new SyncCandidateRow("102", "Jane Roe", "PROVISIONAL", "Valid", OfficialStatus.PROVISIONAL, "2"),
                new SyncCandidateRow("0", "Zero User", "new", "Valid", "3"),
                new SyncCandidateRow("ZZTEST99", "Test Probe", "new", "Valid", "4"),
                new SyncCandidateRow("MSVC-103", "<script>bad</script>", "new", "Valid", "5"));

        SyncRunDto run1 = syncService.ingestBatch("MH_MSVC", batch1, SyncTriggerType.CSV_UPLOAD, 99L);
        assertEquals(SyncRunStatus.SUCCESS, run1.status());
        assertEquals(5, run1.recordsFetched());
        assertEquals(2, run1.recordsInserted());
        assertEquals(3, run1.recordsSkippedJunk());
        assertEquals(0, run1.recordsConflicts());
        assertEquals(2, storedRecords.size());
        assertEquals("MSVC101", storedRecords.get(0).getRegistrationNumberNormalized());
        assertEquals(OfficialStatus.ACTIVE, storedRecords.get(0).getOfficialStatusNormalized());
        assertEquals(OfficialStatus.PROVISIONAL, storedRecords.get(1).getOfficialStatusNormalized());
        assertNotNull(council.getLastSuccessfulSyncAt());

        // Batch 2: MSVC-101 name/status updated; MSVC-102 absent (must NOT be deleted!)
        List<SyncCandidateRow> batch2 = List.of(
                new SyncCandidateRow("msvc 101", "John A Doe", "renew", "Suspended", "1"));
        SyncRunDto run2 = syncService.ingestBatch("MH_MSVC", batch2, SyncTriggerType.CSV_UPLOAD, 99L);
        assertEquals(1, run2.recordsUpdated());
        assertEquals(1, run2.recordsMissing());
        assertEquals(2, storedRecords.size()); // Never physically deleted!
        assertEquals(OfficialStatus.SUSPENDED, storedRecords.get(0).getOfficialStatusNormalized());
        assertFalse(storedRecords.get(1).isPresentInLatestSync());

        assertTrue(storedHistory.stream().anyMatch(h -> h.getChangeType() == HistoryChangeType.UPDATED
                && "John Doe".equals(h.getPreviousNameRaw())
                && "John A Doe".equals(h.getNewNameRaw())));
        assertTrue(storedHistory.stream().anyMatch(h -> h.getChangeType() == HistoryChangeType.MISSING_FROM_SYNC));

        // Batch 3: MSVC-102 reappears
        List<SyncCandidateRow> batch3 = List.of(
                new SyncCandidateRow("MSVC-101", "John A Doe", "renew", "Suspended", "1"),
                new SyncCandidateRow("MSVC-102", "Jane Roe", "PROVISIONAL", "Valid", OfficialStatus.PROVISIONAL, "2"));
        SyncRunDto run3 = syncService.ingestBatch("MH_MSVC", batch3, SyncTriggerType.CSV_UPLOAD, 99L);
        assertEquals(1, run3.recordsUnchanged());
        assertEquals(1, run3.recordsUpdated());
        assertTrue(storedRecords.get(1).isPresentInLatestSync());
        assertTrue(storedHistory.stream().anyMatch(h -> h.getChangeType() == HistoryChangeType.REAPPEARED));
    }

    @Test
    void detectsDuplicateConflictingRowsWithinSameBatch() {
        List<SyncCandidateRow> batch = List.of(
                new SyncCandidateRow("MSVC-777", "Alpha Doctor", "new", "Valid", "1"),
                new SyncCandidateRow("msvc 777", "Beta Doctor", "new", "Valid", "2"));
        SyncRunDto run = syncService.ingestBatch("MH_MSVC", batch, SyncTriggerType.CSV_UPLOAD, 1L);
        assertEquals(SyncRunStatus.PARTIAL_SUCCESS, run.status());
        assertEquals(1, run.recordsConflicts());
        assertTrue(storedRecords.get(0).isHasSourceConflict());
        assertNotNull(storedRecords.get(0).getConflictDetails());
    }

    @Test
    void triggersDropSafetyFuseWithoutMarkingRecordsMissing() {
        LocalDateTime now = LocalDateTime.now();
        for (int i = 1; i <= 20; i++) {
            VeterinaryRegistryRecord rec = VeterinaryRegistryRecord.builder()
                    .council(council)
                    .registrationNumberRaw("MSVC-" + i)
                    .registrationNumberNormalized("MSVC" + i)
                    .registeredNameRaw("Doctor Name " + i)
                    .registeredNameNormalized("doctor name " + i)
                    .officialStatusNormalized(OfficialStatus.ACTIVE)
                    .presentInLatestSync(true)
                    .firstImportedAt(now)
                    .lastSeenAt(now)
                    .build();
            rec.setId((long) i);
            storedRecords.add(rec);
        }
        LocalDateTime previousSync = now.minusDays(10);
        council.setLastSuccessfulSyncAt(previousSync);

        // Only 2 rows (< 50% of 20)
        SyncRunDto run = syncService.ingestBatch("MH_MSVC",
                List.of(new SyncCandidateRow("MSVC-1", "Doctor Name 1", "new", "Valid", "1")),
                SyncTriggerType.MANUAL_ADMIN, 1L);
        assertEquals(SyncRunStatus.FAILED, run.status());
        assertEquals(previousSync, council.getLastSuccessfulSyncAt());
        assertTrue(storedRecords.stream().allMatch(VeterinaryRegistryRecord::isPresentInLatestSync));
    }

    @Test
    void rejectsConcurrentSyncWhenAlreadyRunning() {
        when(dao.hasRunningSync(1L)).thenReturn(true);
        assertThrows(CustomException.class, () ->
                syncService.ingestBatch("MH_MSVC", List.of(), SyncTriggerType.CSV_UPLOAD, 1L));
    }

    @Test
    void msvcAdapterDisabledByDefaultAndNeverCallsExportEndpointWhenEnabled() throws Exception {
        MsvcRegistrySourceAdapter disabled = new MsvcRegistrySourceAdapter(
                RestClient.create(), new ObjectMapper(), "https://example.invalid", false, true, 100, 5);
        assertFalse(disabled.isEnabled());
        assertThrows(CustomException.class, () -> disabled.fetchAll(council));

        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody("""
                            {"status":"success","total":1,"data":[
                              {"id":10,"registrationNo":"10884","fullName":"NITURE SUMEDH SANJAY",
                               "regType":"new","Registration_status":"Valid",
                               "emailId":"hidden@example.com","mobileNo":"9999999999","renewal_date":"2026-01-01"}
                            ]}"""));
            server.enqueue(new MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody("""
                            {"status":"success","total":null,"data":[
                              {"id":11,"provisionalRegistrationNo":"P-55","fullName":"PROV DOC",
                               "Registration_status":"Valid","emailId":"prov@example.com"}
                            ]}"""));
            server.start();

            MsvcRegistrySourceAdapter enabled = new MsvcRegistrySourceAdapter(
                    RestClient.create(), new ObjectMapper(), server.url("/").toString(), true, true, 100, 5);
            List<SyncCandidateRow> rows = enabled.fetchAll(council);
            assertEquals(2, rows.size());
            assertEquals("10884", rows.get(0).registrationNumberRaw());
            assertEquals("NEW", rows.get(0).registrationCategory());
            assertNull(rows.get(0).officialStatusOverride());
            assertEquals("P-55", rows.get(1).registrationNumberRaw());
            assertEquals("PROVISIONAL", rows.get(1).registrationCategory());
            assertEquals(OfficialStatus.PROVISIONAL, rows.get(1).officialStatusOverride());

            RecordedRequest r1 = server.takeRequest();
            RecordedRequest r2 = server.takeRequest();
            assertTrue(r1.getPath().startsWith("/api/listofnew"));
            assertTrue(r2.getPath().startsWith("/api/provdoctordetails"));
            assertFalse(r1.getPath().contains("export"));
            assertFalse(r2.getPath().contains("export"));
        }
    }
}
