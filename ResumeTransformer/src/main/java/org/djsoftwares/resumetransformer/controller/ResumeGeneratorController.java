package org.djsoftwares.resumetransformer.controller;

import org.djsoftwares.resumetransformer.service.ResumeGeneratorService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/resume")
public class ResumeGeneratorController {

    private final ResumeGeneratorService resumeGeneratorService;

    public ResumeGeneratorController(ResumeGeneratorService resumeGeneratorService) {
        this.resumeGeneratorService = resumeGeneratorService;
    }

    @PostMapping("/generate")
    public ResponseEntity<String> generateResume(@RequestParam String phoneNumber, @RequestParam String description) {

        resumeGeneratorService.generateResumeByUserPhoneNumberAndJobDescription(phoneNumber, description);

        return ResponseEntity.ok("Resume generated successfully.");
    }
}