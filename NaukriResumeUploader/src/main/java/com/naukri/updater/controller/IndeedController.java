package com.naukri.updater.controller;

import com.naukri.updater.service.IndeedService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.CompletableFuture;

@RestController
@RequestMapping("/api/indeed")
@RequiredArgsConstructor
public class IndeedController {

    private final IndeedService indeedService;

    @PostMapping("/process")
    public ResponseEntity<String> processIndeedJobs() {

        CompletableFuture.runAsync(indeedService::processJobs);

        return ResponseEntity.accepted().body("Indeed job processing started.");
    }
}
