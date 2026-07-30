package org.djsoftwares.resumetransformer.service;

import org.djsoftwares.resumetransformer.DTO.ExperienceDTO;
import org.djsoftwares.resumetransformer.entity.Experience;
import org.djsoftwares.resumetransformer.utils.Constants;
import org.jspecify.annotations.NonNull;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class ExperienceReWritingService {

    private ChatClient ollamaChatClient;

    public ExperienceReWritingService(ChatClient.Builder chatClientBuilder) {
        this.ollamaChatClient = chatClientBuilder.build();
    }


    public List<ExperienceDTO> rewriteExperience(List<Experience> experiences, List<String> extractedKeywords) {
        List<ExperienceDTO> experienceDTOs = new ArrayList<>();
        for (Experience experience : experiences) {

//            String skillMatchingTruthForThisExperience = ollamaChatClient.prompt()
//                    .system(Constants.REWRITE_EXPERIENCE)
//                    .user(experience.getGoldenSourceOfTruth())
//                    .call()
//                    .content();

            String skillMatchingTruthForThisExperience = ollamaChatClient.prompt().system(Constants.REWRITE_EXPERIENCE).user(u -> u.text("""
                    Target Job Keywords:
                    {keywords}
                    
                    Golden Source of Truth:
                    {truth}
                    """).param("keywords", String.join(", ", extractedKeywords)).param("truth", experience.getGoldenSourceOfTruth())).call().content();

            ExperienceDTO experienceDTO = getExperienceDTO(experience, skillMatchingTruthForThisExperience);
            experienceDTOs.add(experienceDTO);

        }


        return experienceDTOs;
    }

    private static @NonNull ExperienceDTO getExperienceDTO(Experience experience, String skillMatchingTruthForThisExperience) {
        ExperienceDTO experienceDTO = new ExperienceDTO();
        experienceDTO.setCompany(experience.getCompany());
        experienceDTO.setPosition(experience.getPosition());
        experienceDTO.setStartingMonthYear(experience.getStartingMonthYear());
        experienceDTO.setEndingMonthYear(experience.getEndingMonthYear());
        experienceDTO.setPlaceOfCompany(experience.getPlaceOfCompany());

        experienceDTO.setSkillMatchingTruth(skillMatchingTruthForThisExperience);
        return experienceDTO;
    }
}
