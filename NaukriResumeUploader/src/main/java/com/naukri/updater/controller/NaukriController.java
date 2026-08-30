package com.naukri.updater.controller;

import com.naukri.updater.model.NaukriJob;
import com.naukri.updater.service.JobExportService;
import com.naukri.updater.service.NaukriScrapeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/*
 * REST surface of the Naukri scraper (Story 21), mirroring IndeedController:
 * a manual async trigger and a JSONL inspection endpoint. Neither is used by
 * the Python pipeline — debugging/inspection convenience only.
 */
@RestController
@RequestMapping("/api/naukri")
@RequiredArgsConstructor
public class NaukriController {

    private final NaukriScrapeService naukriScrapeService;

    private final JobExportService jobExportService;

    @PostMapping("/process")
    public ResponseEntity<String> processNaukriJobs() {

        CompletableFuture.runAsync(naukriScrapeService::processJobs);

        return ResponseEntity.accepted().body("Naukri job processing started.");
    }

    /*
     * Every scraped Naukri job across the per-user files under
     * <indeed.jobs.export.dir>/naukri/. Optional since filter takes an ISO
     * timestamp (e.g. 2026-08-29T10:15:00).
     */
    @GetMapping("/jobs")
    public ResponseEntity<List<NaukriJob>> getScrapedJobs(
            @RequestParam(required = false) LocalDateTime since) {

        return ResponseEntity.ok(jobExportService.readNaukriSince(since));
    }
}
