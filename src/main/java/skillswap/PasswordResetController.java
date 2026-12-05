
package skillswap;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class PasswordResetController {

    private static final Logger LOGGER =
            Logger.getLogger(PasswordResetController.class.getName());

    private final JdbcTemplate jdbcTemplate;
    private final JavaMailSender mailSender;
    private final SecureRandom secureRandom;
    private final BCryptPasswordEncoder passwordEncoder =
            new BCryptPasswordEncoder();

    @Value("${app.base-url}")
    private String appBaseUrl;

    @Value("${spring.mail.username}")
    private String senderEmail;

    public PasswordResetController(
            JdbcTemplate jdbcTemplate,
            JavaMailSender mailSender) {

        this.jdbcTemplate = jdbcTemplate;
        this.mailSender = mailSender;
        this.secureRandom = new SecureRandom();
    }

    // Display forgot password page
    @GetMapping("/forgot-password")
    public String showForgotPassword() {
        return "forgot-password";
    }

    // Process password reset request
    @PostMapping("/forgot-password")
    public String sendResetLink(
            @RequestParam String email,
            Model model) {

        email = email.trim().toLowerCase();

        String successMessage =
                "If an account exists with this email, " +
                "a password reset link will be sent shortly.";

        try {

            // Find student
            List<Map<String, Object>> students =
                    jdbcTemplate.queryForList(
                        "SELECT student_id, name FROM students WHERE email = ?",
                        email
                    );

            if (students.isEmpty()) {
                model.addAttribute("success", successMessage);
                return "forgot-password";
            }

            Map<String, Object> student = students.get(0);

            long studentId =
                    ((Number) student.get("student_id")).longValue();

            String studentName = (String) student.get("name");

            // Limit requests to 3 per student in 15 minutes
            Integer recentRequests = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM password_reset_tokens " +
                    "WHERE student_id = ? " +
                    "AND created_at >= DATE_SUB(NOW(), INTERVAL 15 MINUTE)",
                    Integer.class,
                    studentId
            );

            if (recentRequests != null && recentRequests >= 3) {
                model.addAttribute("success", successMessage);
                return "forgot-password";
            }

            // Generate secure random token
            byte[] randomBytes = new byte[32];
            secureRandom.nextBytes(randomBytes);

            String rawToken = Base64.getUrlEncoder()
                    .withoutPadding()
                    .encodeToString(randomBytes);

            // Hash token before storing it
            String tokenHash = hashToken(rawToken);

            // Invalidate previous reset links
            jdbcTemplate.update(
                    "UPDATE password_reset_tokens " +
                    "SET used_at = NOW() " +
                    "WHERE student_id = ? AND used_at IS NULL",
                    studentId
            );

            // Store token hash with 20-minute expiry
            jdbcTemplate.update(
                    "INSERT INTO password_reset_tokens " +
                    "(student_id, token_hash, expiry_time) " +
                    "VALUES (?, ?, DATE_ADD(NOW(), INTERVAL 20 MINUTE))",
                    studentId,
                    tokenHash
            );

            // Construct reset link
            String baseUrl = appBaseUrl.replaceAll("/+$", "");

            String resetLink =
                    baseUrl + "/reset-password?token=" + rawToken;

            // Prepare email
            SimpleMailMessage message = new SimpleMailMessage();

            message.setFrom(senderEmail);
            message.setTo(email);
            message.setSubject("Reset Your Skill Swap Password");

            message.setText(
                    "Hello " + studentName + ",\n\n" +
                    "We received a request to reset your Skill Swap password.\n\n" +
                    "Click the link below to create a new password:\n\n" +
                    resetLink + "\n\n" +
                    "This link will expire in 20 minutes and can only be used once.\n\n" +
                    "If you did not request this, please ignore this email.\n\n" +
                    "Regards,\n" +
                    "Skill Swap Team"
            );

            // Send email
            mailSender.send(message);

        } catch (MailException e) {

            LOGGER.log(Level.SEVERE,
                    "Unable to send password reset email.", e);

            // Invalidate unused tokens if email delivery fails
            try {
                jdbcTemplate.update(
                        "UPDATE password_reset_tokens " +
                        "SET used_at = NOW() " +
                        "WHERE student_id = (" +
                        "SELECT student_id FROM students WHERE email = ?" +
                        ") AND used_at IS NULL",
                        email
                );
            } catch (Exception cleanupError) {
                LOGGER.log(Level.SEVERE,
                        "Unable to invalidate reset token after email failure.",
                        cleanupError);
            }

        } catch (Exception e) {

            LOGGER.log(Level.SEVERE,
                    "Password reset request failed.", e);
        }

        model.addAttribute("success", successMessage);

        return "forgot-password";
    }

    // Display reset password page after verifying token
    @GetMapping("/reset-password")
    public String showResetPassword(
            @RequestParam(required = false) String token,
            Model model) {

        if (token == null || token.isBlank()) {
            model.addAttribute("error",
                    "Invalid or expired password reset link.");
            return "reset-password";
        }

        try {
            String tokenHash = hashToken(token);

            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM password_reset_tokens " +
                    "WHERE token_hash = ? " +
                    "AND used_at IS NULL " +
                    "AND expiry_time > NOW()",
                    Integer.class,
                    tokenHash
            );

            if (count == null || count == 0) {
                model.addAttribute("error",
                        "This password reset link is invalid or expired.");
                return "reset-password";
            }

            model.addAttribute("token", token);
            return "reset-password";

        } catch (Exception e) {

            LOGGER.log(Level.SEVERE,
                    "Unable to verify password reset token.", e);

            model.addAttribute("error",
                    "Unable to verify this link. Please try again.");

            return "reset-password";
        }
    }

    // Update password using a valid reset token
    @PostMapping("/reset-password")
    @Transactional
    public String updatePassword(
            @RequestParam String token,
            @RequestParam String password,
            @RequestParam String confirmPassword,
            Model model) {

        if (password.length() < 8) {
            model.addAttribute("error",
                    "Password must contain at least 8 characters.");
            model.addAttribute("token", token);
            return "reset-password";
        }

        if (!password.equals(confirmPassword)) {
            model.addAttribute("error",
                    "Passwords do not match.");
            model.addAttribute("token", token);
            return "reset-password";
        }

        try {
            String tokenHash = hashToken(token);

            // Lock token row while processing reset
            List<Map<String, Object>> tokens =
                    jdbcTemplate.queryForList(
                        "SELECT student_id FROM password_reset_tokens " +
                        "WHERE token_hash = ? " +
                        "AND used_at IS NULL " +
                        "AND expiry_time > NOW() " +
                        "FOR UPDATE",
                        tokenHash
                    );

            if (tokens.isEmpty()) {
                model.addAttribute("error",
                        "This password reset link is invalid, expired, or already used.");
                return "reset-password";
            }

            long studentId =
                    ((Number) tokens.get(0).get("student_id")).longValue();

            // Hash new password using BCrypt
            String hashedPassword = passwordEncoder.encode(password);

            // Mark token as used
            int tokenUpdated = jdbcTemplate.update(
                    "UPDATE password_reset_tokens " +
                    "SET used_at = NOW() " +
                    "WHERE token_hash = ? " +
                    "AND used_at IS NULL " +
                    "AND expiry_time > NOW()",
                    tokenHash
            );

            if (tokenUpdated != 1) {
                throw new IllegalStateException(
                        "Reset token could not be consumed.");
            }

            // Update student's password
            int studentUpdated = jdbcTemplate.update(
                    "UPDATE students SET password_hash = ? " +
                    "WHERE student_id = ?",
                    hashedPassword,
                    studentId
            );

            if (studentUpdated != 1) {
                throw new IllegalStateException(
                        "Student password could not be updated.");
            }

            return "redirect:/login?reset=success";

        } catch (Exception e) {

            LOGGER.log(Level.SEVERE,
                    "Password reset failed.", e);

            model.addAttribute("error",
                    "Unable to reset your password. Please request a new link.");

            model.addAttribute("token", token);

            return "reset-password";
        }
    }

    // SHA-256 token hashing
    private String hashToken(String token) throws Exception {

        MessageDigest digest = MessageDigest.getInstance("SHA-256");

        byte[] hash = digest.digest(
                token.getBytes(java.nio.charset.StandardCharsets.UTF_8)
        );

        return HexFormat.of().formatHex(hash);
    }
}
