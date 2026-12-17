
package com.example.internship_ai_backend.service;

import com.example.internship_ai_backend.dto.ProjectRequest;
import com.example.internship_ai_backend.dto.ProjectResponse;
import com.example.internship_ai_backend.entity.Project;
import com.example.internship_ai_backend.entity.Student;
import com.example.internship_ai_backend.repository.ProjectRepository;
import com.example.internship_ai_backend.repository.StudentRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final StudentRepository studentRepository;

    private final HttpClient httpClient;

    public ProjectService(ProjectRepository projectRepository,
                          StudentRepository studentRepository) {

        this.projectRepository = projectRepository;
        this.studentRepository = studentRepository;

        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    // ================= GET PROJECTS =================

    public List<ProjectResponse> getProjectsByEmail(String email) {

        Student student = findStudentByEmail(email);

        return projectRepository
                .findByStudentIdOrderByFeaturedDescUpdatedAtDesc(student.getId())
                .stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    // ================= ADD PROJECT =================

    @Transactional
    public ProjectResponse addProject(String email, ProjectRequest request) {

        Student student = findStudentByEmail(email);

        validateProjectRequest(request);

        Project project = new Project();

        applyRequest(project, request);

        project.setStudent(student);

        Project saved = projectRepository.save(project);

        return toResponse(saved);
    }

    // ================= UPDATE PROJECT =================

    @Transactional
    public ProjectResponse updateProject(String email,
                                         Integer projectId,
                                         ProjectRequest request) {

        Student student = findStudentByEmail(email);

        validateProjectRequest(request);

        Project project = projectRepository.findById(projectId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Project not found"));

        if (!project.getStudent().getId().equals(student.getId())) {
            throw new IllegalArgumentException(
                    "Project does not belong to this student");
        }

        applyRequest(project, request);

        Project saved = projectRepository.save(project);

        return toResponse(saved);
    }

    // ================= DELETE PROJECT =================

    @Transactional
    public void deleteProject(String email, Integer projectId) {

        Student student = findStudentByEmail(email);

        Project project = projectRepository.findById(projectId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Project not found"));

        if (!project.getStudent().getId().equals(student.getId())) {
            throw new IllegalArgumentException(
                    "Project does not belong to this student");
        }

        projectRepository.delete(project);
    }

    // ================= APPLY REQUEST =================

    private void applyRequest(Project project, ProjectRequest request) {

        project.setTitle(clean(request.getTitle()));

        project.setGithubLink(
                normalizeUrl(clean(request.getGithubLink()))
        );

        project.setDeployedLink(
                normalizeUrl(clean(request.getDeployedLink()))
        );

        project.setTechStack(clean(request.getTechStack()));

        project.setDescription(clean(request.getDescription()));

        project.setFeatured(request.isFeatured());
    }

    // ================= VALIDATE PROJECT =================

    private void validateProjectRequest(ProjectRequest request) {

        if (request == null) {
            throw new IllegalArgumentException(
                    "Project request body is required");
        }

        if (clean(request.getTitle()).isEmpty()) {
            throw new IllegalArgumentException(
                    "Project title is required");
        }

        String githubLink = clean(request.getGithubLink());
        String deployedLink = clean(request.getDeployedLink());

        if (githubLink.isEmpty() && deployedLink.isEmpty()) {
            throw new IllegalArgumentException(
                    "Please provide at least a GitHub repository link or a deployed website link");
        }

        // Verify GitHub repository if supplied.
        if (!githubLink.isEmpty()) {

            String normalizedGithub = normalizeUrl(githubLink);

            validateGitHubRepository(normalizedGithub);
        }

        // Verify deployed website if supplied.
        if (!deployedLink.isEmpty()) {

            String normalizedDeployed = normalizeUrl(deployedLink);

            validateDeployedWebsite(normalizedDeployed);
        }
    }

    // ================= NORMALIZE URL =================

    private String normalizeUrl(String value) {

        if (value == null || value.trim().isEmpty()) {
            return null;
        }

        String normalized = value.trim();

        if (!normalized.matches("(?i)^https?://.*")) {
            normalized = "https://" + normalized;
        }

        try {

            URI parsed = URI.create(normalized);

            String scheme = parsed.getScheme() == null
                    ? ""
                    : parsed.getScheme().toLowerCase();

            if (!"http".equals(scheme) && !"https".equals(scheme)) {
                throw new IllegalArgumentException("Invalid URL protocol");
            }

            if (parsed.getHost() == null || parsed.getHost().isBlank()) {
                throw new IllegalArgumentException("Invalid URL host");
            }

            if (parsed.getUserInfo() != null) {
                throw new IllegalArgumentException("URL credentials are not allowed");
            }

            return normalized;

        } catch (IllegalArgumentException ex) {

            throw new IllegalArgumentException(
                    "Invalid URL: " + value);
        }
    }

    // ================= GITHUB REPOSITORY VALIDATION =================

    private void validateGitHubRepository(String githubUrl) {

        try {

            URI uri = URI.create(githubUrl);

            String host = uri.getHost();

            if (host == null || !host.equalsIgnoreCase("github.com")) {
                throw new IllegalArgumentException(
                        "GitHub link must belong to github.com");
            }

            if (uri.getQuery() != null || uri.getFragment() != null) {
                throw new IllegalArgumentException(
                        "Enter a direct GitHub repository URL");
            }

            String path = uri.getPath();

            String[] parts = path.split("/");

            if (parts.length < 3 ||
                    !parts[0].isEmpty() ||
                    parts.length > 3) {

                throw new IllegalArgumentException(
                        "Enter a valid GitHub repository link, such as https://github.com/owner/repository");
            }

            String owner = parts[1];
            String repository = parts[2];

            if (repository.endsWith(".git")) {
                repository = repository.substring(
                        0, repository.length() - 4);
            }

            if (!owner.matches("[A-Za-z0-9-]+") ||
                    !repository.matches("[A-Za-z0-9._-]+") ||
                    repository.equals(".") ||
                    repository.equals("..")) {

                throw new IllegalArgumentException(
                        "Invalid GitHub repository URL");
            }

            String apiUrl =
                    "https://api.github.com/repos/" + owner + "/" + repository;

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(apiUrl))
                    .timeout(Duration.ofSeconds(8))
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "CareerPilot")
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString()
            );

            int status = response.statusCode();

            if (status == 200) {
                return;
            }

            if (status == 404) {
                throw new IllegalArgumentException(
                        "GitHub repository not found. Please check the repository URL.");
            }

            if (status == 403) {
                throw new IllegalArgumentException(
                        "GitHub API rate limit reached. Please try again later.");
            }

            throw new IllegalArgumentException(
                    "Unable to verify GitHub repository. GitHub returned status " + status);

        } catch (InterruptedException ex) {

            Thread.currentThread().interrupt();

            throw new IllegalArgumentException(
                    "GitHub verification was interrupted");

        } catch (IOException ex) {

            throw new IllegalArgumentException(
                    "Unable to connect to GitHub. Check your internet connection.");

        } catch (IllegalArgumentException ex) {

            throw ex;
        }
    }

    // ================= DEPLOYED WEBSITE VALIDATION =================

    private void validateDeployedWebsite(String deployedUrl) {

        try {

            URI uri = URI.create(deployedUrl);

            String host = uri.getHost();

            if (host == null || host.isBlank()) {
                throw new IllegalArgumentException(
                        "Invalid deployed website URL");
            }

            // Avoid checking localhost or private network addresses.
            if (isPrivateOrLocalHost(host)) {
                throw new IllegalArgumentException(
                        "Local or private network URLs cannot be used as deployed links");
            }

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(uri)
                    .timeout(Duration.ofSeconds(8))
                    .header("User-Agent", "CareerPilot")
                    .method("HEAD", HttpRequest.BodyPublishers.noBody())
                    .build();

            HttpResponse<Void> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.discarding()
            );

            int status = response.statusCode();

            // Some hosting platforms do not support HEAD.
            if (status == 405 || status == 501 || status == 403) {

                HttpRequest getRequest = HttpRequest.newBuilder()
                        .uri(uri)
                        .timeout(Duration.ofSeconds(8))
                        .header("User-Agent", "CareerPilot")
                        .GET()
                        .build();

                response = httpClient.send(
                        getRequest,
                        HttpResponse.BodyHandlers.discarding()
                );

                status = response.statusCode();
            }

            // A redirect also means that the URL responded.
            if (status >= 200 && status < 400) {
                return;
            }

            throw new IllegalArgumentException(
                    "Deployed website is not responding. HTTP status: " + status);

        } catch (InterruptedException ex) {

            Thread.currentThread().interrupt();

            throw new IllegalArgumentException(
                    "Website verification was interrupted");

        } catch (IOException ex) {

            throw new IllegalArgumentException(
                    "Unable to reach deployed website. Check the URL.");

        } catch (IllegalArgumentException ex) {

            throw ex;
        }
    }

    // ================= PRIVATE ADDRESS CHECK =================

    private boolean isPrivateOrLocalHost(String host) {

        String lowerHost = host.toLowerCase();

        if (lowerHost.equals("localhost") ||
                lowerHost.endsWith(".localhost") ||
                lowerHost.endsWith(".local")) {

            return true;
        }

        try {

            InetAddress[] addresses = InetAddress.getAllByName(host);

            for (InetAddress address : addresses) {

                byte[] bytes = address.getAddress();

                if (address.isAnyLocalAddress() ||
                        address.isLoopbackAddress() ||
                        address.isLinkLocalAddress() ||
                        address.isSiteLocalAddress() ||
                        address.isMulticastAddress()) {

                    return true;
                }

                // Also block IPv6 unique-local addresses.
                if (bytes.length == 16 &&
                        (bytes[0] & 0xFE) == 0xFC) {

                    return true;
                }
            }

            return false;

        } catch (IOException ex) {

            throw new IllegalArgumentException(
                    "Unable to verify deployed website host");
        }
    }

    // ================= FIND STUDENT =================

    private Student findStudentByEmail(String email) {

        if (email == null || email.trim().isEmpty()) {
            throw new IllegalArgumentException("Email is required");
        }

        Optional<Student> studentOpt =
                studentRepository.findByEmail(email.toLowerCase().trim());

        return studentOpt.orElseThrow(
                () -> new IllegalArgumentException("Student not found"));
    }

    // ================= CLEAN STRING =================

    private String clean(String value) {

        return value == null ? "" : value.trim();
    }

    // ================= RESPONSE =================

    private ProjectResponse toResponse(Project project) {

        ProjectResponse response = new ProjectResponse();

        response.setId(project.getId());
        response.setTitle(project.getTitle());
        response.setDeployedLink(project.getDeployedLink());
        response.setGithubLink(project.getGithubLink());
        response.setTechStack(project.getTechStack());
        response.setDescription(project.getDescription());
        response.setFeatured(project.isFeatured());
        response.setCreatedAt(project.getCreatedAt());
        response.setUpdatedAt(project.getUpdatedAt());

        return response;
    }
}
