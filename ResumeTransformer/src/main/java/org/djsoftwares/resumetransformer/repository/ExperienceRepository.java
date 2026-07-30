package org.djsoftwares.resumetransformer.repository;


import org.djsoftwares.resumetransformer.entity.Experience;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExperienceRepository extends JpaRepository<Experience, Long> {
    List<Experience> getExperienceByUserDetails_PhoneNumber(String userDetailsPhoneNumber);

    Experience getExperienceById(Long experienceId);

    List<Experience> findAllByUserDetails_PhoneNumber(String userDetailsPhoneNumber);
}
