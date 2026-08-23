package com.naukri.updater.scheduler;

import com.naukri.updater.service.IndeedService;
import com.naukri.updater.util.AppLogger;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalTime;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
@RequiredArgsConstructor
public class IndeedScrapeScheduler {

    private final IndeedService indeedService;
    private final AppLogger appLogger;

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

            LocalTime start = LocalTime.of(7, 0);

            LocalTime end = LocalTime.of(21, 0);


            if (now.isAfter(start) && now.isBefore(end)) {
//            if (true) {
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
