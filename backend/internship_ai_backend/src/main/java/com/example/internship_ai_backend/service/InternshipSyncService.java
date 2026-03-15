package com.example.internship_ai_backend.service;

import com.example.internship_ai_backend.entity.Internship;
import com.example.internship_ai_backend.repository.InternshipRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.Optional;

@Service
public class InternshipSyncService {

    @Value("${jobs.sync.from-mysql:false}")
    private boolean syncFromMySqlEnabled;

    @Value("${jobs.sync.interval-ms:120000}")
    private long syncIntervalMs;

    @Value("${MYSQL_DB_URL:jdbc:mysql://localhost:3306/internship_ai}")
    private String mysqlDbUrl;

    @Value("${MYSQL_DB_USERNAME:root}")
    private String mysqlDbUsername;

    @Value("${MYSQL_DB_PASSWORD:}")
    private String mysqlDbPassword;

    @Autowired
    private InternshipRepository internshipRepository;

    private volatile long lastSyncMs = 0L;

    public void syncFromMySqlIfEnabled() {
        if (!syncFromMySqlEnabled) {
            return;
        }

        long now = System.currentTimeMillis();
        if ((now - lastSyncMs) < syncIntervalMs) {
            return;
        }

        synchronized (this) {
            long recheckNow = System.currentTimeMillis();
            if ((recheckNow - lastSyncMs) < syncIntervalMs) {
                return;
            }
            syncFromMySql();
            lastSyncMs = System.currentTimeMillis();
        }
    }

    private void syncFromMySql() {
        String sql = "SELECT id, title, company, description, requirements, required_skills, location, duration, stipend, application_link, apply_link, posted_date, deadline_date, internship_type, relevance_score, source, api_id, posted_at FROM internships";

        try (Connection connection = DriverManager.getConnection(mysqlDbUrl, mysqlDbUsername, mysqlDbPassword);
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(sql)) {

            while (rs.next()) {
                Internship internship = resolveExistingInternship(rs).orElseGet(Internship::new);

                internship.setTitle(rs.getString("title"));
                internship.setCompany(rs.getString("company"));
                internship.setDescription(rs.getString("description"));
                internship.setRequirements(rs.getString("requirements"));
                internship.setRequiredSkills(rs.getString("required_skills"));
                internship.setLocation(rs.getString("location"));
                internship.setDuration(rs.getString("duration"));
                internship.setStipend(rs.getString("stipend"));
                internship.setApplicationLink(rs.getString("application_link"));
                internship.setApplyLink(rs.getString("apply_link"));
                internship.setPostedDate(toLocalDateTime(rs, "posted_date"));
                internship.setDeadlineDate(toLocalDateTime(rs, "deadline_date"));
                internship.setInternshipType(rs.getString("internship_type"));
                internship.setRelevanceScore((Integer) rs.getObject("relevance_score"));
                internship.setSource(rs.getString("source"));
                internship.setApiId((Integer) rs.getObject("api_id"));
                internship.setPostedAt(toLocalDateTime(rs, "posted_at"));

                internshipRepository.save(internship);
            }
        } catch (Exception ignored) {
            // Fail-safe: internship APIs should still work with currently persisted data.
        }
    }

    private Optional<Internship> resolveExistingInternship(ResultSet rs) {
        try {
            Integer apiId = (Integer) rs.getObject("api_id");
            if (apiId != null) {
                Optional<Internship> byApiId = internshipRepository.findByApiId(apiId);
                if (byApiId.isPresent()) {
                    return byApiId;
                }
            }

            String title = rs.getString("title");
            String company = rs.getString("company");
            String applyLink = rs.getString("apply_link");
            if (title != null && company != null && applyLink != null) {
                return internshipRepository.findByTitleAndCompanyAndApplyLink(title, company, applyLink);
            }
        } catch (Exception ignored) {
            // fallback to empty when lookup fails
        }

        return Optional.empty();
    }

    private LocalDateTime toLocalDateTime(ResultSet rs, String columnName) {
        try {
            java.sql.Timestamp timestamp = rs.getTimestamp(columnName);
            return timestamp == null ? null : timestamp.toLocalDateTime();
        } catch (Exception ignored) {
            return null;
        }
    }
}
