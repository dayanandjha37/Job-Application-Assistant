package org.djsoftwares.resumetransformer.service;

import org.djsoftwares.resumetransformer.DTO.ExperienceDTO;
import org.djsoftwares.resumetransformer.DTO.KeywordAnalysisResult;
import org.djsoftwares.resumetransformer.DTO.ResumeData;
import org.djsoftwares.resumetransformer.entity.*;
import org.jspecify.annotations.NonNull;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ResumeDataAssemblerService {

    private final UserDetailsService userDetailsService;
    private final EducationService educationService;
    private final ExperienceService experienceService;
    private final TechnicalSkillService technicalSkillService;
    private final ExperienceReWritingService experienceReWritingService;
    private final KeywordGapAnalysisService keywordGapAnalysisService;
    private final ProjectService projectService;

    public ResumeDataAssemblerService(UserDetailsService userDetailsService, EducationService educationService, ExperienceService experienceService, TechnicalSkillService technicalSkillService, ExperienceReWritingService experienceReWritingService, KeywordGapAnalysisService keywordGapAnalysisService, ProjectService projectService) {
        this.userDetailsService = userDetailsService;
        this.educationService = educationService;
        this.experienceService = experienceService;
        this.technicalSkillService = technicalSkillService;
        this.experienceReWritingService = experienceReWritingService;
        this.keywordGapAnalysisService = keywordGapAnalysisService;
        this.projectService = projectService;
    }

    public ResumeData assembleResumeData(String phoneNumber, String jobDescription) {

        UserDetails userDetails = userDetailsService.getUserDetails(phoneNumber);
        List<Education> educations = educationService.fetchEducation(phoneNumber);
        List<Experience> allExperienceOfTheUser = experienceService.getAllExperiencesByUserDetails_PhoneNumber(phoneNumber);
        // Classify extracted keywords: supported / known-but-missing / never-worked.
        // Only the supported (effective) keywords are fed to the rewriter so that keywords the
        // candidate has never worked on never appear on the resume.
        KeywordAnalysisResult keywordAnalysis = keywordGapAnalysisService.analyzeKeywords(phoneNumber, jobDescription);

        List<String> effectiveKeywords = getKeywords(keywordAnalysis);

        List<ExperienceDTO> experienceDTO = experienceReWritingService.rewriteExperience(allExperienceOfTheUser, effectiveKeywords);
        List<TechnicalSkills> allTechnicalSkillOfUser = technicalSkillService.fetchAllTechnicalSkillOfUserByPhoneNumber(phoneNumber);
        List<Project> projects = projectService.getProjectsByPhoneNumber(phoneNumber);

        return ResumeData.builder().educations(educations).experienceDTO(experienceDTO).extractedKeywords(keywordAnalysis.getSupportedKeywords())
                .userDetails(userDetails).allTechnicalSkillOfUser(allTechnicalSkillOfUser).keywordAnalysisResult(keywordAnalysis).projects(projects).build();
    }

    private static @NonNull List<String> getKeywords(KeywordAnalysisResult keywordAnalysis) {
        List<String> effectiveKeywords = keywordAnalysis.getEffectiveKeywords();
        List<String> neverWorkedKeywords = keywordAnalysis.getNeverWorkedKeywords();
        List<String> knownButMissingKeywords = keywordAnalysis.getKnownButMissingKeywords();

        System.out.println("Known But Missing Keywords:");
        knownButMissingKeywords.forEach(System.out::println);

        System.out.println("Never worked keywords:");
        neverWorkedKeywords.forEach(System.out::println);

        System.out.println("Effective keywords:");
        effectiveKeywords.forEach(System.out::println);
        return effectiveKeywords;
    }
}
