package com.naukri.updater.service;

import com.naukri.updater.model.IndeedJob;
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

class IndeedJobExportServiceTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @TempDir
    Path tempDir;

    private Path exportFile;

    private IndeedJobExportService exportService;

    @BeforeEach
    void setUp() throws IOException {

        AppLogger appLogger = new AppLogger();

        ReflectionTestUtils.setField(appLogger, "logFilePath",
                tempDir.resolve("test-app.log").toString());

        exportFile = tempDir.resolve("indeed-jobs").resolve("indeed-jobs.jsonl");

        exportService = new IndeedJobExportService(appLogger);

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

        IndeedJobExportService restarted = new IndeedJobExportService(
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
}
