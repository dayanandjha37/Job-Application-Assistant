package com.naukri.updater.controller;

import com.naukri.updater.model.IndeedJob;
import com.naukri.updater.service.IndeedJobExportService;
import com.naukri.updater.service.IndeedService;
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

@RestController
@RequestMapping("/api/indeed")
@RequiredArgsConstructor
public class IndeedController {

    private final IndeedService indeedService;

    private final IndeedJobExportService indeedJobExportService;

    @PostMapping("/process")
    public ResponseEntity<String> processIndeedJobs() {

        CompletableFuture.runAsync(indeedService::processJobs);

        return ResponseEntity.accepted().body("Indeed job processing started.");
    }

    /*
     * Debugging/inspection convenience — not used by the Python pipeline.
     * Optional since filter takes an ISO timestamp (e.g. 2026-08-19T10:15:00).
     */
    @GetMapping("/jobs")
    public ResponseEntity<List<IndeedJob>> getScrapedJobs(
            @RequestParam(required = false) LocalDateTime since) {

        return ResponseEntity.ok(indeedJobExportService.readSince(since));
    }
}
