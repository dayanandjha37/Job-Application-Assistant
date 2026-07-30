package org.djsoftwares.resumetransformer.repository;

import org.djsoftwares.resumetransformer.entity.Education;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EducationRepository extends JpaRepository<Education, Long> {

    List<Education> findAllByUserDetails_PhoneNumber(String userDetailsPhoneNumber);
}
