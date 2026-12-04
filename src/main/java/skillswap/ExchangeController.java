
package skillswap;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import jakarta.servlet.http.HttpSession;

@Controller
public class ExchangeController {

    private final JdbcTemplate jdbcTemplate;

    public ExchangeController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    // Find students who can teach the skills you want to learn
    @GetMapping("/discover")
    public String discoverStudents(
            HttpSession session,
            Model model) {

        Object studentId = session.getAttribute("studentId");

        if (studentId == null) {
            return "redirect:/login";
        }

        List<Map<String, Object>> teachers =
            jdbcTemplate.queryForList(
                "SELECT teacher.student_id, teacher.name, " +
                "teacher.department, teacher.study_year, " +
                "c.college_name, sk.skill_id, sk.skill_name, " +
                "ts.proficiency " +
                "FROM student_skills ls " +
                "JOIN skills sk ON ls.skill_id = sk.skill_id " +
                "JOIN student_skills ts ON ts.skill_id = ls.skill_id " +
                "AND ts.skill_type = 'TEACH' " +
                "JOIN students teacher ON teacher.student_id = ts.student_id " +
                "JOIN colleges c ON teacher.college_id = c.college_id " +
                "WHERE ls.student_id = ? " +
                "AND ls.skill_type = 'LEARN' " +
                "AND teacher.student_id <> ? " +
                "ORDER BY sk.skill_name, teacher.name",
                studentId,
                studentId
            );

        model.addAttribute("teachers", teachers);

        return "discover";
    }

    // Send an exchange request to a teacher
    @PostMapping("/exchange/send")
    public String sendExchangeRequest(
            @RequestParam("teacherId") Long teacherId,
            @RequestParam("skillId") Integer skillId,
            @RequestParam("message") String message,
            @RequestParam("agreedCredits") Integer agreedCredits,
            HttpSession session) {

        Object studentId = session.getAttribute("studentId");

        if (studentId == null) {
            return "redirect:/login";
        }

        long learnerId = ((Number) studentId).longValue();

        if (learnerId == teacherId) {
            return "redirect:/discover?requestError=self";
        }

        if (message == null || message.trim().isEmpty()
                || message.length() > 1000) {
            return "redirect:/discover?requestError=message";
        }

        if (agreedCredits == null || agreedCredits <= 0) {
            return "redirect:/discover?requestError=credits";
        }

        Integer matchingSkill = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) " +
            "FROM student_skills learnerSkill " +
            "JOIN student_skills teacherSkill " +
            "ON learnerSkill.skill_id = teacherSkill.skill_id " +
            "WHERE learnerSkill.student_id = ? " +
            "AND learnerSkill.skill_id = ? " +
            "AND learnerSkill.skill_type = 'LEARN' " +
            "AND teacherSkill.student_id = ? " +
            "AND teacherSkill.skill_type = 'TEACH'",
            Integer.class,
            learnerId,
            skillId,
            teacherId
        );

        if (matchingSkill == null || matchingSkill == 0) {
            return "redirect:/discover?requestError=invalid";
        }

        jdbcTemplate.update(
            "INSERT INTO exchange_requests " +
            "(learner_id, teacher_id, skill_id, message, " +
            "agreed_credits, status) " +
            "VALUES (?, ?, ?, ?, ?, 'PENDING')",
            learnerId,
            teacherId,
            skillId,
            message.trim(),
            agreedCredits
        );

        return "redirect:/discover?requestSent=true";
    }

    // Display requests received by the logged-in teacher
    @GetMapping("/requests")
    public String viewIncomingRequests(
            HttpSession session,
            Model model) {

        Object studentId = session.getAttribute("studentId");

        if (studentId == null) {
            return "redirect:/login";
        }

        List<Map<String, Object>> requests =
            jdbcTemplate.queryForList(
                "SELECT er.request_id, learner.name AS learner_name, " +
                "sk.skill_name, er.message, er.agreed_credits, " +
                "er.status, er.request_date " +
                "FROM exchange_requests er " +
                "JOIN students learner " +
                "ON er.learner_id = learner.student_id " +
                "JOIN skills sk ON er.skill_id = sk.skill_id " +
                "WHERE er.teacher_id = ? " +
                "ORDER BY er.request_date DESC",
                studentId
            );

        model.addAttribute("requests", requests);
        model.addAttribute("studentName",
                session.getAttribute("studentName"));

        return "requests";
    }

    // Accept a pending exchange request
    @PostMapping("/exchange/accept")
    public String acceptRequest(
            @RequestParam("requestId") Long requestId,
            HttpSession session) {

        Object studentId = session.getAttribute("studentId");

        if (studentId == null) {
            return "redirect:/login";
        }

        jdbcTemplate.update(
            "UPDATE exchange_requests " +
            "SET status = 'ACCEPTED' " +
            "WHERE request_id = ? " +
            "AND teacher_id = ? " +
            "AND status = 'PENDING'",
            requestId,
            studentId
        );

        return "redirect:/requests";
    }

    // Reject a pending exchange request
    @PostMapping("/exchange/reject")
    public String rejectRequest(
            @RequestParam("requestId") Long requestId,
            HttpSession session) {

        Object studentId = session.getAttribute("studentId");

        if (studentId == null) {
            return "redirect:/login";
        }

        jdbcTemplate.update(
            "UPDATE exchange_requests " +
            "SET status = 'REJECTED' " +
            "WHERE request_id = ? " +
            "AND teacher_id = ? " +
            "AND status = 'PENDING'",
            requestId,
            studentId
        );

        return "redirect:/requests";
    }

    // Display the session scheduling form
    @GetMapping("/session/create")
    public String showCreateSession(
            @RequestParam("requestId") Long requestId,
            HttpSession session,
            Model model) {

        Object studentId = session.getAttribute("studentId");

        if (studentId == null) {
            return "redirect:/login";
        }

        List<Map<String, Object>> request =
            jdbcTemplate.queryForList(
                "SELECT er.request_id, learner.name AS learner_name, " +
                "teacher.name AS teacher_name, sk.skill_name, " +
                "er.agreed_credits, er.status " +
                "FROM exchange_requests er " +
                "JOIN students learner ON er.learner_id = learner.student_id " +
                "JOIN students teacher ON er.teacher_id = teacher.student_id " +
                "JOIN skills sk ON er.skill_id = sk.skill_id " +
                "WHERE er.request_id = ? " +
                "AND er.teacher_id = ? " +
                "AND er.status = 'ACCEPTED'",
                requestId,
                studentId
            );

        if (request.isEmpty()) {
            return "redirect:/requests";
        }

        model.addAttribute("request", request.get(0));

        return "create-session";
    }

    // Save the learning session in the database
    @PostMapping("/session/save")
    public String saveSession(
            @RequestParam("requestId") Long requestId,
            @RequestParam("sessionDate") String sessionDate,
            @RequestParam("duration") Integer duration,
            @RequestParam("learningMode") String learningMode,
            @RequestParam(value = "meetingLink", required = false) String meetingLink,
            @RequestParam(value = "sessionLocation", required = false) String sessionLocation,
            HttpSession session) {

        Object studentId = session.getAttribute("studentId");

        if (studentId == null) {
            return "redirect:/login";
        }

        LocalDateTime dateTime;

        try {
            dateTime = LocalDateTime.parse(sessionDate);
        } catch (DateTimeParseException e) {
            return "redirect:/requests?sessionError=date";
        }

        if (duration == null || duration <= 0 || duration > 600) {
            return "redirect:/requests?sessionError=duration";
        }

        if (!"ONLINE".equals(learningMode)
                && !"OFFLINE".equals(learningMode)
                && !"HYBRID".equals(learningMode)) {
            return "redirect:/requests?sessionError=mode";
        }

        if ("ONLINE".equals(learningMode)
                && (meetingLink == null || meetingLink.trim().isEmpty())) {
            return "redirect:/requests?sessionError=link";
        }

        if ("OFFLINE".equals(learningMode)
                && (sessionLocation == null || sessionLocation.trim().isEmpty())) {
            return "redirect:/requests?sessionError=location";
        }

        if (meetingLink != null && meetingLink.length() > 1000) {
            return "redirect:/requests?sessionError=link";
        }

        if (sessionLocation != null && sessionLocation.length() > 500) {
            return "redirect:/requests?sessionError=location";
        }

        Integer validRequest = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM exchange_requests " +
            "WHERE request_id = ? AND teacher_id = ? " +
            "AND status = 'ACCEPTED'",
            Integer.class,
            requestId,
            studentId
        );

        if (validRequest == null || validRequest == 0) {
            return "redirect:/requests?sessionError=invalid";
        }

        Integer existingSession = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM learning_sessions WHERE request_id = ?",
            Integer.class,
            requestId
        );

        if (existingSession != null && existingSession > 0) {
            return "redirect:/requests?sessionError=exists";
        }

        jdbcTemplate.update(
            "INSERT INTO learning_sessions " +
            "(request_id, session_date, duration_minutes, learning_mode, " +
            "session_location, meeting_link, session_status) " +
            "VALUES (?, ?, ?, ?, ?, ?, 'SCHEDULED')",
            requestId,
            Timestamp.valueOf(dateTime),
            duration,
            learningMode,
            sessionLocation == null || sessionLocation.trim().isEmpty()
                ? null : sessionLocation.trim(),
            meetingLink == null || meetingLink.trim().isEmpty()
                ? null : meetingLink.trim()
        );

        return "redirect:/requests?sessionScheduled=true";
    }

    // Display scheduled sessions for the logged-in student
    @GetMapping("/sessions")
    public String viewMySessions(
            HttpSession session,
            Model model) {

        Object studentId = session.getAttribute("studentId");

        if (studentId == null) {
            return "redirect:/login";
        }

        List<Map<String, Object>> sessions = jdbcTemplate.queryForList(
            "SELECT ls.session_id, ls.session_date, ls.duration_minutes, " +
            "ls.learning_mode, ls.session_location, ls.meeting_link, " +
            "ls.session_status, er.request_id, er.learner_id, er.teacher_id, " +
            "learner.name AS learner_name, teacher.name AS teacher_name, " +
            "sk.skill_name, " +
            "CASE WHEN EXISTS (" +
            "SELECT 1 FROM feedback f " +
            "WHERE f.session_id = ls.session_id AND f.reviewer_id = ?" +
            ") THEN 1 ELSE 0 END AS feedback_submitted " +
            "FROM learning_sessions ls " +
            "JOIN exchange_requests er ON ls.request_id = er.request_id " +
            "JOIN students learner ON er.learner_id = learner.student_id " +
            "JOIN students teacher ON er.teacher_id = teacher.student_id " +
            "JOIN skills sk ON er.skill_id = sk.skill_id " +
            "WHERE er.learner_id = ? OR er.teacher_id = ? " +
            "ORDER BY ls.session_date DESC",
            studentId,
            studentId,
            studentId
        );

        model.addAttribute("sessions", sessions);
        model.addAttribute("studentId", studentId);
        model.addAttribute("studentName",
                session.getAttribute("studentName"));

        return "my-sessions";
    }

    // Complete a learning session and transfer credits
    @PostMapping("/session/complete")
    public String completeSession(
            @RequestParam("sessionId") Long sessionId,
            HttpSession session) {

        Object studentId = session.getAttribute("studentId");

        if (studentId == null) {
            return "redirect:/login";
        }

        Integer isParticipant = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM learning_sessions ls " +
            "JOIN exchange_requests er ON ls.request_id = er.request_id " +
            "WHERE ls.session_id = ? " +
            "AND (er.learner_id = ? OR er.teacher_id = ?) " +
            "AND ls.session_status = 'SCHEDULED' " +
            "AND er.status = 'ACCEPTED'",
            Integer.class,
            sessionId,
            studentId,
            studentId
        );

        if (isParticipant == null || isParticipant == 0) {
            return "redirect:/sessions?completeError=unauthorized";
        }

        try {
            jdbcTemplate.update(
                "CALL sp_complete_learning_session(?)",
                sessionId
            );

        } catch (Exception e) {
            e.printStackTrace();
            return "redirect:/sessions?completeError=failed";
        }

        return "redirect:/sessions?completed=true";
    }

    // Submit feedback for a completed learning session
    @PostMapping("/feedback/submit")
    public String submitFeedback(
            @RequestParam("sessionId") Long sessionId,
            @RequestParam("rating") Integer rating,
            @RequestParam(value = "comments", required = false) String comments,
            HttpSession session) {

        Object studentId = session.getAttribute("studentId");

        if (studentId == null) {
            return "redirect:/login";
        }

        // Validate rating
        if (rating == null || rating < 1 || rating > 5) {
            return "redirect:/sessions?feedbackError=rating";
        }

        // Validate comments
        if (comments != null && comments.trim().length() > 1000) {
            return "redirect:/sessions?feedbackError=comments";
        }

        // Check whether the session is completed
        // and the logged-in student is a participant
        Integer validSession = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM learning_sessions ls " +
            "JOIN exchange_requests er ON ls.request_id = er.request_id " +
            "WHERE ls.session_id = ? " +
            "AND ls.session_status = 'COMPLETED' " +
            "AND (er.learner_id = ? OR er.teacher_id = ?)",
            Integer.class,
            sessionId,
            studentId,
            studentId
        );

        if (validSession == null || validSession == 0) {
            return "redirect:/sessions?feedbackError=invalid";
        }

        // Prevent duplicate feedback
        Integer existingFeedback = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM feedback " +
            "WHERE session_id = ? AND reviewer_id = ?",
            Integer.class,
            sessionId,
            studentId
        );

        if (existingFeedback != null && existingFeedback > 0) {
            return "redirect:/sessions?feedbackError=duplicate";
        }

        try {
            jdbcTemplate.update(
                "INSERT INTO feedback " +
                "(session_id, reviewer_id, rating, comments) " +
                "VALUES (?, ?, ?, ?)",
                sessionId,
                studentId,
                rating,
                comments == null || comments.trim().isEmpty()
                    ? null : comments.trim()
            );

        } catch (Exception e) {
            e.printStackTrace();
            return "redirect:/sessions?feedbackError=failed";
        }

        return "redirect:/sessions?feedbackSubmitted=true";
    }

}
