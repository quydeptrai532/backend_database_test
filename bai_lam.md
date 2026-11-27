# Bài làm CinemaBox – Database + Backend

Họ tên:
Mã sinh viên:
Lớp:

## Pha 1 (không dùng AI)

Tự đánh dấu phần đã xong trước mốc 1 (chỉ để GV tham khảo, không thay cho kết quả chấm):

- [x] I1  - [x] I2  - [x] I3  - [ ] Endpoint GET /api/showtimes/{id}
- [x] F1  - [x] F2  - [x] F3  - [ ] API khách hàng (tạo, xem, danh sách, validate, lỗi)

Ghi chú (nếu có): Phần SQL (I1–I3, F1–F3) đã hoàn thành; phần API Spring Boot hoàn thiện trong Pha 2.

## Pha 2 (được dùng AI)

### Cách bạn chống bán vượt số ghế khi nhiều người đặt cùng lúc

Sử dụng **Pessimistic Locking (`@Lock(LockModeType.PESSIMISTIC_WRITE)`)** ở `ShowtimeRepository.findByIdForUpdate(id)` kết hợp `@Transactional` trong `BookingService.create`. Khi nhiều request cùng đặt vé một suất chiếu, database khóa dòng `showtimes` tương ứng (`SELECT ... FOR UPDATE`), các request sau phải chờ transaction trước commit/rollback xong mới đọc được `available_seats` mới nhất nên không bao giờ bán vượt ghế hay từ chối nhầm. Đồng thời giữ thêm ràng buộc `CHECK (available_seats >= 0)` trong `schema.sql` làm lớp bảo vệ cuối cùng ở tầng CSDL. Đã kiểm chứng bằng test đa luồng `datVeDongThoi_khongBanVuotGhe_lanThanhToanLoi` (15 luồng đồng thời vào 1 suất 5 ghế, bán đúng 5 vé và `available_seats = 0`).

### Cách bạn hoàn tác khi thanh toán lỗi

Phương thức `BookingService.create` được đánh dấu `@Transactional`. Khi `paymentGateway.charge(...)` ném `PaymentFailedException` (một `RuntimeException`), Spring tự động rollback toàn bộ transaction (hoàn tác việc trừ `available_seats` trên `showtimes`), không lưu bản ghi `Booking` nào và `GlobalExceptionHandler` bắt `PaymentFailedException` để trả về HTTP `402 PAYMENT_FAILED`.

### Test bạn đã viết (tên lớp, tên test, mỗi test kiểm tra điều gì)

Lớp `BookingApiTest` (`src/test/java/vn/rikkei/cinemabox/BookingApiTest.java`):
- `datVeThanhCong_giamGiaGold`: Khách hạng GOLD đặt vé thành công (201), được giảm 10% tiền, trạng thái `CONFIRMED`, có `paymentRef`, trừ đúng `availableSeats`.
- `thanhToanBiTuChoi_hoanTacDuLieu`: Đặt vé vượt hạn mức 1.000.000đ trả 402 `PAYMENT_FAILED`, `availableSeats` giữ nguyên và không có booking mới được lưu.
- `khongDuGhe_traVe409NotEnoughSeats`: Đặt vượt số ghế còn lại trả 409 `NOT_ENOUGH_SEATS`, dữ liệu không đổi.
- `huyVeThanhCong_vaHuyLaiBaoLoiInvalidState`: Hủy vé `CONFIRMED` trả 200 `CANCELLED` và hoàn lại ghế; hủy lại lần 2 trả 409 `INVALID_STATE`.
- `datVeDongThoi_khongBanVuotGhe_lanThanhToanLoi`: 15 luồng đồng thời đặt vào suất 5 ghế, kiểm tra bán đúng 5 vé, không vượt ghế, `available_seats = 0`.
- `showtimeVaCustomerApiCoBan`: Kiểm tra `GET /api/showtimes/1` và xử lý `page=-1` trả `400 BAD_REQUEST`.

### Nhật ký dùng AI

| # | Bạn hỏi AI điều gì | AI gợi ý gì | Bạn giữ / sửa / bỏ, vì sao |
|---|---|---|---|
| 1 | Cài đặt API Showtime, Customer và xử lý lỗi tập trung theo mẫu Movie | Tạo DTO record, Service `@Transactional`, Controller và bổ sung các `@ExceptionHandler` trong `GlobalExceptionHandler` | Giữ cấu trúc theo gói `movie`; bổ sung `@JsonFormat` cho `startTime`/`createdAt` để đảm bảo đúng định dạng `yyyy-MM-ddTHH:mm:ss` |
| 2 | Cách chống bán vượt ghế khi nhiều người đặt vé đồng thời và hoàn tác khi thanh toán lỗi | Dùng `@Lock(LockModeType.PESSIMISTIC_WRITE)` trên `ShowtimeRepository` kết hợp `@Transactional` | Giữ Pessimistic Lock vì không từ chối nhầm request hợp lệ dưới tranh chấp cao như Optimistic Lock; kiểm chứng bằng test đa luồng 15 threads trong `BookingApiTest` |
| 3 | Viết test JUnit 5 cho thanh toán lỗi, hủy vé và đặt vé đồng thời | Sinh các test MockMvc và `ExecutorService` + `CountDownLatch` | Giữ và chỉnh sửa để mỗi test tự tạo suất chiếu riêng, tránh ảnh hưởng dữ liệu giữa các test khi chạy chung `mvn test` |
