-- Kỳ dài 90 ngày và vừa đủ mốc 2/3 vào ngày dựng DB. Người dùng tự tạo kỳ 2, chạy và áp dụng phương án.
WITH seed_date AS (SELECT (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Ho_Chi_Minh')::DATE AS today)
INSERT INTO semesters (semester_code, semester_name, start_date, end_date, registration_start, registration_end,
                       created_at, updated_at, created_by, updated_by)
SELECT 'HK1_2026_2027', 'Học kì 1 năm học 2026-2027', today - 60, today + 29,
       today - 75, today - 66, (today - 76)::TIMESTAMP, (today - 76)::TIMESTAMP, 'demo-seed', 'demo-seed'
FROM seed_date;

-- Học phần riêng để thử lỗi nguồn lực. Có số tiết hợp lệ và chưa được giao cho giảng viên nào.
WITH numbered_subject AS (SELECT nextval('subject_code_seq')::TEXT AS subject_sequence)
INSERT INTO subjects (subject_code, subject_name, credits, total_teaching_periods, description, status,
                      created_at, updated_at, created_by, updated_by)
SELECT 'TNXL' || lpad(subject_sequence, greatest(4, length(subject_sequence)), '0'),
       'Thí nghiệm xếp lịch', 2, 30, 'Học phần thử kiểm tra điều kiện có giảng viên đủ khả năng dạy.',
       'ACTIVE', CURRENT_TIMESTAMP AT TIME ZONE 'UTC', CURRENT_TIMESTAMP AT TIME ZONE 'UTC', 'demo-seed', 'demo-seed'
FROM numbered_subject;
