package com.naukri.updater.service;

import com.naukri.updater.model.IndeedUserTarget;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

/*
 * Pins the Story 14 sweep semantics in IndeedService.sweepSearches(): every
 * derived search URL for a user runs (all target titles every run), the
 * sweep carries no shared job budget — indeed.max.jobs.per.run applies inside
 * each search, so earlier titles cannot starve later ones — and the sweep
 * stops on a user-level skip (login wall, unresolved verification) or when
 * the global verification cooldown activates mid-sweep. A unit test cannot
 * drive a real Indeed page, so the search step is injected; production wires
 * it to processSearch(page, target, searchUrl).
 */
class IndeedServiceSweepTest {

    @TempDir
    Path tempDir;

    private AppLogger appLogger;

    private Path logFile;

    private IndeedService indeedService;

    @BeforeEach
    void setUp() {

        appLogger = new AppLogger();

        logFile = tempDir.resolve("test-app.log");

        ReflectionTestUtils.setField(appLogger, "logFilePath", logFile.toString());

        indeedService = new IndeedService(
                appLogger,
                new IndeedJobExportService(appLogger),
                new JobhuntUserService(appLogger),
                new IndeedRepoPushService(appLogger));
    }

    private static IndeedUserTarget target(List<String> searchUrls) {

        return new IndeedUserTarget(
                "dayanand",
                searchUrls,
                Path.of("indeed-profile"),
                Path.of("indeed-export.jsonl"),
                true);
    }

    @Test
    void sweepsEveryDerivedSearchEvenWhenEarlierOnesScrapeJobs() throws IOException {

        List<String> visited = new ArrayList<>();

        indeedService.sweepSearches(
                target(List.of("search-1", "search-2", "search-3")),
                searchUrl -> {

                    // Each search scrapes up to its own indeed.max.jobs.per.run
                    // budget (10 by default) — the sweep keeps going regardless,
                    // because no budget is shared across searches.
                    visited.add(searchUrl);

                    return true;
                });

        assertEquals(List.of("search-1", "search-2", "search-3"), visited);
    }

    @Test
    void stopsTheUsersRemainingSearchesWhenASearchReportsSkip() throws IOException {

        List<String> visited = new ArrayList<>();

        indeedService.sweepSearches(
                target(List.of("search-1", "search-2")),
                searchUrl -> {

                    visited.add(searchUrl);

                    // E.g. a login wall on a logged-out user skips that user.
                    return false;
                });

        assertEquals(List.of("search-1"), visited);
    }

    @Test
    void stopsTheSweepWhenVerificationCooldownActivatesMidSearch() throws IOException {

        List<String> visited = new ArrayList<>();

        indeedService.sweepSearches(
                target(List.of("search-1", "search-2", "search-3")),
                searchUrl -> {

                    visited.add(searchUrl);

                    if (visited.size() == 1) {
                        // Simulates activateVerificationCooldown() firing
                        // during the first search.
                        ReflectionTestUtils.setField(indeedService, "verificationBlockedUntil",
                                System.currentTimeMillis() + 60_000L);
                    }

                    return true;
                });

        assertEquals(List.of("search-1"), visited);

        String log = Files.readString(logFile);

        assertTrue(log.contains(
                "Stopping remaining Indeed searches for dayanand because verification was detected."));
    }

    @Test
    void logsEachSearchWithItsPositionInTheSweep() throws IOException {

        indeedService.sweepSearches(
                target(List.of("search-1", "search-2")),
                searchUrl -> true);

        String log = Files.readString(logFile);

        assertTrue(log.contains("Opening Indeed search (1/2) for dayanand: search-1"));

        assertTrue(log.contains("Opening Indeed search (2/2) for dayanand: search-2"));
    }
}
