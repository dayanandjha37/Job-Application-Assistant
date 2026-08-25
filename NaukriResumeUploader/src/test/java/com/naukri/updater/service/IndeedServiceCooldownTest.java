package com.naukri.updater.service;

import com.naukri.updater.util.AppLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/*
 * Pins the verification-cooldown guard in IndeedService.processJobs(): while
 * a cooldown is active the run must pause before any user is processed, and
 * once it expires the next run proceeds again. The cooldown is normally
 * activated by a live Cloudflare/Indeed challenge (IndeedService), which a
 * unit test cannot produce — so the blocked-until timestamp is set directly.
 */
class IndeedServiceCooldownTest {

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

    @Test
    void activeCooldownPausesTheRunBeforeAnyUserIsProcessed() throws IOException {

        ReflectionTestUtils.setField(indeedService, "verificationBlockedUntil",
                System.currentTimeMillis() + 60_000L);

        indeedService.processJobs();

        String log = Files.readString(logFile);

        assertTrue(log.contains("Indeed automation is currently paused."));

        assertTrue(log.contains("Verification cooldown remaining:"));

        // Paused before discovery: no run banner, no per-user processing.
        assertFalse(log.contains("Starting Indeed job processing"));

        assertFalse(log.contains("Indeed processing finished."));
    }

    @Test
    void expiredCooldownLetsTheNextRunProceed() throws IOException {

        ReflectionTestUtils.setField(indeedService, "verificationBlockedUntil",
                System.currentTimeMillis() - 1_000L);

        // Discovery finds no configured users dir (fields unset), so the run
        // falls back to the legacy single target; its browser launch fails
        // because Playwright was never started in this unit test. The run
        // still gets past the cooldown guard — which is what is asserted.
        // The legacy URL must be set too: without Spring's @Value default it
        // is null, and the target's search list rejects null entries.
        ReflectionTestUtils.setField(indeedService, "indeedJobsUrl",
                "https://in.indeed.com/jobs?q=legacy");

        ReflectionTestUtils.setField(indeedService, "indeedUserDataDir",
                tempDir.resolve("legacy-profile").toString());

        ReflectionTestUtils.setField(indeedService, "indeedExportFile",
                tempDir.resolve("legacy-export.jsonl").toString());

        indeedService.processJobs();

        String log = Files.readString(logFile);

        assertFalse(log.contains("Indeed automation is currently paused."));

        assertTrue(log.contains("Starting Indeed job processing for 1 user(s)..."));

        assertTrue(log.contains("Indeed processing finished."));
    }
}
