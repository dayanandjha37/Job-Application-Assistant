package org.djsoftwares.resumetransformer.service;

import org.djsoftwares.resumetransformer.DTO.ExperienceDTO;
import org.djsoftwares.resumetransformer.DTO.ResumeData;
import org.djsoftwares.resumetransformer.entity.Education;
import org.djsoftwares.resumetransformer.entity.Experience;
import org.djsoftwares.resumetransformer.entity.TechnicalSkills;
import org.djsoftwares.resumetransformer.entity.UserDetails;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ResumeDataAssemblerService {

    private final UserDetailsService userDetailsService;
    private final KeywordExtractorService keywordExtractorService;
    private final EducationService educationService;
    private final ExperienceService experienceService;
    private final TechnicalSkillService technicalSkillService;
    private final ExperienceReWritingService experienceReWritingService;

    public ResumeDataAssemblerService(UserDetailsService userDetailsService, KeywordExtractorService keywordExtractorService, EducationService educationService, ExperienceService experienceService, TechnicalSkillService technicalSkillService, ExperienceReWritingService experienceReWritingService) {
        this.userDetailsService = userDetailsService;
        this.keywordExtractorService = keywordExtractorService;
        this.educationService = educationService;
        this.experienceService = experienceService;
        this.technicalSkillService = technicalSkillService;
        this.experienceReWritingService = experienceReWritingService;
    }

    public ResumeData assembleResumeData(String phoneNumber, String jobDescription) {

        UserDetails userDetails = userDetailsService.getUserDetails(phoneNumber);
        List<Education> educations = educationService.fetchEducation(phoneNumber);
        List<Experience> allExperienceOfTheUser = experienceService.getAllExperiencesByUserDetails_PhoneNumber(phoneNumber);
        List<String> extractedKeywords = keywordExtractorService.extractKeywords(jobDescription);
        List<ExperienceDTO> experienceDTO = experienceReWritingService.rewriteExperience(allExperienceOfTheUser, extractedKeywords);
        List<TechnicalSkills> allTechnicalSkillOfUser = technicalSkillService.fetchAllTechnicalSkillOfUserByPhoneNumber(phoneNumber);

        return ResumeData.builder().educations(educations).experienceDTO(experienceDTO).extractedKeywords(extractedKeywords)
                .userDetails(userDetails).allTechnicalSkillOfUser(allTechnicalSkillOfUser).build();
    }
}
