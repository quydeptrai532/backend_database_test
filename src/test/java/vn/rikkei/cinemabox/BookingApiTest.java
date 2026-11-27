package vn.rikkei.cinemabox;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import vn.rikkei.cinemabox.booking.BookingRepository;
import vn.rikkei.cinemabox.dto.CreateBookingRequest;
import vn.rikkei.cinemabox.movie.MovieRepository;
import vn.rikkei.cinemabox.showtime.RoomRepository;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

@SpringBootTest
@AutoConfigureMockMvc
class BookingApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ShowtimeRepository showtimeRepository;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Test
    void datVeThanhCong_giamGiaGold() throws Exception {
        Showtime showtime = taoSuatChieuTest(100_000L, 10);
        CreateBookingRequest req = new CreateBookingRequest(1L, showtime.getId(), 2); // customer 1 là GOLD

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerId").value(1))
                .andExpect(jsonPath("$.showtimeId").value(showtime.getId()))
                .andExpect(jsonPath("$.quantity").value(2))
                .andExpect(jsonPath("$.totalAmount").value(180_000)) // 200.000 giảm 10% = 180.000
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentRef").isNotEmpty());

        Showtime updated = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertEquals(8, updated.getAvailableSeats());
    }

    @Test
    void thanhToanBiTuChoi_hoanTacDuLieu() throws Exception {
        Showtime showtime = taoSuatChieuTest(200_000L, 10);
        long bookingsBefore = bookingRepository.count();

        // customer 2 (STANDARD) đặt 6 vé * 200.000 = 1.200.000 > hạn mức 1.000.000
        CreateBookingRequest req = new CreateBookingRequest(2L, showtime.getId(), 6);

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.status").value(402))
                .andExpect(jsonPath("$.error").value("PAYMENT_FAILED"));

        Showtime after = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertEquals(10, after.getAvailableSeats(), "Số ghế phải được hoàn tác giữ nguyên");
        assertEquals(bookingsBefore, bookingRepository.count(), "Không được lưu booking khi thanh toán lỗi");
    }

    @Test
    void khongDuGhe_traVe409NotEnoughSeats() throws Exception {
        Showtime showtime = taoSuatChieuTest(80_000L, 3);
        CreateBookingRequest req = new CreateBookingRequest(2L, showtime.getId(), 4);

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("NOT_ENOUGH_SEATS"));

        assertEquals(3, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());
    }

    @Test
    void huyVeThanhCong_vaHuyLaiBaoLoiInvalidState() throws Exception {
        Showtime showtime = taoSuatChieuTest(100_000L, 5);
        CreateBookingRequest req = new CreateBookingRequest(2L, showtime.getId(), 2);

        MvcResult res = mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();

        Long bookingId = objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
        assertEquals(3, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());

        mvc.perform(post("/api/bookings/{id}/cancel", bookingId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertEquals(5, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());

        mvc.perform(post("/api/bookings/{id}/cancel", bookingId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_STATE"));
    }

    @Test
    void datVeDongThoi_khongBanVuotGhe_lanThanhToanLoi() throws Exception {
        // Suất chiếu có 5 ghế, giá 150.000 -> đặt 1 vé (150k) thành công, đặt 8 vé (1.2M) lỗi thanh toán hoặc thiếu ghế
        Showtime showtime = taoSuatChieuTest(150_000L, 5);
        int totalThreads = 15;
        ExecutorService pool = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch ready = new CountDownLatch(totalThreads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();

        for (int i = 0; i < totalThreads; i++) {
            final int idx = i;
            Callable<Integer> task = () -> {
                ready.countDown();
                start.await();
                // 3 luồng đặt 7 vé (>5 ghế hoặc >1M), 12 luồng còn lại đặt 1 vé hợp lệ
                int qty = (idx < 3) ? 7 : 1;
                CreateBookingRequest req = new CreateBookingRequest(2L, showtime.getId(), qty);
                return mvc.perform(post("/api/bookings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(req)))
                        .andReturn()
                        .getResponse()
                        .getStatus();
            };
            futures.add(pool.submit(task));
        }

        ready.await();
        start.countDown();

        int successCount = 0;
        int conflictCount = 0;
        for (Future<Integer> f : futures) {
            int code = f.get();
            if (code == 201) {
                successCount++;
            } else if (code == 409) {
                conflictCount++;
            } else {
                fail("Mã HTTP không mong đợi: " + code);
            }
        }
        pool.shutdown();

        assertEquals(5, successCount, "Phải bán đúng 5 vé bằng số ghế ban đầu");
        assertEquals(10, conflictCount, "10 yêu cầu còn lại phải nhận 409 NOT_ENOUGH_SEATS");
        assertEquals(0, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());
    }

    @Test
    void showtimeVaCustomerApiCoBan() throws Exception {
        mvc.perform(get("/api/showtimes/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.movieTitle").isNotEmpty())
                .andExpect(jsonPath("$.roomName").isNotEmpty());

        mvc.perform(get("/api/customers?page=-1&size=10"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
    }

    private Showtime taoSuatChieuTest(long price, int seats) {
        Showtime s = new Showtime();
        s.setMovie(movieRepository.findById(1L).orElseThrow());
        s.setRoom(roomRepository.findById(1L).orElseThrow());
        s.setStartTime(LocalDateTime.of(2026, 12, 20, 19, 0, 0));
        s.setPrice(price);
        s.setAvailableSeats(seats);
        return showtimeRepository.save(s);
    }
}
