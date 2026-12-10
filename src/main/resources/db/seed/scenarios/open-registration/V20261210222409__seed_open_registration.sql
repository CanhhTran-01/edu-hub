-- Ngày dựng là đúng ngày mở đăng ký. Các buổi học sẽ bắt đầu sau khi đợt đăng ký kết thúc.
WITH seed_date AS (SELECT (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Ho_Chi_Minh')::DATE AS today)
INSERT INTO semesters (semester_code, semester_name, start_date, end_date, registration_start, registration_end,
                       created_at, updated_at, created_by, updated_by)
SELECT 'HK1_2026_2027', 'Học kì 1 năm học 2026-2027', today + 14, today + 153,
       today, today + 7, (today - 7)::TIMESTAMP, (today - 7)::TIMESTAMP, 'demo-seed', 'demo-seed'
FROM seed_date;

-- Nhập môn lập trình và Giải tích 1 lớp 001 chủ ý giao ca nhưng dùng phòng/giảng viên khác nhau.
-- Giải tích 1 lớp 002 dành cho ca đủ 28 tín chỉ. Chỉ một sinh viên giữ chỗ duy nhất của Kỹ năng học tập đại học.
CREATE TEMP TABLE registration_classes ON COMMIT DROP AS
WITH class_requirements AS (
    SELECT *
    FROM (VALUES
        ('Nhập môn lập trình', 1, 1, 0, 50, TRUE),
        ('Tiếng Anh cơ bản', 1, 1, 1, 50, TRUE),
        ('Kỹ năng học tập đại học', 1, 1, 2, 1, TRUE),
        ('Giải tích 1', 1, 1, 0, 50, FALSE),
        ('Giải tích 1', 2, 1, 3, 50, TRUE),
        ('Đại số tuyến tính', 1, 1, 4, 50, TRUE),
        ('Toán rời rạc', 1, 1, 5, 50, TRUE),
        ('Xác suất thống kê', 1, 1, 6, 50, TRUE),
        ('Tiếng Anh chuyên ngành', 1, 1, 7, 50, FALSE),
        ('Lập trình hướng đối tượng', 1, 1, 8, 50, FALSE),
        ('Nhập môn lập trình', 1, 2, 0, 50, TRUE),
        ('Tiếng Anh cơ bản', 1, 2, 1, 50, TRUE),
        ('Kỹ năng học tập đại học', 1, 2, 2, 50, TRUE),
        ('Giải tích 1', 1, 2, 3, 50, TRUE),
        ('Đại số tuyến tính', 1, 2, 4, 50, TRUE),
        ('Toán rời rạc', 1, 2, 5, 50, TRUE),
        ('Xác suất thống kê', 1, 2, 6, 50, TRUE),
        ('Tiếng Anh chuyên ngành', 1, 2, 7, 50, FALSE)
    ) AS requirements(subject_name, class_sequence, phase, weekly_pattern, max_capacity, is_selected_for_credit_limit)
), room_choices AS (
    SELECT id AS room_id, row_number() OVER (ORDER BY room_code) AS room_position
    FROM rooms WHERE status = 'ACTIVE' AND NOT is_deleted AND capacity >= 50
), numbered_classes AS (
    SELECT class_requirements.*,
           row_number() OVER (PARTITION BY phase, weekly_pattern ORDER BY subject_name, class_sequence) AS room_position
    FROM class_requirements
)
SELECT classes.*, subject.id AS subject_id, subject.subject_code, subject.total_teaching_periods, semester.id AS semester_id,
       semester.registration_start, room_choice.room_id, lecturer_choice.lecturer_id,
       'MC' || semester.id || subject.subject_code || lpad(class_sequence::TEXT, 3, '0') AS module_class_code
FROM numbered_classes classes
JOIN subjects subject ON subject.subject_name =
    CASE WHEN classes.phase = 2 THEN 'Thực hành ' || lower(classes.subject_name) ELSE classes.subject_name END
JOIN semesters semester ON semester.semester_code = 'HK1_2026_2027'
JOIN room_choices room_choice USING (room_position)
JOIN LATERAL (
    SELECT lecturer.id AS lecturer_id
    FROM lecturer_teaching_subjects qualification JOIN lecturers lecturer ON lecturer.id = qualification.lecturer_id
    WHERE qualification.subject_id = subject.id AND NOT qualification.is_deleted
      AND lecturer.status = 'ACTIVE' AND NOT lecturer.is_deleted
    ORDER BY lecturer.lecturer_code LIMIT 1
) lecturer_choice ON TRUE;

CREATE TEMP TABLE registration_phases ON COMMIT DROP AS
WITH phase_lengths AS (
    SELECT semester.id AS semester_id,
           semester.start_date + ((8 - extract(isodow FROM semester.start_date)::INTEGER) % 7) AS phase_one_start,
           max(((registration_class.total_teaching_periods + 2) / 3 + 1) / 2)
               FILTER (WHERE registration_class.phase = 1) AS phase_one_weeks
    FROM registration_classes registration_class JOIN semesters semester ON semester.id = registration_class.semester_id
    GROUP BY semester.id, semester.start_date
)
SELECT semester_id, phase_one_start, phase_one_start + phase_one_weeks * 7 - 1 AS phase_one_end,
       phase_one_start + (phase_one_weeks + 2) * 7 AS phase_two_start
FROM phase_lengths;

INSERT INTO module_classes (module_class_code, semester_id, subject_id, lecturer_id, class_sequence,
                           max_capacity, current_size, status, created_at, updated_at, created_by, updated_by)
SELECT module_class_code, semester_id, subject_id, lecturer_id, class_sequence, max_capacity,
       0, 'OPEN', registration_start - INTERVAL '4 days', registration_start - INTERVAL '1 day', 'demo-seed', 'demo-seed'
FROM registration_classes ORDER BY subject_code, class_sequence;

-- Mỗi mẫu ca học hai ngày cách nhau ba ngày. Quãng nghỉ giữa hai đợt tính theo tuần trọn vẹn.
CREATE TEMP TABLE registration_sessions ON COMMIT DROP AS
SELECT module_class.id AS module_class_id, registration_class.room_id, registration_class.lecturer_id,
       session_index, registration_class.weekly_pattern % 4 + 1 AS shift,
       (CASE WHEN registration_class.phase = 1 THEN phases.phase_one_start ELSE phases.phase_two_start END)
           + (session_index / 2) * 7 + registration_class.weekly_pattern / 4 + (session_index % 2) * 3 AS teaching_date
FROM registration_classes registration_class
JOIN module_classes module_class USING (module_class_code)
JOIN registration_phases phases ON phases.semester_id = registration_class.semester_id
CROSS JOIN LATERAL generate_series(0, (registration_class.total_teaching_periods + 2) / 3 - 1) AS session_index;

INSERT INTO class_schedules (module_class_id, room_id, day_of_week, lesson_order_start, lesson_order_end,
                             start_date, end_date, created_at, updated_at, created_by, updated_by)
SELECT session.module_class_id, room_id, extract(isodow FROM teaching_date)::INTEGER + 1, (shift - 1) * 3 + 1,
       shift * 3, teaching_date, teaching_date, module_class.updated_at, module_class.updated_at, 'demo-seed', 'demo-seed'
FROM registration_sessions session JOIN module_classes module_class ON module_class.id = session.module_class_id;

-- Bản đã áp dụng giúp màn lịch chính thức hiển thị hai đợt. Các lớp và ca trong JSON đều tham chiếu lịch vừa lưu.
WITH plan_snapshot AS (
    SELECT semester.id AS semester_id, semester.registration_start,
           jsonb_build_object('semesterId', semester.id, 'startDate', semester.start_date, 'endDate', semester.end_date,
               'registrationStart', semester.registration_start, 'registrationEnd', semester.registration_end,
               'classes', (SELECT jsonb_agg(jsonb_build_object(
                   'moduleClassId', module_class.id, 'moduleClassCode', module_class.module_class_code,
                   'subjectId', registration_class.subject_id, 'subjectCode', registration_class.subject_code,
                   'totalTeachingPeriods', registration_class.total_teaching_periods, 'maxCapacity', registration_class.max_capacity,
                   'currentSize', 0, 'status', 'UNSCHEDULED', 'lecturerId', NULL) ORDER BY module_class.id)
                   FROM registration_classes registration_class JOIN module_classes module_class USING (module_class_code)),
               'lecturers', (SELECT jsonb_agg(jsonb_build_object('lecturerId', lecturer.id, 'fullName', lecturer.full_name,
                   'teachingSubjectIds', (SELECT jsonb_agg(DISTINCT registration_class.subject_id)
                       FROM registration_classes registration_class WHERE registration_class.lecturer_id = lecturer.id)))
                   FROM lecturers lecturer WHERE EXISTS (SELECT 1 FROM registration_classes registration_class
                                                         WHERE registration_class.lecturer_id = lecturer.id)),
               'rooms', (SELECT jsonb_agg(jsonb_build_object('roomId', room.id, 'roomCode', room.room_code, 'capacity', room.capacity))
                   FROM rooms room WHERE EXISTS (SELECT 1 FROM registration_classes registration_class
                                                WHERE registration_class.room_id = room.id)),
               'existingSessions', '[]'::JSONB, 'replacedSessions', '[]'::JSONB,
               'pinnedModuleClassIds', '[]'::JSONB, 'previousAllocation', NULL) AS problem,
           jsonb_build_object('phaseOneStart', phases.phase_one_start, 'phaseOneEnd', phases.phase_one_end,
               'phaseTwoStart', phases.phase_two_start,
               'subjects', (SELECT jsonb_agg(jsonb_build_object('subjectId', subject_id, 'phase', phase) ORDER BY subject_id)
                   FROM (SELECT DISTINCT subject_id, phase FROM registration_classes) subject_phases),
               'sessions', (SELECT jsonb_agg(jsonb_build_object('moduleClassId', module_class_id, 'sessionIndex', session_index,
                   'lecturerId', lecturer_id, 'roomId', room_id, 'date', teaching_date, 'shift', shift)
                   ORDER BY module_class_id, session_index) FROM registration_sessions)) AS allocation
    FROM registration_phases phases JOIN semesters semester ON semester.id = phases.semester_id
)
INSERT INTO timetable_plans (semester_id, revision, state, input_fingerprint, problem_json, allocation_json,
                            diagnostics_json, hard_penalty, soft_penalty, expires_at, applied_at,
                            created_at, updated_at, created_by, updated_by)
SELECT semester_id, 1, 'APPLIED', encode(sha256(convert_to(problem::TEXT, 'UTF8')), 'hex'),
       problem::TEXT, allocation::TEXT, '[]', 0, NULL, registration_start - INTERVAL '1 day',
       registration_start - INTERVAL '2 days', registration_start - INTERVAL '3 days',
       registration_start - INTERVAL '2 days', 'demo-seed', 'demo-seed'
FROM plan_snapshot;

-- CT100110 có đủ 28 tín chỉ, giữ chỗ duy nhất của Kỹ năng học tập đại học và có thể thử thêm Tiếng Anh chuyên ngành.
INSERT INTO enrollments (student_id, module_class_id, subject_id, semester_id, subject_code, subject_name,
                         module_class_code, academic_year_start, semester_number, credits, registered_at,
                         status, created_at, updated_at, created_by, updated_by)
SELECT student.id, module_class.id, subject.id, module_class.semester_id, subject.subject_code, subject.subject_name,
       module_class.module_class_code, 2026, 1, subject.credits, registration_class.registration_start::TIMESTAMP,
       'REGISTERED', registration_class.registration_start::TIMESTAMP - INTERVAL '7 hours',
       registration_class.registration_start::TIMESTAMP - INTERVAL '7 hours', 'demo-seed', 'demo-seed'
FROM registration_classes registration_class
JOIN module_classes module_class USING (module_class_code)
JOIN students student ON student.student_code = 'CT100110'
JOIN subjects subject ON subject.id = registration_class.subject_id
WHERE registration_class.is_selected_for_credit_limit;

UPDATE module_classes module_class SET current_size = registrations.student_count
FROM (
    SELECT enrollment.module_class_id, count(*)::INTEGER AS student_count
    FROM enrollments enrollment JOIN semesters semester ON semester.id = enrollment.semester_id
    WHERE semester.semester_code = 'HK1_2026_2027' AND enrollment.status = 'REGISTERED'
    GROUP BY enrollment.module_class_id
) registrations WHERE registrations.module_class_id = module_class.id;

DO $$ BEGIN
    IF (SELECT count(*) FROM registration_classes) <> 18
       OR EXISTS (SELECT 1 FROM registration_sessions GROUP BY teaching_date, shift, room_id HAVING count(*) > 1)
       OR EXISTS (SELECT 1 FROM registration_sessions GROUP BY teaching_date, shift, lecturer_id HAVING count(*) > 1)
       OR EXISTS (SELECT 1 FROM registration_sessions session JOIN module_classes module_class ON module_class.id = session.module_class_id
                  JOIN semesters semester ON semester.id = module_class.semester_id
                  WHERE session.teaching_date NOT BETWEEN semester.start_date AND semester.end_date)
    THEN RAISE EXCEPTION 'Kịch bản đăng ký sai số lớp, trùng tài nguyên hoặc có buổi học ngoài kỳ'; END IF;
    IF (SELECT coalesce(sum(enrollment.credits), 0)
        FROM enrollments enrollment JOIN students student ON student.id = enrollment.student_id
        JOIN semesters semester ON semester.id = enrollment.semester_id
        WHERE student.student_code = 'CT100110' AND semester.semester_code = 'HK1_2026_2027') <> 28
       OR EXISTS (
           SELECT 1 FROM registration_sessions session JOIN enrollments enrollment ON enrollment.module_class_id = session.module_class_id
           GROUP BY enrollment.student_id, session.teaching_date, session.shift HAVING count(*) > 1
       )
    THEN RAISE EXCEPTION 'Tài khoản thử giới hạn phải có đúng 28 tín chỉ và lịch không trùng'; END IF;
END $$;
