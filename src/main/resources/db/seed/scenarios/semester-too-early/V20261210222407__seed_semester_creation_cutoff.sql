-- Kỳ dài 90 ngày. Mốc đủ 2/3 là ngày dựng DB + 1 theo giờ Việt Nam.
-- Khóa kỳ đang học để kiểm thử chặn thao tác lớp và xếp lịch ngay trong cùng kịch bản.
WITH seed_date AS (SELECT (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Ho_Chi_Minh')::DATE AS today)
INSERT INTO semesters (semester_code, semester_name, start_date, end_date, registration_start, registration_end,
                       is_locked, created_at, updated_at, created_by, updated_by)
SELECT 'HK1_2026_2027', 'Học kì 1 năm học 2026-2027', today - 59, today + 30,
       today - 74, today - 65, TRUE, (today - 75)::TIMESTAMP, (today - 75)::TIMESTAMP, 'demo-seed', 'demo-seed'
FROM seed_date;
