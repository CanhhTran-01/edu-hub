# Kịch bản kiểm thử EduHub

## Nạp seed

Dùng database local mới và tài khoản trong [init-account.md](../../../../../../init-account.md). Trong `src/main/resources/application-dev.yaml`, luôn nạp `migration` và `base`, thêm `history` theo bảng và chọn **tối đa một** thư mục con của `scenarios`. Đặt `ENROLLMENT_FIRST_SUPPORTED_ADMISSION_YEAR=2024`. **D** là ngày nạp seed theo giờ Việt Nam.

Ví dụ cấu hình cho trợ lý học vụ.

```yaml
spring:
  flyway:
    locations:
      - classpath:db/migration
      - classpath:db/seed/base
      - classpath:db/seed/history
      - classpath:db/seed/scenarios/ai-advisor
```

| Ca thử | Location thêm ngoài `migration` và `base` |
|---|---|
| [Nhập học 2027 từ đầu](#nhập-học-và-lịch-sử) | — |
| [Bảng điểm, lịch cũ và danh sách lớp](#nhập-học-và-lịch-sử) | `history` |
| [Tạo kỳ quá sớm và kỳ khóa](#tạo-kỳ-và-xếp-lịch) | `scenarios/semester-too-early` |
| [Xếp lịch và công bố](#tạo-kỳ-và-xếp-lịch) | `scenarios/timetabling`. Thêm `history` để thử gợi ý mở lớp |
| [Đăng ký và hủy học phần](#đăng-ký-học-phần) | `scenarios/open-registration` |
| [Nhập và khóa điểm](#nhập-điểm) | `scenarios/grading` |
| [Trợ lý học vụ và What-If](#trợ-lý-học-vụ) | `history` + `scenarios/ai-advisor` |

## Nhập học và lịch sử

- Dùng `academic_admin` tạo khóa 2027–2032, dự kiến mã `K11`. Tải mẫu XLSX theo ngành và khóa, thử file hợp lệ và file có dòng lỗi, sau đó xác nhận phân lớp. Kiểm tra lớp, MSSV, tài khoản lần đầu và hàng đợi email.
- Với `history`, dùng `CT080101` đối chiếu bảng điểm và lịch cá nhân. Tiếng Anh cơ bản có một lượt rớt, một lượt học lại đạt. Dùng `academic_admin` mở `HK2_2025_2026` để xem lịch tuần, danh sách lớp, xuất XLSX và xem các phương án nhập học đã xác nhận. Ca gửi thư và retry cần SMTP thử nghiệm và `notification.admission-enabled`.

## Tạo kỳ và xếp lịch

- **`semester-too-early`** — Ngày D, dùng `academic_admin` thử tạo kỳ 2 với lịch học sau khi `HK1_2026_2027` kết thúc và cửa sổ đăng ký hợp lệ. Mong đợi `409/4343` và `earliestCreationDate = D+1`. Mở lớp hoặc xếp lịch trong kỳ đã khóa trả `4302`.
- **`timetabling`** — Tạo kỳ 2 vào D. Có thể đặt đăng ký từ `D+7` đến `D+14`, học từ `D+35` đến `D+174`. Xếp Lập trình hướng đối tượng, Tiếng Anh chuyên ngành, Kiến trúc máy tính, Toán rời rạc, Xác suất thống kê và các môn thực hành tương ứng, chừa Thực hành kiến trúc máy tính. Kiểm tra chia đợt **5/4**, rồi thêm môn thực hành còn lại để thử **5/5**. Xếp riêng Thí nghiệm xếp lịch để thử thiếu giảng viên. Sau khi áp dụng và công bố, đối chiếu trạng thái `SCHEDULED` rồi `OPEN` và màn hình xem trước của sinh viên.

## Đăng ký học phần

Kỳ `HK1_2026_2027` mở đăng ký từ D đến `D+7`. Dùng `CT100101`, trừ các ca ghi tài khoản riêng.

| Thao tác | Mong đợi |
|---|---|
| Đăng ký rồi hủy Nhập môn lập trình | Lưu lượt hủy và trả lại một chỗ |
| Giữ Nhập môn lập trình rồi chọn Giải tích 1 lớp 001 | Giao ca `4410` |
| Chọn Kỹ năng học tập đại học | Hết chỗ `4404`, do `CT100110` giữ chỗ duy nhất |
| Đăng ký Lập trình hướng đối tượng bằng ID lớp | Thiếu tiên quyết Nhập môn lập trình `4403` |
| Dùng `CT100110` đăng ký thêm Tiếng Anh chuyên ngành | Vượt 28 tín chỉ `4411` |
| Dùng `academic_admin` thử xếp lịch sau khi mở đăng ký | `409/4338` |

## Nhập điểm

Mở lớp Nhập môn lập trình của `HK1_2026_2027`. Dùng `CT16001` nhập điểm quá trình và `academic_admin` nhập điểm thi.

| Dữ liệu | Thao tác và mong đợi |
|---|---|
| `CT100101`, `CT100102` | Nhập phần điểm còn thiếu. TP1 bằng **0** của `CT100102` là điểm hợp lệ |
| `CT100103`, `CT100104` | Nhập điểm thi. Thử điểm thi **0** cho `CT100104` và kiểm tra kết quả rớt |
| `CT100105`–`CT100107` | Sửa được điểm `CT100105` trong hạn. Hai lượt đã khóa trả `4501` |
| `CT100108` | Lượt đã hủy bị loại khỏi danh sách nhập điểm |
| XLSX điểm | Thử file hợp lệ và file có dòng sai, đối chiếu dữ liệu lưu và lỗi trả về |

## Trợ lý học vụ

- **`CT090113`** có mục tiêu GPA kỳ **3,20** và tốt nghiệp **3,30**. Hỏi về tiến độ và ảnh hưởng nếu rớt Cơ sở dữ liệu. Thử tìm phương án đạt GPA kỳ và hỏi tiếp về GPA tốt nghiệp, chú ý lượt học lại Tiếng Anh cơ bản.
- **What-If** — Thử giả định điểm cho Cấu trúc dữ liệu và giải thuật, Cơ sở dữ liệu và Tiếng Anh cơ bản. Điểm **B** đã công bố của Mạng máy tính phải giữ nguyên.
- **`CT100101`** chưa đăng ký môn và chưa đặt mục tiêu GPA. Đối chiếu trạng thái trống và quyền xem hội thoại giữa hai tài khoản.
- Nhập TP1/TP2 để thử tính điểm thi tối thiểu. Tạo lượt chat để thử hỏi tiếp, ghim, đổi tên và xóa. Phần upload tri thức thử riêng bằng tài khoản `academic_admin`.