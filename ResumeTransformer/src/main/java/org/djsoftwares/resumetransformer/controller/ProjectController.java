package org.djsoftwares.resumetransformer.controller;

import lombok.RequiredArgsConstructor;
import org.djsoftwares.resumetransformer.DTO.ProjectDTO;
import org.djsoftwares.resumetransformer.entity.Project;
import org.djsoftwares.resumetransformer.service.ProjectService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/projects")
@RequiredArgsConstructor
public class ProjectController {

    private final ProjectService projectService;

    @PostMapping
    public ResponseEntity<List<Project>> saveProjects(
            @RequestBody List<ProjectDTO> projectDTOs) {

        return ResponseEntity.ok(
                projectService.saveProjects(projectDTOs)
        );
    }

    @GetMapping("/user/{phoneNumber}")
    public ResponseEntity<List<Project>> getProjectsByPhoneNumber(
            @PathVariable String phoneNumber) {

        return ResponseEntity.ok(
                projectService.getProjectsByPhoneNumber(phoneNumber)
        );
    }

    @GetMapping
    public ResponseEntity<List<Project>> getAllProjects() {
        return ResponseEntity.ok(
                projectService.getAllProjects()
        );
    }

    @GetMapping("/{id}")
    public ResponseEntity<Project> getProjectById(
            @PathVariable Long id) {

        return ResponseEntity.ok(
                projectService.getProjectById(id)
        );
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteProject(
            @PathVariable Long id) {

        projectService.deleteProject(id);

        return ResponseEntity.noContent().build();
    }
}