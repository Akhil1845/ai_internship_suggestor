
package com.example.internship_ai_backend.controller;

import com.example.internship_ai_backend.dto.ProjectRequest;
import com.example.internship_ai_backend.dto.ProjectResponse;
import com.example.internship_ai_backend.service.ProjectService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/students/projects")
public class ProjectController {

    private final ProjectService projectService;

    public ProjectController(ProjectService projectService) {
        this.projectService = projectService;
    }

    @GetMapping
    public ResponseEntity<?> getProjects(Authentication authentication) {
        try {
            String email = authentication.getName();

            List<ProjectResponse> projects =
                    projectService.getProjectsByEmail(email);

            return ResponseEntity.ok(projects);

        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", ex.getMessage()));
        }
    }

    @PostMapping
    public ResponseEntity<?> addProject(
            Authentication authentication,
            @RequestBody ProjectRequest request) {

        try {
            String email = authentication.getName();

            ProjectResponse project =
                    projectService.addProject(email, request);

            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(project);

        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", ex.getMessage()));
        }
    }

    @PutMapping("/{projectId}")
    public ResponseEntity<?> updateProject(
            @PathVariable Integer projectId,
            Authentication authentication,
            @RequestBody ProjectRequest request) {

        try {
            String email = authentication.getName();

            ProjectResponse project =
                    projectService.updateProject(email, projectId, request);

            return ResponseEntity.ok(project);

        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", ex.getMessage()));
        }
    }

    @DeleteMapping("/{projectId}")
    public ResponseEntity<?> deleteProject(
            @PathVariable Integer projectId,
            Authentication authentication) {

        try {
            String email = authentication.getName();

            projectService.deleteProject(email, projectId);

            return ResponseEntity.ok(
                    Map.of("message", "Project deleted successfully")
            );

        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", ex.getMessage()));
        }
    }
}
