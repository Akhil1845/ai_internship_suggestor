
package com.example.internship_ai_backend.controller;

import com.example.internship_ai_backend.entity.Student;
import com.example.internship_ai_backend.service.GoogleOAuthService;
import com.example.internship_ai_backend.service.StudentService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.view.RedirectView;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth")
public class OAuthController {

    @Autowired
    private GoogleOAuthService googleOAuthService;

    @Autowired
    private StudentService studentService;

    @Value("${app.frontend.base-url:http://localhost:5500/frontend}")
    private String frontendBaseUrl;

    private final HttpSessionSecurityContextRepository securityContextRepository =
            new HttpSessionSecurityContextRepository();

    private static final String STATE_KEY = "GOOGLE_OAUTH_STATE";
    private static final String FLOW_KEY = "GOOGLE_OAUTH_FLOW";

    private static final String PENDING_ID_KEY = "GOOGLE_PENDING_STUDENT_ID";
    private static final String PENDING_EMAIL_KEY = "GOOGLE_PENDING_EMAIL";

    // --------------------------------------------------
    // FRONTEND URL
    // --------------------------------------------------

    private String buildFrontendUrl(String pathAndQuery) {

        String base = frontendBaseUrl;

        if (base == null || base.isBlank()) {
            base = "http://localhost:5500/frontend";
        }

        base = base.trim();

        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }

        return base + pathAndQuery;
    }

    // --------------------------------------------------
    // CREATE AUTHENTICATED SESSION
    // --------------------------------------------------

    private void authenticateStudent(
            Student student,
            HttpServletRequest request,
            HttpServletResponse response) {

        if (request.getSession(false) != null) {
            request.changeSessionId();
        }

        Authentication authentication =
                new UsernamePasswordAuthenticationToken(
                        student.getEmail(),
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_USER"))
                );

        SecurityContext context =
                SecurityContextHolder.createEmptyContext();

        context.setAuthentication(authentication);

        SecurityContextHolder.setContext(context);

        securityContextRepository.saveContext(
                context,
                request,
                response
        );
    }

    // --------------------------------------------------
    // GOOGLE LOGIN URL
    // --------------------------------------------------

    @GetMapping("/google/login-url")
    public ResponseEntity<?> getGoogleLoginUrl(
            @RequestParam(defaultValue = "login") String flow,
            HttpServletRequest request) {

        try {

            String normalizedFlow = flow.trim().toLowerCase();

            if (!normalizedFlow.equals("login")
                    && !normalizedFlow.equals("signup")) {

                return ResponseEntity.badRequest()
                        .body(Map.of("message", "Invalid Google login flow"));
            }

            HttpSession session = request.getSession(true);

            String state = UUID.randomUUID().toString();

            session.setAttribute(STATE_KEY, state);
            session.setAttribute(FLOW_KEY, normalizedFlow);

            String authUrl =
                    googleOAuthService.buildAuthorizationUrl(state);

            return ResponseEntity.ok(
                    Map.of("authUrl", authUrl)
            );

        } catch (Exception e) {

            e.printStackTrace();

            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of(
                            "message",
                            "Could not start Google authentication."
                    ));
        }
    }

    // --------------------------------------------------
    // GOOGLE CALLBACK
    // --------------------------------------------------

    @GetMapping("/google/callback")
    public RedirectView handleGoogleCallback(
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error,
            HttpServletRequest request,
            HttpServletResponse response) {

        try {

            if (error != null || code == null || code.isBlank()) {
                throw new RuntimeException("Google authentication was cancelled.");
            }

            HttpSession session = request.getSession(false);

            if (session == null || state == null) {
                throw new RuntimeException("Google login session expired. Try again.");
            }

            String savedState =
                    (String) session.getAttribute(STATE_KEY);

            String flowMode =
                    (String) session.getAttribute(FLOW_KEY);

            if (savedState == null
                    || !MessageDigest.isEqual(
                    savedState.getBytes(StandardCharsets.UTF_8),
                    state.getBytes(StandardCharsets.UTF_8))) {

                throw new RuntimeException("Invalid Google authentication state.");
            }

            // OAuth state is single-use.
            session.removeAttribute(STATE_KEY);
            session.removeAttribute(FLOW_KEY);

            if (flowMode == null) {
                throw new RuntimeException("Google login flow expired.");
            }

            String redirectUri = googleOAuthService.getRedirectUri();

            String accessToken =
                    googleOAuthService.exchangeCodeForToken(
                            code,
                            redirectUri
                    );

            Map<String, String> userInfo =
                    googleOAuthService.getUserInfo(accessToken);

            String googleEmail = userInfo.get("email");

            if (googleEmail == null || googleEmail.isBlank()) {
                throw new RuntimeException("Google did not provide an email address.");
            }

            Student student = studentService.handleOAuthUser(
                    googleEmail,
                    userInfo.get("name"),
                    userInfo.get("id")
            );

            boolean needsSetup =
                    "signup".equals(flowMode)
                            && (
                            student.getUsername() == null
                                    || student.getUsername().trim().isEmpty()
                                    || student.getPassword() == null
                                    || student.getPassword().trim().isEmpty()
                    );

            String encodedEmail =
                    URLEncoder.encode(
                            student.getEmail(),
                            StandardCharsets.UTF_8
                    );

            String encodedName =
                    URLEncoder.encode(
                            student.getName() == null ? "" : student.getName(),
                            StandardCharsets.UTF_8
                    );

            if (needsSetup) {

                // Keep the actual identity in the backend session.
                session.setAttribute(
                        PENDING_ID_KEY,
                        student.getId()
                );

                session.setAttribute(
                        PENDING_EMAIL_KEY,
                        student.getEmail()
                );

                return new RedirectView(
                        buildFrontendUrl(
                                "/user_login.html?oauthSetup=true&userId="
                                        + student.getId()
                                        + "&email=" + encodedEmail
                                        + "&name=" + encodedName
                        )
                );
            }

            // This is the important missing step in your old controller.
            authenticateStudent(student, request, response);

            return new RedirectView(
                    buildFrontendUrl(
                            "/user_login.html?oauthSuccess=true&userId="
                                    + student.getId()
                                    + "&email=" + encodedEmail
                                    + "&name=" + encodedName
                    )
            );

        } catch (Exception e) {

            e.printStackTrace();

            SecurityContextHolder.clearContext();

            String safeMessage =
                    "Google authentication failed. Please try again.";

            String rawMessage =
                    e.getMessage() == null
                            ? ""
                            : e.getMessage().toLowerCase();

            if (rawMessage.contains("client secret is missing")) {

                safeMessage =
                        "Google OAuth is not configured on the server.";

            } else if (
                    rawMessage.contains("duplicate")
                            || rawMessage.contains("already exists")
            ) {

                safeMessage =
                        "Account already exists. Try logging in directly.";

            } else if (
                    rawMessage.contains("state")
                            || rawMessage.contains("session expired")
            ) {

                safeMessage =
                        "Google login session expired. Please try again.";
            }

            String encodedError =
                    URLEncoder.encode(
                            safeMessage,
                            StandardCharsets.UTF_8
                    );

            return new RedirectView(
                    buildFrontendUrl(
                            "/user_login.html?oauthError=" + encodedError
                    )
            );
        }
    }

    // --------------------------------------------------
    // COMPLETE GOOGLE SIGNUP
    // --------------------------------------------------

    @PostMapping("/google/complete-signup")
    public ResponseEntity<?> completeGoogleSignup(
            @RequestBody Map<String, String> payload,
            HttpServletRequest request,
            HttpServletResponse response) {

        try {

            HttpSession session = request.getSession(false);

            if (session == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body("Google signup session expired. Please try again.");
            }

            Integer studentId =
                    (Integer) session.getAttribute(PENDING_ID_KEY);

            String studentEmail =
                    (String) session.getAttribute(PENDING_EMAIL_KEY);

            if (studentId == null || studentEmail == null) {

                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body("Google signup session is invalid. Please try again.");
            }

            String username = payload.get("username");
            String password = payload.get("password");

            if (username == null || password == null) {

                return ResponseEntity.badRequest()
                        .body("Username and password are required.");
            }

            // Ignore the userId sent by the browser.
            // Use only the identity stored in the backend session.
            String result = studentService.completeGoogleSignup(
                    studentId,
                    username,
                    password
            );

            if (!"Google signup completed!".equals(result)) {

                return ResponseEntity.badRequest().body(result);
            }

            Optional<Student> studentOptional =
                    studentService.getStudentByEmail(studentEmail);

            if (studentOptional.isEmpty()
                    || !studentId.equals(studentOptional.get().getId())) {

                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body("Could not verify the Google account.");
            }

            Student student = studentOptional.get();

            authenticateStudent(student, request, response);

            session.removeAttribute(PENDING_ID_KEY);
            session.removeAttribute(PENDING_EMAIL_KEY);

            return ResponseEntity.ok("Google signup completed!");

        } catch (Exception e) {

            e.printStackTrace();

            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Could not complete Google signup.");
        }
    }
}
