package com.naukri.updater.service;

import com.naukri.updater.model.IndeedJob;
import com.naukri.updater.util.AppLogger;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Appends scraped Indeed jobs to the shared JSONL file that PWP_jobhunt
 * reads as an additional job source (one JSON line per job).
 * <p>
 * Dedupe is by jobId against everything already in the file, so re-running
 * against the same cards (also across app restarts) never writes duplicate
 * lines. Malformed existing lines are skipped, never fatal.
 */
@Service
@RequiredArgsConstructor
public class IndeedJobExportService {

    private final AppLogger appLogger;

    // Jackson 3 (Spring Boot 4): java.time handled natively, ISO-8601 by default.
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Value("${indeed.jobs.export.file:./indeed-jobs/indeed-jobs.jsonl}")
    private String exportFilePath;

    // JobIds already present in the file. Loaded once on first use so a
    // restarted app still dedupes against everything ever exported.
    private final Set<String> exportedJobIds = new HashSet<>();

    private boolean exportedJobIdsLoaded = false;


    // ============================================================
    // CHECK / APPEND
    // ============================================================

    public boolean isExported(String jobId) {

        loadExportedJobIds();

        return exportedJobIds.contains(jobId);
    }

    /*
     * Returns true when the job was appended, false when it was a duplicate
     * or the write failed. A failed write never fails the scrape run.
     */
    public boolean append(IndeedJob job) {

        if (isExported(job.jobId())) {

            appLogger.log("Indeed job already exported, skipping: " + job.jobId());

            return false;
        }

        try {

            Path file = Paths.get(exportFilePath);

            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }

            Files.writeString(file, JSON.writeValueAsString(job) + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);

            exportedJobIds.add(job.jobId());

            appLogger.log("Exported Indeed job to " + exportFilePath + ": " + job.jobId());

            return true;

        } catch (IOException e) {

            appLogger.logError("Failed to export Indeed job: " + job.jobId(), e);

            return false;
        }
    }


    // ============================================================
    // READ BACK
    // ============================================================

    /*
     * All jobs currently in the export file, file order. Missing file or
     * malformed lines are skipped, never fatal — same contract as append.
     */
    public List<IndeedJob> readAll() {

        return readSince(null);
    }

    /*
     * Jobs scraped at or after the given time (null = no filter). Jobs with a
     * null scrapedAt never match a filter.
     */
    public List<IndeedJob> readSince(LocalDateTime since) {

        Path file = Paths.get(exportFilePath);

        if (!Files.exists(file)) {
            return List.of();
        }

        List<IndeedJob> jobs = new ArrayList<>();

        try {

            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {

                String trimmed = line.trim();

                if (trimmed.isEmpty()) {
                    continue;
                }

                try {

                    IndeedJob job = JSON.readValue(trimmed, IndeedJob.class);

                    if (since == null || (job.scrapedAt() != null && !job.scrapedAt().isBefore(since))) {
                        jobs.add(job);
                    }

                } catch (Exception malformed) {

                    appLogger.log("Skipping malformed line in " + exportFilePath);
                }
            }

        } catch (IOException e) {

            appLogger.logError("Unable to read exported Indeed jobs file: " + exportFilePath, e);

            return List.of();
        }

        return jobs;
    }


    // ============================================================
    // LOAD EXISTING IDS
    // ============================================================

    private synchronized void loadExportedJobIds() {

        if (exportedJobIdsLoaded) {
            return;
        }

        exportedJobIdsLoaded = true;

        Path file = Paths.get(exportFilePath);

        if (!Files.exists(file)) {
            return;
        }

        try {

            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {

                String trimmed = line.trim();

                if (trimmed.isEmpty()) {
                    continue;
                }

                try {

                    JsonNode json = JSON.readTree(trimmed);

                    if (json.has("jobId")) {
                        exportedJobIds.add(json.get("jobId").asText());
                    }

                } catch (Exception malformed) {

                    appLogger.log("Skipping malformed line in " + exportFilePath);
                }
            }

            appLogger.log("Loaded " + exportedJobIds.size() + " exported Indeed job id(s) from " + exportFilePath);

        } catch (IOException e) {

            appLogger.logError("Unable to read exported Indeed jobs file: " + exportFilePath, e);
        }
    }
}
