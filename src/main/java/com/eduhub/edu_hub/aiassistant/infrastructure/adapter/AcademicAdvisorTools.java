package com.eduhub.edu_hub.aiassistant.infrastructure.adapter;

import com.eduhub.edu_hub.academic.api.dto.request.GpaGoalRequest.CourseGradeConditionRequest;
import com.eduhub.edu_hub.academic.api.dto.response.AcademicProgressResponse;
import com.eduhub.edu_hub.academic.api.dto.response.AdvisorAcademicProfileResponse;
import com.eduhub.edu_hub.academic.api.dto.response.GpaGoalResponse;
import com.eduhub.edu_hub.academic.api.dto.response.GraduationGoalResponse;
import com.eduhub.edu_hub.academic.api.dto.response.PrerequisiteImpactResponse;
import com.eduhub.edu_hub.academic.domain.enums.PrerequisiteAnalysisScope;
import com.eduhub.edu_hub.aiassistant.application.service.AdvisorChatExecution;
import com.eduhub.edu_hub.aiassistant.application.service.AdvisorToolService;
import com.eduhub.edu_hub.aiassistant.application.service.AdvisorToolService.KnowledgePassage;
import com.eduhub.edu_hub.enrollment.api.dto.response.MinimumExamScoreResponse;
import java.math.BigDecimal;
import java.util.List;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * Khai báo các tool học vụ cho Spring AI. Mỗi lượt chat tạo một instance riêng để giữ execution và principal
 * phía server, không đưa chúng vào tham số do model cung cấp hoặc chia sẻ giữa các sinh viên.
 */
@RequiredArgsConstructor
public final class AcademicAdvisorTools {
    static final String PROFILE_TOOL = "getAcademicProfile";
    static final String KNOWLEDGE_TOOL = "searchAcademicKnowledge";
    static final String GPA_GOAL_TOOL = "solveGpaGoal";
    static final String PREREQUISITE_TOOL = "analyzePrerequisiteImpact";
    static final String EXAM_SCORE_TOOL = "solveExamScore";
    static final String PROGRESS_TOOL = "getAcademicProgress";
    static final String GRADUATION_TOOL = "analyzeGraduationGoal";

    private final AdvisorToolService toolService;
    private final AdvisorChatExecution execution;

    @Tool(
            name = PROFILE_TOOL,
            description = "Read the student's current GPA, credits, profile goals, and history completeness.")
    public AdvisorAcademicProfileResponse getAcademicProfile() {
        return toolService.getAcademicProfile(execution);
    }

    @Tool(
            name = PROGRESS_TOOL,
            description =
                    "Assess actual semester GPAs, credits, latest failed attempts, and counts of courses with multiple attempts. "
                            + "Distinguish missing grades from incomplete history; trends require complete history and two ended, fully graded semesters.")
    public AcademicProgressResponse getAcademicProgress() {
        return toolService.getAcademicProgress(execution);
    }

    @Tool(
            name = GRADUATION_TOOL,
            description =
                    "Graduation-GPA bounds for the saved Profile goal. Backend loads history/curriculum/scale, builds remaining "
                            + "required/current courses, replaces prior attempts on retakes, and returns required average/upper bound. "
                            + "Never auto-select electives. Plan-specific GPA only: no guarantee of elective groups, certificates, "
                            + "equivalencies, course offerings, or graduation eligibility. Missing credits are not the GPA denominator.")
    public GraduationGoalResponse analyzeGraduationGoal(
            @ToolParam(
                            description =
                                    "Full elective codes/names; changes replace the set. [] preserves prior selections if resetPlan=false, otherwise starts empty.")
                    List<String> electiveCourseReferences,
            @ToolParam(
                            description =
                                    "true only after the student explicitly confirms the entire elective set, including [].")
                    boolean electiveSelectionConfirmed,
            @ToolParam(
                            description =
                                    "true only when the student requests discarding the old elective plan or starting over.")
                    boolean resetPlan) {
        return toolService.analyzeGraduationGoal(
                execution, electiveCourseReferences, electiveSelectionConfirmed, resetPlan);
    }

    @Tool(
            name = PREREQUISITE_TOOL,
            description =
                    "Current-semester prerequisites from actual records. SEMESTER_OVERVIEW analyzes registered courses independently; "
                            + "COURSE_IMPACT covers curriculum/current-semester courses, including unregistered ones. Separate pre-semester "
                            + "eligibility from direct/indirect failure impacts; passed results stay valid and stop propagation. "
                            + "No semester-wide F assumptions, GPA-condition changes, or claims of semester delays.")
    public PrerequisiteImpactResponse analyzePrerequisiteImpact(
            @ToolParam(description = "SEMESTER_OVERVIEW or COURSE_IMPACT.") PrerequisiteAnalysisScope scope,
            @ToolParam(description = "Full course codes/names from context for follow-ups; [] for SEMESTER_OVERVIEW.")
                    List<String> courseReferences) {
        return toolService.analyzePrerequisiteImpact(execution, scope, courseReferences);
    }

    @Tool(
            name = EXAM_SCORE_TOOL,
            description =
                    "Trial minimum exam score for a target letter from entered TP1/TP2; the course is a label, with no registration, semester, or GPA goal required. "
                            + "Missing inputs/... require clarification; never infer or fetch grades. Backend uses Enrollment scale/rounding, "
                            + "returning 0.001-step and safe two-decimal thresholds. UNREACHABLE only if backend confirms exam=10 still fails. "
                            + "Same-course follow-ups send changed fields only; a new course/template needs complete inputs.")
    public MinimumExamScoreResponse solveExamScore(
            @ToolParam(description = "Course label; null preserves the previous course.", required = false)
                    String subjectName,
            @ToolParam(
                            description = "TP1: number 0..10, at most 3 decimals; null if missing/unchanged.",
                            required = false)
                    BigDecimal componentScore1,
            @ToolParam(
                            description = "TP2: number 0..10, at most 3 decimals; null if missing/unchanged.",
                            required = false)
                    BigDecimal componentScore2,
            @ToolParam(description = "Target letter (e.g. A, A+, B); null if missing/unchanged.", required = false)
                    String targetGradeLetter,
            @ToolParam(
                            description =
                                    "true for a new question/template/course; false for same-course follow-ups retaining other inputs.")
                    boolean resetInputs) {
        return toolService.solveExamScore(
                execution, subjectName, componentScore1, componentScore2, targetGradeLetter, resetInputs);
    }

    @Tool(
            name = GPA_GOAL_TOOL,
            description =
                    "Find a current-semester GPA plan for the saved Profile goal; backend loads semester/courses/scale. "
                            + "Send all new conditions together; changes replace that course's prior conditions while other courses persist. "
                            + "For clarification, resend all pendingConditions, changing only clarified parts. Never adopt solver-proposed grades as conditions.")
    public GpaGoalResponse solveGpaGoal(
            @ToolParam(
                            description =
                                    "Changes using courseReference (code/name), backend-supplied enrollmentId only, comparison, gradeLetter. "
                                            + "EXACT=exact grade; AT_MOST/AT_LEAST=upper/lower bound; REMOVE=drop conditions (no gradeLetter); "
                                            + "UNSPECIFIED=ambiguous 'get B'. [] preserves conditions.")
                    List<CourseGradeConditionRequest> conditionChanges,
            @ToolParam(
                            description =
                                    "true only when the student requests clearing all conditions or restarting the current semester.")
                    boolean resetConditions) {
        return toolService.solveGpaGoal(execution, conditionChanges, resetConditions);
    }

    @Tool(
            name = KNOWLEDGE_TOOL,
            description = "Retrieve academic regulations/procedures with excerpts and citation references.")
    public List<KnowledgePassage> searchAcademicKnowledge(
            @ToolParam(
                            description =
                                    "Complete contextual question, nonblank, at most 2000 characters; clarify missing subjects first.")
                    String query) {
        return toolService.searchAcademicKnowledge(execution, query);
    }
}
