package com.naukri.updater.scheduler;

import com.naukri.updater.service.NaukriService;
import com.naukri.updater.util.AppLogger;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalTime;

@Component
@RequiredArgsConstructor
public class ResumeUploadScheduler {

    private final NaukriService naukriService;
    private final AppLogger appLogger;

    // Run every 3 hours (10800000 ms)
    @Scheduled(fixedRate = 10800000)
    public void scheduleResumeUpload() {
        LocalTime now = LocalTime.now();
        LocalTime start = LocalTime.of(0, 0);
        LocalTime end = LocalTime.of(23, 59);

        if (now.isAfter(start) && now.isBefore(end)) {
            appLogger.log("Scheduled window open (" + start + " - " + end + "). Starting upload process...");
            naukriService.uploadResume();
        } else {
            appLogger.log("Scheduled window closed. Skipping upload process.");
        }
    }
}
