package org.djsoftwares.resumetransformer.controller;

import org.djsoftwares.resumetransformer.DTO.ExperienceDTO;
import org.djsoftwares.resumetransformer.entity.Experience;
import org.djsoftwares.resumetransformer.service.ExperienceService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/experiences")
public class ExperienceController {

    private final ExperienceService experienceService;

    public ExperienceController(ExperienceService experienceService) {
        this.experienceService = experienceService;
    }

    @PostMapping
    public Experience createExperience(@RequestBody ExperienceDTO experienceDTO) {
        return experienceService.saveExperience(experienceDTO);
    }

//    @GetMapping
//    public List<Experience> getAllExperiences() {
//        return experienceService.getAllExperiences();
//    }
//
//    @GetMapping("/fetchExperienceByPhoneNumber")
//    public Experience fetchExperienceByUserDetails_PhoneNumber(@RequestBody String phoneNumber) {
//        return experienceService.getExperiences(phoneNumber);
//    }

    @PutMapping("/{id}")
    public Experience updateExperience(@RequestBody ExperienceDTO experience) {

        return experienceService.updateExperience(experience);
    }

    @DeleteMapping("/{id}")
    public void deleteExperience(@PathVariable Long id) {
        experienceService.deleteExperience(id);
    }
}
