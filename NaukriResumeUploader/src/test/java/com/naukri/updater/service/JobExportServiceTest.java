package com.naukri.updater.service;

import com.naukri.updater.model.IndeedJob;
import com.naukri.updater.model.NaukriJob;
import com.naukri.updater.util.AppLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/*
 * Indeed-side guarantees of the ONE source-agnostic JobExportService
 * (renamed from IndeedJobExportService in Story 16) — assertions are the
 * pre-generalization Indeed tests, unmodified apart from the rename. The
 * Naukri section below pins the same guarantees for the second source.
 */
class JobExportServiceTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @TempDir
    Path tempDir;

    private Path exportFile;

    private JobExportService exportService;

    @BeforeEach
    void setUp() throws IOException {

        AppLogger appLogger = new AppLogger();

        ReflectionTestUtils.setField(appLogger, "logFilePath",
                tempDir.resolve("test-app.log").toString());

        exportFile = tempDir.resolve("indeed-jobs").resolve("indeed-jobs.jsonl");

        exportService = new JobExportService(appLogger);

        ReflectionTestUtils.setField(exportService, "exportFilePath", exportFile.toString());
    }

    private static IndeedJob job(String jk, String title) {

        return new IndeedJob(
                "indeed:" + jk,
                "indeed",
                "Acme Corp",
                title,
                "Bengaluru, Karnataka",
                "https://in.indeed.com/viewjob?jk=" + jk,
                "Full JD text.",
                null,
                null,
                LocalDateTime.of(2026, 8, 19, 10, 15));
    }

    private static IndeedJob oldJob(String jk, String title) {

        return new IndeedJob(
                "indeed:" + jk,
                "indeed",
                "Acme Corp",
                title,
                "Bengaluru, Karnataka",
                "https://in.indeed.com/viewjob?jk=" + jk,
                "Full JD text.",
                null,
                null,
                LocalDateTime.of(2026, 8, 17, 9, 0));
    }

    private List<String> lines() throws IOException {

        return Files.readAllLines(exportFile);

    }

    @Test
    void appendWritesOneJsonLinePerNewJobAndCreatesDirectory() throws Exception {

        assertTrue(exportService.append(job("jk1", "Backend Engineer")));
        assertTrue(exportService.append(job("jk2", "Data Engineer")));

        List<String> lines = lines();

        assertEquals(2, lines.size());

        JsonNode first = JSON.readTree(lines.get(0));
        JsonNode second = JSON.readTree(lines.get(1));

        assertEquals("indeed:jk1", first.get("jobId").asText());
        assertEquals("Backend Engineer", first.get("title").asText());
        assertEquals("indeed:jk2", second.get("jobId").asText());
    }

    @Test
    void appendSkipsJobIdAlreadyInFile() throws Exception {

        assertTrue(exportService.append(job("jk1", "Backend Engineer")));

        assertFalse(exportService.append(job("jk1", "Backend Engineer (updated)")));

        assertEquals(1, lines().size());
    }

    @Test
    void isExportedSkipsJobBeforeOpeningPage() throws Exception {

        assertTrue(exportService.append(job("jk1", "Backend Engineer")));

        assertTrue(exportService.isExported("indeed:jk1"));
        assertFalse(exportService.isExported("indeed:jk9"));
    }

    @Test
    void existingFileJobIdsAreDedupedAfterRestart() throws Exception {

        // Simulate a previous app run: file on disk, fresh service instance.
        assertTrue(exportService.append(job("jk1", "Backend Engineer")));

        JobExportService restarted = new JobExportService(
                (AppLogger) ReflectionTestUtils.getField(exportService, "appLogger"));

        ReflectionTestUtils.setField(restarted, "exportFilePath", exportFile.toString());

        assertFalse(restarted.append(job("jk1", "Backend Engineer")));

        assertTrue(restarted.append(job("jk2", "Data Engineer")));

        assertEquals(2, lines().size());
    }

    @Test
    void malformedLineInFileDoesNotBreakAppend() throws Exception {

        Files.createDirectories(exportFile.getParent());

        Files.writeString(exportFile, "{not json at all\n", java.nio.charset.StandardCharsets.UTF_8);

        assertTrue(exportService.append(job("jk1", "Backend Engineer")));

        List<String> lines = lines();

        assertEquals(2, lines.size());

        JsonNode appended = JSON.readTree(lines.get(1));

        assertEquals("indeed:jk1", appended.get("jobId").asText());
    }


    // ============================================================
    // READ BACK
    // ============================================================

    @Test
    void readAllReturnsEveryParsedJobInFileOrder() {

        exportService.append(job("jk1", "Backend Engineer"));
        exportService.append(job("jk2", "Data Engineer"));

        List<IndeedJob> jobs = exportService.readAll();

        assertEquals(2, jobs.size());

        assertEquals("indeed:jk1", jobs.get(0).jobId());
        assertEquals("Backend Engineer", jobs.get(0).title());
        assertEquals("Acme Corp", jobs.get(0).company());
        assertEquals("indeed:jk2", jobs.get(1).jobId());
    }

    @Test
    void readAllReturnsEmptyListWhenFileMissing() {

        assertTrue(exportService.readAll().isEmpty());
    }

    @Test
    void readAllSkipsMalformedLines() throws IOException {

        exportService.append(job("jk1", "Backend Engineer"));

        Files.writeString(exportFile, "{not json at all\n", java.nio.charset.StandardCharsets.UTF_8,
                java.nio.file.StandardOpenOption.APPEND);

        List<IndeedJob> jobs = exportService.readAll();

        assertEquals(1, jobs.size());

        assertEquals("indeed:jk1", jobs.get(0).jobId());
    }

    @Test
    void readSinceKeepsOnlyJobsScrapedAtOrAfterFilter() {

        IndeedJob old = new IndeedJob(
                "indeed:jkOld",
                "indeed",
                "Acme Corp",
                "Old Job",
                "Bengaluru, Karnataka",
                "https://in.indeed.com/viewjob?jk=jkOld",
                "Full JD text.",
                null,
                null,
                LocalDateTime.of(2026, 8, 18, 9, 0));

        exportService.append(old);
        exportService.append(job("jk1", "Backend Engineer"));

        List<IndeedJob> sinceAug19 = exportService.readSince(LocalDateTime.of(2026, 8, 19, 0, 0));

        assertEquals(1, sinceAug19.size());

        assertEquals("indeed:jk1", sinceAug19.get(0).jobId());

        assertEquals(2, exportService.readSince(null).size());
    }


    // ============================================================
    // PER-USER FILES
    // ============================================================

    @Test
    void perFileAppendDedupesWithinThatFileOnly() throws Exception {

        Path dayanand = tempDir.resolve("indeed-jobs").resolve("dayanand.jsonl");
        Path piyush = tempDir.resolve("indeed-jobs").resolve("piyush.jsonl");

        assertTrue(exportService.append(dayanand, job("jk1", "Backend Engineer")));
        assertTrue(exportService.append(piyush, job("jk1", "Backend Engineer")));

        // Same job in two users' files is legitimate — dedupe is per file.
        assertFalse(exportService.append(dayanand, job("jk1", "Backend Engineer")));
        assertFalse(exportService.append(piyush, job("jk1", "Backend Engineer")));

        assertTrue(exportService.isExported(dayanand, "indeed:jk1"));
        assertTrue(exportService.isExported(piyush, "indeed:jk1"));

        assertEquals(1, Files.readAllLines(dayanand).size());
        assertEquals(1, Files.readAllLines(piyush).size());
    }

    @Test
    void readAllMergesLegacyFileAndExportDirDedupedByJobId() throws Exception {

        Path dir = tempDir.resolve("exports");

        Files.createDirectories(dir);

        Path alpha = dir.resolve("alpha.jsonl");
        Path beta = dir.resolve("beta.jsonl");

        ReflectionTestUtils.setField(exportService, "exportDirPath", dir.toString());

        // Legacy file and alpha carry the same job — first occurrence wins.
        exportService.append(job("jkShared", "Legacy Copy"));
        exportService.append(alpha, job("jkShared", "Alpha Copy"));
        exportService.append(alpha, job("jkA1", "Alpha Only"));
        exportService.append(beta, oldJob("jkB1", "Beta Only"));

        List<IndeedJob> jobs = exportService.readAll();

        assertEquals(3, jobs.size());

        assertEquals("Legacy Copy", jobs.get(0).title());

        // The since filter applies per file before the merge dedupe.
        assertEquals(2, exportService.readSince(LocalDateTime.of(2026, 8, 19, 0, 0)).size());
    }

    @Test
    void readAllWithoutExportDirKeepsLegacySingleFileBehavior() {

        exportService.append(job("jk1", "Backend Engineer"));

        assertEquals(1, exportService.readAll().size());
    }


    // ============================================================
    // NAUKRI FILES (<exportDir>/naukri/<user>.jsonl — Story 16)
    // ============================================================

    private static NaukriJob naukriJob(String id, String title) {

        return new NaukriJob(
                "naukri:" + id,
                "naukri",
                "Acme Corp",
                title,
                "Bengaluru",
                "https://www.naukri.com/job-listings-backend-engineer-acme-corp-bengalore-2-to-4-years-" + id,
                "Full JD text.",
                null,
                null,
                LocalDateTime.of(2026, 8, 29, 10, 15));
    }

    private static NaukriJob naukriOldJob(String id, String title) {

        return new NaukriJob(
                "naukri:" + id,
                "naukri",
                "Acme Corp",
                title,
                "Bengaluru",
                "https://www.naukri.com/job-listings-backend-engineer-acme-corp-bengalore-2-to-4-years-" + id,
                "Full JD text.",
                null,
                null,
                LocalDateTime.of(2026, 8, 27, 9, 0));
    }

    @Test
    void naukriAppendWritesOneJsonLinePerNewJobAndCreatesDirectory() throws Exception {

        Path dayanand = tempDir.resolve("indeed-jobs").resolve("naukri").resolve("dayanand.jsonl");

        assertTrue(exportService.append(dayanand, naukriJob("248010900001", "Backend Engineer")));
        assertTrue(exportService.append(dayanand, naukriJob("248010900002", "Data Engineer")));

        // In-session duplicate is skipped by jobId, like Indeed.
        assertFalse(exportService.append(dayanand, naukriJob("248010900001", "Backend Engineer")));

        List<String> lines = Files.readAllLines(dayanand);

        assertEquals(2, lines.size());

        JsonNode first = JSON.readTree(lines.get(0));
        JsonNode second = JSON.readTree(lines.get(1));

        assertEquals("naukri:248010900001", first.get("jobId").asText());
        assertEquals("naukri", first.get("ats").asText());
        assertEquals("Backend Engineer", first.get("title").asText());
        assertEquals("naukri:248010900002", second.get("jobId").asText());

        assertTrue(exportService.isExported(dayanand, "naukri:248010900001"));
        assertFalse(exportService.isExported(dayanand, "naukri:999999999999"));
    }

    @Test
    void naukriPerFileDedupeSurvivesRestart() throws Exception {

        Path naukriFile = tempDir.resolve("indeed-jobs").resolve("naukri").resolve("dayanand.jsonl");

        assertTrue(exportService.append(naukriFile, naukriJob("248010900001", "Backend Engineer")));

        // Simulate a previous app run: file on disk, fresh service instance.
        JobExportService restarted = new JobExportService(
                (AppLogger) ReflectionTestUtils.getField(exportService, "appLogger"));

        ReflectionTestUtils.setField(restarted, "exportFilePath", exportFile.toString());

        assertFalse(restarted.append(naukriFile, naukriJob("248010900001", "Backend Engineer")));

        assertTrue(restarted.append(naukriFile, naukriJob("248010900002", "Data Engineer")));

        assertEquals(2, Files.readAllLines(naukriFile).size());

        // Read-back gives typed NaukriJobs, in file order.
        List<NaukriJob> jobs = restarted.readFile(naukriFile, NaukriJob.class);

        assertEquals(2, jobs.size());
        assertEquals("naukri:248010900001", jobs.get(0).jobId());
        assertEquals("naukri", jobs.get(0).ats());
        assertEquals("naukri:248010900002", jobs.get(1).jobId());
    }

    @Test
    void naukriSubdirStaysOutOfTheIndeedMergedRead() throws Exception {

        // The export dir scan is non-recursive and Indeed-only by decision
        // (Story 15/20): a naukri/<user>.jsonl inside it must not leak into
        // the /api/indeed/jobs merged read.
        ReflectionTestUtils.setField(exportService, "exportDirPath",
                tempDir.resolve("indeed-jobs").toString());

        assertTrue(exportService.append(
                tempDir.resolve("indeed-jobs").resolve("naukri").resolve("dayanand.jsonl"),
                naukriJob("248010900001", "Backend Engineer")));

        assertTrue(exportService.readAll().isEmpty());
    }

    @Test
    void naukriTypedMergedReadCoversEveryUserFileInTheSubdir() throws Exception {

        Path dir = tempDir.resolve("exports");

        ReflectionTestUtils.setField(exportService, "exportDirPath", dir.toString());

        Path dayanand = dir.resolve("naukri").resolve("dayanand.jsonl");

        Path piyush = dir.resolve("naukri").resolve("piyush.jsonl");

        // dayanand.jsonl sorts before piyush.jsonl; both carry the same
        // jobId once — the merge dedupe keeps the first occurrence.
        exportService.append(dayanand, naukriJob("248010900001", "Dayanand Copy"));

        exportService.append(dayanand, naukriOldJob("248010900002", "Dayanand Only"));

        exportService.append(piyush, naukriJob("248010900001", "Piyush Copy"));

        exportService.append(piyush, naukriJob("248010900003", "Piyush Only"));

        List<NaukriJob> jobs = exportService.readAllNaukri();

        assertEquals(3, jobs.size());

        assertEquals("Dayanand Copy", jobs.get(0).title());

        assertEquals("naukri", jobs.get(0).ats());

        // The since filter applies per file before the merge dedupe: the
        // old dayanand job drops out, piyush's n1 copy loses the dedupe to
        // dayanand's earlier file — n1 (dayanand's copy) + n3 remain.
        List<NaukriJob> sinceJobs = exportService.readNaukriSince(LocalDateTime.of(2026, 8, 29, 0, 0));

        assertEquals(2, sinceJobs.size());

        assertEquals("Dayanand Copy", sinceJobs.get(0).title());

        assertEquals("naukri:248010900003", sinceJobs.get(1).jobId());

        // Missing export dir (or missing naukri/ subdir) reads as empty,
        // never throws — the /api/naukri/jobs empty-array contract.
        ReflectionTestUtils.setField(exportService, "exportDirPath",
                tempDir.resolve("nowhere").toString());

        assertTrue(exportService.readAllNaukri().isEmpty());
    }
}
