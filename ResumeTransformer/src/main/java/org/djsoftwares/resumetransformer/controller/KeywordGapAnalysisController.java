package org.djsoftwares.resumetransformer.controller;

import org.djsoftwares.resumetransformer.DTO.KeywordAnalysisRequest;
import org.djsoftwares.resumetransformer.DTO.KeywordAnalysisResult;
import org.djsoftwares.resumetransformer.service.KeywordGapAnalysisService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/keywords")
public class KeywordGapAnalysisController {

    private final KeywordGapAnalysisService keywordGapAnalysisService;

    public KeywordGapAnalysisController(KeywordGapAnalysisService keywordGapAnalysisService) {
        this.keywordGapAnalysisService = keywordGapAnalysisService;
    }

    @PostMapping("/analyze")
    public ResponseEntity<KeywordAnalysisResult> analyze(@RequestBody KeywordAnalysisRequest request) {
        KeywordAnalysisResult result =
                keywordGapAnalysisService.analyzeKeywords(request.getPhoneNumber(), request.getJobDescription());
        return ResponseEntity.ok(result);
    }
}
