-- Lịch sử nhập học được nối tới đúng User/Student/lớp/khóa đã tạo; mọi nội dung đều là dữ liệu demo.
INSERT INTO admission_plans (major_id, cohort_id, total_students, min_capacity, max_capacity, reserve_capacity,
                             selected_class_count, state, revision, created_at, updated_at, created_by, updated_by)
SELECT administrative_class.major_id, cohort.id, count(student.id)::INTEGER, 40, 50, 15,
       count(DISTINCT administrative_class.id)::INTEGER,
       'CONFIRMED',
       1, make_date(cohort.start_year, 7, 10) + TIME '01:00', make_date(cohort.start_year, 7, 16) + TIME '02:00',
       'demo-seed', 'demo-seed'
FROM administrative_classes administrative_class JOIN cohorts cohort ON cohort.id = administrative_class.cohort_id
JOIN majors major ON major.id = administrative_class.major_id JOIN students student ON student.class_id = administrative_class.id
GROUP BY administrative_class.major_id, cohort.id, major.major_code, cohort.start_year;

INSERT INTO admission_plan_classes (plan_id, class_id, class_position, target_size,
                                    created_at, updated_at, created_by, updated_by)
SELECT plan.id, administrative_class.id,
       row_number() OVER (PARTITION BY plan.id ORDER BY administrative_class.class_name)::INTEGER,
       (SELECT count(*) FROM students student WHERE student.class_id = administrative_class.id),
       make_date(cohort.start_year, 7, 15) + TIME '01:00', make_date(cohort.start_year, 7, 16) + TIME '02:00',
       'demo-seed', 'demo-seed'
FROM admission_plans plan JOIN cohorts cohort ON cohort.id = plan.cohort_id
JOIN administrative_classes administrative_class ON administrative_class.major_id = plan.major_id AND administrative_class.cohort_id = plan.cohort_id;

INSERT INTO admission_applicants (plan_id, row_number, application_code, citizen_id, full_name, date_of_birth,
                                  gender, email, phone, entrance_score, state, reuse_account, class_id, student_id,
                                  created_at, updated_at, created_by, updated_by)
SELECT plan.id, 7 + row_number() OVER (PARTITION BY plan.id ORDER BY student.student_code)::INTEGER,
       student.admission_application_code, student.citizen_id, student.full_name, student.date_of_birth,
       student.gender, account.email, student.phone, student.entrance_score, 'ENROLLED', FALSE, student.class_id, student.id,
       make_date(cohort.start_year, 7, 10) + TIME '01:00', make_date(cohort.start_year, 7, 16) + TIME '02:00',
       'demo-seed', 'demo-seed'
FROM students student JOIN users account ON account.id = student.user_id
JOIN administrative_classes administrative_class ON administrative_class.id = student.class_id
JOIN cohorts cohort ON cohort.id = administrative_class.cohort_id
JOIN admission_plans plan ON plan.major_id = administrative_class.major_id AND plan.cohort_id = administrative_class.cohort_id;

INSERT INTO student_admissions (application_code, student_id, plan_id, class_id, citizen_id, full_name, date_of_birth,
                                gender, email, phone, entrance_score, activity_status,
                                created_at, updated_at, created_by, updated_by)
SELECT applicant.application_code, applicant.student_id, applicant.plan_id, applicant.class_id,
       applicant.citizen_id, applicant.full_name, applicant.date_of_birth, applicant.gender, applicant.email,
       applicant.phone, applicant.entrance_score, 'STUDYING', applicant.updated_at, applicant.updated_at, 'demo-seed', 'demo-seed'
FROM admission_applicants applicant WHERE applicant.state = 'ENROLLED';

-- Thông báo lịch sử đã kết thúc; chỉ tài khoản first-login K9 có mail còn chờ hoặc lỗi retry.
-- notification.admission-enabled=false giữ trạng thái demo ổn định khi ứng dụng khởi động.
INSERT INTO admission_notifications (admission_id, student_id, recipient, kind, state, failure_count,
                                     next_attempt_at, last_error, created_at, updated_at, created_by, updated_by)
SELECT admission.id, student.id, admission.email, 'INITIAL_ACCOUNT',
       CASE WHEN admission.email IS NULL OR student.is_deleted THEN 'SKIPPED'
            WHEN account.is_first_login AND student.id % 3 = 0 THEN 'PENDING'
            WHEN account.is_first_login THEN 'FAILED' ELSE 'SENT' END,
       CASE WHEN admission.email IS NULL OR student.is_deleted THEN 0
            WHEN account.is_first_login AND student.id % 3 = 1 THEN 1
            WHEN account.is_first_login AND student.id % 3 = 2 THEN 4
            WHEN NOT account.is_first_login THEN student.id % 3 ELSE 0 END,
       CASE WHEN account.is_first_login THEN TIMESTAMP '2026-11-23 09:00:00'
            ELSE (admission.created_at AT TIME ZONE 'UTC') AT TIME ZONE 'Asia/Ho_Chi_Minh' END,
       CASE WHEN admission.email IS NULL THEN 'NO_EMAIL' WHEN student.is_deleted THEN 'ACCOUNT_NOT_AVAILABLE'
            WHEN account.is_first_login AND student.id % 3 <> 0 THEN 'EMAIL_SEND_FAILED' ELSE NULL END,
       admission.created_at,
       CASE WHEN account.is_first_login THEN TIMESTAMP '2026-11-23 02:00:00' ELSE admission.created_at END,
       'demo-seed', 'demo-seed'
FROM student_admissions admission JOIN students student ON student.id = admission.student_id
JOIN users account ON account.id = student.user_id;

DO $$ BEGIN
    IF (SELECT count(*) FROM admission_plans) <> 12
       OR EXISTS (SELECT 1 FROM admission_plans plan JOIN cohorts cohort ON cohort.id = plan.cohort_id
                  WHERE plan.state <> 'CONFIRMED' OR cohort.start_year NOT BETWEEN 2024 AND 2026)
    THEN RAISE EXCEPTION 'Lịch sử mẫu phải có 12 phương án đã xác nhận của các khóa 2024–2026'; END IF;
    IF EXISTS (SELECT 1 FROM students student JOIN administrative_classes administrative_class ON administrative_class.id = student.class_id
               GROUP BY administrative_class.major_id, administrative_class.cohort_id
               HAVING count(*) NOT BETWEEN 80 AND 100)
    THEN RAISE EXCEPTION 'Sĩ số ngành/khóa không nằm trong khoảng 80–100'; END IF;
    IF EXISTS (SELECT 1 FROM administrative_classes administrative_class
               WHERE administrative_class.last_student_sequence <> (SELECT max(right(student.student_code, 2)::INTEGER)
                   FROM students student WHERE student.class_id = administrative_class.id))
    THEN RAISE EXCEPTION 'Bộ đếm MSSV không khớp hồ sơ đã cấp'; END IF;
    IF EXISTS (SELECT 1 FROM admission_plans plan
               WHERE plan.total_students <> (SELECT count(*) FROM admission_applicants applicant WHERE applicant.plan_id = plan.id
                   AND NOT applicant.is_deleted AND applicant.state IN ('VALID','FAILED','ENROLLED')))
       OR EXISTS (SELECT 1 FROM admission_plan_classes plan_class
                  WHERE plan_class.target_size <> (SELECT count(*) FROM admission_applicants applicant
                      WHERE applicant.plan_id = plan_class.plan_id AND applicant.class_id = plan_class.class_id
                        AND NOT applicant.is_deleted AND applicant.state IN ('VALID','FAILED','ENROLLED')))
    THEN RAISE EXCEPTION 'Sĩ số phương án nhập học hoặc chỉ tiêu lớp không khớp hồ sơ'; END IF;
    IF (SELECT count(*) FROM admission_notifications) <> (SELECT count(*) FROM student_admissions)
    THEN RAISE EXCEPTION 'Mỗi lượt nhập học phải có đúng một thông báo'; END IF;
END $$;
