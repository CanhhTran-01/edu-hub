-- Học kỳ bao trùm ngày nạp theo giờ Việt Nam, dùng cùng base và history.
WITH seed_date AS (SELECT (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Ho_Chi_Minh')::DATE AS today)
INSERT INTO semesters (semester_code, semester_name, start_date, end_date, registration_start, registration_end,
                       created_at, updated_at, created_by, updated_by)
SELECT 'HK1_2026_2027', 'Học kì 1 năm học 2026-2027', today - 70, today + 55,
       today - 84, today - 76, (today - 85)::TIMESTAMP, (today - 85)::TIMESTAMP, 'demo-seed', 'demo-seed'
FROM seed_date;

CREATE TEMP TABLE advisor_course_fixtures ON COMMIT DROP AS
SELECT subject.id AS subject_id, subject.subject_code, subject.subject_name, subject.credits,
       subject.total_teaching_periods, fixture.first_period, fixture.is_grade_published, lecturer_choice.lecturer_id
FROM (VALUES
    ('Mạng máy tính', 1, TRUE),
    ('Cấu trúc dữ liệu và giải thuật', 1, FALSE),
    ('Cơ sở dữ liệu', 4, FALSE),
    ('Tiếng Anh cơ bản', 7, FALSE)
) AS fixture(subject_name, first_period, is_grade_published)
JOIN subjects subject USING (subject_name)
JOIN LATERAL (
    SELECT lecturer.id AS lecturer_id
    FROM lecturer_teaching_subjects qualification JOIN lecturers lecturer ON lecturer.id = qualification.lecturer_id
    WHERE qualification.subject_id = subject.id AND NOT qualification.is_deleted
      AND lecturer.status = 'ACTIVE' AND NOT lecturer.is_deleted
    ORDER BY lecturer.id
    LIMIT 1
) lecturer_choice ON TRUE
WHERE subject.status = 'ACTIVE' AND NOT subject.is_deleted;

DO $$ BEGIN
    IF (SELECT count(*) FROM advisor_course_fixtures) <> 4
       OR (SELECT count(*) FROM students student JOIN users account ON account.id = student.user_id
           JOIN roles role ON role.id = account.role_id
           WHERE student.student_code IN ('CT090113', 'CT100101') AND NOT student.is_deleted
             AND account.status = 'ACTIVE' AND NOT account.is_first_login AND NOT account.is_deleted
             AND role.role_name = 'STUDENT') <> 2
    THEN RAISE EXCEPTION 'Kịch bản AI cần seed base với bốn học phần và hai tài khoản sinh viên hoạt động'; END IF;

    IF NOT EXISTS (
        SELECT 1 FROM enrollments enrollment
        JOIN students student ON student.id = enrollment.student_id
        JOIN advisor_course_fixtures course ON course.subject_id = enrollment.subject_id
        WHERE student.student_code = 'CT090113' AND course.subject_name = 'Tiếng Anh cơ bản'
          AND enrollment.status = 'FAILED' AND enrollment.grade_published_at IS NOT NULL
          AND NOT enrollment.is_deleted
    ) THEN RAISE EXCEPTION 'Kịch bản AI cần seed history có lượt rớt Tiếng Anh cơ bản của CT090113'; END IF;
END $$;

-- GPA kỳ và GPA tốt nghiệp độc lập. Tài khoản đối chiếu có hồ sơ và đăng nhập được khi dữ liệu kỳ còn trống.
UPDATE students
SET semester_target_gpa = CASE WHEN student_code = 'CT090113' THEN 3.20 END,
    target_gpa = CASE WHEN student_code = 'CT090113' THEN 3.30 END
WHERE student_code IN ('CT090113', 'CT100101');

INSERT INTO module_classes (module_class_code, semester_id, subject_id, lecturer_id, class_sequence,
                           max_capacity, current_size, status, created_at, updated_at, created_by, updated_by)
SELECT 'MC' || semester.id || course.subject_code || '001', semester.id, course.subject_id, course.lecturer_id,
       1, 40, 1, CASE WHEN course.is_grade_published THEN 'COMPLETED' ELSE 'CLOSED' END,
       semester.registration_start - INTERVAL '3 days', CURRENT_TIMESTAMP AT TIME ZONE 'UTC', 'demo-seed', 'demo-seed'
FROM advisor_course_fixtures course
JOIN semesters semester ON semester.semester_code = 'HK1_2026_2027'
ORDER BY course.subject_id;

-- Mạng máy tính kết thúc trước ngày công bố điểm. Ba môn còn lại học cùng các ngày ở ba ca khác nhau.
WITH course_windows AS (
    SELECT module_class.id AS module_class_id, semester.registration_start, course.first_period,
           course.total_teaching_periods,
           semester.start_date + CASE WHEN course.is_grade_published THEN 28 ELSE 70 END AS first_teaching_week
    FROM advisor_course_fixtures course
    JOIN semesters semester ON semester.semester_code = 'HK1_2026_2027'
    JOIN module_classes module_class ON module_class.semester_id = semester.id AND module_class.subject_id = course.subject_id
), meetings AS (
    SELECT course_window.*, session_index,
           first_teaching_week + ((8 - extract(isodow FROM first_teaching_week)::INTEGER) % 7)
               + (session_index / 3) * 7 + (session_index % 3) * 2 AS teaching_date
    FROM course_windows course_window
    CROSS JOIN LATERAL generate_series(0, (course_window.total_teaching_periods + 2) / 3 - 1) AS session_index
)
INSERT INTO class_schedules (module_class_id, room_id, day_of_week, lesson_order_start, lesson_order_end,
                             start_date, end_date, created_at, updated_at, created_by, updated_by)
SELECT meeting.module_class_id, room.id, extract(isodow FROM meeting.teaching_date)::INTEGER + 1,
       meeting.first_period, meeting.first_period + least(3, meeting.total_teaching_periods - 3 * meeting.session_index) - 1,
       meeting.teaching_date, meeting.teaching_date, meeting.registration_start - INTERVAL '1 day',
       meeting.registration_start - INTERVAL '1 day', 'demo-seed', 'demo-seed'
FROM meetings meeting
JOIN rooms room ON room.room_code = 'CS1-T1-102' AND room.status = 'ACTIVE' AND NOT room.is_deleted;

-- Chỉ một lượt đã công bố để kiểm tra What-If giữ điểm thật và yêu cầu giả định cho ba lượt còn lại.
INSERT INTO enrollments (student_id, module_class_id, subject_id, semester_id, subject_code, subject_name,
                         module_class_code, academic_year_start, semester_number, credits, registered_at, status,
                         component_score_1, component_score_2, process_score, final_exam_score, course_score_grade_10,
                         course_score_grade_letter, course_score_grade_4, grade_published_at, grade_lock_at,
                         created_at, updated_at, created_by, updated_by)
SELECT student.id, module_class.id, course.subject_id, semester.id, course.subject_code, course.subject_name,
       module_class.module_class_code, 2026, 1, course.credits, semester.registration_start + INTERVAL '1 day 9 hours',
       CASE WHEN course.is_grade_published THEN 'COMPLETED' ELSE 'REGISTERED' END,
       grade.score_10, grade.score_10, grade.score_10, grade.score_10, grade.score_10,
       CASE WHEN course.is_grade_published THEN 'B' END, CASE WHEN course.is_grade_published THEN 3.0 END,
       grade.published_at, grade.published_at + INTERVAL '14 days',
       semester.registration_start + INTERVAL '1 day 2 hours', CURRENT_TIMESTAMP AT TIME ZONE 'UTC', 'demo-seed', 'demo-seed'
FROM advisor_course_fixtures course
JOIN semesters semester ON semester.semester_code = 'HK1_2026_2027'
JOIN module_classes module_class ON module_class.semester_id = semester.id AND module_class.subject_id = course.subject_id
JOIN students student ON student.student_code = 'CT090113'
CROSS JOIN LATERAL (
    SELECT CASE WHEN course.is_grade_published THEN 7.5 END AS score_10,
           CASE WHEN course.is_grade_published THEN semester.start_date + 68 + TIME '09:00' END AS published_at
) grade;

DO $$ BEGIN
    IF EXISTS (
        SELECT 1 FROM module_classes module_class
        JOIN semesters semester ON semester.id = module_class.semester_id
        JOIN advisor_course_fixtures course ON course.subject_id = module_class.subject_id
        LEFT JOIN class_schedules schedule ON schedule.module_class_id = module_class.id
        WHERE semester.semester_code = 'HK1_2026_2027'
        GROUP BY module_class.id, course.total_teaching_periods, semester.start_date, semester.end_date
        HAVING coalesce(sum(schedule.lesson_order_end - schedule.lesson_order_start + 1), 0) <> course.total_teaching_periods
            OR min(schedule.start_date) < semester.start_date OR max(schedule.end_date) > semester.end_date
    ) THEN RAISE EXCEPTION 'Lịch các lớp mẫu AI phải đủ số tiết và nằm trong học kỳ'; END IF;
END $$;
