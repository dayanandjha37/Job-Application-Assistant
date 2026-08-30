package com.naukri.updater.scheduler;

import com.naukri.updater.service.NaukriScrapeService;
import com.naukri.updater.util.AppLogger;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalTime;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
@RequiredArgsConstructor
public class NaukriScrapeScheduler {

    private final NaukriScrapeService naukriScrapeService;
    private final AppLogger appLogger;

    /*
     * Scrape window (local time, HH:mm). Same defaults and override shape
     * as the Indeed scheduler: an explicitly sanctioned off-window run can
     * widen it per launch via property or environment variable
     * (NAUKRI_SCHEDULER_WINDOW_START / _END). The Indeed and upload
     * windows are never affected by this override.
     */
    @Value("${naukri.scheduler.window.start:07:00}")
    private String windowStart;

    @Value("${naukri.scheduler.window.end:21:00}")
    private String windowEnd;

    private final AtomicBoolean running = new AtomicBoolean(false);


    /*
     * Runs every 3 hours while the app is up, STAGGERED from the other two
     * automations (all three share one residential IP, so their ticks must
     * never hit the wire simultaneously):
     *
     *   resume upload  ~t+0      (fixedRate  3h)
     *   Indeed scrape  ~t+30s    (fixedDelay 3h)
     *   Naukri scrape  ~t+90min  (fixedDelay 3h)  <- this scheduler
     *
     * All three share the 3h cadence measured from boot, so the offsets
     * keep the ticks ~90 minutes apart for the app's lifetime. The first
     * Naukri attempt fires 90 minutes after Spring Boot starts.
     */
    @Scheduled(fixedDelay = 10_800_000, initialDelay = 5_400_000)
    public void scheduleNaukriScrape() {

        runScheduledTick(LocalTime.now());
    }


    /*
     * The tick body with the clock injected so the window gate (and its
     * hand-off to the scrape service) is unit-testable without waiting
     * for real time. The per-source cooldown guard itself lives inside
     * NaukriScrapeService.processJobs() and is checked there before any
     * user is processed — a tick inside the window during a cooldown
     * still no-ops, mirroring the Indeed scheduler/cooldown contract.
     */
    void runScheduledTick(LocalTime now) {

        if (!running.compareAndSet(false, true)) {

            appLogger.log("Previous Naukri scheduler run " + "is still active. Skipping.");
            return;
        }


        try {

            LocalTime start = LocalTime.parse(windowStart);

            LocalTime end = LocalTime.parse(windowEnd);


            if (now.isAfter(start) && now.isBefore(end)) {

                appLogger.log("Naukri scrape scheduler started.");

                naukriScrapeService.processJobs();

            } else {

                appLogger.log("Outside Naukri scheduler window. " + "Skipping.");
            }


        } catch (Exception e) {

            appLogger.logError("Naukri scheduler failed.", e);

        } finally {

            running.set(false);
        }
    }
}
