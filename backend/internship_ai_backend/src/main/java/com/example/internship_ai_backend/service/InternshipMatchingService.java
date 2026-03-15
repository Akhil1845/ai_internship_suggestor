package com.example.internship_ai_backend.service;

import com.example.internship_ai_backend.entity.Internship;
import com.example.internship_ai_backend.entity.Student;
import com.example.internship_ai_backend.dto.MatchedInternshipDTO;
import com.example.internship_ai_backend.repository.InternshipRepository;
import com.example.internship_ai_backend.repository.StudentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class InternshipMatchingService {

    private static final int MATCH_SECTION_MIN_SCORE = 30;

    private static final Set<String> SKILL_NOISE = Set.of(
            "experience", "experienced", "project", "projects", "skill", "skills", "resume", "candidate",
            "platform", "multiple", "seeking", "motivated", "technical", "development", "learning", "sharing", "document", "client",
            "team", "role", "position", "work", "working", "the", "and", "for", "with", "from", "into", "about"
    );

    private static final Set<String> FRONTEND_TERMS = Set.of(
        "frontend", "front-end", "react", "angular", "vue", "javascript", "typescript", "html", "css", "ui", "ux", "nextjs", "next"
    );

    private static final Set<String> BACKEND_TERMS = Set.of(
        "backend", "back-end", "java", "spring", "springboot", "python", "node", "nodejs", "api", "microservice", "microservices", "django", "flask", "rails", "golang", "go"
    );

    private static final Set<String> AI_TERMS = Set.of(
        "ai", "ml", "machine", "learning", "datascience", "data-science", "llm", "nlp", "genai", "tensorflow", "pytorch"
    );

    private static final Set<String> DATA_TERMS = Set.of(
        "data", "analytics", "analysis", "databricks", "spark", "hadoop", "warehouse", "etl", "bi", "sql"
    );

    private static final Set<String> DEVOPS_TERMS = Set.of(
        "devops", "docker", "kubernetes", "aws", "azure", "gcp", "ci", "cd", "terraform", "infrastructure", "cloud"
    );

    private static final Set<String> SECURITY_TERMS = Set.of(
        "security", "redteam", "red-team", "cyber", "infosec", "penetration", "offensive", "defensive"
    );

    private static final Set<String> MOBILE_TERMS = Set.of(
        "android", "ios", "swift", "kotlin", "mobile", "flutter", "reactnative", "react-native"
    );

    private static final Set<String> NON_TECH_TERMS = Set.of(
        "sales", "marketing", "copywriter", "writer", "support", "assistant", "operations", "brand", "director", "account", "customer"
    );

    private static final Set<String> TECH_STACK_TERMS = Set.of(
        "python", "java", "javascript", "typescript", "c", "c++", "c#", "go", "rust", "php", "ruby",
        "spring", "springboot", "django", "flask", "rails", "react", "angular", "vue", "node", "nodejs",
        "mysql", "postgresql", "mongodb", "sql", "redis", "docker", "kubernetes", "aws", "azure", "gcp",
        "tensorflow", "pytorch", "databricks", "spark", "api", "rest", "graphql", "html", "css", "tailwind"
    );

    private static final Set<String> RELEVANT_SKILL_TERMS = Set.of(
        "python", "java", "javascript", "typescript", "spring", "springboot", "react", "angular", "vue", "node", "nodejs",
        "mysql", "postgresql", "mongodb", "sql", "api", "rest", "graphql", "docker", "kubernetes", "aws", "azure", "gcp",
        "tensorflow", "pytorch", "machinelearning", "ai", "ml", "datascience", "databricks", "spark", "backend", "frontend",
        "fullstack", "software", "devops", "cloud", "security", "mobile", "ios", "android", "rails", "shopify", "firmware"
    );

    @Autowired
    private InternshipRepository internshipRepository;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private InternshipSyncService internshipSyncService;

    /**
     * Match internships based on student's resume (skills and preferred domain)
     */
    public List<MatchedInternshipDTO> matchInternships(String email) {
        internshipSyncService.syncFromMySqlIfEnabled();

        Optional<Student> studentOpt = email == null || email.isBlank()
                ? Optional.empty()
                : studentRepository.findByEmail(email.toLowerCase(Locale.ENGLISH).trim());

        if (studentOpt.isEmpty()) {
            return new ArrayList<>();
        }

        Student student = studentOpt.get();

        List<Internship> allInternships = internshipRepository.findAll();
        if (allInternships == null || allInternships.isEmpty()) {
            return new ArrayList<>();
        }

        CandidateProfile candidateProfile = buildCandidateProfile(student);

        return allInternships.stream()
            .map(internship -> toMatchedInternshipDto(internship, candidateProfile))
            .filter(dto -> dto.getMatchScore() != null && dto.getMatchScore() >= MATCH_SECTION_MIN_SCORE)
                .sorted(Comparator.comparingInt(MatchedInternshipDTO::getMatchScore).reversed())
                .collect(Collectors.toList());
    }

    private MatchedInternshipDTO toMatchedInternshipDto(Internship internship,
                                CandidateProfile candidateProfile) {
        MatchEvaluation evaluation = evaluateMatch(internship, candidateProfile);

        String link = safe(internship.getApplyLink()).isBlank()
                ? safe(internship.getApplicationLink())
                : internship.getApplyLink();

        return new MatchedInternshipDTO(
                internship.getId(),
                internship.getTitle(),
                internship.getCompany(),
                internship.getDescription(),
                internship.getLocation(),
                internship.getDuration(),
                internship.getStipend(),
                link,
                evaluation.score,
                evaluation.matchedSkillsText
        );
    }

    private MatchEvaluation evaluateMatch(Internship internship, CandidateProfile candidate) {
        if (candidate.skillTokens.isEmpty()) {
            return new MatchEvaluation(0, "Add profile skills for personalized scoring", 0);
        }

        JobProfile job = buildJobProfile(internship);

        SkillsAssessment skillsAssessment = assessSkills(candidate, job);
        int experienceScore = assessExperience(candidate, job);
        int educationScore = assessEducation(candidate, job);
        int keywordsScore = assessKeywords(candidate, job);

        int overallScore = clampScore((int) Math.round(
                (skillsAssessment.score * 0.40) +
                (experienceScore * 0.25) +
                (educationScore * 0.15) +
                (keywordsScore * 0.20)
        ));

        String matchedSkillsText = skillsAssessment.matchedSkills.isEmpty()
                ? "Limited overlap"
                : String.join(", ", skillsAssessment.matchedSkills.stream().limit(6).collect(Collectors.toList()));

        return new MatchEvaluation(overallScore, matchedSkillsText, skillsAssessment.matchedSkills.size());
    }

    private SkillsAssessment assessSkills(CandidateProfile candidate, JobProfile job) {
        Set<String> candidateSkills = filterRelevantSkills(candidate.skillTokens);
        Set<String> required = filterRelevantSkills(job.requiredSkillTokens);
        Set<String> jobSkills = filterRelevantSkills(job.skillTokens);

        Set<String> requiredBase = required.isEmpty() ? jobSkills : required;
        Set<String> matchedRequired = intersection(candidateSkills, requiredBase);
        Set<String> missingRequired = new HashSet<>(requiredBase);
        missingRequired.removeAll(candidateSkills);
        Set<String> matchedOptional = intersection(candidateSkills, jobSkills);

        int requiredCoverage = ratio(matchedRequired.size(), Math.max(1, requiredBase.size()));
        int optionalCoverage = ratio(matchedOptional.size(), Math.max(1, Math.min(jobSkills.size(), 25)));
        int score = clampScore((int) Math.round((requiredCoverage * 0.75) + (optionalCoverage * 0.25)));

        if (job.roleTags.contains("nontech") && !job.roleTags.contains("ai") && !job.roleTags.contains("software")) {
            score = Math.min(score, 10);
        }

        List<String> matchedSkills = matchedRequired.stream().sorted().limit(8).collect(Collectors.toList());
        List<String> missingSkills = missingRequired.stream().sorted().limit(8).collect(Collectors.toList());
        return new SkillsAssessment(score, matchedSkills, missingSkills);
    }

    private int assessExperience(CandidateProfile candidate, JobProfile job) {
        int roleScore = computeRoleRelevance(candidate, job);
        int levelScore = computeExperienceLevelFit(candidate.experienceLevel, job.experienceLevel);
        return clampScore((int) Math.round((roleScore * 0.70) + (levelScore * 0.30)));
    }

    private int assessEducation(CandidateProfile candidate, JobProfile job) {
        String candidateEdu = candidate.educationText;
        String jobText = job.combinedText;

        boolean jobNeedsPhd = containsAny(jobText, Set.of("phd", "doctorate"));
        boolean jobNeedsMasters = containsAny(jobText, Set.of("master", "m.tech", "ms", "msc"));
        boolean jobNeedsBachelors = containsAny(jobText, Set.of("bachelor", "b.tech", "be", "bs", "degree"));

        boolean hasPhd = containsAny(candidateEdu, Set.of("phd", "doctorate"));
        boolean hasMasters = containsAny(candidateEdu, Set.of("master", "m.tech", "ms", "msc"));
        boolean hasBachelors = containsAny(candidateEdu, Set.of("bachelor", "b.tech", "be", "bs", "degree"));

        if (!jobNeedsPhd && !jobNeedsMasters && !jobNeedsBachelors) {
            return 70;
        }

        if (jobNeedsPhd) {
            if (hasPhd) return 100;
            if (hasMasters) return 55;
            if (hasBachelors) return 30;
            return 20;
        }

        if (jobNeedsMasters) {
            if (hasPhd || hasMasters) return 100;
            if (hasBachelors) return 60;
            return 30;
        }

        if (jobNeedsBachelors) {
            if (hasPhd || hasMasters || hasBachelors) return 100;
            return 40;
        }

        return 60;
    }

    private int assessKeywords(CandidateProfile candidate, JobProfile job) {
        Set<String> candidateKeywords = new HashSet<>(candidate.skillTokens);
        candidateKeywords.addAll(candidate.roleTags);
        candidateKeywords.addAll(candidate.domainTags);

        Set<String> jobKeywords = new HashSet<>(job.skillTokens);
        jobKeywords.addAll(job.roleTags);
        jobKeywords.addAll(job.domainTags);

        if (candidateKeywords.isEmpty() || jobKeywords.isEmpty()) {
            return 0;
        }

        int overlap = intersection(candidateKeywords, jobKeywords).size();
        int denominator = Math.max(1, Math.min(jobKeywords.size(), 35));
        int score = ratio(overlap, denominator);

        if (job.roleTags.contains("nontech") && !job.roleTags.contains("ai") && !job.roleTags.contains("software")) {
            score = Math.min(score, 10);
        }
        return score;
    }

    private Set<String> filterRelevantSkills(Set<String> tokens) {
        return tokens.stream()
                .map(token -> token.toLowerCase(Locale.ENGLISH))
                .filter(token -> RELEVANT_SKILL_TERMS.contains(token) || TECH_STACK_TERMS.contains(token))
                .collect(Collectors.toSet());
    }

    private CandidateProfile buildCandidateProfile(Student student) {
        String profileText = String.join(" ",
                safe(student.getSkills()),
                safe(student.getPreferredDomain()),
                safe(student.getQualification()),
                safe(student.getStudentClass())
        ).toLowerCase(Locale.ENGLISH);

        String educationText = safe(student.getQualification()).toLowerCase(Locale.ENGLISH);

        Set<String> rawTokens = parseSkills(profileText);
        Set<String> roleTags = deriveRoleTags(profileText, rawTokens);
        Set<String> domainTags = deriveDomainTags(profileText, rawTokens);
        Set<String> techStackTokens = extractTechStackTokens(rawTokens);

        // Inferred role tokens help better align full-stack/backend/web jobs.
        Set<String> expandedSkillTokens = new HashSet<>(rawTokens);
        expandedSkillTokens.addAll(roleTags);
        expandedSkillTokens.addAll(domainTags);

        ExperienceLevel experienceLevel = deriveCandidateExperienceLevel(profileText);

        return new CandidateProfile(expandedSkillTokens, techStackTokens, roleTags, domainTags, experienceLevel, educationText);
    }

    private JobProfile buildJobProfile(Internship internship) {
        String title = safe(internship.getTitle()).toLowerCase(Locale.ENGLISH);
        String description = safe(internship.getDescription()).toLowerCase(Locale.ENGLISH);
        String requirements = safe(internship.getRequirements()).toLowerCase(Locale.ENGLISH);
        String requiredSkills = safe(internship.getRequiredSkills()).toLowerCase(Locale.ENGLISH);
        String category = safe(internship.getInternshipType()).toLowerCase(Locale.ENGLISH);

        String combined = String.join(" ", title, description, requirements, requiredSkills, category);

        Set<String> allTokens = parseSkills(combined);
        Set<String> requiredTokens = parseSkills(requiredSkills + " " + requirements);
        Set<String> roleTags = deriveRoleTags(title + " " + category + " " + description, allTokens);
        Set<String> domainTags = deriveDomainTags(combined, allTokens);
        Set<String> techStackTokens = extractTechStackTokens(allTokens);
        ExperienceLevel experienceLevel = deriveJobExperienceLevel(title + " " + description);

        Set<String> expandedJobTokens = new HashSet<>(allTokens);
        expandedJobTokens.addAll(roleTags);
        expandedJobTokens.addAll(domainTags);

        return new JobProfile(expandedJobTokens, requiredTokens, techStackTokens, roleTags, domainTags, experienceLevel, title, combined);
    }

    private int computeSkillsMatch(CandidateProfile candidate, JobProfile job) {
        Set<String> targetTokens = job.requiredSkillTokens.isEmpty() ? job.skillTokens : job.requiredSkillTokens;
        if (targetTokens.isEmpty()) {
            return 0;
        }

        int directCoverage = ratio(intersection(candidate.skillTokens, targetTokens).size(), targetTokens.size());
        int breadth = ratio(intersection(candidate.skillTokens, job.skillTokens).size(), Math.max(1, Math.min(candidate.skillTokens.size(), 30)));

        return clampScore((int) Math.round((directCoverage * 0.75) + (breadth * 0.25)));
    }

    private int computeRoleRelevance(CandidateProfile candidate, JobProfile job) {
        Set<String> overlap = intersection(candidate.roleTags, job.roleTags);
        if (!overlap.isEmpty()) {
            return 100;
        }

        if (job.roleTags.contains("fullstack") && candidate.roleTags.contains("backend") && candidate.roleTags.contains("frontend")) {
            return 100;
        }
        if (job.roleTags.contains("backend") && candidate.roleTags.contains("fullstack")) {
            return 92;
        }
        if (job.roleTags.contains("frontend") && candidate.roleTags.contains("fullstack")) {
            return 88;
        }
        if (job.roleTags.contains("software") && (candidate.roleTags.contains("fullstack") || candidate.roleTags.contains("backend") || candidate.roleTags.contains("frontend"))) {
            return 82;
        }
        if (job.roleTags.contains("ai") && (candidate.roleTags.contains("data") || candidate.roleTags.contains("ai"))) {
            return 92;
        }
        if (job.roleTags.contains("data") && candidate.roleTags.contains("ai")) {
            return 85;
        }
        if (job.roleTags.contains("devops") && candidate.roleTags.contains("backend")) {
            return 58;
        }
        if (job.roleTags.contains("security") && candidate.roleTags.contains("backend")) {
            return 42;
        }
        if (job.roleTags.contains("nontech")) {
            return 8;
        }

        return 20;
    }

    private int computeTechnologyStackMatch(CandidateProfile candidate, JobProfile job) {
        if (candidate.techStackTokens.isEmpty() || job.techStackTokens.isEmpty()) {
            return 0;
        }
        int overlap = intersection(candidate.techStackTokens, job.techStackTokens).size();
        int denominator = Math.max(1, Math.min(candidate.techStackTokens.size(), job.techStackTokens.size()));
        return ratio(overlap, denominator);
    }

    private int computeDomainMatch(CandidateProfile candidate, JobProfile job) {
        if (job.domainTags.contains("nontech")) {
            return 5;
        }

        Set<String> overlap = intersection(candidate.domainTags, job.domainTags);
        if (!overlap.isEmpty()) {
            return 100;
        }

        if (job.domainTags.contains("software") && (candidate.domainTags.contains("backend") || candidate.domainTags.contains("web") || candidate.domainTags.contains("software"))) {
            return 82;
        }
        if (job.domainTags.contains("ai") && candidate.domainTags.contains("data")) {
            return 90;
        }
        if (job.domainTags.contains("data") && candidate.domainTags.contains("ai")) {
            return 86;
        }

        return 18;
    }

    private int computeExperienceLevelFit(ExperienceLevel candidateLevel, ExperienceLevel jobLevel) {
        if (candidateLevel == null || jobLevel == null) {
            return 60;
        }

        if (candidateLevel == jobLevel) {
            return 100;
        }

        return switch (candidateLevel) {
            case JUNIOR -> switch (jobLevel) {
                case MID -> 72;
                case SENIOR -> 45;
                case LEAD -> 28;
                default -> 100;
            };
            case MID -> switch (jobLevel) {
                case JUNIOR -> 82;
                case SENIOR -> 80;
                case LEAD -> 62;
                default -> 100;
            };
            case SENIOR -> switch (jobLevel) {
                case JUNIOR -> 62;
                case MID -> 86;
                case LEAD -> 82;
                default -> 100;
            };
            case LEAD -> switch (jobLevel) {
                case SENIOR -> 86;
                case MID -> 64;
                case JUNIOR -> 45;
                default -> 100;
            };
        };
    }

    private ExperienceLevel deriveCandidateExperienceLevel(String text) {
        String normalized = safe(text).toLowerCase(Locale.ENGLISH);
        if (normalized.contains("lead") || normalized.contains("architect") || normalized.contains("principal") || normalized.contains("manager")) {
            return ExperienceLevel.LEAD;
        }
        if (normalized.contains("senior") || normalized.contains("sr")) {
            return ExperienceLevel.SENIOR;
        }
        if (normalized.contains("intern") || normalized.contains("fresher") || normalized.contains("entry") || normalized.contains("student") || normalized.contains("junior")) {
            return ExperienceLevel.JUNIOR;
        }
        return ExperienceLevel.MID;
    }

    private ExperienceLevel deriveJobExperienceLevel(String text) {
        String normalized = safe(text).toLowerCase(Locale.ENGLISH);
        if (normalized.contains("lead") || normalized.contains("principal") || normalized.contains("staff") || normalized.contains("head") || normalized.contains("director") || normalized.contains("architect")) {
            return ExperienceLevel.LEAD;
        }
        if (normalized.contains("senior") || normalized.contains("sr")) {
            return ExperienceLevel.SENIOR;
        }
        if (normalized.contains("intern") || normalized.contains("junior") || normalized.contains("entry") || normalized.contains("fresher") || normalized.contains("trainee")) {
            return ExperienceLevel.JUNIOR;
        }
        return ExperienceLevel.MID;
    }

    private Set<String> deriveRoleTags(String text, Set<String> tokens) {
        String normalized = safe(text).toLowerCase(Locale.ENGLISH);
        Set<String> tags = new HashSet<>();

        if (containsAny(normalized, FRONTEND_TERMS) || intersects(tokens, FRONTEND_TERMS)) {
            tags.add("frontend");
        }
        if (containsAny(normalized, BACKEND_TERMS) || intersects(tokens, BACKEND_TERMS)) {
            tags.add("backend");
        }
        if (containsAny(normalized, AI_TERMS) || intersects(tokens, AI_TERMS)) {
            tags.add("ai");
        }
        if (containsAny(normalized, DATA_TERMS) || intersects(tokens, DATA_TERMS)) {
            tags.add("data");
        }
        if (containsAny(normalized, DEVOPS_TERMS) || intersects(tokens, DEVOPS_TERMS)) {
            tags.add("devops");
        }
        if (containsAny(normalized, SECURITY_TERMS) || intersects(tokens, SECURITY_TERMS)) {
            tags.add("security");
        }
        if (containsAny(normalized, MOBILE_TERMS) || intersects(tokens, MOBILE_TERMS)) {
            tags.add("mobile");
        }

        if ((tags.contains("backend") && tags.contains("frontend")) || normalized.contains("full-stack") || normalized.contains("full stack")) {
            tags.add("fullstack");
        }

        if (normalized.contains("developer") || normalized.contains("engineer") || normalized.contains("software")) {
            tags.add("software");
        }

        if (containsAny(normalized, NON_TECH_TERMS)) {
            tags.add("nontech");
        }

        if (normalized.contains("designer")) {
            tags.add("nontech");
        }

        return tags;
    }

    private Set<String> deriveDomainTags(String text, Set<String> tokens) {
        String normalized = safe(text).toLowerCase(Locale.ENGLISH);
        Set<String> domains = new HashSet<>();

        if (containsAny(normalized, AI_TERMS) || intersects(tokens, AI_TERMS)) {
            domains.add("ai");
        }
        if (containsAny(normalized, DATA_TERMS) || intersects(tokens, DATA_TERMS)) {
            domains.add("data");
        }
        if (normalized.contains("software") || normalized.contains("developer") || normalized.contains("engineer")) {
            domains.add("software");
        }
        if (normalized.contains("backend") || intersects(tokens, BACKEND_TERMS)) {
            domains.add("backend");
        }
        if (normalized.contains("frontend") || normalized.contains("web") || intersects(tokens, FRONTEND_TERMS)) {
            domains.add("web");
        }
        if (containsAny(normalized, NON_TECH_TERMS)) {
            domains.add("nontech");
        }

        if (normalized.contains("designer")) {
            domains.add("nontech");
        }

        return domains;
    }

    private Set<String> extractTechStackTokens(Set<String> tokens) {
        return tokens.stream()
                .filter(token -> TECH_STACK_TERMS.contains(token.toLowerCase(Locale.ENGLISH)))
                .collect(Collectors.toSet());
    }

    private boolean containsAny(String text, Set<String> terms) {
        if (text == null || text.isBlank()) {
            return false;
        }
        for (String term : terms) {
            if (text.contains(term)) {
                return true;
            }
        }
        return false;
    }

    private boolean intersects(Set<String> first, Set<String> second) {
        for (String value : first) {
            if (second.contains(value)) {
                return true;
            }
        }
        return false;
    }

    private int ratio(int numerator, int denominator) {
        if (denominator <= 0 || numerator <= 0) {
            return 0;
        }
        return clampScore((int) Math.round((numerator * 100.0) / denominator));
    }

    private Set<String> intersection(Set<String> first, Set<String> second) {
        if (first.isEmpty() || second.isEmpty()) {
            return new HashSet<>();
        }

        Set<String> result = new HashSet<>(first);
        result.retainAll(second);
        return result;
    }

    private int clampScore(int score) {
        if (score < 0) {
            return 0;
        }
        return Math.min(score, 100);
    }

    private String safe(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * Parse comma-separated skills into a set of lowercase skill names
     */
    private Set<String> parseSkills(String skillsStr) {
        if (skillsStr == null || skillsStr.trim().isEmpty()) {
            return new HashSet<>();
        }

        Set<String> parsed = new HashSet<>();
        String normalized = skillsStr.toLowerCase(Locale.ENGLISH).replaceAll("[^a-z0-9+#.\\-/,;\\n ]", " ");

        for (String part : normalized.split("[,;/|\\n]+")) {
            String phrase = part.trim();
            if (phrase.isEmpty()) {
                continue;
            }

            if (isLikelySkillToken(phrase)) {
                parsed.add(phrase);
            }

            for (String token : phrase.split("\\s+")) {
                String cleaned = token.trim();
                if ("ml".equals(cleaned)) {
                    parsed.add("ml");
                    parsed.add("machinelearning");
                }
                if ("ai".equals(cleaned)) {
                    parsed.add("ai");
                }
                if ("js".equals(cleaned)) {
                    parsed.add("javascript");
                }
                if ("ts".equals(cleaned)) {
                    parsed.add("typescript");
                }
                if ("mongo".equals(cleaned)) {
                    parsed.add("mongodb");
                }
                if ("postgres".equals(cleaned) || "postgresql".equals(cleaned)) {
                    parsed.add("postgresql");
                }
                if ("spring".equals(cleaned) || "springboot".equals(cleaned) || "spring-boot".equals(cleaned)) {
                    parsed.add("spring");
                    parsed.add("springboot");
                }
                if ("node".equals(cleaned) || "nodejs".equals(cleaned) || "node.js".equals(cleaned)) {
                    parsed.add("node");
                    parsed.add("nodejs");
                }
                if ("full-stack".equals(cleaned) || "fullstack".equals(cleaned)) {
                    parsed.add("fullstack");
                }
                if ("data-science".equals(cleaned) || "datascience".equals(cleaned)) {
                    parsed.add("data");
                    parsed.add("datascience");
                }
                if (isLikelySkillToken(cleaned)) {
                    parsed.add(cleaned);
                }
            }
        }

        return parsed;
    }

    private boolean isLikelySkillToken(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }
        String normalized = token.trim().toLowerCase(Locale.ENGLISH);
        if (normalized.length() < 2 || normalized.length() > 28) {
            return false;
        }
        if (SKILL_NOISE.contains(normalized)) {
            return false;
        }
        return normalized.matches("[a-z0-9+#.\\- ]+");
    }

    /**
     * Get all available internships without matching
     */
    public List<MatchedInternshipDTO> getAllInternships(String email) {
        internshipSyncService.syncFromMySqlIfEnabled();

        List<Internship> allInternships = internshipRepository.findAll();

        if (allInternships == null || allInternships.isEmpty()) {
            return new ArrayList<>();
        }

        Optional<Student> studentOpt = email == null || email.isBlank()
                ? Optional.empty()
                : studentRepository.findByEmail(email.toLowerCase(Locale.ENGLISH).trim());

        CandidateProfile candidateProfile = studentOpt
                .map(this::buildCandidateProfile)
                .orElseGet(CandidateProfile::empty);

        return allInternships.stream()
                .map(internship -> toMatchedInternshipDto(internship, candidateProfile))
                .sorted(Comparator.comparingInt(MatchedInternshipDTO::getMatchScore).reversed())
                .collect(Collectors.toList());
    }

    private static class CandidateProfile {
        private final Set<String> skillTokens;
        private final Set<String> techStackTokens;
        private final Set<String> roleTags;
        private final Set<String> domainTags;
        private final ExperienceLevel experienceLevel;
        private final String educationText;

        private CandidateProfile(Set<String> skillTokens,
                                 Set<String> techStackTokens,
                                 Set<String> roleTags,
                                 Set<String> domainTags,
                                 ExperienceLevel experienceLevel,
                                 String educationText) {
            this.skillTokens = skillTokens;
            this.techStackTokens = techStackTokens;
            this.roleTags = roleTags;
            this.domainTags = domainTags;
            this.experienceLevel = experienceLevel;
            this.educationText = educationText;
        }

        private static CandidateProfile empty() {
            return new CandidateProfile(new HashSet<>(), new HashSet<>(), new HashSet<>(), new HashSet<>(), ExperienceLevel.JUNIOR, "");
        }
    }

    private static class SkillsAssessment {
        private final int score;
        private final List<String> matchedSkills;
        private final List<String> missingSkills;

        private SkillsAssessment(int score, List<String> matchedSkills, List<String> missingSkills) {
            this.score = score;
            this.matchedSkills = matchedSkills;
            this.missingSkills = missingSkills;
        }
    }

    private static class JobProfile {
        private final Set<String> skillTokens;
        private final Set<String> requiredSkillTokens;
        private final Set<String> techStackTokens;
        private final Set<String> roleTags;
        private final Set<String> domainTags;
        private final ExperienceLevel experienceLevel;
        private final String titleText;
        private final String combinedText;

        private JobProfile(Set<String> skillTokens,
                           Set<String> requiredSkillTokens,
                           Set<String> techStackTokens,
                           Set<String> roleTags,
                           Set<String> domainTags,
                           ExperienceLevel experienceLevel,
                           String titleText,
                           String combinedText) {
            this.skillTokens = skillTokens;
            this.requiredSkillTokens = requiredSkillTokens;
            this.techStackTokens = techStackTokens;
            this.roleTags = roleTags;
            this.domainTags = domainTags;
            this.experienceLevel = experienceLevel;
            this.titleText = titleText;
            this.combinedText = combinedText;
        }
    }

    private enum ExperienceLevel {
        JUNIOR,
        MID,
        SENIOR,
        LEAD
    }

    private static class MatchEvaluation {
        private final int score;
        private final String matchedSkillsText;
        private final int matchedSkillsCount;

        private MatchEvaluation(int score, String matchedSkillsText, int matchedSkillsCount) {
            this.score = score;
            this.matchedSkillsText = matchedSkillsText;
            this.matchedSkillsCount = matchedSkillsCount;
        }
    }
}
