
package skillswap;

import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import jakarta.servlet.http.HttpSession;

@Controller
public class LoginController {

    private final JdbcTemplate jdbcTemplate;
    private final BCryptPasswordEncoder passwordEncoder;

    public LoginController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = new BCryptPasswordEncoder();
    }

    // Display login page
    @GetMapping("/login")
    public String showLogin() {
        return "login";
    }

    // Process login
    @PostMapping("/login")
    public String loginStudent(
            @RequestParam String email,
            @RequestParam String password,
            HttpSession session,
            Model model) {

        email = email.trim().toLowerCase();

        List<Map<String, Object>> students =
                jdbcTemplate.queryForList(
                    "SELECT student_id, name, password_hash " +
                    "FROM students WHERE email = ?",
                    email
                );

        if (students.isEmpty()) {
            model.addAttribute("error", "Invalid email or password.");
            return "login";
        }

        Map<String, Object> student = students.get(0);

        String storedPassword =
                (String) student.get("password_hash");

        if (!passwordEncoder.matches(password, storedPassword)) {
            model.addAttribute("error", "Invalid email or password.");
            return "login";
        }

        // Store logged-in student details in session
        session.setAttribute("studentId", student.get("student_id"));
        session.setAttribute("studentName", student.get("name"));

        return "redirect:/dashboard";
    }

    // Student dashboard
    @GetMapping("/dashboard")
    public String dashboard(HttpSession session, Model model) {

        if (session.getAttribute("studentId") == null) {
            return "redirect:/login";
        }

        model.addAttribute(
            "studentName",
            session.getAttribute("studentName")
        );

        return "dashboard";
    }

    // Logout
    @GetMapping("/logout")
    public String logout(HttpSession session) {
        session.invalidate();
        return "redirect:/login";
    }
}
