package org.djsoftwares.resumetransformer.repository;

import org.djsoftwares.resumetransformer.entity.Project;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ProjectRepository extends JpaRepository<Project, Long> {

    List<Project> findByPhoneNumber(String phoneNumber);

    void deleteByPhoneNumber(String phoneNumber);
}