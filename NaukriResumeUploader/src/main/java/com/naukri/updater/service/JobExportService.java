package com.naukri.updater.service;

import com.naukri.updater.model.IndeedJob;
import com.naukri.updater.model.NaukriJob;
import com.naukri.updater.model.ScrapedJob;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One per-file JSONL export service serving EVERY scraped source (Indeed,
 * Naukri, ...): appends one JSON line per job and dedupes by jobId against
 * everything already in that file, so re-running against the same cards
 * (also across app restarts) never writes duplicate lines. Malformed
 * existing lines are skipped, never fatal.
 * <p>
 * The per-file API below is fully source-agnostic — any path works, which
 * is all the Naukri flow needs (&lt;exportDir&gt;/naukri/&lt;user&gt;.jsonl).
 * The legacy single-file fallback and the merged read-back are Indeed's
 * surface: they stay typed to IndeedJob and scan the export dir
 * NON-recursively, so the naukri/ subdir stays out of them (the Naukri
 * counterpart read below scans exactly that subdir, typed to NaukriJob).
 */
@Service
@RequiredArgsConstructor
public class JobExportService {

    private final AppLogger appLogger;

    // Jackson 3 (Spring Boot 4): java.time handled natively, ISO-8601 by default.
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Value("${indeed.jobs.export.file:./indeed-jobs/indeed-jobs.jsonl}")
    private String exportFilePath;

    // Per-user files live here as <dir>/<user>.jsonl. Optional: blank keeps
    // the service single-file (legacy behavior).
    @Value("${indeed.jobs.export.dir:}")
    private String exportDirPath;

    // JobIds already present in each file, keyed by file. Loaded once per
    // file on first use so a restarted app still dedupes against everything
    // ever exported.
    private final Map<Path, Set<String>> exportedJobIdsByFile = new LinkedHashMap<>();


    // ============================================================
    // CHECK / APPEND (legacy single-file API)
    // ============================================================

    public boolean isExported(String jobId) {

        return isExported(Paths.get(exportFilePath), jobId);
    }

    /*
     * Returns true when the job was appended, false when it was a duplicate
     * or the write failed. A failed write never fails the scrape run.
     */
    public boolean append(ScrapedJob job) {

        return append(Paths.get(exportFilePath), job);
    }


    // ============================================================
    // CHECK / APPEND (per-file API)
    // ============================================================

    public boolean isExported(Path file, String jobId) {

        loadExportedJobIds(file);

        Set<String> ids = exportedJobIdsByFile.get(file);

        return ids != null && ids.contains(jobId);
    }

    public boolean append(Path file, ScrapedJob job) {

        if (isExported(file, job.jobId())) {

            appLogger.log("Job already exported, skipping: " + job.jobId());

            return false;
        }

        try {

            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }

            Files.writeString(file, JSON.writeValueAsString(job) + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);

            Set<String> ids = exportedJobIdsByFile.get(file);

            if (ids != null) {
                ids.add(job.jobId());
            }

            appLogger.log("Exported job to " + file + ": " + job.jobId());

            return true;

        } catch (IOException e) {

            appLogger.logError("Failed to export job: " + job.jobId(), e);

            return false;
        }
    }


    // ============================================================
    // READ BACK
    // ============================================================

    /*
     * All scraped Indeed jobs across the legacy file and every per-user
     * *.jsonl in the export dir, deduped by jobId (first occurrence wins),
     * file order. Missing files or malformed lines are skipped, never fatal
     * — same contract as append. Backs the /api/indeed/jobs inspection
     * endpoint.
     */
    public List<IndeedJob> readAll() {

        return readSince(null);
    }

    /*
     * Indeed jobs scraped at or after the given time (null = no filter).
     * Jobs with a null scrapedAt never match a filter.
     */
    public List<IndeedJob> readSince(LocalDateTime since) {

        LinkedHashMap<String, IndeedJob> jobsByJobId = new LinkedHashMap<>();

        for (Path file : exportFiles()) {

            for (IndeedJob job : readFile(file, IndeedJob.class, since)) {
                jobsByJobId.putIfAbsent(job.jobId(), job);
            }
        }

        return List.copyOf(jobsByJobId.values());
    }


    // ============================================================
    // READ BACK (Naukri — <exportDir>/naukri/*.jsonl, Story 21)
    // ============================================================

    /*
     * Every scraped Naukri job across all per-user files in the naukri/
     * subdir of the export dir, deduped by jobId (first occurrence wins),
     * stable file order. Missing dir or malformed lines are skipped, never
     * fatal — the same contract as the Indeed merged reads, which stay
     * untouched and still ignore this subdir. Backs the /api/naukri/jobs
     * inspection endpoint.
     */
    public List<NaukriJob> readAllNaukri() {

        return readNaukriSince(null);
    }

    /*
     * Naukri jobs scraped at or after the given time (null = no filter).
     * Jobs with a null scrapedAt never match a filter.
     */
    public List<NaukriJob> readNaukriSince(LocalDateTime since) {

        LinkedHashMap<String, NaukriJob> jobsByJobId = new LinkedHashMap<>();

        for (Path file : naukriExportFiles()) {

            for (NaukriJob job : readFile(file, NaukriJob.class, since)) {

                jobsByJobId.putIfAbsent(job.jobId(), job);
            }
        }

        return List.copyOf(jobsByJobId.values());
    }

    /*
     * Every *.jsonl directly in <exportDir>/naukri, sorted by file name so
     * the merged order is stable. Empty when the export dir or its naukri/
     * subdir is absent or the export dir is not configured.
     */
    private List<Path> naukriExportFiles() {

        List<Path> files = new ArrayList<>();

        if (exportDirPath == null || exportDirPath.isBlank()) {
            return files;
        }

        Path naukriDir = Paths.get(exportDirPath).resolve("naukri");

        if (!Files.isDirectory(naukriDir)) {
            return files;
        }

        try (var stream = Files.list(naukriDir)) {

            stream.filter(file -> file.getFileName().toString().endsWith(".jsonl"))
                    .sorted()
                    .forEach(files::add);

        } catch (IOException e) {

            appLogger.logError("Unable to list Naukri export dir: " + naukriDir, e);
        }

        return files;
    }


    // ============================================================
    // READ BACK (per-file, any source)
    // ============================================================

    /*
     * Every parsed job in one JSONL file (any source: Indeed, Naukri, ...),
     * in file order — the same read-back guarantee the Indeed merged reads
     * give, typed to the caller's record.
     */
    public <T extends ScrapedJob> List<T> readFile(Path file, Class<T> type) {

        return readFile(file, type, null);
    }

    /*
     * The legacy default file, then every *.jsonl in the export dir (sorted
     * by file name so merged order is stable).
     */
    private List<Path> exportFiles() {

        List<Path> files = new ArrayList<>();

        Path legacy = Paths.get(exportFilePath);

        if (Files.exists(legacy)) {
            files.add(legacy);
        }

        if (exportDirPath != null && !exportDirPath.isBlank()) {

            Path dir = Paths.get(exportDirPath);

            if (Files.isDirectory(dir)) {

                try (var stream = Files.list(dir)) {

                    stream.filter(file -> file.getFileName().toString().endsWith(".jsonl"))
                            .sorted()
                            .forEach(files::add);

                } catch (IOException e) {
                    appLogger.logError("Unable to list Indeed export dir: " + exportDirPath, e);
                }
            }
        }

        return files;
    }

    private <T extends ScrapedJob> List<T> readFile(Path file, Class<T> type, LocalDateTime since) {

        if (!Files.exists(file)) {
            return List.of();
        }

        List<T> jobs = new ArrayList<>();

        try {

            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {

                String trimmed = line.trim();

                if (trimmed.isEmpty()) {
                    continue;
                }

                try {

                    T job = JSON.readValue(trimmed, type);

                    if (since == null || (job.scrapedAt() != null && !job.scrapedAt().isBefore(since))) {
                        jobs.add(job);
                    }

                } catch (Exception malformed) {
                    appLogger.log("Skipping malformed line in " + file);
                }
            }

        } catch (IOException e) {

            appLogger.logError("Unable to read exported jobs file: " + file, e);

            return List.of();
        }

        return jobs;
    }


    // ============================================================
    // LOAD EXISTING IDS
    // ============================================================

    private synchronized void loadExportedJobIds(Path file) {

        if (exportedJobIdsByFile.containsKey(file)) {
            return;
        }

        Set<String> jobIds = new HashSet<>();

        if (Files.exists(file)) {

            try {

                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {

                    String trimmed = line.trim();

                    if (trimmed.isEmpty()) {
                        continue;
                    }

                    try {

                        JsonNode json = JSON.readTree(trimmed);

                        if (json.has("jobId")) {
                            jobIds.add(json.get("jobId").asText());
                        }

                    } catch (Exception malformed) {
                        appLogger.log("Skipping malformed line in " + file);
                    }
                }

            } catch (IOException e) {

                appLogger.logError("Unable to read exported Indeed jobs file: " + file, e);
            }
        }

        exportedJobIdsByFile.put(file, jobIds);

        appLogger.log("Loaded " + jobIds.size() + " exported job id(s) from " + file);
    }
}
