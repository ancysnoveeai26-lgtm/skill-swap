
package skillswap;

import java.util.List;
import java.util.Map;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class StudentController {

    private final JdbcTemplate jdbcTemplate;
    private final BCryptPasswordEncoder passwordEncoder;

    public StudentController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = new BCryptPasswordEncoder();
    }

    // Display registration page
    @GetMapping("/register")
    public String showRegistration(Model model) {

        List<Map<String, Object>> colleges =
                jdbcTemplate.queryForList(
                    "SELECT college_id, college_name FROM colleges ORDER BY college_name"
                );

        model.addAttribute("colleges", colleges);

        return "register";
    }

    // Process registration form
    @PostMapping("/register")
    public String registerStudent(
            @RequestParam String name,
            @RequestParam String email,
            @RequestParam String password,
            @RequestParam String confirmPassword,
            @RequestParam String mobileNumber,
            @RequestParam int collegeId,
            @RequestParam String department,
            @RequestParam int studyYear,
            Model model) {

        name = name.trim();
        email = email.trim().toLowerCase();
        department = department.trim();
        mobileNumber = mobileNumber.trim();

        // Basic validation
        if (name.isEmpty() || email.isEmpty()
                || department.isEmpty() || mobileNumber.isEmpty()) {
            model.addAttribute("error", "Please fill in all required fields.");
            return showRegistration(model);
        }

        // Validate password length
        if (password.length() < 8) {
            model.addAttribute("error",
                    "Password must contain at least 8 characters.");
            return showRegistration(model);
        }

        // Validate password confirmation on the server
        if (!password.equals(confirmPassword)) {
            model.addAttribute("error",
                    "Passwords do not match. Please try again.");
            return showRegistration(model);
        }

        // Validate Indian mobile number
        if (!mobileNumber.matches("[6-9][0-9]{9}")) {
            model.addAttribute("error",
                    "Please enter a valid 10-digit Indian mobile number.");
            return showRegistration(model);
        }

        if (studyYear < 1 || studyYear > 4) {
            model.addAttribute("error", "Please select a valid study year.");
            return showRegistration(model);
        }

        // Check duplicate email
        Integer existingEmail = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM students WHERE email = ?",
                Integer.class,
                email
        );

        if (existingEmail != null && existingEmail > 0) {
            model.addAttribute("error", "This email is already registered.");
            return showRegistration(model);
        }

        // Check duplicate mobile number
        Integer existingMobile = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM students WHERE mobile_number = ?",
                Integer.class,
                mobileNumber
        );

        if (existingMobile != null && existingMobile > 0) {
            model.addAttribute("error",
                    "This mobile number is already registered.");
            return showRegistration(model);
        }

        // Check selected college
        Integer collegeExists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM colleges WHERE college_id = ?",
                Integer.class,
                collegeId
        );

        if (collegeExists == null || collegeExists == 0) {
            model.addAttribute("error", "Please select a valid college.");
            return showRegistration(model);
        }

        // Hash password using BCrypt
        String hashedPassword = passwordEncoder.encode(password);

        // Insert student into MySQL
        try {
            jdbcTemplate.update(
                    "INSERT INTO students " +
                    "(name, email, password_hash, mobile_number, " +
                    "college_id, department, study_year) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?)",
                    name,
                    email,
                    hashedPassword,
                    mobileNumber,
                    collegeId,
                    department,
                    studyYear
            );

        } catch (DuplicateKeyException e) {
            model.addAttribute("error",
                    "This email or mobile number is already registered.");
            return showRegistration(model);
        }

        return "registration-success";
    }
}
