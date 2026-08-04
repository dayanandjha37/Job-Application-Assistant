package org.djsoftwares.resumetransformer.service;

import lombok.RequiredArgsConstructor;
import org.djsoftwares.resumetransformer.DTO.ProjectDTO;
import org.djsoftwares.resumetransformer.entity.Project;
import org.djsoftwares.resumetransformer.repository.ProjectRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ProjectService {

    private final ProjectRepository projectRepository;

    public List<Project> saveProjects(List<ProjectDTO> dtos) {

        if (dtos == null || dtos.isEmpty()) {
            return new ArrayList<>();
        }

        List<Project> projects = new ArrayList<>();

        for (ProjectDTO dto : dtos) {

            Project project = Project.builder().projectName(dto.getProjectName()).technologies(dto.getTechnologies()).phoneNumber(dto.getPhoneNumber()).highlights(dto.getHighlights() != null ? dto.getHighlights() : "").build();

            projects.add(project);
        }

        return projectRepository.saveAll(projects);
    }

    public List<Project> getProjectsByPhoneNumber(String phoneNumber) {
        return projectRepository.findByPhoneNumber(phoneNumber);
    }

    public List<Project> getAllProjects() {
        return projectRepository.findAll();
    }

    public Project getProjectById(Long id) {
        return projectRepository.findById(id).orElseThrow(() -> new RuntimeException("Project not found with id: " + id));
    }

    public void deleteProject(Long id) {

        if (!projectRepository.existsById(id)) {
            throw new RuntimeException("Project not found with id: " + id);
        }

        projectRepository.deleteById(id);
    }
}