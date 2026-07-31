package org.djsoftwares.resumetransformer.DTO;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.djsoftwares.resumetransformer.entity.Education;
import org.djsoftwares.resumetransformer.entity.Experience;
import org.djsoftwares.resumetransformer.entity.TechnicalSkills;
import org.djsoftwares.resumetransformer.entity.UserDetails;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ResumeData {
    UserDetails userDetails;
    List<Education> educations;
    List<Experience> allExperiences;
    List<String> extractedKeywords;
    List<ExperienceDTO> experienceDTO;
    List<TechnicalSkills> allTechnicalSkillOfUser;
    KeywordAnalysisResult keywordAnalysisResult;
}
