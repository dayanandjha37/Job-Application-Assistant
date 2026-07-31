package org.djsoftwares.resumetransformer.controller;

import org.djsoftwares.resumetransformer.DTO.TechnicalSkillDTO;
import org.djsoftwares.resumetransformer.entity.TechnicalSkills;
import org.djsoftwares.resumetransformer.service.TechnicalSkillService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/technical-skills")
public class TechnicalSkillController {

    private final TechnicalSkillService technicalSkillService;

    public TechnicalSkillController(TechnicalSkillService technicalSkillService) {
        this.technicalSkillService = technicalSkillService;
    }

    @PostMapping("/create")
    public List<TechnicalSkills> saveTechnicalSkill(@RequestBody List<TechnicalSkillDTO> dtos) {
        return technicalSkillService.saveTechnicalSkills(dtos);
    }

    @PutMapping("/{id}")
    public TechnicalSkills updateTechnicalSkill(@PathVariable Long id, @RequestBody TechnicalSkillDTO dto) {
        return technicalSkillService.updateTechnicalSkill(id, dto);
    }

    @DeleteMapping("/{id}")
    public void deleteTechnicalSkill(@PathVariable Long id) {
        technicalSkillService.deleteTechnicalSkill(id);
    }
}