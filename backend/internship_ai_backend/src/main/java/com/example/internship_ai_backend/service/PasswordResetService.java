
package com.example.internship_ai_backend.service;

import com.example.internship_ai_backend.entity.PasswordResetToken;
import com.example.internship_ai_backend.entity.Student;
import com.example.internship_ai_backend.repository.PasswordResetTokenRepository;
import com.example.internship_ai_backend.repository.StudentRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Optional;

@Service
public class PasswordResetService {

    private static final Logger logger =
            LoggerFactory.getLogger(PasswordResetService.class);

    private final PasswordResetTokenRepository tokenRepository;
    private final StudentRepository studentRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;

    private final SecureRandom secureRandom = new SecureRandom();

    @Value("${app.password-reset.expiration-minutes}")
    private int expirationMinutes;

    @Value("${app.frontend.reset-url}")
    private String resetUrl;

    public PasswordResetService(
            PasswordResetTokenRepository tokenRepository,
            StudentRepository studentRepository,
            PasswordEncoder passwordEncoder,
            EmailService emailService) {

        this.tokenRepository = tokenRepository;
        this.studentRepository = studentRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailService = emailService;
    }

    @Transactional
    public void requestPasswordReset(String email) {

        if (email == null || email.trim().isEmpty()) {
            return;
        }

        String normalizedEmail = email.trim().toLowerCase();

        Optional<Student> studentOptional =
                studentRepository.findByEmail(normalizedEmail);

        if (studentOptional.isEmpty()) {
            return;
        }

        tokenRepository.deleteByEmail(normalizedEmail);

        byte[] randomBytes = new byte[32];
        secureRandom.nextBytes(randomBytes);

        String rawToken = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(randomBytes);

        String tokenHash = hashToken(rawToken);

        PasswordResetToken resetToken = new PasswordResetToken();

        resetToken.setEmail(normalizedEmail);
        resetToken.setTokenHash(tokenHash);

        LocalDateTime now = LocalDateTime.now();

        resetToken.setCreatedAt(now);
        resetToken.setExpiresAt(now.plusMinutes(expirationMinutes));
        resetToken.setUsed(false);

        tokenRepository.save(resetToken);

        String resetLink = resetUrl + "?token=" + rawToken;

        try {
            emailService.sendPasswordResetEmail(
                    normalizedEmail,
                    resetLink
            );

        } catch (MailException e) {

            tokenRepository.delete(resetToken);

            logger.error(
                    "Unable to send password reset email. Error type: {}",
                    e.getClass().getSimpleName()
            );
        }
    }

    @Transactional
    public boolean resetPassword(String rawToken, String newPassword) {

        if (rawToken == null || rawToken.trim().isEmpty()) {
            return false;
        }

        if (newPassword == null || newPassword.length() < 8) {
            return false;
        }

        String tokenHash = hashToken(rawToken);

        Optional<PasswordResetToken> tokenOptional =
                tokenRepository.findByTokenHash(tokenHash);

        if (tokenOptional.isEmpty()) {
            return false;
        }

        PasswordResetToken resetToken = tokenOptional.get();

        if (resetToken.isUsed()) {
            return false;
        }

        if (resetToken.getExpiresAt().isBefore(LocalDateTime.now())) {
            return false;
        }

        Optional<Student> studentOptional =
                studentRepository.findByEmail(resetToken.getEmail());

        if (studentOptional.isEmpty()) {
            return false;
        }

        Student student = studentOptional.get();

        student.setPassword(passwordEncoder.encode(newPassword));
        studentRepository.save(student);

        resetToken.setUsed(true);
        tokenRepository.save(resetToken);

        tokenRepository.deleteByEmail(resetToken.getEmail());

        return true;
    }

    private String hashToken(String token) {

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");

            byte[] hash = digest.digest(
                    token.getBytes(StandardCharsets.UTF_8)
            );

            return Base64.getEncoder().encodeToString(hash);

        } catch (Exception e) {
            throw new IllegalStateException(
                    "Unable to process reset token", e
            );
        }
    }
}
