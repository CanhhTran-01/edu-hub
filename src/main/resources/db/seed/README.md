# Chọn kịch bản kiểm thử

**Mỗi database local bật tối đa một kịch bản.** Trong `src/main/resources/application-dev.yaml`, giữ `classpath:db/migration` và `classpath:db/seed/base`. Thêm `classpath:db/seed/history` nếu cần lịch sử, rồi chọn tối đa một đường dẫn kịch bản trong `spring.flyway.locations`.

- `classpath:db/seed/scenarios/semester-too-early` — kiểm thử tạo học kỳ quá sớm.
- `classpath:db/seed/scenarios/timetabling` — kiểm thử xếp thời khóa biểu.
- `classpath:db/seed/scenarios/open-registration` — kiểm thử đăng ký học phần.
- `classpath:db/seed/scenarios/grading` — kiểm thử nhập điểm.
- `classpath:db/seed/scenarios/ai-advisor` — kiểm thử trợ lý học vụ với tài khoản sinh viên, cần nạp cùng `history`.

Cấu hình mẫu và các bước kiểm thử nằm trong [test-scenarios.md](scenarios/test-scenarios.md).

`history` gồm lịch học, lượt học, điểm và lịch sử nhập học. Có thể nạp cùng `base` khi xem học vụ quá khứ, hoặc thêm một kịch bản như `timetabling` để thử gợi ý mở lớp dựa trên lượt học cũ.

Khai báo đường dẫn cụ thể tới thư mục kịch bản. Flyway quét đệ quy từ `classpath:db/seed/scenarios` và các kịch bản cùng tạo kỳ `HK1_2026_2027`. Dùng database local mới, rỗng khi chuyển kịch bản hoặc nạp bộ seed đã sửa, vì Flyway lưu checksum và dữ liệu của các lần nạp trước.
