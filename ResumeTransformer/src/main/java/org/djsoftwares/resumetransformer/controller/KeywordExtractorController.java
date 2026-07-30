package org.djsoftwares.resumetransformer.controller;

import org.djsoftwares.resumetransformer.service.KeywordExtractorService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping(value = "/api/keywords", consumes = "text/plain")
public class KeywordExtractorController {

    private final KeywordExtractorService keywordExtractorService;

    public KeywordExtractorController(KeywordExtractorService keywordExtractorService) {
        this.keywordExtractorService = keywordExtractorService;
    }

    @PostMapping("/extract")
    public ResponseEntity<List<String>> extractKeywords(@RequestBody String jobDescription) {
        List<String> keywords = keywordExtractorService.extractKeywords(jobDescription);
        return ResponseEntity.ok(keywords);
    }
}