# Chọn kịch bản kiểm thử

**Mỗi database local chỉ được bật tối đa một trong bốn kịch bản dưới đây.** Trong `src/main/resources/application-dev.yaml`, giữ `classpath:db/migration` và `classpath:db/seed/base`, rồi thêm đúng một đường dẫn vào `spring.flyway.locations` khi cần kiểm thử một kịch bản.

- `classpath:db/seed/scenarios/semester-too-early` — kiểm thử tạo học kỳ quá sớm.
- `classpath:db/seed/scenarios/timetabling` — kiểm thử xếp thời khóa biểu.
- `classpath:db/seed/scenarios/open-registration` — kiểm thử đăng ký học phần.
- `classpath:db/seed/scenarios/grading` — kiểm thử nhập điểm.

`classpath:db/seed/history` là dữ liệu mẫu tùy chọn, gồm lịch học, lượt học, điểm và lịch sử nhập học. Có thể bật `history` cùng dữ liệu nền hoặc dùng thêm với một kịch bản. Ví dụ, bật `history` cùng `timetabling` để thử gợi ý mở lớp dựa trên lượt học cũ.

Flyway quét cả thư mục con khi khai báo `classpath:db/seed/scenarios`, nên đường dẫn này sẽ nạp cả bốn kịch bản và có thể gây trùng dữ liệu học kỳ. Nếu chỉ cần dữ liệu nền, bỏ qua cả bốn kịch bản. Khi đổi kịch bản, dùng database local mới, rỗng hoặc database riêng của kịch bản đã chọn vì dữ liệu seed đã nạp vẫn tồn tại sau khi đổi YAML.
