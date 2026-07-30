package org.djsoftwares.resumetransformer.controller;

import org.djsoftwares.resumetransformer.DTO.EducationDTO;
import org.djsoftwares.resumetransformer.service.EducationService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/edu")
public class EducationController {

    EducationService educationService;

    public EducationController(EducationService educationService) {
        this.educationService = educationService;
    }

    @PostMapping("/save")
    public void saveEducation(@RequestBody EducationDTO educationDTO) {
        educationService.saveEducationDetails(educationDTO);
    }
}
