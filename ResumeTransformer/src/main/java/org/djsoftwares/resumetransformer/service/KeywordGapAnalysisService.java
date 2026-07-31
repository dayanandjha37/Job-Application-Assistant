package org.djsoftwares.resumetransformer.service;

import org.djsoftwares.resumetransformer.DTO.KeywordAnalysisResult;
import org.djsoftwares.resumetransformer.entity.Experience;
import org.djsoftwares.resumetransformer.entity.TechnicalSkills;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Classifies job-description keywords against the candidate's own data (no LLM for evidence):
 *
 * <ul>
 *     <li><b>SUPPORTED</b>        — found in the golden source of truth. Sent to the rewriter.</li>
 *     <li><b>KNOWN_BUT_MISSING</b> — not in the truth, but present in the user's TechnicalSkills.
 *         Reported so the user can manually update their golden source of truth. (e.g. Docker, Kubernetes)</li>
 *     <li><b>NEVER_WORKED</b>     — not in the truth and not in TechnicalSkills. Excluded from the resume;
 *         never suggested as a truth update.</li>
 * </ul>
 * <p>
 * Evidence is checked by normalizing strings (lowercase, non-alphanumeric collapsed) and substring
 * matching against the concatenated golden sources and the TechnicalSkills names.
 */
@Service
public class KeywordGapAnalysisService {

    private final KeywordExtractorService keywordExtractorService;
    private final TechnicalSkillService technicalSkillService;
    private final ExperienceService experienceService;

    public KeywordGapAnalysisService(KeywordExtractorService keywordExtractorService,
                                     TechnicalSkillService technicalSkillService,
                                     ExperienceService experienceService) {
        this.keywordExtractorService = keywordExtractorService;
        this.technicalSkillService = technicalSkillService;
        this.experienceService = experienceService;
    }

    public KeywordAnalysisResult analyzeKeywords(String phoneNumber, String jobDescription) {

        List<String> extractedKeywords = keywordExtractorService.extractKeywords(jobDescription);

        // Known skills: from the TechnicalSkills master list for this user.
        Set<String> knownSkillNames = technicalSkillService
                .fetchAllTechnicalSkillOfUserByPhoneNumber(phoneNumber).stream()
                .map(TechnicalSkills::getSkillName)
                .map(KeywordGapAnalysisService::normalize)
                .collect(Collectors.toSet());

        // Golden source of truth: concatenated normalized text from every experience.
        String truthBlob = experienceService.getAllExperiencesByUserDetails_PhoneNumber(phoneNumber).stream()
                .map(Experience::getGoldenSourceOfTruth)
                .filter(s -> s != null && !s.isBlank())
                .map(KeywordGapAnalysisService::normalize)
                .collect(Collectors.joining("  "));

        List<String> supported = new ArrayList<>();
        List<String> knownButMissing = new ArrayList<>();
        List<String> neverWorked = new ArrayList<>();

        for (String keyword : extractedKeywords) {
            if (keyword == null || keyword.isBlank()) {
                continue;
            }
            String normalized = normalize(keyword);

            boolean inTruth = !truthBlob.isBlank() && truthBlob.contains(normalized);
            boolean inKnownSkills = knownSkillNames.contains(normalized)
                    || knownSkillNames.stream().anyMatch(skill -> skill.contains(normalized) || normalized.contains(skill));

            if (inTruth) {
                supported.add(keyword);
            } else if (inKnownSkills) {
                knownButMissing.add(keyword);
            } else {
                neverWorked.add(keyword);
            }
        }

        return KeywordAnalysisResult.builder()
                .supportedKeywords(supported)
                .knownButMissingKeywords(knownButMissing)
                .neverWorkedKeywords(neverWorked)
                .effectiveKeywords(new ArrayList<>(supported))
                .build();
    }

    /**
     * Lowercase and collapse to a sequence of alphanumeric words separated by single spaces,
     * so that "Spring Boot", "spring-boot" and "SpringBoot" all compare equal.
     */
    static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.toLowerCase()
                .replaceAll("[^a-z0-9]+", " ")
                .trim();
    }
}
