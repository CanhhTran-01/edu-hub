-- Kỳ và lịch giảng dạy nằm trước ngày chạy seed. Mốc công bố/khóa điểm thuộc từng lượt học.
WITH seed_date AS (SELECT (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Ho_Chi_Minh')::DATE AS today)
INSERT INTO semesters (semester_code, semester_name, start_date, end_date, registration_start, registration_end,
                       created_at, updated_at, created_by, updated_by)
SELECT 'HK1_2026_2027', 'Học kì 1 năm học 2026-2027', today - 70, today + 29,
       today - 84, today - 76, (today - 85)::TIMESTAMP, (today - 85)::TIMESTAMP, 'demo-seed', 'demo-seed'
FROM seed_date;

INSERT INTO module_classes (module_class_code, semester_id, subject_id, lecturer_id, class_sequence,
                           max_capacity, current_size, status, created_at, updated_at, created_by, updated_by)
SELECT 'MC' || semester.id || subject.subject_code || '001', semester.id, subject.id, lecturer.id,
       1, 40, 0, 'COMPLETED', semester.registration_start - INTERVAL '2 days', semester.end_date - INTERVAL '58 days',
       'demo-seed', 'demo-seed'
FROM semesters semester CROSS JOIN subjects subject
JOIN lecturer_teaching_subjects qualification ON qualification.subject_id = subject.id
JOIN lecturers lecturer ON lecturer.id = qualification.lecturer_id AND lecturer.lecturer_code = 'CT16001'
WHERE semester.semester_code = 'HK1_2026_2027' AND subject.subject_name = 'Nhập môn lập trình';

-- Lớp học các ca Hai/Tư/Sáu, bắt đầu thứ Hai đầu tiên của kỳ và có đủ tổng tiết để đã hoàn tất giảng dạy.
WITH meetings AS (
    SELECT module_class.id AS module_class_id, room.id AS room_id, semester.registration_start,
           semester.start_date + ((8 - extract(isodow FROM semester.start_date)::INTEGER) % 7)
               + (session_index / 3) * 7 + (session_index % 3) * 2 AS teaching_date
    FROM module_classes module_class JOIN semesters semester ON semester.id = module_class.semester_id
    JOIN subjects subject ON subject.id = module_class.subject_id
    JOIN rooms room ON room.room_code = 'CS1-T1-102'
    CROSS JOIN LATERAL generate_series(0, (subject.total_teaching_periods + 2) / 3 - 1) AS session_index
    WHERE semester.semester_code = 'HK1_2026_2027'
)
INSERT INTO class_schedules (module_class_id, room_id, day_of_week, lesson_order_start, lesson_order_end,
                             start_date, end_date, created_at, updated_at, created_by, updated_by)
SELECT module_class_id, room_id, extract(isodow FROM teaching_date)::INTEGER + 1, 1, 3, teaching_date, teaching_date,
       registration_start - INTERVAL '1 day', registration_start - INTERVAL '1 day', 'demo-seed', 'demo-seed'
FROM meetings;

WITH score_cases AS (
    SELECT *
    FROM (VALUES
        ('CT100101', 'REGISTERED', NULL::NUMERIC, NULL::NUMERIC, NULL::NUMERIC, NULL::INTEGER, NULL::TEXT, NULL::NUMERIC,
            'Chờ cả hai điểm thành phần.'),
        ('CT100102', 'REGISTERED', 0.0, NULL, NULL, NULL, NULL, NULL, 'TP1 bằng 0, chờ nhập TP2.'),
        ('CT100103', 'REGISTERED', 7.0, 8.0, NULL, NULL, NULL, NULL, 'Đã đủ điểm quá trình để nhập điểm thi.'),
        ('CT100104', 'REGISTERED', 2.0, 3.0, NULL, NULL, NULL, NULL, 'Dùng để thử nhập điểm thi 0.'),
        ('CT100105', 'COMPLETED', 8.0, 8.0, 8.0, 1, 'B+', 3.5, 'Đã công bố, còn hạn sửa.'),
        ('CT100106', 'COMPLETED', 9.0, 9.0, 9.0, 20, 'A+', 4.0, 'Đã đạt và hết hạn sửa điểm.'),
        ('CT100107', 'FAILED', 3.0, 2.0, 1.0, 20, 'F', 0.0, 'Đã rớt và hết hạn sửa điểm.'),
        ('CT100108', 'DROPPED', NULL, NULL, NULL, NULL, NULL, NULL, 'Đã hủy trong đợt đăng ký.')
    ) AS cases(student_code, status, component_score_1, component_score_2, final_exam_score,
               published_days_ago, grade_letter, grade_point, note)
), prepared_scores AS (
    SELECT score_cases.*, round(0.3 * component_score_1 + 0.7 * component_score_2, 1) AS process_score,
           (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Ho_Chi_Minh')::DATE - published_days_ago + TIME '09:00'
               AS grade_published_at
    FROM score_cases
)
INSERT INTO enrollments (student_id, module_class_id, subject_id, semester_id, subject_code, subject_name,
                         module_class_code, academic_year_start, semester_number, credits, registered_at, dropped_at,
                         status, component_score_1, component_score_2, process_score, final_exam_score,
                         course_score_grade_10, course_score_grade_letter, course_score_grade_4,
                         grade_published_at, grade_lock_at, note, created_at, updated_at, created_by, updated_by)
SELECT student.id, module_class.id, subject.id, semester.id, subject.subject_code, subject.subject_name,
       module_class.module_class_code, 2026, 1, subject.credits, semester.registration_start + INTERVAL '1 day 9 hours',
       CASE WHEN prepared_scores.status = 'DROPPED' THEN semester.registration_start + INTERVAL '2 days 9 hours' END,
       prepared_scores.status, component_score_1, component_score_2, process_score, final_exam_score,
       round(0.3 * process_score + 0.7 * final_exam_score, 1), grade_letter, grade_point,
       grade_published_at, grade_published_at + INTERVAL '14 days', note,
       semester.registration_start + INTERVAL '1 day 2 hours', CURRENT_TIMESTAMP AT TIME ZONE 'UTC', 'demo-seed', 'demo-seed'
FROM prepared_scores JOIN students student USING (student_code)
JOIN subjects subject ON subject.subject_name = 'Nhập môn lập trình'
JOIN semesters semester ON semester.semester_code = 'HK1_2026_2027'
JOIN module_classes module_class ON module_class.subject_id = subject.id AND module_class.semester_id = semester.id;

UPDATE module_classes module_class SET current_size = class_sizes.student_count
FROM (
    SELECT enrollment.module_class_id, count(*)::INTEGER AS student_count
    FROM enrollments enrollment JOIN semesters semester ON semester.id = enrollment.semester_id
    WHERE semester.semester_code = 'HK1_2026_2027' AND enrollment.status <> 'DROPPED'
    GROUP BY enrollment.module_class_id
) class_sizes WHERE class_sizes.module_class_id = module_class.id;

DO $$ BEGIN
    IF (SELECT count(*) FROM enrollments enrollment JOIN semesters semester ON semester.id = enrollment.semester_id
        WHERE semester.semester_code = 'HK1_2026_2027') <> 8
       OR EXISTS (SELECT 1 FROM class_schedules schedule JOIN module_classes module_class ON module_class.id = schedule.module_class_id
                  JOIN semesters semester ON semester.id = module_class.semester_id
                  WHERE semester.semester_code = 'HK1_2026_2027'
                    AND (schedule.start_date < semester.start_date OR schedule.end_date > semester.end_date))
    THEN RAISE EXCEPTION 'Kịch bản điểm phải có đủ tám lượt và lịch nằm trong kỳ'; END IF;
END $$;
