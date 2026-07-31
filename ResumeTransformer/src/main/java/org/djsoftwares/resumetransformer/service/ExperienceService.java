package org.djsoftwares.resumetransformer.service;


import org.djsoftwares.resumetransformer.DTO.ExperienceDTO;
import org.djsoftwares.resumetransformer.entity.Experience;
import org.djsoftwares.resumetransformer.entity.UserDetails;
import org.djsoftwares.resumetransformer.repository.ExperienceRepository;
import org.djsoftwares.resumetransformer.repository.UserDetailsRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class ExperienceService {

    private final ExperienceRepository experienceRepository;
    private final UserDetailsRepository userDetailsRepository;

    public ExperienceService(ExperienceRepository experienceRepository, UserDetailsRepository userDetailsRepository) {
        this.experienceRepository = experienceRepository;
        this.userDetailsRepository = userDetailsRepository;
    }

    public List<Experience> saveExperience(List<ExperienceDTO> experiences) {
        UserDetails userDetails = userDetailsRepository.getUserDetailsByPhoneNumber(experiences.get(0).getPhoneNumber());
        List<Experience> experienceList = new ArrayList<>();
        for (ExperienceDTO experience : experiences) {
            Experience experienceEntity = Experience.builder().company(experience.getCompany())
                    .placeOfCompany(experience.getPlaceOfCompany())
                    .position(experience.getPosition())
                    .startingMonthYear(experience.getStartingMonthYear())
                    .endingMonthYear(experience.getEndingMonthYear())
                    .userDetails(userDetails)
                    .goldenSourceOfTruth(experience.getGoldenSourceOfTruth()).build();
            experienceList.add(experienceEntity);
        }
        return experienceRepository.saveAll(experienceList);
    }

    public List<Experience> getAllExperiencesByUserDetails_PhoneNumber(String phoneNumber) {
        return experienceRepository.findAllByUserDetails_PhoneNumber(phoneNumber);
    }

    public Experience updateExperience(ExperienceDTO updatedExperience) {

        Experience experience = experienceRepository.getExperienceById(updatedExperience.getExperienceId());

        experience.setCompany(updatedExperience.getCompany());
        experience.setStartingMonthYear(updatedExperience.getStartingMonthYear());
        experience.setEndingMonthYear(updatedExperience.getEndingMonthYear());
        experience.setPosition(updatedExperience.getPosition());
        experience.setPlaceOfCompany(updatedExperience.getPlaceOfCompany());
        experience.setGoldenSourceOfTruth(updatedExperience.getGoldenSourceOfTruth());

        return experienceRepository.save(experience);
    }

//    public Experience getExperiences(String phoneNumber) {
//        return experienceRepository.getExperienceByUserDetails_PhoneNumber(phoneNumber);
//    }

    public void deleteExperience(Long id) {
        experienceRepository.deleteById(id);
    }
}