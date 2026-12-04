
package skillswap;

import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import jakarta.servlet.http.HttpSession;

@Controller
public class ProfileController {

    private final JdbcTemplate jdbcTemplate;

    public ProfileController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/profile")
    public String showProfile(HttpSession session, Model model) {

        Object studentId = session.getAttribute("studentId");

        // Check whether the student is logged in
        if (studentId == null) {
            return "redirect:/login";
        }

        // Fetch student details and college name from MySQL
        Map<String, Object> student = jdbcTemplate.queryForMap(
            "SELECT s.student_id, s.name, s.email, " +
            "s.department, s.study_year, s.bio, s.credits, " +
            "c.college_name, c.city " +
            "FROM students s " +
            "JOIN colleges c ON s.college_id = c.college_id " +
            "WHERE s.student_id = ?",
            studentId
        );

        model.addAttribute("student", student);

        return "profile";
    }
}
