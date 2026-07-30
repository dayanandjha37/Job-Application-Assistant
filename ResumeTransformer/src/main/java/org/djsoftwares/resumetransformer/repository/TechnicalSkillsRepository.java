package org.djsoftwares.resumetransformer.repository;

import org.djsoftwares.resumetransformer.entity.TechnicalSkills;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TechnicalSkillsRepository extends JpaRepository<TechnicalSkills, Long> {
    List<TechnicalSkills> findTechnicalSkillsByUserDetails_PhoneNumber(String userDetailsPhoneNumber);
}
