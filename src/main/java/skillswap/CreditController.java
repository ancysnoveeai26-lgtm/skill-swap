
package skillswap;

import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import jakarta.servlet.http.HttpSession;

@Controller
public class CreditController {

    private final JdbcTemplate jdbcTemplate;

    public CreditController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/credits")
    public String creditHistory(HttpSession session, Model model) {

        Object studentId = session.getAttribute("studentId");

        if (studentId == null) {
            return "redirect:/login";
        }

        // Get the student's current credit balance
        Integer currentCredits = jdbcTemplate.queryForObject(
            "SELECT credits FROM students WHERE student_id = ?",
            Integer.class,
            studentId
        );

        // Get only this student's transaction history
        List<Map<String, Object>> transactions =
            jdbcTemplate.queryForList(
                "SELECT transaction_id, request_id, student_name, " +
                "transaction_type, credits, description, transaction_date " +
                "FROM vw_credit_transaction_history " +
                "WHERE student_id = ? " +
                "ORDER BY transaction_date DESC",
                studentId
            );

        model.addAttribute("studentName",
                session.getAttribute("studentName"));

        model.addAttribute("currentCredits", currentCredits);
        model.addAttribute("transactions", transactions);

        return "credit-history";
    }
}
