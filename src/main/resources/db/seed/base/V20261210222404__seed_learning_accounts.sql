-- Sĩ số mỗi ngành/khóa dao động 80–100, chia đều thành hai lớp 40–50 người.
-- last_student_sequence chốt số đã cấp; seed tài khoản kế tiếp tạo đủ hồ sơ tương ứng.
WITH admission_targets AS (
    SELECT major.id AS major_id, major.major_code, cohort.id AS cohort_id, cohort.code_sequence, cohort.start_year,
           CASE major.major_code
               WHEN 'CNTT' THEN 80 + ((cohort.code_sequence + 1) % 3) * 10
               WHEN 'ATTT' THEN 90 + (cohort.code_sequence % 2) * 10
               WHEN 'DTVT' THEN 100 - (cohort.code_sequence % 3) * 10
               ELSE 80 + ((cohort.code_sequence + 1) % 3) * 10 END AS student_count,
           CASE major.major_code WHEN 'CNTT' THEN 'CT' WHEN 'ATTT' THEN 'AT' WHEN 'DTVT' THEN 'DT' ELSE 'AI' END AS code_prefix
    FROM majors major CROSS JOIN cohorts cohort
), class_targets AS (
    SELECT admission_targets.*, (student_count + 49) / 50 AS class_count FROM admission_targets
)
INSERT INTO administrative_classes (class_name, major_id, cohort_id, training_type, min_capacity, max_capacity,
                                     reserve_capacity, last_student_sequence, created_at, updated_at, created_by, updated_by)
SELECT code_prefix || code_sequence || chr(64 + class_position), major_id, cohort_id, 'CHINH_QUY', 40, 50, 15,
       student_count / class_count + CASE WHEN class_position <= student_count % class_count THEN 1 ELSE 0 END,
       make_date(start_year, 7, 15)::TIMESTAMP, make_date(start_year, 7, 15)::TIMESTAMP, 'demo-seed', 'demo-seed'
FROM class_targets CROSS JOIN LATERAL generate_series(1, class_count) AS class_position
ORDER BY start_year, major_code, class_position;

-- Tài khoản học vụ, sinh viên và giảng viên dùng cùng mật khẩu mẫu trong init-account.md.
-- SYSTEM_ADMIN được ApplicationInitConfig khởi tạo; seed tài khoản chỉ lưu hash BCrypt local.
CREATE TEMP TABLE demo_credential ON COMMIT DROP AS
SELECT '$2a$10$LUD1GQJn9k6IfdbuG.d2zeoR/uDCy.vHpPZzBtZjhMXtezKDo87G6'::TEXT AS password_hash;

CREATE TEMP TABLE demo_student_profiles ON COMMIT DROP AS
WITH numbered_classes AS (
    SELECT administrative_class.*, cohort.start_year, cohort.code_sequence, major.major_code,
           row_number() OVER (PARTITION BY major.id, cohort.id ORDER BY administrative_class.class_name)::INTEGER AS class_position
    FROM administrative_classes administrative_class JOIN cohorts cohort ON cohort.id = administrative_class.cohort_id
    JOIN majors major ON major.id = administrative_class.major_id
), numbered_students AS (
    SELECT numbered_classes.*, student_sequence,
           row_number() OVER (ORDER BY start_year, major_code, class_position, student_sequence)::INTEGER AS student_ordinal,
           CASE major_code WHEN 'CNTT' THEN 'CT' WHEN 'ATTT' THEN 'AT' WHEN 'DTVT' THEN 'DT' ELSE 'AI' END
               || lpad(code_sequence::TEXT, 2, '0') || lpad(class_position::TEXT, 2, '0')
               || lpad(student_sequence::TEXT, 2, '0') AS student_code
    FROM numbered_classes CROSS JOIN LATERAL generate_series(1, last_student_sequence) AS student_sequence
)
SELECT id AS class_id, start_year, major_code, class_position, student_sequence, student_ordinal, student_code,
       student_code AS username,
       (ARRAY['Nguyễn','Trần','Lê','Phạm','Hoàng','Huỳnh','Phan','Vũ','Võ','Đặng','Bùi','Đỗ','Hồ','Ngô','Dương','Lý','Đinh','Trịnh','Đoàn','Mai'])
           [1 + (student_ordinal % 20)] || ' ' ||
       CASE WHEN student_ordinal % 2 = 0 THEN
           (ARRAY['Văn','Minh','Đức','Quang','Hữu','Thanh','Trọng','Gia'])[1 + ((student_ordinal / 20) % 8)] || ' ' ||
           (ARRAY['An','Bảo','Cường','Dũng','Đạt','Duy','Hải','Hiếu','Hoàng','Huy','Khang','Khánh','Kiên','Long','Nam','Nguyên','Phong','Phúc','Quân','Sơn','Thành','Thiện','Trí','Trung','Tuấn','Việt','Vinh','Bình','Lâm','Tùng'])[1 + ((student_ordinal / 7) % 30)]
       ELSE
           (ARRAY['Thị','Ngọc','Thu','Thanh','Khánh','Bảo','Phương','Diệu'])[1 + ((student_ordinal / 20) % 8)] || ' ' ||
           (ARRAY['Anh','Ánh','Chi','Châu','Diệp','Dung','Duyên','Giang','Hà','Hân','Hạnh','Hoa','Hương','Huyền','Khánh','Lan','Linh','Ly','Mai','My','Nga','Ngân','Nhung','Oanh','Phương','Quỳnh','Thảo','Trang','Trâm','Yến'])[1 + ((student_ordinal / 7) % 30)] END AS full_name,
       make_date(start_year - 18, 1, 1) + ((student_ordinal * 7) % 365) AS date_of_birth,
       CASE WHEN student_ordinal % 2 = 0 THEN 'NAM' ELSE 'NU' END AS gender,
       '999' || CASE WHEN student_ordinal % 2 = 0 THEN '2' ELSE '3' END
           || right((start_year - 18)::TEXT, 2) || lpad(student_ordinal::TEXT, 6, '0') AS citizen_id,
       '09' || lpad((10000000 + student_ordinal)::TEXT, 8, '0') AS phone,
       CASE WHEN student_code NOT IN ('CT090101','CT090102','CT090103','CT090104','CT090105','CT100101')
                 AND student_ordinal % 41 = 0 THEN NULL ELSE lower(student_code) || '@students.example.test' END AS email,
       round(21 + (student_ordinal % 90)::NUMERIC / 10, 2) AS entrance_score,
       CASE WHEN student_ordinal % 7 = 0 THEN NULL ELSE (2.5 + (student_ordinal % 15)::NUMERIC / 10) END AS target_gpa,
       CASE WHEN student_sequence >= 46 THEN 'DEACTIVATED' ELSE 'STUDYING' END AS activity_status,
       student_code = 'CT090105' OR student_sequence = 50 AS is_deleted,
       student_code = 'CT090102' OR (student_sequence = 19 AND start_year = 2025) AS is_first_login,
       CASE WHEN student_code = 'CT090103' THEN 'LOCKED' WHEN student_code = 'CT090104' THEN 'DISABLED'
            ELSE 'ACTIVE' END AS account_status,
       'HS-' || start_year || '-' || major_code || '-' || lpad((class_position * 100 + student_sequence)::TEXT, 4, '0') AS application_code
FROM numbered_students;

INSERT INTO users (username, email, password_hash, role_id, status, is_first_login, is_deleted,
                   password_changed_at, created_at, updated_at, created_by, updated_by)
SELECT profile.username, profile.email,
       credential.password_hash, role.id, profile.account_status,
       profile.is_first_login, profile.is_deleted,
       CASE WHEN profile.is_first_login THEN NULL ELSE make_date(profile.start_year, 7, 17) + TIME '09:00' END,
       make_date(profile.start_year, 7, 16) + TIME '01:00', make_date(profile.start_year, 7, 17) + TIME '02:00',
       'demo-seed', 'demo-seed'
FROM demo_student_profiles profile CROSS JOIN demo_credential credential
CROSS JOIN roles role WHERE role.role_name = 'STUDENT'
ORDER BY profile.student_ordinal;

INSERT INTO students (user_id, class_id, student_code, full_name, citizen_id, date_of_birth, phone, gender,
                      entrance_score, target_gpa, activity_status, admission_application_code, is_deleted,
                      created_at, updated_at, created_by, updated_by)
SELECT account.id, profile.class_id, profile.student_code, profile.full_name, profile.citizen_id,
       profile.date_of_birth, profile.phone, profile.gender, profile.entrance_score, profile.target_gpa,
       profile.activity_status, profile.application_code, profile.is_deleted,
       make_date(profile.start_year, 7, 16) + TIME '01:00', TIMESTAMP '2026-11-23 02:00:00', 'demo-seed', 'demo-seed'
FROM demo_student_profiles profile JOIN users account ON account.username = profile.username
ORDER BY profile.student_ordinal;

CREATE TEMP TABLE demo_lecturer_profiles ON COMMIT DROP AS
WITH lecturer_sequences AS (
    SELECT faculty.id AS faculty_id, faculty.faculty_code, lecturer_sequence,
           CASE faculty.faculty_code WHEN 'TTNT' THEN 2021 ELSE 2016 END AS recruitment_year,
           CASE faculty.faculty_code WHEN 'CNTT' THEN 'CT' WHEN 'ATTT' THEN 'AT' WHEN 'DTVT' THEN 'DT'
                WHEN 'TTNT' THEN 'AI' ELSE 'CB' END AS code_prefix,
           row_number() OVER (ORDER BY faculty.faculty_code, lecturer_sequence)::INTEGER AS lecturer_ordinal
    FROM faculties faculty CROSS JOIN generate_series(1,24) AS lecturer_sequence
)
SELECT faculty_id, faculty_code, lecturer_sequence, lecturer_ordinal, recruitment_year,
       code_prefix || right(recruitment_year::TEXT, 2) || lpad(lecturer_sequence::TEXT, 3, '0') AS lecturer_code,
       code_prefix || right(recruitment_year::TEXT, 2) || lpad(lecturer_sequence::TEXT, 3, '0') AS username,
       (ARRAY['Nguyễn','Trần','Lê','Phạm','Đặng','Vũ','Hoàng','Đỗ'])[1 + (lecturer_ordinal % 8)] || ' ' ||
       CASE WHEN lecturer_ordinal % 2 = 0 THEN 'Minh ' ELSE 'Thu ' END ||
       (ARRAY['Anh','Bình','Châu','Dũng','Giang','Hà','Hải','Hương','Khánh','Lan','Long','Mai','Nam','Ngân','Phương','Quân','Sơn','Thành','Thảo','Trang','Trí','Trung','Tuấn','Vân'])[1 + ((lecturer_ordinal / 3) % 24)] AS full_name,
       make_date(1970 + (lecturer_ordinal % 20), 1, 1) + ((lecturer_ordinal * 13) % 365) AS date_of_birth,
       '998' || lpad(lecturer_ordinal::TEXT, 9, '0') AS citizen_id,
       '098' || lpad(lecturer_ordinal::TEXT, 7, '0') AS phone,
       lower(code_prefix) || '.lecturer.' || lpad(lecturer_sequence::TEXT, 3, '0') || '@staff.example.test' AS email,
       CASE WHEN lecturer_sequence >= 23
            THEN 'INACTIVE' ELSE 'ACTIVE' END AS status,
       lecturer_sequence = 24 AS is_deleted
FROM lecturer_sequences;

INSERT INTO users (username, email, password_hash, role_id, status, is_first_login, is_deleted,
                   password_changed_at, created_at, updated_at, created_by, updated_by)
SELECT profile.username, profile.email,
       credential.password_hash, role.id, 'ACTIVE', FALSE, profile.is_deleted,
       make_date(profile.recruitment_year, 6, 2) + TIME '09:00',
       make_date(profile.recruitment_year, 6, 1) + TIME '01:00', make_date(profile.recruitment_year, 6, 2) + TIME '02:00',
       'demo-seed', 'demo-seed'
FROM demo_lecturer_profiles profile CROSS JOIN demo_credential credential
CROSS JOIN roles role WHERE role.role_name = 'LECTURER';

INSERT INTO lecturers (user_id, faculty_id, lecturer_code, full_name, date_of_birth, citizen_id, phone,
                       recruitment_year, status, is_deleted, created_at, updated_at, created_by, updated_by)
SELECT account.id, profile.faculty_id, profile.lecturer_code, profile.full_name, profile.date_of_birth,
       profile.citizen_id, profile.phone, profile.recruitment_year, profile.status, profile.is_deleted,
       make_date(profile.recruitment_year, 6, 1) + TIME '01:00', make_date(profile.recruitment_year, 6, 1) + TIME '01:00',
       'demo-seed', 'demo-seed'
FROM demo_lecturer_profiles profile JOIN users account ON account.username = profile.username;

-- Bộ đếm bao gồm hồ sơ đã xóa, tránh cấp lại mã khi thêm giảng viên qua API.
INSERT INTO lecturer_code_counters (faculty_id, recruitment_year, last_lecturer_sequence)
SELECT faculty_id, recruitment_year, max(lecturer_sequence)
FROM demo_lecturer_profiles GROUP BY faculty_id, recruitment_year;

-- Giữ phân công mẫu theo khoa phụ trách. Môn chuyên ngành dùng chung với CNTT thuộc khoa CNTT.
WITH general_subjects(subject_name) AS (
    VALUES ('Toán rời rạc'), ('Xác suất thống kê'), ('Giải tích 1'), ('Giải tích 2'), ('Đại số tuyến tính'),
           ('Tiếng Anh cơ bản'), ('Kỹ năng học tập đại học'), ('Tiếng Anh chuyên ngành'), ('Chuyên đề kỹ năng')
), general_subject_names AS (
    SELECT subject_name FROM general_subjects
    UNION ALL
    SELECT 'Thực hành ' || lower(subject_name) FROM general_subjects
), curriculum_subject_faculties AS (
    SELECT curriculum_subject.subject_id,
           CASE WHEN bool_or(faculty.faculty_code = 'CNTT') THEN 'CNTT' ELSE min(faculty.faculty_code) END AS faculty_code
    FROM curriculum_subjects curriculum_subject
    JOIN curriculums curriculum ON curriculum.id = curriculum_subject.curriculum_id
    JOIN majors major ON major.id = curriculum.major_id
    JOIN faculties faculty ON faculty.id = major.faculty_id
    GROUP BY curriculum_subject.subject_id
)
INSERT INTO lecturer_teaching_subjects (lecturer_id, subject_id, created_at, updated_at, created_by, updated_by)
SELECT lecturer.id, subject.id, lecturer.created_at, lecturer.updated_at, 'demo-seed', 'demo-seed'
FROM subjects subject
LEFT JOIN general_subject_names general_subject ON general_subject.subject_name = subject.subject_name
LEFT JOIN curriculum_subject_faculties subject_faculty ON subject_faculty.subject_id = subject.id
JOIN faculties faculty ON faculty.faculty_code =
    CASE WHEN general_subject.subject_name IS NOT NULL THEN 'KHCB' ELSE coalesce(subject_faculty.faculty_code, 'CNTT') END
JOIN lecturers lecturer ON lecturer.faculty_id = faculty.id
WHERE subject.status = 'ACTIVE' AND NOT subject.is_deleted;

INSERT INTO users (username, email, password_hash, role_id, status, is_first_login,
                   password_changed_at, created_at, updated_at, created_by, updated_by)
SELECT 'academic_admin', 'postman-academic-admin@example.test', credential.password_hash, role.id, 'ACTIVE', FALSE,
       TIMESTAMP '2016-07-01 09:00:00', TIMESTAMP '2016-07-01 02:00:00', TIMESTAMP '2016-07-01 02:00:00',
       'demo-seed', 'demo-seed'
FROM roles role CROSS JOIN demo_credential credential WHERE role.role_name = 'ACADEMIC_ADMIN';

-- Phiên giả lập đều đã hết hạn; không tạo bearer hoặc refresh token có thể dùng đăng nhập.
INSERT INTO refresh_tokens (user_id, token_hash, expires_at, revoked, created_at, updated_at, created_by, updated_by)
SELECT account.id, encode(sha256(convert_to('demo-expired-session-' || account.id, 'UTF8')), 'hex'),
       TIMESTAMP '2026-11-10 09:00:00', account.id % 2 = 0,
       TIMESTAMP '2026-11-03 02:00:00', TIMESTAMP '2026-11-10 02:00:00', 'demo-seed', 'demo-seed'
FROM users account WHERE NOT account.is_deleted AND account.id % 37 = 0;

DO $$ BEGIN
    IF (SELECT count(*) FROM administrative_classes) <> 24
       OR EXISTS (SELECT 1 FROM administrative_classes administrative_class
                  WHERE administrative_class.last_student_sequence <> (
                      SELECT count(*) FROM students student WHERE student.class_id = administrative_class.id))
    THEN RAISE EXCEPTION 'Mỗi ngành và khóa phải có hai lớp với bộ đếm MSSV khớp hồ sơ'; END IF;
    IF (SELECT count(*) FROM users WHERE username = 'academic_admin' AND NOT is_deleted) <> 1
       OR EXISTS (SELECT 1 FROM students student JOIN users account ON account.id = student.user_id
                  WHERE account.username <> student.student_code)
       OR EXISTS (SELECT 1 FROM lecturers lecturer JOIN users account ON account.id = lecturer.user_id
                  WHERE account.username <> lecturer.lecturer_code)
    THEN RAISE EXCEPTION 'Username mẫu phải khớp MSSV hoặc MSGV và chỉ có một admin học vụ'; END IF;
    IF EXISTS (SELECT 1 FROM students student LEFT JOIN people_user_links profile_link ON profile_link.student_id = student.id
               WHERE profile_link.user_id IS DISTINCT FROM student.user_id)
       OR EXISTS (SELECT 1 FROM lecturers lecturer LEFT JOIN people_user_links profile_link ON profile_link.lecturer_id = lecturer.id
                  WHERE profile_link.user_id IS DISTINCT FROM lecturer.user_id)
    THEN RAISE EXCEPTION 'Liên kết User với hồ sơ People không toàn vẹn'; END IF;
END $$;
