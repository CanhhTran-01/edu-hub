-- Lịch sử kết thúc ở kỳ 2 năm học 2025–2026. Khóa tuyển sinh 2026 đã có hồ sơ nhập học và còn chỗ
-- để các kịch bản tương đối theo ngày chạy tạo kỳ đầu tiên, công bố và đăng ký thật.
INSERT INTO semesters (semester_code, semester_name, start_date, end_date, registration_start, registration_end,
                       is_locked, created_at, updated_at, created_by, updated_by)
SELECT 'HK' || semester_number || '_' || academic_year || '_' || (academic_year + 1),
       'Học kì ' || semester_number || ' năm học ' || academic_year || '-' || (academic_year + 1),
       CASE WHEN semester_number = 1 THEN make_date(academic_year, 8, 5) ELSE make_date(academic_year + 1, 1, 13) END,
       CASE WHEN semester_number = 1 THEN make_date(academic_year, 12, 28) ELSE make_date(academic_year + 1, 7, 3) END,
       CASE WHEN semester_number = 1 THEN make_date(academic_year, 7, 22) ELSE make_date(academic_year + 1, 1, 4) END,
       CASE WHEN semester_number = 1 THEN make_date(academic_year, 7, 31) ELSE make_date(academic_year + 1, 1, 10) END,
       TRUE, make_date(academic_year, 3, 2)::TIMESTAMP, make_date(academic_year, 3, 2)::TIMESTAMP,
       'demo-seed', 'demo-seed'
FROM generate_series(2024, 2025) AS academic_year CROSS JOIN generate_series(1, 2) AS semester_number
ORDER BY academic_year, semester_number;

-- Ghép môn chính và thực hành vào hai đợt. Lớp học lại/học bù cũng có cặp môn để giữ đúng số môn mỗi đợt.
CREATE TEMP TABLE demo_class_openings ON COMMIT DROP AS
WITH academic_paths AS (
    SELECT administrative_class.id AS administrative_class_id, curriculum_subject.subject_id,
           cohort.start_year + (curriculum_subject.recommend_semester - 1) / 2 AS academic_year,
           1 + ((curriculum_subject.recommend_semester - 1) % 2) AS semester_number
    FROM administrative_classes administrative_class JOIN cohorts cohort ON cohort.id = administrative_class.cohort_id
    JOIN curriculums curriculum ON curriculum.major_id = administrative_class.major_id
        AND curriculum.cohort_id = cohort.id AND curriculum.training_type = administrative_class.training_type
    JOIN curriculum_subjects curriculum_subject ON curriculum_subject.curriculum_id = curriculum.id
    UNION
    SELECT administrative_class.id, subject.id, cohort.start_year + 1,
           CASE WHEN subject.subject_name IN ('Tiếng Anh chuyên ngành', 'Thực hành tiếng anh chuyên ngành')
                THEN 2 ELSE 1 END
    FROM administrative_classes administrative_class JOIN cohorts cohort ON cohort.id = administrative_class.cohort_id
    CROSS JOIN subjects subject
    WHERE subject.subject_name IN (
        'Tiếng Anh cơ bản', 'Thực hành tiếng anh cơ bản',
        'Kỹ năng học tập đại học', 'Thực hành kỹ năng học tập đại học',
        'Tiếng Anh chuyên ngành', 'Thực hành tiếng anh chuyên ngành'
    )
), semester_openings AS (
    SELECT academic_paths.*, semester.id AS semester_id, subject.subject_code,
           CASE WHEN starts_with(subject.subject_name, 'Thực hành ') THEN 2 ELSE 1 END AS phase
    FROM academic_paths JOIN subjects subject ON subject.id = academic_paths.subject_id
    JOIN semesters semester ON semester.semester_code = 'HK' || academic_paths.semester_number || '_'
        || academic_paths.academic_year || '_' || (academic_paths.academic_year + 1)
), numbered_openings AS (
    SELECT semester_openings.*,
           row_number() OVER (PARTITION BY semester_id, subject_id ORDER BY administrative_class_id)::INTEGER AS class_sequence,
           row_number() OVER (PARTITION BY semester_id, administrative_class_id, phase ORDER BY subject_code)::INTEGER
               - 1 AS pattern_order
    FROM semester_openings
)
SELECT numbered_openings.*, 'MC' || semester_id || subject_code
       || CASE WHEN class_sequence >= 1000 THEN '-' ELSE '' END
       || lpad(class_sequence::TEXT, greatest(3, length(class_sequence::TEXT)), '0')
       AS module_class_code, ((pattern_order + administrative_class_id) % 8)::INTEGER AS pattern_number
FROM numbered_openings;

CREATE UNIQUE INDEX ON demo_class_openings (administrative_class_id, subject_id, academic_year, semester_number);
CREATE UNIQUE INDEX ON demo_class_openings (module_class_code);
ANALYZE demo_class_openings;

CREATE TEMP TABLE demo_subject_phases ON COMMIT DROP AS
SELECT DISTINCT semester_id, subject_id, phase FROM demo_class_openings;

-- Mỗi đợt dùng tối đa tám mẫu ca theo hai nhóm ngày. Hàng phòng và giảng viên được cấp riêng
-- cho các lớp trùng mẫu ca; khác mẫu ca thì có thể dùng lại cùng tài nguyên.
CREATE TEMP TABLE demo_schedule_requirements ON COMMIT DROP AS
WITH subject_faculties AS (
    -- Seed tài khoản đã phân công mỗi học phần cho đúng một khoa theo danh mục mẫu.
    SELECT qualification.subject_id, min(faculty.faculty_code) AS faculty_code
    FROM lecturer_teaching_subjects qualification
    JOIN lecturers lecturer ON lecturer.id = qualification.lecturer_id
    JOIN faculties faculty ON faculty.id = lecturer.faculty_id
    WHERE NOT qualification.is_deleted
    GROUP BY qualification.subject_id
), resource_requirements AS (
    SELECT opening.*, subject.total_teaching_periods, 3 AS sessions_per_week,
           subject_faculty.faculty_code
    FROM demo_class_openings opening JOIN subjects subject ON subject.id = opening.subject_id
    LEFT JOIN subject_faculties subject_faculty ON subject_faculty.subject_id = opening.subject_id
)
SELECT resource_requirements.*,
       row_number() OVER (PARTITION BY semester_id, phase, pattern_number ORDER BY module_class_code)::INTEGER AS room_position,
       row_number() OVER (PARTITION BY semester_id, phase, pattern_number, faculty_code ORDER BY module_class_code)::INTEGER AS lecturer_position
FROM resource_requirements;

DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM demo_class_openings WHERE pattern_order >= 8)
       OR EXISTS (SELECT 1 FROM demo_subject_phases GROUP BY semester_id
                  HAVING count(*) FILTER (WHERE phase = 1) <> count(*) FILTER (WHERE phase = 2))
    THEN RAISE EXCEPTION 'Lịch sử mẫu phải chia đều tập môn theo đợt và có đủ mẫu ca mỗi lớp hành chính'; END IF;
END $$;

CREATE TEMP TABLE demo_room_choices ON COMMIT DROP AS
SELECT id AS room_id, row_number() OVER (ORDER BY room_code)::INTEGER AS room_position
FROM rooms WHERE status = 'ACTIVE' AND NOT is_deleted AND capacity >= 50;
CREATE TEMP TABLE demo_lecturer_choices ON COMMIT DROP AS
SELECT lecturer.id AS lecturer_id, faculty.faculty_code,
       row_number() OVER (PARTITION BY faculty.id ORDER BY lecturer.lecturer_code)::INTEGER AS lecturer_position,
       count(*) OVER (PARTITION BY faculty.id)::INTEGER AS eligible_lecturer_count
FROM lecturers lecturer JOIN faculties faculty ON faculty.id = lecturer.faculty_id
WHERE lecturer.status = 'ACTIVE' AND NOT lecturer.is_deleted;

-- Dừng khi thiếu tài nguyên thay vì bỏ lớp hoặc gán trùng phòng/giảng viên.
DO $$ BEGIN
    IF EXISTS (
        SELECT 1 FROM demo_schedule_requirements requirement
        LEFT JOIN demo_room_choices room_choice USING (room_position)
        LEFT JOIN demo_lecturer_choices lecturer_choice USING (faculty_code, lecturer_position)
        WHERE room_choice.room_id IS NULL OR lecturer_choice.lecturer_id IS NULL
    ) THEN RAISE EXCEPTION 'Bộ seed thiếu phòng hoặc giảng viên cho các mẫu lịch độc lập'; END IF;
END $$;

CREATE TEMP TABLE demo_semester_phases ON COMMIT DROP AS
WITH phase_lengths AS (
    SELECT requirement.semester_id,
           (semester.start_date + ((8 - extract(isodow FROM semester.start_date)::INTEGER) % 7)) AS phase_one_start,
           max(((requirement.total_teaching_periods + 2) / 3 + requirement.sessions_per_week - 1)
               / requirement.sessions_per_week) FILTER (WHERE requirement.phase = 1) AS phase_one_weeks
    FROM demo_schedule_requirements requirement JOIN semesters semester ON semester.id = requirement.semester_id
    GROUP BY requirement.semester_id, semester.start_date
)
SELECT semester_id, phase_one_start, phase_one_start + phase_one_weeks * 7 - 1 AS phase_one_end,
       phase_one_start + (phase_one_weeks + 2) * 7 AS phase_two_start
FROM phase_lengths;

CREATE TEMP TABLE demo_session_placements ON COMMIT DROP AS
SELECT requirement.module_class_code, requirement.administrative_class_id, requirement.semester_id,
       requirement.subject_id, requirement.class_sequence, requirement.phase, session_index,
       room_choice.room_id, lecturer_choice.lecturer_id,
       (CASE WHEN requirement.phase = 1 THEN semester_phase.phase_one_start ELSE semester_phase.phase_two_start END
        + (session_index / requirement.sessions_per_week) * 7
        + (session_index % requirement.sessions_per_week) * 2
        + (requirement.pattern_number / 4)) AS teaching_date,
       (requirement.pattern_number % 4) + 1 AS shift
FROM demo_schedule_requirements requirement
JOIN demo_room_choices room_choice USING (room_position)
-- Xoay vị trí theo mẫu ca để san tải, tránh giao mọi mẫu trong tuần cho cùng giảng viên đầu danh sách.
JOIN demo_lecturer_choices lecturer_choice ON lecturer_choice.faculty_code = requirement.faculty_code
    AND lecturer_choice.lecturer_position = 1 + ((requirement.lecturer_position - 1 + requirement.pattern_number * 3)
        % lecturer_choice.eligible_lecturer_count)
JOIN demo_semester_phases semester_phase ON semester_phase.semester_id = requirement.semester_id
CROSS JOIN LATERAL generate_series(0, (requirement.total_teaching_periods + 2) / 3 - 1) AS session_index;

CREATE INDEX ON demo_session_placements (semester_id);
CREATE INDEX ON demo_session_placements (module_class_code);
ANALYZE demo_session_placements;

INSERT INTO module_classes (module_class_code, semester_id, subject_id, lecturer_id, class_sequence,
                           max_capacity, current_size, status, created_at, updated_at, created_by, updated_by)
SELECT placement.module_class_code, placement.semester_id, placement.subject_id, placement.lecturer_id,
       placement.class_sequence, 50, 0,
       'COMPLETED',
       semester.registration_start - INTERVAL '7 days',
       max(placement.teaching_date)::TIMESTAMP + INTERVAL '1 day', 'demo-seed', 'demo-seed'
FROM demo_session_placements placement JOIN semesters semester ON semester.id = placement.semester_id
GROUP BY placement.module_class_code, placement.semester_id, placement.subject_id, placement.lecturer_id,
         placement.class_sequence, placement.administrative_class_id, semester.start_date, semester.registration_start
ORDER BY placement.semester_id, placement.subject_id, placement.class_sequence;

INSERT INTO class_schedules (module_class_id, room_id, day_of_week, lesson_order_start, lesson_order_end,
                            start_date, end_date, created_at, updated_at, created_by, updated_by)
SELECT module_class.id, placement.room_id, extract(isodow FROM placement.teaching_date)::INTEGER + 1,
       (placement.shift - 1) * 3 + 1, placement.shift * 3, placement.teaching_date, placement.teaching_date,
       semester.registration_start - INTERVAL '2 days' + INTERVAL '2 hours',
       semester.registration_start - INTERVAL '2 days' + INTERVAL '2 hours',
       'demo-seed', 'demo-seed'
FROM demo_session_placements placement JOIN module_classes module_class ON module_class.module_class_code = placement.module_class_code
JOIN semesters semester ON semester.id = module_class.semester_id
ORDER BY module_class.id, placement.session_index;

-- Lưu bản chụp APPLIED đúng cấu trúc codec để lịch chính thức đọc được hai đợt.
-- Không tạo worker đang chạy, không seed phương án FEASIBLE có fingerprint không thể áp dụng.
WITH lecturer_session_counts AS (
    SELECT semester_id, lecturer_id, count(*) AS session_count
    FROM demo_session_placements GROUP BY semester_id, lecturer_id
), lecturer_load_penalties AS (
    SELECT semester_id, trunc(sum(session_count * session_count)::NUMERIC / sum(session_count))::BIGINT AS workload_penalty
    FROM lecturer_session_counts GROUP BY semester_id
), lecturer_shifts AS (
    SELECT DISTINCT semester_id, lecturer_id, teaching_date, shift FROM demo_session_placements
), lecturer_shift_gaps AS (
    SELECT semester_id, shift,
           lag(shift) OVER (PARTITION BY semester_id, lecturer_id, teaching_date ORDER BY shift) AS previous_shift
    FROM lecturer_shifts
), lecturer_gap_penalties AS (
    SELECT semester_id, sum(greatest(shift - previous_shift - 1, 0))::BIGINT AS shift_gap_penalty
    FROM lecturer_shift_gaps GROUP BY semester_id
), plan_snapshots AS (
    SELECT semester.id AS semester_id, semester.registration_start,
           semester_phase.phase_one_start, semester_phase.phase_one_end, semester_phase.phase_two_start,
           jsonb_build_object(
               'semesterId', semester.id, 'startDate', semester.start_date, 'endDate', semester.end_date,
               'registrationStart', semester.registration_start, 'registrationEnd', semester.registration_end,
               'classes', (SELECT jsonb_agg(jsonb_build_object(
                   'moduleClassId', module_class.id, 'moduleClassCode', module_class.module_class_code,
                   'subjectId', subject.id, 'subjectCode', subject.subject_code,
                   'totalTeachingPeriods', subject.total_teaching_periods, 'maxCapacity', module_class.max_capacity,
                   'currentSize', 0, 'status', 'UNSCHEDULED', 'lecturerId', NULL) ORDER BY module_class.id)
                   FROM module_classes module_class JOIN subjects subject ON subject.id = module_class.subject_id
                   WHERE module_class.semester_id = semester.id),
               'lecturers', (SELECT jsonb_agg(jsonb_build_object('lecturerId', lecturer.id, 'fullName', lecturer.full_name,
                   'teachingSubjectIds', (SELECT jsonb_agg(teaching_subject.subject_id ORDER BY teaching_subject.subject_id)
                       FROM lecturer_teaching_subjects teaching_subject WHERE teaching_subject.lecturer_id = lecturer.id)) ORDER BY lecturer.id)
                   FROM lecturers lecturer WHERE lecturer.status = 'ACTIVE' AND NOT lecturer.is_deleted
                       AND lecturer.created_at <= semester.registration_start::TIMESTAMP),
               'rooms', (SELECT jsonb_agg(jsonb_build_object('roomId', room.id, 'roomCode', room.room_code, 'capacity', room.capacity) ORDER BY room.id)
                   FROM rooms room WHERE room.status = 'ACTIVE' AND NOT room.is_deleted),
               'existingSessions', '[]'::JSONB, 'replacedSessions', '[]'::JSONB,
               'pinnedModuleClassIds', '[]'::JSONB, 'previousAllocation', NULL) AS problem,
           jsonb_build_object('phaseOneStart', semester_phase.phase_one_start, 'phaseOneEnd', semester_phase.phase_one_end,
               'phaseTwoStart', semester_phase.phase_two_start,
               'subjects', (SELECT jsonb_agg(jsonb_build_object('subjectId', phases.subject_id, 'phase', phases.phase) ORDER BY phases.subject_id)
                   FROM demo_subject_phases phases WHERE phases.semester_id = semester.id),
               'sessions', (SELECT jsonb_agg(jsonb_build_object('moduleClassId', module_class.id, 'sessionIndex', placement.session_index,
                   'lecturerId', placement.lecturer_id, 'roomId', placement.room_id, 'date', placement.teaching_date, 'shift', placement.shift)
                   ORDER BY module_class.id, placement.session_index)
                   FROM demo_session_placements placement JOIN module_classes module_class ON module_class.module_class_code = placement.module_class_code
                   WHERE placement.semester_id = semester.id)) AS allocation
    FROM semesters semester JOIN demo_semester_phases semester_phase ON semester_phase.semester_id = semester.id
)
INSERT INTO timetable_plans (semester_id, revision, state, input_fingerprint, problem_json, allocation_json,
                            diagnostics_json, hard_penalty, soft_penalty, expires_at, applied_at,
                            created_at, updated_at, created_by, updated_by)
SELECT semester_id, 1, 'APPLIED', encode(sha256(convert_to(problem::TEXT, 'UTF8')), 'hex'), problem::TEXT, allocation::TEXT,
       '[]', 0, workload_penalty + shift_gap_penalty, registration_start - INTERVAL '1 day' + INTERVAL '9 hours',
       registration_start - INTERVAL '2 days' + INTERVAL '9 hours',
       registration_start - INTERVAL '3 days' + INTERVAL '2 hours',
       registration_start - INTERVAL '2 days' + INTERVAL '2 hours', 'demo-seed', 'demo-seed'
FROM plan_snapshots JOIN lecturer_load_penalties USING (semester_id) JOIN lecturer_gap_penalties USING (semester_id);

-- Giữ một mã lớp đã hủy để thử tìm kiếm/lịch sử và việc không tái sử dụng STT.
INSERT INTO module_classes (module_class_code, semester_id, subject_id, class_sequence, max_capacity, current_size,
                           status, created_at, updated_at, created_by, updated_by)
SELECT 'MC' || semester.id || subject.subject_code || '001', semester.id, subject.id, 1, 50, 0,
       'CANCELLED', semester.registration_start - INTERVAL '7 days' + INTERVAL '2 hours',
       semester.registration_start - INTERVAL '6 days' + INTERVAL '2 hours', 'demo-seed', 'demo-seed'
FROM semesters semester CROSS JOIN subjects subject
WHERE semester.semester_code = 'HK2_2025_2026' AND subject.subject_name = 'Chuyên đề kỹ năng';

DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM class_schedules schedule JOIN module_classes module_class ON module_class.id = schedule.module_class_id
               JOIN semesters semester ON semester.id = module_class.semester_id
               WHERE schedule.start_date < semester.start_date OR schedule.end_date > semester.end_date)
    THEN RAISE EXCEPTION 'Bộ seed có buổi học ngoài khoảng ngày của kỳ'; END IF;
    IF EXISTS (SELECT 1 FROM class_schedules GROUP BY room_id, start_date, lesson_order_start HAVING count(*) > 1)
       OR EXISTS (SELECT 1 FROM class_schedules schedule JOIN module_classes module_class ON module_class.id = schedule.module_class_id
                  GROUP BY module_class.lecturer_id, schedule.start_date, schedule.lesson_order_start HAVING count(*) > 1)
    THEN RAISE EXCEPTION 'Bộ seed có lịch trùng phòng hoặc giảng viên'; END IF;
END $$;

-- Ngày dạy cuối được tổng hợp một lần để tính ngày công bố điểm và kiểm tra số ca.
CREATE TEMP TABLE demo_class_schedule_summaries ON COMMIT DROP AS
SELECT module_class_id, max(end_date) AS last_teaching_date, count(*) AS session_count
FROM class_schedules GROUP BY module_class_id;
CREATE UNIQUE INDEX ON demo_class_schedule_summaries (module_class_id);
ANALYZE demo_class_schedule_summaries;

-- Học lại, hủy và học bù chỉ tạo một lượt mới khi có lịch sử tương ứng; giữ nguyên bản ghi cũ.
CREATE TEMP TABLE demo_learning_attempts ON COMMIT DROP AS
WITH student_curriculums AS (
    SELECT student.id AS student_id, student.student_code, right(student.student_code, 2)::INTEGER AS student_sequence,
           administrative_class.id AS administrative_class_id, cohort.start_year, curriculum.id AS curriculum_id
    FROM students student
    JOIN administrative_classes administrative_class ON administrative_class.id = student.class_id
    JOIN cohorts cohort ON cohort.id = administrative_class.cohort_id
    JOIN curriculums curriculum ON curriculum.major_id = administrative_class.major_id
        AND curriculum.cohort_id = cohort.id AND curriculum.training_type = administrative_class.training_type
    WHERE NOT student.is_deleted
), planned_attempts AS (
    SELECT student_curriculum.*, curriculum_subject.subject_id,
           start_year + (curriculum_subject.recommend_semester - 1) / 2 AS academic_year,
           1 + ((curriculum_subject.recommend_semester - 1) % 2) AS semester_number,
           FALSE AS is_retake
    FROM student_curriculums student_curriculum
    JOIN curriculum_subjects curriculum_subject USING (curriculum_id)
    UNION ALL
    SELECT student_curriculum.*, subject.id, start_year + 1,
           CASE WHEN subject.subject_name = 'Tiếng Anh chuyên ngành' THEN 2 ELSE 1 END, TRUE
    FROM student_curriculums student_curriculum CROSS JOIN subjects subject
    WHERE (subject.subject_name = 'Tiếng Anh cơ bản' AND (student_sequence % 13 = 0 OR student_code = 'CT080101'))
       OR (subject.subject_name = 'Kỹ năng học tập đại học' AND (student_sequence % 17 = 0 OR student_code = 'CT080101'))
       OR (subject.subject_name = 'Tiếng Anh chuyên ngành' AND student_sequence % 29 = 0)
), matched_attempts AS (
    SELECT attempt.*, module_class.id AS module_class_id, module_class.module_class_code, semester.id AS semester_id,
           semester.start_date, semester.registration_start, subject.subject_code, subject.subject_name,
           subject.credits AS snapshot_credits, schedule_summary.last_teaching_date
    FROM planned_attempts attempt JOIN subjects subject ON subject.id = attempt.subject_id
    JOIN demo_class_openings opening ON opening.administrative_class_id = attempt.administrative_class_id
        AND opening.subject_id = attempt.subject_id AND opening.academic_year = attempt.academic_year
        AND opening.semester_number = attempt.semester_number
    JOIN module_classes module_class ON module_class.module_class_code = opening.module_class_code
    JOIN semesters semester ON semester.id = module_class.semester_id
    JOIN demo_class_schedule_summaries schedule_summary ON schedule_summary.module_class_id = module_class.id
    WHERE NOT (subject.subject_name = 'Tiếng Anh chuyên ngành' AND NOT attempt.is_retake AND attempt.student_sequence % 29 = 0)
), attempt_outcomes AS (
    SELECT matched_attempts.*,
           subject_name = 'Kỹ năng học tập đại học' AND NOT is_retake
               AND (student_sequence % 17 = 0 OR student_code = 'CT080101') AS is_dropped,
           subject_name = 'Tiếng Anh cơ bản' AND NOT is_retake
               AND (student_sequence % 13 = 0 OR student_code = 'CT080101') AS is_failed,
           NOT (academic_year = 2025 AND semester_number = 2 AND subject_name = 'Toán rời rạc'
                AND student_sequence % 11 = 0) AS has_published_grade
    FROM matched_attempts
)
SELECT attempt_outcomes.*,
       CASE WHEN is_failed THEN 3.0 WHEN student_sequence % 31 = 0 THEN 0.0
            ELSE 6 + ((student_id + subject_id) % 36)::NUMERIC / 10 END AS component_score_1,
       CASE WHEN is_failed THEN 2.0 WHEN NOT has_published_grade THEN NULL
            ELSE 6 + ((student_id * 3 + subject_id) % 41)::NUMERIC / 10 END AS component_score_2,
       CASE WHEN NOT has_published_grade OR is_dropped THEN NULL WHEN is_failed THEN 2.0
            ELSE 5.5 + ((student_id * 7 + subject_id) % 46)::NUMERIC / 10 END AS final_exam_score
FROM attempt_outcomes;

WITH process_scores AS (
    SELECT attempt.*, CASE WHEN component_score_1 IS NOT NULL AND component_score_2 IS NOT NULL AND NOT is_dropped
                           THEN round(0.3 * component_score_1 + 0.7 * component_score_2, 1) END AS process_score
    FROM demo_learning_attempts attempt
), course_scores AS (
    SELECT process_scores.*, CASE WHEN final_exam_score IS NOT NULL
                                 THEN round(0.3 * process_score + 0.7 * final_exam_score, 1) END AS course_score
    FROM process_scores
)
INSERT INTO enrollments (student_id, module_class_id, subject_id, semester_id, subject_code, subject_name,
                         module_class_code, academic_year_start, semester_number, credits, registered_at, dropped_at,
                         status, component_score_1, component_score_2, process_score, final_exam_score,
                         course_score_grade_10, course_score_grade_letter, course_score_grade_4,
                         grade_published_at, grade_lock_at, note, created_at, updated_at, created_by, updated_by)
SELECT attempt.student_id, attempt.module_class_id, attempt.subject_id, attempt.semester_id,
       attempt.subject_code, attempt.subject_name, attempt.module_class_code,
       attempt.academic_year, attempt.semester_number, attempt.snapshot_credits,
       attempt.registration_start + INTERVAL '1 day 9 hours',
       CASE WHEN attempt.is_dropped THEN attempt.registration_start + INTERVAL '2 days 10 hours' END,
       CASE WHEN attempt.is_dropped THEN 'DROPPED' WHEN attempt.course_score < 4 THEN 'FAILED'
            WHEN attempt.course_score IS NOT NULL THEN 'COMPLETED' ELSE 'REGISTERED' END,
       CASE WHEN attempt.is_dropped THEN NULL ELSE attempt.component_score_1 END,
       CASE WHEN attempt.is_dropped THEN NULL ELSE attempt.component_score_2 END,
       attempt.process_score, attempt.final_exam_score, attempt.course_score, grade_band.letter, grade_band.grade_point,
       CASE WHEN attempt.course_score IS NOT NULL THEN attempt.last_teaching_date + INTERVAL '3 days 9 hours' END,
       CASE WHEN attempt.course_score IS NOT NULL THEN attempt.last_teaching_date + INTERVAL '17 days 9 hours' END,
       CASE WHEN attempt.is_dropped THEN 'Hủy trong thời gian đăng ký; giữ lịch sử để đăng ký lại.'
            WHEN attempt.is_retake THEN 'Lượt học lại/học bù; kết quả lượt trước được giữ nguyên.'
            WHEN attempt.academic_year = 2025 AND attempt.semester_number = 2
                AND attempt.subject_name = 'Toán rời rạc' AND attempt.student_sequence % 11 = 0
                THEN 'Chờ hoàn tất điểm và thi bổ sung.'
            WHEN attempt.component_score_1 = 0 THEN 'Điểm TP1 bằng 0 đã được nhập, không phải ô trống.'
            WHEN attempt.component_score_2 IS NULL THEN 'Chờ nhập TP2.'
            ELSE '' END,
       attempt.registration_start + INTERVAL '1 day 2 hours',
       CASE WHEN attempt.course_score IS NOT NULL THEN attempt.last_teaching_date + INTERVAL '3 days 2 hours'
            WHEN attempt.is_dropped THEN attempt.registration_start + INTERVAL '2 days 3 hours'
            ELSE attempt.start_date::TIMESTAMP + INTERVAL '21 days' END,
       'demo-seed', 'demo-seed'
FROM course_scores attempt
LEFT JOIN LATERAL (
    SELECT letter, grade_point FROM (VALUES
        (0.0, 'F', 0.0), (4.0, 'D', 1.0), (4.8, 'D+', 1.5), (5.5, 'C', 2.0),
        (6.3, 'C+', 2.5), (7.0, 'B', 3.0), (7.8, 'B+', 3.5), (8.5, 'A', 3.8), (9.0, 'A+', 4.0)
    ) AS demo_grade_scale(minimum_score, letter, grade_point)
    WHERE minimum_score <= attempt.course_score ORDER BY minimum_score DESC LIMIT 1
) grade_band ON TRUE
ORDER BY attempt.student_id, attempt.academic_year, attempt.semester_number, attempt.subject_code;

-- Tập gọn phục vụ cả sĩ số và đối chiếu lịch; giữ mọi lượt còn hiệu lực, kể cả kết quả đã công bố.
CREATE TEMP TABLE demo_active_class_enrollments ON COMMIT DROP AS
SELECT module_class_id, student_id FROM enrollments WHERE status <> 'DROPPED' AND NOT is_deleted;
CREATE UNIQUE INDEX ON demo_active_class_enrollments (module_class_id, student_id);
ANALYZE demo_active_class_enrollments;

-- Lớp mới đều có sĩ số 0; chỉ cập nhật những lớp có người học và tổng hợp một lần cho mỗi lớp.
UPDATE module_classes module_class SET current_size = class_sizes.active_student_count
FROM (
    SELECT module_class_id, count(*)::INTEGER AS active_student_count
    FROM demo_active_class_enrollments GROUP BY module_class_id
) class_sizes WHERE class_sizes.module_class_id = module_class.id;

-- Buổi seed luôn là ngày thực tế và một ca cố định. Gom cặp lớp giao ca trước khi đối chiếu sinh viên chung;
-- tránh nhân từng lượt học với mọi buổi rồi GROUP BY một tập trung gian lớn.
-- Buổi trùng trong cùng một lớp đã bị chặn bởi kiểm tra phòng/giảng viên ở phía trên.
CREATE TEMP TABLE demo_overlapping_module_classes ON COMMIT DROP AS
SELECT DISTINCT first_schedule.module_class_id AS first_module_class_id,
                second_schedule.module_class_id AS second_module_class_id
FROM class_schedules first_schedule JOIN class_schedules second_schedule
    ON first_schedule.module_class_id < second_schedule.module_class_id
    AND first_schedule.start_date = second_schedule.start_date
    AND first_schedule.lesson_order_start = second_schedule.lesson_order_start
WHERE NOT first_schedule.is_deleted AND NOT second_schedule.is_deleted;
CREATE UNIQUE INDEX ON demo_overlapping_module_classes (first_module_class_id, second_module_class_id);
ANALYZE demo_overlapping_module_classes;

-- Ngày đạt đầu tiên đủ để kiểm tra tiên quyết tại thời điểm đăng ký; không tính lại theo từng lượt học.
CREATE TEMP TABLE demo_subject_pass_dates ON COMMIT DROP AS
SELECT student_id, subject_id, min(grade_published_at) AS first_passed_at
FROM enrollments WHERE status = 'COMPLETED' GROUP BY student_id, subject_id;
CREATE UNIQUE INDEX ON demo_subject_pass_dates (student_id, subject_id);
ANALYZE demo_subject_pass_dates;

DO $$ BEGIN
    IF (SELECT count(*) FROM semesters) <> 4
       OR EXISTS (SELECT 1 FROM enrollments WHERE academic_year_start NOT BETWEEN 2024 AND 2025)
       OR NOT EXISTS (SELECT 1 FROM enrollments WHERE status = 'FAILED')
       OR NOT EXISTS (SELECT 1 FROM enrollments WHERE status = 'DROPPED')
    THEN RAISE EXCEPTION 'Lịch sử phải có đủ bốn kỳ chính và có lượt rớt, hủy để kiểm thử'; END IF;
    IF EXISTS (SELECT 1 FROM enrollments enrollment JOIN students student ON student.id = enrollment.student_id
               WHERE enrollment.registered_at < student.created_at + INTERVAL '7 hours')
    THEN RAISE EXCEPTION 'Lượt đăng ký không được có trước hồ sơ sinh viên'; END IF;
    IF EXISTS (
        SELECT 1 FROM demo_overlapping_module_classes overlapping_classes
        JOIN demo_active_class_enrollments first_enrollment
            ON first_enrollment.module_class_id = overlapping_classes.first_module_class_id
        JOIN demo_active_class_enrollments second_enrollment
            ON second_enrollment.module_class_id = overlapping_classes.second_module_class_id
            AND second_enrollment.student_id = first_enrollment.student_id
    ) THEN RAISE EXCEPTION 'Bộ seed có thời khóa biểu sinh viên trùng ca'; END IF;
    IF EXISTS (
        SELECT 1 FROM enrollments enrollment JOIN subject_prerequisites prerequisite ON prerequisite.subject_id = enrollment.subject_id
        LEFT JOIN demo_subject_pass_dates prerequisite_pass
            ON prerequisite_pass.student_id = enrollment.student_id
            AND prerequisite_pass.subject_id = prerequisite.prerequisite_subject_id
        WHERE NOT prerequisite.is_deleted
            AND (prerequisite_pass.first_passed_at IS NULL OR prerequisite_pass.first_passed_at >= enrollment.registered_at)
    ) THEN RAISE EXCEPTION 'Bộ seed có lượt học chưa đạt tiên quyết trước khi đăng ký'; END IF;
    IF EXISTS (SELECT 1 FROM module_classes module_class JOIN subjects subject ON subject.id = module_class.subject_id
               LEFT JOIN demo_class_schedule_summaries schedule_summary ON schedule_summary.module_class_id = module_class.id
               WHERE module_class.status IN ('OPEN','SCHEDULED','CLOSED','COMPLETED')
                 AND coalesce(schedule_summary.session_count, 0) <> (subject.total_teaching_periods + 2) / 3)
    THEN RAISE EXCEPTION 'Bộ seed có lớp đã xếp nhưng thiếu hoặc thừa số ca'; END IF;
END $$;
