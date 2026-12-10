# Tài khoản thử nghiệm local

Mật khẩu ban đầu dùng chung là `Postman@123`. Seed lưu hash BCrypt cho tài khoản học vụ, sinh viên và giảng viên. Admin hệ thống được tạo qua bootstrap khi khởi động ứng dụng.

| Tên đăng nhập | Vai trò | Ca kiểm thử |
|---|---|---|
| `system_admin` | Admin hệ thống | Bootstrap và quản trị cấu hình. Tài khoản mới phải đổi mật khẩu ở lần đăng nhập đầu. |
| `academic_admin` | Admin học vụ | Tạo kỳ, xếp lịch, nhập học và nhập điểm thi. |
| `CT16001` | Giảng viên CNTT | Lớp Nhập môn lập trình trong kịch bản `grading`. |
| `CT080101` | Sinh viên CNTT 2024 | Lượt học lại, hủy và bảng điểm trong `history`. |
| `CT090101` | Sinh viên CNTT 2025 | Đăng nhập thường, xem hồ sơ và CTĐT. |
| `CT090102` | Sinh viên CNTT 2025 | Đổi mật khẩu ở lần đăng nhập đầu. |
| `CT090103` | Sinh viên CNTT 2025 | Đăng nhập với tài khoản bị khóa. |
| `CT090104` | Sinh viên CNTT 2025 | Đăng nhập với tài khoản vô hiệu hóa. |
| `CT090105` | Sinh viên CNTT 2025 | Đăng nhập với tài khoản đã xóa mềm. |
| `CT090113` | Sinh viên CNTT 2025 | Hồ sơ, tiến độ, tiên quyết, GPA và What-If trong `ai-advisor`. |
| `CT100101` | Sinh viên CNTT 2026 | Đăng ký và hủy trong `open-registration`, chờ nhập TP1/TP2 trong `grading`, kỳ trống trong `ai-advisor`. |
| `CT100110` | Sinh viên CNTT 2026 | Đã đăng ký 28 tín chỉ trong `open-registration`. |
