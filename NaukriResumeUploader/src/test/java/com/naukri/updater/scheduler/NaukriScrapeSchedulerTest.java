package com.naukri.updater.scheduler;

import com.naukri.updater.service.JobExportRepoPushService;
import com.naukri.updater.service.JobExportService;
import com.naukri.updater.service.JobhuntUserService;
import com.naukri.updater.service.NaukriScrapeService;
import com.naukri.updater.util.AppLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/*
 * Pins the Story 21 scheduler semantics: the scheduled tick runs the
 * Naukri scrape with no manual trigger inside the window, skips it outside
 * the window, and respects the per-source cooldown living inside
 * NaukriScrapeService.processJobs() — mirroring the Indeed
 * scheduler/cooldown contract. The tick body takes the clock as a
 * parameter (runScheduledTick) so the window gate is testable without
 * waiting for real time. The service is real but constructed without
 * Spring: its discovery fields are unset, so a started run finds no users
 * and finishes cleanly without ever launching a browser.
 */
class NaukriScrapeSchedulerTest {

    @TempDir
    Path tempDir;

    private AppLogger appLogger;

    private Path logFile;

    private NaukriScrapeService scrapeService;

    private NaukriScrapeScheduler scheduler;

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

        scheduler = new NaukriScrapeScheduler(scrapeService, appLogger);

        ReflectionTestUtils.setField(scheduler, "windowStart", "07:00");

        ReflectionTestUtils.setField(scheduler, "windowEnd", "21:00");
    }

    @Test
    void tickInsideTheWindowRunsTheScrapeWithNoManualTrigger() throws IOException {

        scheduler.runScheduledTick(LocalTime.of(12, 0));

        String log = Files.readString(logFile);

        assertTrue(log.contains("Naukri scrape scheduler started."));

        // The service ran end to end: discovery found nothing (fields
        // unset — no browser is launched), and the finally-block fired.
        assertTrue(log.contains("No Naukri users discovered — nothing to scrape."));

        assertTrue(log.contains("Naukri scrape finished."));
    }

    @Test
    void tickOutsideTheWindowSkipsTheScrape() throws IOException {

        ReflectionTestUtils.setField(scheduler, "windowEnd", "09:00");

        scheduler.runScheduledTick(LocalTime.of(12, 0));

        String log = Files.readString(logFile);

        assertTrue(log.contains("Outside Naukri scheduler window. Skipping."));

        assertFalse(log.contains("Naukri scrape scheduler started."));

        assertFalse(log.contains("Naukri scrape finished."));
    }

    @Test
    void tickInsideTheWindowRespectsAnActiveCooldown() throws IOException {

        // Simulate activateBlockCooldown() from a previous run.
        ReflectionTestUtils.setField(scrapeService, "blockedUntil",
                System.currentTimeMillis() + 60_000L);

        scheduler.runScheduledTick(LocalTime.of(12, 0));

        String log = Files.readString(logFile);

        // The tick fired and handed off to the service, whose pre-tick
        // guard paused the run before any user was processed.
        assertTrue(log.contains("Naukri automation is currently paused."));

        assertTrue(log.contains("Cooldown remaining:"));

        assertFalse(log.contains("Starting Naukri scrape"));

        assertFalse(log.contains("Naukri scrape finished."));
    }

    /*
     * The stagger clause: the three schedules share one 3h cadence from
     * boot, and the Naukri tick's offset keeps it far from both the
     * Indeed tick and the upload tick — pinned on the annotations so the
     * guarantees survive refactors. A multi-hour live observation is not
     * required: equal cadences plus distinct offsets mean no two ticks can
     * ever coincide (all three automations also serialize per run through
     * their own running flags).
     */
    @Test
    void naukriTickIsStaggeredFromTheIndeedAndUploadTicks() throws Exception {

        Scheduled naukri = NaukriScrapeScheduler.class
                .getMethod("scheduleNaukriScrape").getAnnotation(Scheduled.class);

        Scheduled indeed = IndeedScrapeScheduler.class
                .getMethod("scheduleIndeedScrape").getAnnotation(Scheduled.class);

        Scheduled upload = ResumeUploadScheduler.class
                .getMethod("scheduleResumeUpload").getAnnotation(Scheduled.class);

        // initialDelay() is -1 when unset, which Spring treats as 0.
        long naukriFirstTick = Math.max(0, naukri.initialDelay());

        long indeedFirstTick = Math.max(0, indeed.initialDelay());

        long uploadFirstTick = Math.max(0, upload.initialDelay());

        // At least 30 minutes between the Naukri tick and each sibling.
        assertTrue(Math.abs(naukriFirstTick - indeedFirstTick) >= 1_800_000,
                "Naukri tick must be offset from the Indeed tick");

        assertTrue(Math.abs(naukriFirstTick - uploadFirstTick) >= 1_800_000,
                "Naukri tick must be offset from the upload tick");

        // Same 3h cadence as the Indeed scraper, so the offsets persist.
        assertEquals(indeed.fixedDelay(), naukri.fixedDelay());

        assertEquals(10_800_000L, naukri.fixedDelay());
    }
}
