
package skillswap;

import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import jakarta.servlet.http.HttpSession;

@Controller
public class SkillController {

    private final JdbcTemplate jdbcTemplate;

    public SkillController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    // Display the student's skills
    @GetMapping("/skills")
    public String showSkills(
            HttpSession session,
            org.springframework.ui.Model model,
            @RequestParam(required = false) String status) {

        Object studentId = session.getAttribute("studentId");

        if (studentId == null) {
            return "redirect:/login";
        }

        List<Map<String, Object>> skills =
                jdbcTemplate.queryForList(
                    "SELECT s.skill_name, s.category, " +
                    "ss.skill_type, ss.proficiency " +
                    "FROM student_skills ss " +
                    "JOIN skills s ON ss.skill_id = s.skill_id " +
                    "WHERE ss.student_id = ? " +
                    "ORDER BY s.skill_name",
                    studentId
                );

        model.addAttribute("skills", skills);
        model.addAttribute("status", status);

        return "skills";
    }

    // Add a new skill
    @PostMapping("/skills/add")
    public String addSkill(
            HttpSession session,
            @RequestParam String skillName,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String description,
            @RequestParam String skillType,
            @RequestParam String proficiency) {

        Object studentId = session.getAttribute("studentId");

        if (studentId == null) {
            return "redirect:/login";
        }

        skillName = skillName.trim();

        if (skillName.isEmpty() || skillName.length() > 100) {
            return "redirect:/skills?status=invalid";
        }

        if (!skillType.equals("TEACH") &&
            !skillType.equals("LEARN")) {
            return "redirect:/skills?status=invalid";
        }

        if (!proficiency.equals("BEGINNER") &&
            !proficiency.equals("INTERMEDIATE") &&
            !proficiency.equals("ADVANCED")) {
            return "redirect:/skills?status=invalid";
        }

        // Check whether this skill already exists
        List<Map<String, Object>> existingSkill =
                jdbcTemplate.queryForList(
                    "SELECT skill_id FROM skills WHERE skill_name = ?",
                    skillName
                );

        int skillId;

        if (existingSkill.isEmpty()) {

            // Add the skill to the common skill list
            jdbcTemplate.update(
                "INSERT INTO skills " +
                "(skill_name, category, description) " +
                "VALUES (?, ?, ?)",
                skillName,
                category == null || category.isBlank() ? null : category.trim(),
                description == null || description.isBlank() ? null : description.trim()
            );
        }

        // Get the skill ID
        skillId = jdbcTemplate.queryForObject(
            "SELECT skill_id FROM skills WHERE skill_name = ?",
            Integer.class,
            skillName
        );

        // Prevent the same student adding the same skill twice
        Integer count = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM student_skills " +
            "WHERE student_id = ? AND skill_id = ? AND skill_type = ?",
            Integer.class,
            studentId,
            skillId,
            skillType
        );

        if (count != null && count > 0) {
            return "redirect:/skills?status=duplicate";
        }

        // Connect the skill to the student
        jdbcTemplate.update(
            "INSERT INTO student_skills " +
            "(student_id, skill_id, skill_type, proficiency) " +
            "VALUES (?, ?, ?, ?)",
            studentId,
            skillId,
            skillType,
            proficiency
        );

        return "redirect:/skills?status=success";
    }
}
