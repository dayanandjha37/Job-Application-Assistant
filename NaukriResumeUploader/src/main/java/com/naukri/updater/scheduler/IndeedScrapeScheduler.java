package com.naukri.updater.scheduler;

import com.naukri.updater.service.IndeedService;
import com.naukri.updater.util.AppLogger;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalTime;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
@RequiredArgsConstructor
public class IndeedScrapeScheduler {

    private final IndeedService indeedService;
    private final AppLogger appLogger;

    /*
     * Scrape window (local time, HH:mm). Defaults keep the historical
     * 07:00 - 21:00 gate, but an explicitly sanctioned off-window run
     * (e.g. a verification run) can widen it per launch via property or
     * environment variable (INDEED_SCHEDULER_WINDOW_START / _END).
     * The Naukri upload scheduler keeps its own hardcoded window and is
     * never affected by this override.
     */
    @Value("${indeed.scheduler.window.start:07:00}")
    private String windowStart;

    @Value("${indeed.scheduler.window.end:21:00}")
    private String windowEnd;

    private final AtomicBoolean running = new AtomicBoolean(false);


    /*
     * Runs every 3 hours while the app is up.
     *
     * First attempt:
     * 30 seconds after Spring Boot starts — so starting the app kicks off a
     * scrape immediately, then the cadence repeats.
     */
    @Scheduled(fixedDelay = 10_800_000, initialDelay = 30_000)
    public void scheduleIndeedScrape() {

        if (!running.compareAndSet(false, true)) {

            appLogger.log("Previous Indeed scheduler run " + "is still active. Skipping.");
            return;
        }


        try {

            LocalTime now = LocalTime.now();

            LocalTime start = LocalTime.parse(windowStart);

            LocalTime end = LocalTime.parse(windowEnd);


            if (now.isAfter(start) && now.isBefore(end)) {

                appLogger.log("Indeed scheduler started.");

                indeedService.processJobs();

            } else {

                appLogger.log("Outside Indeed scheduler window. " + "Skipping.");
            }


        } catch (Exception e) {

            appLogger.logError("Indeed scheduler failed.", e);

        } finally {

            running.set(false);
        }
    }
}
