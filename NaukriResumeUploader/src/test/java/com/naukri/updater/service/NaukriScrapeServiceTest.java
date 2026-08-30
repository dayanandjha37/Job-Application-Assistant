package com.naukri.updater.service;

import com.naukri.updater.model.NaukriUserTarget;
import com.naukri.updater.util.AppLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/*
 * Pins the Story 18 sweep semantics in NaukriScrapeService.sweepSearches():
 * every derived search URL for a user runs (all target titles every run),
 * the sweep carries no shared card budget — naukri.max.jobs.per.run applies
 * inside each search, so earlier titles cannot starve later ones — and the
 * sweep stops on a user-level skip (login wall, unresolved block) or when
 * the per-source cooldown activates mid-sweep. A unit test cannot drive a
 * real Naukri page, so the search step is injected; production wires it to
 * processSearch(page, target, searchUrl). Also pins the cooldown guard and
 * the per-source isolation: a Naukri cooldown never pauses Indeed and vice
 * versa.
 */
class NaukriScrapeServiceTest {

    @TempDir
    Path tempDir;

    private AppLogger appLogger;

    private Path logFile;

    private NaukriScrapeService scrapeService;

    @BeforeEach
    void setUp() {

        appLogger = new AppLogger();

        logFile = tempDir.resolve("test-app.log");

        ReflectionTestUtils.setField(appLogger, "logFilePath", logFile.toString());

        scrapeService = new NaukriScrapeService(
                appLogger,
                new JobExportService(appLogger),
                new JobhuntUserService(appLogger),
                new JobExportRepoPushService(appLogger));
    }

    private static NaukriUserTarget target(List<String> searchUrls) {

        return new NaukriUserTarget(
                "dayanand",
                searchUrls,
                Path.of("naukri-profile"),
                Path.of("naukri-export.jsonl"),
                true);
    }

    @Test
    void sweepsEveryDerivedSearchEvenWhenEarlierOnesHarvestAFullBudget() throws IOException {

        List<String> visited = new ArrayList<>();

        scrapeService.sweepSearches(
                target(List.of("search-1", "search-2", "search-3")),
                searchUrl -> {

                    // Each search harvests up to its own
                    // naukri.max.jobs.per.run budget (10 by default) — the
                    // sweep keeps going regardless, because no budget is
                    // shared across searches.
                    visited.add(searchUrl);

                    return true;
                });

        assertEquals(List.of("search-1", "search-2", "search-3"), visited);
    }

    @Test
    void stopsTheUsersRemainingSearchesWhenASearchReportsSkip() throws IOException {

        List<String> visited = new ArrayList<>();

        scrapeService.sweepSearches(
                target(List.of("search-1", "search-2")),
                searchUrl -> {

                    visited.add(searchUrl);

                    // E.g. a login wall — nobody logs in for Naukri, so the
                    // user's remaining searches are skipped.
                    return false;
                });

        assertEquals(List.of("search-1"), visited);
    }

    @Test
    void stopsTheSweepWhenTheBlockCooldownActivatesMidSearch() throws IOException {

        List<String> visited = new ArrayList<>();

        scrapeService.sweepSearches(
                target(List.of("search-1", "search-2", "search-3")),
                searchUrl -> {

                    visited.add(searchUrl);

                    if (visited.size() == 1) {
                        // Simulates activateBlockCooldown() firing during
                        // the first search.
                        ReflectionTestUtils.setField(scrapeService, "blockedUntil",
                                System.currentTimeMillis() + 60_000L);
                    }

                    return true;
                });

        assertEquals(List.of("search-1"), visited);

        String log = Files.readString(logFile);

        assertTrue(log.contains(
                "Stopping remaining Naukri searches for dayanand because a block was detected."));
    }

    @Test
    void logsEachSearchWithItsPositionInTheSweep() throws IOException {

        scrapeService.sweepSearches(
                target(List.of("search-1", "search-2")),
                searchUrl -> true);

        String log = Files.readString(logFile);

        assertTrue(log.contains("Opening Naukri search (1/2) for dayanand: search-1"));

        assertTrue(log.contains("Opening Naukri search (2/2) for dayanand: search-2"));
    }

    @Test
    void activeCooldownPausesTheRunBeforeAnyUserIsProcessed() throws IOException {

        ReflectionTestUtils.setField(scrapeService, "blockedUntil",
                System.currentTimeMillis() + 60_000L);

        scrapeService.processJobs();

        String log = Files.readString(logFile);

        assertTrue(log.contains("Naukri automation is currently paused."));

        assertTrue(log.contains("Cooldown remaining:"));

        // Paused before discovery: no run banner, no per-user processing.
        assertFalse(log.contains("Starting Naukri scrape"));

        assertFalse(log.contains("Naukri scrape finished."));
    }

    @Test
    void expiredCooldownLetsTheNextRunProceed() throws IOException {

        ReflectionTestUtils.setField(scrapeService, "blockedUntil",
                System.currentTimeMillis() - 1_000L);

        // Discovery finds no configured users dir (fields unset), so the
        // run has nothing to scrape — it still gets past the cooldown
        // guard, which is what is asserted. No browser is ever launched.
        scrapeService.processJobs();

        String log = Files.readString(logFile);

        assertFalse(log.contains("Naukri automation is currently paused."));

        assertTrue(log.contains("No Naukri users discovered — nothing to scrape."));

        assertTrue(log.contains("Naukri scrape finished."));
    }

    @Test
    void cooldownsArePerSourceNaukriNeverPausesIndeedAndViceVersa() throws IOException {

        IndeedService indeedService = new IndeedService(
                appLogger,
                new JobExportService(appLogger),
                new JobhuntUserService(appLogger),
                new JobExportRepoPushService(appLogger));

        // --- Naukri cooldown active -> Naukri pauses, Indeed proceeds ---

        ReflectionTestUtils.setField(scrapeService, "blockedUntil",
                System.currentTimeMillis() + 60_000L);

        scrapeService.processJobs();

        String log = Files.readString(logFile);

        assertTrue(log.contains("Naukri automation is currently paused."));

        // Indeed's cooldown state is a different field in a different
        // service and was never touched by the Naukri activation.
        assertEquals(0L, ReflectionTestUtils.getField(indeedService, "verificationBlockedUntil"));

        // Same fields the Indeed cooldown test sets so Indeed's legacy
        // fallback target builds without Spring's @Value defaults.
        ReflectionTestUtils.setField(indeedService, "indeedJobsUrl",
                "https://in.indeed.com/jobs?q=legacy");

        ReflectionTestUtils.setField(indeedService, "indeedUserDataDir",
                tempDir.resolve("legacy-profile").toString());

        ReflectionTestUtils.setField(indeedService, "indeedExportFile",
                tempDir.resolve("legacy-export.jsonl").toString());

        indeedService.processJobs();

        log = Files.readString(logFile);

        assertFalse(log.contains("Indeed automation is currently paused."));

        assertTrue(log.contains("Starting Indeed job processing for 1 user(s)..."));

        assertTrue(log.contains("Indeed processing finished."));

        // --- Indeed cooldown active -> Indeed pauses, Naukri proceeds ---

        ReflectionTestUtils.setField(indeedService, "verificationBlockedUntil",
                System.currentTimeMillis() + 60_000L);

        ReflectionTestUtils.setField(scrapeService, "blockedUntil", 0L);

        // Fresh log file: the shared AppLogger appends, and the first half
        // already wrote Naukri's "paused" line into the old one.
        Path secondLog = tempDir.resolve("test-app-second.log");

        ReflectionTestUtils.setField(appLogger, "logFilePath", secondLog.toString());

        scrapeService.processJobs();

        log = Files.readString(secondLog);

        assertFalse(log.contains("Naukri automation is currently paused."));

        assertTrue(log.contains("No Naukri users discovered — nothing to scrape."));

        assertTrue(log.contains("Naukri scrape finished."));
    }
}
