package org.djsoftwares.resumetransformer.service;

import org.djsoftwares.resumetransformer.DTO.TechnicalSkillDTO;
import org.djsoftwares.resumetransformer.entity.TechnicalSkills;
import org.djsoftwares.resumetransformer.entity.UserDetails;
import org.djsoftwares.resumetransformer.repository.TechnicalSkillsRepository;
import org.djsoftwares.resumetransformer.repository.UserDetailsRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class TechnicalSkillService {

    private final TechnicalSkillsRepository technicalSkillsRepository;
    private final UserDetailsRepository userDetailsRepository;

    public TechnicalSkillService(TechnicalSkillsRepository technicalSkillsRepository,
                                 UserDetailsRepository userDetailsRepository) {
        this.technicalSkillsRepository = technicalSkillsRepository;
        this.userDetailsRepository = userDetailsRepository;
    }

    public List<TechnicalSkills> saveTechnicalSkills(List<TechnicalSkillDTO> dtos) {

        UserDetails userDetails =
                userDetailsRepository.getUserDetailsByPhoneNumber(dtos.get(0).getPhoneNumber());
        List<TechnicalSkills> technicalSkills = new ArrayList<>();
        for (TechnicalSkillDTO dto : dtos) {
            TechnicalSkills technicalSkill = TechnicalSkills.builder()
                    .skillName(dto.getSkillName())
                    .skillType(dto.getCategory())
                    .userDetails(userDetails)
                    .build();
            technicalSkills.add(technicalSkill);
        }


        return technicalSkillsRepository.saveAll(technicalSkills);
    }


    public TechnicalSkills updateTechnicalSkill(Long id, TechnicalSkillDTO dto) {

        TechnicalSkills skill = technicalSkillsRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Technical Skill not found"));

        skill.setSkillName(dto.getSkillName());
        skill.setSkillType(dto.getCategory());

        return technicalSkillsRepository.save(skill);
    }

    public void deleteTechnicalSkill(Long id) {
        technicalSkillsRepository.deleteById(id);
    }

    public List<TechnicalSkills> fetchAllTechnicalSkillOfUserByPhoneNumber(String phoneNumber) {

        return technicalSkillsRepository.findTechnicalSkillsByUserDetails_PhoneNumber(phoneNumber);
    }
}
