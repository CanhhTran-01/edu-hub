-- Danh mục nền cho database local tạo mới. Khóa 2027 được tạo thủ công khi kiểm thử nhập học.
-- Kiểm tra trước khi nạp để tránh trộn dữ liệu mẫu với database đã có dữ liệu nghiệp vụ.
DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM users) OR EXISTS (SELECT 1 FROM faculties) OR EXISTS (SELECT 1 FROM cohorts)
       OR EXISTS (SELECT 1 FROM subjects) OR EXISTS (SELECT 1 FROM majors) OR EXISTS (SELECT 1 FROM semesters)
       OR EXISTS (SELECT 1 FROM rooms) OR EXISTS (SELECT 1 FROM knowledge_sources) OR EXISTS (SELECT 1 FROM audit_logs)
       OR EXISTS (SELECT 1 FROM system_configs WHERE config_value IS NOT NULL)
    THEN RAISE EXCEPTION 'Bộ seed demo yêu cầu database local mới/rỗng; không nạp vào dữ liệu đang sử dụng'; END IF;
END $$;

INSERT INTO faculties (faculty_code, faculty_name, active, created_at, updated_at, created_by, updated_by)
SELECT faculty_code, faculty_name, TRUE, opened_on::TIMESTAMP, opened_on::TIMESTAMP, 'demo-seed', 'demo-seed'
FROM (VALUES
    ('CNTT', 'Công nghệ thông tin', DATE '2016-01-04'),
    ('ATTT', 'An toàn thông tin', DATE '2016-01-04'),
    ('DTVT', 'Điện tử viễn thông', DATE '2016-01-04'),
    ('TTNT', 'Trí tuệ nhân tạo', DATE '2021-01-04'),
    ('KHCB', 'Khoa học cơ bản', DATE '2016-01-04')
) AS demo_faculties(faculty_code, faculty_name, opened_on);

-- Năm kết thúc của khóa dùng chung lấy theo lộ trình dài nhất; thời lượng mỗi ngành nằm ở CTĐT.
INSERT INTO cohorts (cohort_code, code_sequence, start_year, end_year, created_at, updated_at, created_by, updated_by)
SELECT 'K' || (admission_year - 2016), admission_year - 2016, admission_year, admission_year + 5,
       make_date(admission_year, 3, 1)::TIMESTAMP, make_date(admission_year, 3, 1)::TIMESTAMP,
       'demo-seed', 'demo-seed'
FROM generate_series(2024, 2026) AS admission_year;

-- Các giá trị sau chỉ là quy ước demo, không thay quy chế hoặc cấu hình của profile khác.
-- Tắt gửi hàng đợi để có thể xem PENDING/retry mà không tự phát thư đến địa chỉ giả lập.
-- Ngưỡng 12/28 phục vụ cả ca cảnh báo và ca chặn vượt tín chỉ trong kịch bản đăng ký.
UPDATE system_configs configuration
SET config_value = demo_configurations.config_value, revision = configuration.revision + 1,
    updated_at = TIMESTAMP '2026-11-23 01:00:00', updated_by = 'demo-seed'
FROM (VALUES
    ('people.major-code-prefixes', '{"CNTT":"CT","ATTT":"AT","DTVT":"DT","TTNT":"AI"}'),
    ('people.faculty-code-prefixes', '{"CNTT":"CT","ATTT":"AT","DTVT":"DT","TTNT":"AI","KHCB":"CB"}'),
    ('curriculum.training-type-code-prefixes', '{"CHINH_QUY":"CQ","LIEN_THONG":"LT","VAN_BANG_2":"VB2"}'),
    ('enrollment.registration.minimum-credits', '12'),
    ('enrollment.registration.maximum-credits', '28'),
    ('notification.admission-enabled', 'false')
) AS demo_configurations(config_key, config_value)
WHERE configuration.config_key = demo_configurations.config_key;

-- 90 phòng tại hai cơ sở; mã đúng định dạng campus-buildingCode-roomNumber của API.
-- Các phòng 40 chỗ, INACTIVE và xóa mềm phục vụ lọc và kiểm tra sức chứa.
INSERT INTO rooms (room_code, room_name, campus, building_code, room_number, capacity, status, is_deleted,
                   created_at, updated_at, created_by, updated_by)
SELECT 'CS' || campus_number || '-T' || building_number || '-' || (floor_number * 100 + room_position),
       CASE WHEN room_position = 1 THEN 'Phòng thực hành ' ELSE 'Giảng đường ' END
           || (floor_number * 100 + room_position) || ' - Tòa T' || building_number,
       'CS' || campus_number, 'T' || building_number, (floor_number * 100 + room_position)::TEXT,
       (ARRAY[40,50,60,80,100])[room_position],
       CASE WHEN campus_number = 2 AND building_number = 3 AND floor_number = 3 AND room_position >= 3
            THEN 'INACTIVE' ELSE 'ACTIVE' END,
       campus_number = 2 AND building_number = 3 AND floor_number = 3 AND room_position = 5,
       TIMESTAMP '2016-06-01 02:00:00', TIMESTAMP '2016-06-01 02:00:00', 'demo-seed', 'demo-seed'
FROM generate_series(1,2) AS campus_number CROSS JOIN generate_series(1,3) AS building_number
CROSS JOIN generate_series(1,3) AS floor_number CROSS JOIN generate_series(1,5) AS room_position;
