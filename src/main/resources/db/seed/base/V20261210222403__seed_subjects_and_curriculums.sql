-- Danh mục dùng chung cho bốn ngành; tổng tiết được khai báo riêng cho từng học phần.
-- Dựng danh mục và lộ trình theo tên, rồi cấp mã từ sequence chung ngay khi chèn học phần.
CREATE TEMP TABLE demo_subject_catalog (
    catalog_position INTEGER GENERATED ALWAYS AS IDENTITY,
    subject_name TEXT PRIMARY KEY,
    credits INTEGER NOT NULL,
    total_teaching_periods INTEGER NOT NULL,
    description TEXT,
    status TEXT NOT NULL DEFAULT 'ACTIVE',
    is_deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT TIMESTAMP '2016-06-01 01:00:00'
) ON COMMIT DROP;

INSERT INTO demo_subject_catalog (subject_name, credits, total_teaching_periods, description, status, is_deleted)
VALUES
    ('Nhập môn lập trình', 3, 45, 'Kiến thức cơ bản về lập trình.', 'ACTIVE', FALSE),
    ('Lập trình hướng đối tượng', 3, 45, 'Lớp, đối tượng và các nguyên lý hướng đối tượng.', 'ACTIVE', FALSE),
    ('Cấu trúc dữ liệu và giải thuật', 4, 60, 'Cấu trúc dữ liệu, tìm kiếm và sắp xếp.', 'ACTIVE', FALSE),
    ('Cơ sở dữ liệu', 3, 45, 'Mô hình quan hệ và truy vấn dữ liệu.', 'ACTIVE', FALSE),
    ('Lập trình Web', 3, 45, 'Xây dựng ứng dụng Web cơ bản.', 'ACTIVE', FALSE),
    ('Công nghệ phần mềm', 3, 45, 'Quy trình phát triển và kiểm thử phần mềm.', 'ACTIVE', FALSE),
    ('Hệ điều hành', 3, 45, 'Tiến trình, bộ nhớ và hệ thống tập tin.', 'ACTIVE', FALSE),
    ('Mạng máy tính', 3, 45, 'Các giao thức và mô hình mạng cơ bản.', 'ACTIVE', FALSE),
    ('Toán rời rạc', 3, 45, 'Logic, tập hợp và lý thuyết đồ thị.', 'ACTIVE', FALSE),
    ('Xác suất thống kê', 2, 30, 'Xác suất và thống kê cơ bản.', 'ACTIVE', FALSE),
    ('Đồ án cơ sở', 5, 75, 'Vận dụng kiến thức để xây dựng một sản phẩm.', 'ACTIVE', FALSE),
    ('Chuyên đề kỹ năng', 1, 15, 'Học phần độc lập để thử cập nhật, ngừng sử dụng và xóa mềm.', 'ACTIVE', FALSE),
    ('Lập trình Pascal', 3, 45, 'Dữ liệu mẫu học phần đã ngừng sử dụng.', 'INACTIVE', FALSE),
    ('Học phần đã xóa mẫu', 2, 30, 'Không xuất hiện trong API tìm kiếm và xem chi tiết.', 'INACTIVE', TRUE),
    ('Trí tuệ nhân tạo', 3, 45, 'Tìm kiếm, biểu diễn tri thức và các phương pháp suy luận.', 'ACTIVE', FALSE),
    ('Học máy', 4, 60, 'Học có giám sát, học không giám sát và đánh giá mô hình.', 'ACTIVE', FALSE),
    ('An toàn thông tin', 3, 45, 'Mã hóa, xác thực và bảo vệ hệ thống thông tin.', 'ACTIVE', FALSE),
    ('Hệ thống phân tán', 3, 45, 'Giao tiếp, đồng bộ và xử lý dữ liệu trong hệ thống phân tán.', 'ACTIVE', FALSE),
    ('Kiểm thử phần mềm', 3, 45, 'Thiết kế ca kiểm thử, kiểm thử tự động và quản lý lỗi.', 'ACTIVE', FALSE),
    ('Lập trình ứng dụng di động', 3, 45, 'Xây dựng giao diện, quản lý dữ liệu và kết nối API trên thiết bị di động.', 'ACTIVE', FALSE),
    ('Giải tích 1', 3, 45, 'Nội dung đào tạo giải tích 1.', 'ACTIVE', FALSE),
    ('Đại số tuyến tính', 3, 45, 'Nội dung đào tạo đại số tuyến tính.', 'ACTIVE', FALSE),
    ('Tiếng Anh cơ bản', 3, 45, 'Nội dung đào tạo tiếng anh cơ bản.', 'ACTIVE', FALSE),
    ('Kỹ năng học tập đại học', 2, 30, 'Nội dung đào tạo kỹ năng học tập đại học.', 'ACTIVE', FALSE),
    ('Tiếng Anh chuyên ngành', 3, 45, 'Nội dung đào tạo tiếng anh chuyên ngành.', 'ACTIVE', FALSE),
    ('Kiến trúc máy tính', 3, 45, 'Nội dung đào tạo kiến trúc máy tính.', 'ACTIVE', FALSE),
    ('Nguyên lý hệ quản trị cơ sở dữ liệu', 3, 45, 'Nội dung đào tạo nguyên lý hệ quản trị cơ sở dữ liệu.', 'ACTIVE', FALSE),
    ('Thiết kế giao diện người dùng', 3, 45, 'Nội dung đào tạo thiết kế giao diện người dùng.', 'ACTIVE', FALSE),
    ('Lập trình Java', 3, 45, 'Nội dung đào tạo lập trình java.', 'ACTIVE', FALSE),
    ('Quản trị hệ thống Linux', 3, 45, 'Nội dung đào tạo quản trị hệ thống linux.', 'ACTIVE', FALSE),
    ('Phân tích và thiết kế hệ thống thông tin', 3, 45, 'Nội dung đào tạo phân tích và thiết kế hệ thống thông tin.', 'ACTIVE', FALSE),
    ('Lập trình mạng', 3, 45, 'Nội dung đào tạo lập trình mạng.', 'ACTIVE', FALSE),
    ('Phát triển dịch vụ Web', 3, 45, 'Nội dung đào tạo phát triển dịch vụ web.', 'ACTIVE', FALSE),
    ('Điện toán đám mây', 3, 45, 'Nội dung đào tạo điện toán đám mây.', 'ACTIVE', FALSE),
    ('Kiến trúc phần mềm', 3, 45, 'Nội dung đào tạo kiến trúc phần mềm.', 'ACTIVE', FALSE),
    ('DevOps', 3, 45, 'Nội dung đào tạo devops.', 'ACTIVE', FALSE),
    ('Quản lý dự án phần mềm', 3, 45, 'Nội dung đào tạo quản lý dự án phần mềm.', 'ACTIVE', FALSE),
    ('Phân tích dữ liệu doanh nghiệp', 3, 45, 'Nội dung đào tạo phân tích dữ liệu doanh nghiệp.', 'ACTIVE', FALSE),
    ('Thực tập doanh nghiệp Công nghệ thông tin', 4, 60, 'Nội dung đào tạo thực tập doanh nghiệp công nghệ thông tin.', 'ACTIVE', FALSE),
    ('Tích hợp hệ thống', 3, 45, 'Nội dung đào tạo tích hợp hệ thống.', 'ACTIVE', FALSE),
    ('Tối ưu hiệu năng ứng dụng', 3, 45, 'Nội dung đào tạo tối ưu hiệu năng ứng dụng.', 'ACTIVE', FALSE),
    ('Phát triển ứng dụng doanh nghiệp', 3, 45, 'Nội dung đào tạo phát triển ứng dụng doanh nghiệp.', 'ACTIVE', FALSE),
    ('Chuyên đề Công nghệ thông tin', 3, 45, 'Nội dung đào tạo chuyên đề công nghệ thông tin.', 'ACTIVE', FALSE),
    ('Khóa luận tốt nghiệp Công nghệ thông tin', 5, 75, 'Nội dung đào tạo khóa luận tốt nghiệp công nghệ thông tin.', 'ACTIVE', FALSE),
    ('Nhập môn an ninh mạng', 3, 45, 'Nội dung đào tạo nhập môn an ninh mạng.', 'ACTIVE', FALSE),
    ('Toán học cho mật mã', 3, 45, 'Nội dung đào tạo toán học cho mật mã.', 'ACTIVE', FALSE),
    ('Mật mã học', 3, 45, 'Nội dung đào tạo mật mã học.', 'ACTIVE', FALSE),
    ('Bảo mật hệ điều hành', 3, 45, 'Nội dung đào tạo bảo mật hệ điều hành.', 'ACTIVE', FALSE),
    ('An toàn mạng máy tính', 3, 45, 'Nội dung đào tạo an toàn mạng máy tính.', 'ACTIVE', FALSE),
    ('Lập trình an toàn', 3, 45, 'Nội dung đào tạo lập trình an toàn.', 'ACTIVE', FALSE),
    ('An toàn ứng dụng Web', 3, 45, 'Nội dung đào tạo an toàn ứng dụng web.', 'ACTIVE', FALSE),
    ('Quản trị an ninh hệ thống', 3, 45, 'Nội dung đào tạo quản trị an ninh hệ thống.', 'ACTIVE', FALSE),
    ('Kiểm thử xâm nhập', 3, 45, 'Nội dung đào tạo kiểm thử xâm nhập.', 'ACTIVE', FALSE),
    ('Phân tích mã độc', 3, 45, 'Nội dung đào tạo phân tích mã độc.', 'ACTIVE', FALSE),
    ('Đồ án An toàn thông tin', 4, 60, 'Nội dung đào tạo đồ án an toàn thông tin.', 'ACTIVE', FALSE),
    ('Điều tra số', 3, 45, 'Nội dung đào tạo điều tra số.', 'ACTIVE', FALSE),
    ('Phát hiện và ngăn chặn xâm nhập', 3, 45, 'Nội dung đào tạo phát hiện và ngăn chặn xâm nhập.', 'ACTIVE', FALSE),
    ('An toàn cơ sở dữ liệu', 3, 45, 'Nội dung đào tạo an toàn cơ sở dữ liệu.', 'ACTIVE', FALSE),
    ('Quản lý rủi ro an toàn thông tin', 3, 45, 'Nội dung đào tạo quản lý rủi ro an toàn thông tin.', 'ACTIVE', FALSE),
    ('An toàn điện toán đám mây', 3, 45, 'Nội dung đào tạo an toàn điện toán đám mây.', 'ACTIVE', FALSE),
    ('Giám sát và vận hành SOC', 3, 45, 'Nội dung đào tạo giám sát và vận hành soc.', 'ACTIVE', FALSE),
    ('Ứng cứu sự cố an ninh mạng', 3, 45, 'Nội dung đào tạo ứng cứu sự cố an ninh mạng.', 'ACTIVE', FALSE),
    ('Bảo mật thiết bị IoT', 3, 45, 'Nội dung đào tạo bảo mật thiết bị iot.', 'ACTIVE', FALSE),
    ('Phân tích tình báo mối đe dọa', 3, 45, 'Nội dung đào tạo phân tích tình báo mối đe dọa.', 'ACTIVE', FALSE),
    ('Thực tập doanh nghiệp An toàn thông tin', 4, 60, 'Nội dung đào tạo thực tập doanh nghiệp an toàn thông tin.', 'ACTIVE', FALSE),
    ('Kiểm toán an toàn thông tin', 3, 45, 'Nội dung đào tạo kiểm toán an toàn thông tin.', 'ACTIVE', FALSE),
    ('Pháp luật và đạo đức an toàn thông tin', 3, 45, 'Nội dung đào tạo pháp luật và đạo đức an toàn thông tin.', 'ACTIVE', FALSE),
    ('Thiết kế hệ thống bảo mật', 3, 45, 'Nội dung đào tạo thiết kế hệ thống bảo mật.', 'ACTIVE', FALSE),
    ('Chuyên đề An toàn thông tin', 3, 45, 'Nội dung đào tạo chuyên đề an toàn thông tin.', 'ACTIVE', FALSE),
    ('Khóa luận tốt nghiệp An toàn thông tin', 5, 75, 'Nội dung đào tạo khóa luận tốt nghiệp an toàn thông tin.', 'ACTIVE', FALSE),
    ('Vật lý đại cương', 3, 45, 'Nội dung đào tạo vật lý đại cương.', 'ACTIVE', FALSE),
    ('Lý thuyết mạch', 3, 45, 'Nội dung đào tạo lý thuyết mạch.', 'ACTIVE', FALSE),
    ('Linh kiện điện tử', 3, 45, 'Nội dung đào tạo linh kiện điện tử.', 'ACTIVE', FALSE),
    ('Tín hiệu và hệ thống', 3, 45, 'Nội dung đào tạo tín hiệu và hệ thống.', 'ACTIVE', FALSE),
    ('Kỹ thuật điện tử tương tự', 3, 45, 'Nội dung đào tạo kỹ thuật điện tử tương tự.', 'ACTIVE', FALSE),
    ('Kỹ thuật số', 3, 45, 'Nội dung đào tạo kỹ thuật số.', 'ACTIVE', FALSE),
    ('Trường điện từ', 3, 45, 'Nội dung đào tạo trường điện từ.', 'ACTIVE', FALSE),
    ('Đo lường điện tử', 3, 45, 'Nội dung đào tạo đo lường điện tử.', 'ACTIVE', FALSE),
    ('Xử lý tín hiệu số', 3, 45, 'Nội dung đào tạo xử lý tín hiệu số.', 'ACTIVE', FALSE),
    ('Thông tin số', 3, 45, 'Nội dung đào tạo thông tin số.', 'ACTIVE', FALSE),
    ('Vi xử lý và vi điều khiển', 3, 45, 'Nội dung đào tạo vi xử lý và vi điều khiển.', 'ACTIVE', FALSE),
    ('Kỹ thuật truyền dẫn', 3, 45, 'Nội dung đào tạo kỹ thuật truyền dẫn.', 'ACTIVE', FALSE),
    ('Đồ án Điện tử viễn thông', 4, 60, 'Nội dung đào tạo đồ án điện tử viễn thông.', 'ACTIVE', FALSE),
    ('Mạng viễn thông', 3, 45, 'Nội dung đào tạo mạng viễn thông.', 'ACTIVE', FALSE),
    ('Thông tin di động', 3, 45, 'Nội dung đào tạo thông tin di động.', 'ACTIVE', FALSE),
    ('Thông tin quang', 3, 45, 'Nội dung đào tạo thông tin quang.', 'ACTIVE', FALSE),
    ('Anten và truyền sóng', 3, 45, 'Nội dung đào tạo anten và truyền sóng.', 'ACTIVE', FALSE),
    ('Thiết kế hệ thống nhúng', 3, 45, 'Nội dung đào tạo thiết kế hệ thống nhúng.', 'ACTIVE', FALSE),
    ('Mạng cảm biến không dây', 3, 45, 'Nội dung đào tạo mạng cảm biến không dây.', 'ACTIVE', FALSE),
    ('Thiết kế mạch tích hợp', 3, 45, 'Nội dung đào tạo thiết kế mạch tích hợp.', 'ACTIVE', FALSE),
    ('Hệ thống truyền thông IoT', 3, 45, 'Nội dung đào tạo hệ thống truyền thông iot.', 'ACTIVE', FALSE),
    ('Kỹ thuật siêu cao tần', 3, 45, 'Nội dung đào tạo kỹ thuật siêu cao tần.', 'ACTIVE', FALSE),
    ('Thực tập doanh nghiệp Điện tử viễn thông', 4, 60, 'Nội dung đào tạo thực tập doanh nghiệp điện tử viễn thông.', 'ACTIVE', FALSE),
    ('Mạng viễn thông thế hệ mới', 3, 45, 'Nội dung đào tạo mạng viễn thông thế hệ mới.', 'ACTIVE', FALSE),
    ('Thiết kế hệ thống viễn thông', 3, 45, 'Nội dung đào tạo thiết kế hệ thống viễn thông.', 'ACTIVE', FALSE),
    ('Xử lý ảnh trong hệ thống nhúng', 3, 45, 'Nội dung đào tạo xử lý ảnh trong hệ thống nhúng.', 'ACTIVE', FALSE),
    ('Chuyên đề Điện tử viễn thông', 3, 45, 'Nội dung đào tạo chuyên đề điện tử viễn thông.', 'ACTIVE', FALSE),
    ('Khóa luận tốt nghiệp Điện tử viễn thông', 5, 75, 'Nội dung đào tạo khóa luận tốt nghiệp điện tử viễn thông.', 'ACTIVE', FALSE),
    ('Giải tích 2', 3, 45, 'Nội dung đào tạo giải tích 2.', 'ACTIVE', FALSE),
    ('Tối ưu hóa cho học máy', 3, 45, 'Nội dung đào tạo tối ưu hóa cho học máy.', 'ACTIVE', FALSE),
    ('Lập trình Python cho khoa học dữ liệu', 3, 45, 'Nội dung đào tạo lập trình python cho khoa học dữ liệu.', 'ACTIVE', FALSE),
    ('Phân tích dữ liệu khám phá', 3, 45, 'Nội dung đào tạo phân tích dữ liệu khám phá.', 'ACTIVE', FALSE),
    ('Toán học cho học sâu', 3, 45, 'Nội dung đào tạo toán học cho học sâu.', 'ACTIVE', FALSE),
    ('Biểu diễn tri thức', 3, 45, 'Nội dung đào tạo biểu diễn tri thức.', 'ACTIVE', FALSE),
    ('Học sâu', 3, 45, 'Nội dung đào tạo học sâu.', 'ACTIVE', FALSE),
    ('Xử lý ngôn ngữ tự nhiên', 3, 45, 'Nội dung đào tạo xử lý ngôn ngữ tự nhiên.', 'ACTIVE', FALSE),
    ('Thị giác máy tính', 3, 45, 'Nội dung đào tạo thị giác máy tính.', 'ACTIVE', FALSE),
    ('Khai phá dữ liệu', 3, 45, 'Nội dung đào tạo khai phá dữ liệu.', 'ACTIVE', FALSE),
    ('Đồ án Trí tuệ nhân tạo', 4, 60, 'Nội dung đào tạo đồ án trí tuệ nhân tạo.', 'ACTIVE', FALSE),
    ('Học tăng cường', 3, 45, 'Nội dung đào tạo học tăng cường.', 'ACTIVE', FALSE),
    ('Dữ liệu lớn', 3, 45, 'Nội dung đào tạo dữ liệu lớn.', 'ACTIVE', FALSE),
    ('Hệ gợi ý', 3, 45, 'Nội dung đào tạo hệ gợi ý.', 'ACTIVE', FALSE),
    ('Mô hình sinh', 3, 45, 'Nội dung đào tạo mô hình sinh.', 'ACTIVE', FALSE),
    ('Đánh giá mô hình trí tuệ nhân tạo', 3, 45, 'Nội dung đào tạo đánh giá mô hình trí tuệ nhân tạo.', 'ACTIVE', FALSE),
    ('Triển khai mô hình học máy', 3, 45, 'Nội dung đào tạo triển khai mô hình học máy.', 'ACTIVE', FALSE),
    ('MLOps', 3, 45, 'Nội dung đào tạo mlops.', 'ACTIVE', FALSE),
    ('Trí tuệ nhân tạo có trách nhiệm', 3, 45, 'Nội dung đào tạo trí tuệ nhân tạo có trách nhiệm.', 'ACTIVE', FALSE),
    ('Kỹ thuật dữ liệu', 3, 45, 'Nội dung đào tạo kỹ thuật dữ liệu.', 'ACTIVE', FALSE),
    ('Thực tập doanh nghiệp Trí tuệ nhân tạo', 4, 60, 'Nội dung đào tạo thực tập doanh nghiệp trí tuệ nhân tạo.', 'ACTIVE', FALSE),
    ('Tối ưu hóa mô hình học sâu', 3, 45, 'Nội dung đào tạo tối ưu hóa mô hình học sâu.', 'ACTIVE', FALSE),
    ('Trí tuệ nhân tạo trên thiết bị biên', 3, 45, 'Nội dung đào tạo trí tuệ nhân tạo trên thiết bị biên.', 'ACTIVE', FALSE),
    ('Ứng dụng mô hình ngôn ngữ lớn', 3, 45, 'Nội dung đào tạo ứng dụng mô hình ngôn ngữ lớn.', 'ACTIVE', FALSE),
    ('Chuyên đề Trí tuệ nhân tạo', 3, 45, 'Nội dung đào tạo chuyên đề trí tuệ nhân tạo.', 'ACTIVE', FALSE),
    ('Khóa luận tốt nghiệp Trí tuệ nhân tạo', 5, 75, 'Nội dung đào tạo khóa luận tốt nghiệp trí tuệ nhân tạo.', 'ACTIVE', FALSE);

INSERT INTO demo_subject_catalog (subject_name, credits, total_teaching_periods, created_at)
SELECT subject_name, credits, teaching_periods, TIMESTAMP '2024-03-01 00:00:00'
FROM (VALUES
    ('Bảo trì phần mềm', 2, 30),
    ('Kỹ nghệ phần mềm thực nghiệm', 2, 30),
    ('Vận hành sản phẩm số', 2, 30),
    ('Bảo đảm chất lượng dịch vụ', 2, 30),
    ('Phương pháp nghiên cứu công nghệ thông tin', 2, 30),
    ('Giám sát hệ thống học máy', 2, 30),
    ('Thẩm định hệ thống trí tuệ nhân tạo', 2, 30),
    ('Thiết kế thí nghiệm học máy', 2, 30),
    ('Kỹ thuật vận hành dữ liệu', 2, 30),
    ('Phương pháp nghiên cứu trí tuệ nhân tạo', 2, 30)
) AS advanced_subjects(subject_name, credits, teaching_periods);

INSERT INTO majors (major_code, major_name, faculty_id, status, created_at, updated_at, created_by, updated_by)
SELECT major_code, major_name, faculty.id, 'ACTIVE', faculty.created_at, faculty.updated_at, 'demo-seed', 'demo-seed'
FROM (VALUES ('CNTT', 'Công nghệ thông tin'), ('ATTT', 'An toàn thông tin'),
             ('DTVT', 'Điện tử viễn thông'), ('TTNT', 'Trí tuệ nhân tạo')) AS demo_majors(major_code, major_name)
JOIN faculties faculty ON faculty.faculty_code = demo_majors.major_code;

CREATE TEMP TABLE demo_curriculum_path (
    major_code TEXT NOT NULL, subject_name TEXT NOT NULL, recommend_semester INTEGER NOT NULL,
    PRIMARY KEY (major_code, subject_name)
) ON COMMIT DROP;
INSERT INTO demo_curriculum_path VALUES
    ('CNTT', 'Giải tích 1', 1),
    ('CNTT', 'Đại số tuyến tính', 1),
    ('CNTT', 'Nhập môn lập trình', 1),
    ('CNTT', 'Tiếng Anh cơ bản', 1),
    ('CNTT', 'Kỹ năng học tập đại học', 1),
    ('CNTT', 'Toán rời rạc', 2),
    ('CNTT', 'Xác suất thống kê', 2),
    ('CNTT', 'Lập trình hướng đối tượng', 2),
    ('CNTT', 'Tiếng Anh chuyên ngành', 2),
    ('CNTT', 'Kiến trúc máy tính', 2),
    ('CNTT', 'Cấu trúc dữ liệu và giải thuật', 3),
    ('CNTT', 'Cơ sở dữ liệu', 3),
    ('CNTT', 'Mạng máy tính', 3),
    ('CNTT', 'Thiết kế giao diện người dùng', 3),
    ('CNTT', 'Nguyên lý hệ quản trị cơ sở dữ liệu', 3),
    ('CNTT', 'Lập trình Web', 4),
    ('CNTT', 'Công nghệ phần mềm', 4),
    ('CNTT', 'Hệ điều hành', 4),
    ('CNTT', 'Lập trình Java', 4),
    ('CNTT', 'Quản trị hệ thống Linux', 4),
    ('CNTT', 'Trí tuệ nhân tạo', 5),
    ('CNTT', 'An toàn thông tin', 5),
    ('CNTT', 'Phân tích và thiết kế hệ thống thông tin', 5),
    ('CNTT', 'Lập trình mạng', 5),
    ('CNTT', 'Đồ án cơ sở', 5),
    ('CNTT', 'Hệ thống phân tán', 6),
    ('CNTT', 'Kiểm thử phần mềm', 6),
    ('CNTT', 'Lập trình ứng dụng di động', 6),
    ('CNTT', 'Phát triển dịch vụ Web', 6),
    ('CNTT', 'Điện toán đám mây', 6),
    ('CNTT', 'Kiến trúc phần mềm', 7),
    ('CNTT', 'DevOps', 7),
    ('CNTT', 'Quản lý dự án phần mềm', 7),
    ('CNTT', 'Phân tích dữ liệu doanh nghiệp', 7),
    ('CNTT', 'Thực tập doanh nghiệp Công nghệ thông tin', 7),
    ('CNTT', 'Tích hợp hệ thống', 8),
    ('CNTT', 'Tối ưu hiệu năng ứng dụng', 8),
    ('CNTT', 'Phát triển ứng dụng doanh nghiệp', 8),
    ('CNTT', 'Chuyên đề Công nghệ thông tin', 8),
    ('CNTT', 'Bảo trì phần mềm', 8),
    ('CNTT', 'Kỹ nghệ phần mềm thực nghiệm', 9),
    ('CNTT', 'Vận hành sản phẩm số', 9),
    ('CNTT', 'Bảo đảm chất lượng dịch vụ', 9),
    ('CNTT', 'Phương pháp nghiên cứu công nghệ thông tin', 9),
    ('CNTT', 'Khóa luận tốt nghiệp Công nghệ thông tin', 9),
    ('ATTT', 'Giải tích 1', 1),
    ('ATTT', 'Đại số tuyến tính', 1),
    ('ATTT', 'Nhập môn lập trình', 1),
    ('ATTT', 'Tiếng Anh cơ bản', 1),
    ('ATTT', 'Kỹ năng học tập đại học', 1),
    ('ATTT', 'Toán rời rạc', 2),
    ('ATTT', 'Xác suất thống kê', 2),
    ('ATTT', 'Lập trình hướng đối tượng', 2),
    ('ATTT', 'Tiếng Anh chuyên ngành', 2),
    ('ATTT', 'Nhập môn an ninh mạng', 2),
    ('ATTT', 'Cấu trúc dữ liệu và giải thuật', 3),
    ('ATTT', 'Cơ sở dữ liệu', 3),
    ('ATTT', 'Mạng máy tính', 3),
    ('ATTT', 'An toàn thông tin', 3),
    ('ATTT', 'Toán học cho mật mã', 3),
    ('ATTT', 'Hệ điều hành', 4),
    ('ATTT', 'Mật mã học', 4),
    ('ATTT', 'Bảo mật hệ điều hành', 4),
    ('ATTT', 'An toàn mạng máy tính', 4),
    ('ATTT', 'Lập trình an toàn', 4),
    ('ATTT', 'An toàn ứng dụng Web', 5),
    ('ATTT', 'Quản trị an ninh hệ thống', 5),
    ('ATTT', 'Kiểm thử xâm nhập', 5),
    ('ATTT', 'Phân tích mã độc', 5),
    ('ATTT', 'Đồ án An toàn thông tin', 5),
    ('ATTT', 'Điều tra số', 6),
    ('ATTT', 'Phát hiện và ngăn chặn xâm nhập', 6),
    ('ATTT', 'An toàn cơ sở dữ liệu', 6),
    ('ATTT', 'Quản lý rủi ro an toàn thông tin', 6),
    ('ATTT', 'An toàn điện toán đám mây', 6),
    ('ATTT', 'Giám sát và vận hành SOC', 7),
    ('ATTT', 'Ứng cứu sự cố an ninh mạng', 7),
    ('ATTT', 'Bảo mật thiết bị IoT', 7),
    ('ATTT', 'Phân tích tình báo mối đe dọa', 7),
    ('ATTT', 'Thực tập doanh nghiệp An toàn thông tin', 7),
    ('ATTT', 'Kiểm toán an toàn thông tin', 8),
    ('ATTT', 'Pháp luật và đạo đức an toàn thông tin', 8),
    ('ATTT', 'Thiết kế hệ thống bảo mật', 8),
    ('ATTT', 'Chuyên đề An toàn thông tin', 8),
    ('ATTT', 'Khóa luận tốt nghiệp An toàn thông tin', 8),
    ('DTVT', 'Giải tích 1', 1),
    ('DTVT', 'Đại số tuyến tính', 1),
    ('DTVT', 'Nhập môn lập trình', 1),
    ('DTVT', 'Tiếng Anh cơ bản', 1),
    ('DTVT', 'Kỹ năng học tập đại học', 1),
    ('DTVT', 'Toán rời rạc', 2),
    ('DTVT', 'Xác suất thống kê', 2),
    ('DTVT', 'Lập trình hướng đối tượng', 2),
    ('DTVT', 'Tiếng Anh chuyên ngành', 2),
    ('DTVT', 'Vật lý đại cương', 2),
    ('DTVT', 'Cấu trúc dữ liệu và giải thuật', 3),
    ('DTVT', 'Cơ sở dữ liệu', 3),
    ('DTVT', 'Mạng máy tính', 3),
    ('DTVT', 'Lý thuyết mạch', 3),
    ('DTVT', 'Linh kiện điện tử', 3),
    ('DTVT', 'Tín hiệu và hệ thống', 4),
    ('DTVT', 'Kỹ thuật điện tử tương tự', 4),
    ('DTVT', 'Kỹ thuật số', 4),
    ('DTVT', 'Trường điện từ', 4),
    ('DTVT', 'Đo lường điện tử', 4),
    ('DTVT', 'Xử lý tín hiệu số', 5),
    ('DTVT', 'Thông tin số', 5),
    ('DTVT', 'Vi xử lý và vi điều khiển', 5),
    ('DTVT', 'Kỹ thuật truyền dẫn', 5),
    ('DTVT', 'Đồ án Điện tử viễn thông', 5),
    ('DTVT', 'Mạng viễn thông', 6),
    ('DTVT', 'Thông tin di động', 6),
    ('DTVT', 'Thông tin quang', 6),
    ('DTVT', 'Anten và truyền sóng', 6),
    ('DTVT', 'Thiết kế hệ thống nhúng', 6),
    ('DTVT', 'Mạng cảm biến không dây', 7),
    ('DTVT', 'Thiết kế mạch tích hợp', 7),
    ('DTVT', 'Hệ thống truyền thông IoT', 7),
    ('DTVT', 'Kỹ thuật siêu cao tần', 7),
    ('DTVT', 'Thực tập doanh nghiệp Điện tử viễn thông', 7),
    ('DTVT', 'Mạng viễn thông thế hệ mới', 8),
    ('DTVT', 'Thiết kế hệ thống viễn thông', 8),
    ('DTVT', 'Xử lý ảnh trong hệ thống nhúng', 8),
    ('DTVT', 'Chuyên đề Điện tử viễn thông', 8),
    ('DTVT', 'Khóa luận tốt nghiệp Điện tử viễn thông', 8),
    ('TTNT', 'Giải tích 1', 1),
    ('TTNT', 'Đại số tuyến tính', 1),
    ('TTNT', 'Nhập môn lập trình', 1),
    ('TTNT', 'Tiếng Anh cơ bản', 1),
    ('TTNT', 'Kỹ năng học tập đại học', 1),
    ('TTNT', 'Toán rời rạc', 2),
    ('TTNT', 'Xác suất thống kê', 2),
    ('TTNT', 'Lập trình hướng đối tượng', 2),
    ('TTNT', 'Tiếng Anh chuyên ngành', 2),
    ('TTNT', 'Giải tích 2', 2),
    ('TTNT', 'Cấu trúc dữ liệu và giải thuật', 3),
    ('TTNT', 'Cơ sở dữ liệu', 3),
    ('TTNT', 'Mạng máy tính', 3),
    ('TTNT', 'Tối ưu hóa cho học máy', 3),
    ('TTNT', 'Lập trình Python cho khoa học dữ liệu', 3),
    ('TTNT', 'Trí tuệ nhân tạo', 4),
    ('TTNT', 'Học máy', 4),
    ('TTNT', 'Phân tích dữ liệu khám phá', 4),
    ('TTNT', 'Toán học cho học sâu', 4),
    ('TTNT', 'Biểu diễn tri thức', 4),
    ('TTNT', 'Học sâu', 5),
    ('TTNT', 'Xử lý ngôn ngữ tự nhiên', 5),
    ('TTNT', 'Thị giác máy tính', 5),
    ('TTNT', 'Khai phá dữ liệu', 5),
    ('TTNT', 'Đồ án Trí tuệ nhân tạo', 5),
    ('TTNT', 'Học tăng cường', 6),
    ('TTNT', 'Dữ liệu lớn', 6),
    ('TTNT', 'Hệ gợi ý', 6),
    ('TTNT', 'Mô hình sinh', 6),
    ('TTNT', 'Đánh giá mô hình trí tuệ nhân tạo', 6),
    ('TTNT', 'Triển khai mô hình học máy', 7),
    ('TTNT', 'MLOps', 7),
    ('TTNT', 'Trí tuệ nhân tạo có trách nhiệm', 7),
    ('TTNT', 'Kỹ thuật dữ liệu', 7),
    ('TTNT', 'Thực tập doanh nghiệp Trí tuệ nhân tạo', 7),
    ('TTNT', 'Tối ưu hóa mô hình học sâu', 8),
    ('TTNT', 'Trí tuệ nhân tạo trên thiết bị biên', 8),
    ('TTNT', 'Ứng dụng mô hình ngôn ngữ lớn', 8),
    ('TTNT', 'Chuyên đề Trí tuệ nhân tạo', 8),
    ('TTNT', 'Giám sát hệ thống học máy', 8),
    ('TTNT', 'Thẩm định hệ thống trí tuệ nhân tạo', 9),
    ('TTNT', 'Thiết kế thí nghiệm học máy', 9),
    ('TTNT', 'Kỹ thuật vận hành dữ liệu', 9),
    ('TTNT', 'Phương pháp nghiên cứu trí tuệ nhân tạo', 9),
    ('TTNT', 'Khóa luận tốt nghiệp Trí tuệ nhân tạo', 9);

-- Mỗi môn chính có một học phần thực hành riêng. Dùng lại cùng học phần cho cả ba khóa.
INSERT INTO demo_subject_catalog (subject_name, credits, total_teaching_periods, description, created_at)
SELECT 'Thực hành ' || lower(subject.subject_name),
       CASE WHEN subject.subject_name IN ('Nhập môn lập trình', 'Tiếng Anh cơ bản', 'Tiếng Anh chuyên ngành') THEN 2 ELSE 1 END,
       CASE WHEN subject.subject_name IN ('Nhập môn lập trình', 'Tiếng Anh cơ bản', 'Tiếng Anh chuyên ngành') THEN 30 ELSE 15 END,
       'Bài tập thực hành theo nội dung ' || lower(subject.subject_name) || '.', subject.created_at
FROM demo_subject_catalog subject
JOIN (SELECT DISTINCT subject_name FROM demo_curriculum_path) curriculum_subject USING (subject_name)
ORDER BY subject.catalog_position;

INSERT INTO demo_curriculum_path (major_code, subject_name, recommend_semester)
SELECT major_code, 'Thực hành ' || lower(subject_name), recommend_semester FROM demo_curriculum_path;

WITH numbered_subjects AS MATERIALIZED (
    SELECT subject.*, nextval('subject_code_seq')::TEXT AS subject_sequence
    FROM demo_subject_catalog subject
    ORDER BY subject.catalog_position
)
INSERT INTO subjects (subject_code, subject_name, credits, total_teaching_periods, description, status, is_deleted,
                      created_at, updated_at, created_by, updated_by)
SELECT coalesce(initials.subject_prefix, 'HP')
           || lpad(subject.subject_sequence, greatest(4, length(subject.subject_sequence)), '0'),
       subject.subject_name, subject.credits, subject.total_teaching_periods, subject.description,
       subject.status, subject.is_deleted, subject.created_at, subject.created_at, 'demo-seed', 'demo-seed'
FROM numbered_subjects subject
CROSS JOIN LATERAL (
    SELECT string_agg(left(word, 1), '' ORDER BY word_position) AS subject_prefix
    FROM regexp_split_to_table(
        upper(translate(
            regexp_replace(normalize(subject.subject_name, NFD), U&'[\0300-\036F]+', '', 'g'),
            'đĐ', 'dD') COLLATE "C"),
        '[^A-Z]+'
    ) WITH ORDINALITY AS subject_words(word, word_position)
    WHERE word <> ''
) initials
ORDER BY subject.catalog_position;

-- Quan hệ tiên quyết đi từ kỳ sau về kỳ trước, không tạo chu trình hoặc ràng buộc ngoài CTĐT.
INSERT INTO subject_prerequisites (subject_id, prerequisite_subject_id, is_deleted,
                                   created_at, updated_at, created_by, updated_by)
SELECT subject.id, prerequisite.id, FALSE, TIMESTAMP '2016-06-01 01:00:00', TIMESTAMP '2016-06-01 01:00:00',
       'demo-seed', 'demo-seed'
FROM (VALUES
    ('Lập trình hướng đối tượng', 'Nhập môn lập trình'),
    ('Cấu trúc dữ liệu và giải thuật', 'Lập trình hướng đối tượng'),
    ('Cơ sở dữ liệu', 'Nhập môn lập trình'),
    ('Lập trình Web', 'Lập trình hướng đối tượng'),
    ('Lập trình Web', 'Cơ sở dữ liệu'),
    ('Công nghệ phần mềm', 'Lập trình hướng đối tượng'),
    ('Hệ điều hành', 'Cấu trúc dữ liệu và giải thuật'),
    ('Đồ án cơ sở', 'Cấu trúc dữ liệu và giải thuật'),
    ('Đồ án cơ sở', 'Cơ sở dữ liệu'),
    ('Nguyên lý hệ quản trị cơ sở dữ liệu', 'Lập trình hướng đối tượng'),
    ('Lập trình Java', 'Lập trình hướng đối tượng'),
    ('Phân tích và thiết kế hệ thống thông tin', 'Cơ sở dữ liệu'),
    ('Lập trình mạng', 'Mạng máy tính'),
    ('Phát triển dịch vụ Web', 'Lập trình Web'),
    ('Kiến trúc phần mềm', 'Công nghệ phần mềm'),
    ('Mật mã học', 'Toán học cho mật mã'),
    ('Bảo mật hệ điều hành', 'Cấu trúc dữ liệu và giải thuật'),
    ('An toàn mạng máy tính', 'Mạng máy tính'),
    ('An toàn ứng dụng Web', 'Cơ sở dữ liệu'),
    ('Kiểm thử xâm nhập', 'An toàn mạng máy tính'),
    ('Phân tích mã độc', 'Hệ điều hành'),
    ('Điều tra số', 'Bảo mật hệ điều hành'),
    ('An toàn cơ sở dữ liệu', 'Cơ sở dữ liệu'),
    ('Giám sát và vận hành SOC', 'An toàn mạng máy tính'),
    ('Ứng cứu sự cố an ninh mạng', 'Kiểm thử xâm nhập'),
    ('Tín hiệu và hệ thống', 'Giải tích 1'),
    ('Kỹ thuật điện tử tương tự', 'Linh kiện điện tử'),
    ('Xử lý tín hiệu số', 'Tín hiệu và hệ thống'),
    ('Thông tin số', 'Tín hiệu và hệ thống'),
    ('Vi xử lý và vi điều khiển', 'Kỹ thuật số'),
    ('Thông tin di động', 'Thông tin số'),
    ('Thông tin quang', 'Thông tin số'),
    ('Thiết kế hệ thống nhúng', 'Vi xử lý và vi điều khiển'),
    ('Thiết kế mạch tích hợp', 'Kỹ thuật điện tử tương tự'),
    ('Tối ưu hóa cho học máy', 'Đại số tuyến tính'),
    ('Học máy', 'Tối ưu hóa cho học máy'),
    ('Phân tích dữ liệu khám phá', 'Lập trình Python cho khoa học dữ liệu'),
    ('Học sâu', 'Học máy'),
    ('Xử lý ngôn ngữ tự nhiên', 'Học máy'),
    ('Thị giác máy tính', 'Học máy'),
    ('Học tăng cường', 'Học máy'),
    ('Mô hình sinh', 'Học sâu'),
    ('Triển khai mô hình học máy', 'Học sâu'),
    ('Tối ưu hóa mô hình học sâu', 'Học sâu')
) AS demo_prerequisites(subject_name, prerequisite_name)
JOIN subjects subject ON subject.subject_name = demo_prerequisites.subject_name
JOIN subjects prerequisite ON prerequisite.subject_name = demo_prerequisites.prerequisite_name;

-- Cạnh đã gỡ phục vụ thử thêm lại tiên quyết trên học phần độc lập.
INSERT INTO subject_prerequisites (subject_id, prerequisite_subject_id, is_deleted, created_by, updated_by)
SELECT subject.id, prerequisite.id, TRUE, 'demo-seed', 'demo-seed'
FROM subjects subject CROSS JOIN subjects prerequisite
WHERE subject.subject_name = 'Chuyên đề kỹ năng' AND prerequisite.subject_name = 'Nhập môn lập trình';

-- Học phần thực hành giữ tiên quyết của môn chính. Hai học phần cùng kỳ có thể đăng ký độc lập.
INSERT INTO subject_prerequisites (subject_id, prerequisite_subject_id, created_by, updated_by)
SELECT practice_subject.id, prerequisite.prerequisite_subject_id, 'demo-seed', 'demo-seed'
FROM subject_prerequisites prerequisite JOIN subjects subject ON subject.id = prerequisite.subject_id
JOIN subjects practice_subject ON practice_subject.subject_name = 'Thực hành ' || lower(subject.subject_name)
WHERE NOT prerequisite.is_deleted;

INSERT INTO curriculums (curriculum_code, curriculum_name, major_id, cohort_id, training_type,
                         duration_semesters, required_graduation_credits, status,
                         created_at, updated_at, created_by, updated_by)
SELECT 'CTDT-' || program.code_prefix || '-' || cohort.cohort_code || '-CQ',
       'Chương trình ' || major.major_name || ' khóa ngành '
           || (program.first_industry_cohort + cohort.start_year - 2024) || ' (' || cohort.start_year || ')',
       major.id, cohort.id, 'CHINH_QUY', program.duration_semesters, graduation.required_credits, 'ACTIVE',
       make_date(cohort.start_year, 6, 1)::TIMESTAMP, make_date(cohort.start_year, 6, 1)::TIMESTAMP,
       'demo-seed', 'demo-seed'
FROM (VALUES ('ATTT', 'AT', 8, 21), ('CNTT', 'CT', 9, 9), ('DTVT', 'DT', 8, 5), ('TTNT', 'AI', 9, 2))
     AS program(major_code, code_prefix, duration_semesters, first_industry_cohort)
JOIN majors major USING (major_code)
CROSS JOIN cohorts cohort
JOIN LATERAL (
    SELECT sum(subject.credits)::INTEGER AS required_credits
    FROM demo_curriculum_path curriculum_path JOIN subjects subject USING (subject_name)
    WHERE curriculum_path.major_code = major.major_code
) graduation ON TRUE
ORDER BY cohort.start_year, major.major_code;

INSERT INTO curriculum_subjects (curriculum_id, subject_id, recommend_semester, subject_type,
                                 created_at, updated_at, created_by, updated_by)
SELECT curriculum.id, subject.id, curriculum_path.recommend_semester, 'REQUIRED',
       curriculum.created_at, curriculum.updated_at, 'demo-seed', 'demo-seed'
FROM curriculums curriculum JOIN majors major ON major.id = curriculum.major_id
JOIN demo_curriculum_path curriculum_path ON curriculum_path.major_code = major.major_code
JOIN subjects subject ON subject.subject_name = curriculum_path.subject_name;

DO $$ BEGIN
    IF (SELECT count(*) FROM curriculums) <> 12 OR EXISTS (
        SELECT 1 FROM curriculums curriculum
        CROSS JOIN LATERAL generate_series(1, curriculum.duration_semesters) AS semester_number
        LEFT JOIN curriculum_subjects curriculum_subject ON curriculum_subject.curriculum_id = curriculum.id
            AND curriculum_subject.recommend_semester = semester_number
        LEFT JOIN subjects subject ON subject.id = curriculum_subject.subject_id
        GROUP BY curriculum.id, semester_number
        HAVING count(subject.id) NOT BETWEEN 9 AND 10 OR min(subject.credits) < 1 OR max(subject.credits) > 5
            OR sum(subject.credits) > 28
    ) THEN RAISE EXCEPTION 'CTĐT mẫu phải có đủ 9–10 môn mỗi kỳ, mỗi môn 1–5 tín chỉ và tổng không quá 28'; END IF;
END $$;
