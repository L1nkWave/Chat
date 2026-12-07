package org.linkwave.chatservice.roombooking;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RoomBookingServiceEmailTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter COMMAND_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Mock
    private RoomBookingRepository repository;

    @Mock
    private RoomBookingEmailService emailService;

    @Mock
    private BotNotificationService botNotificationService;

    @Mock
    private MongoTemplate mongoTemplate;

    private RoomBookingService roomBookingService;

    @BeforeEach
    void setUp() {
        roomBookingService = new RoomBookingService(
                new RoomBookingCommandParser(), repository, emailService,
                botNotificationService, mongoTemplate);
        ReflectionTestUtils.setField(roomBookingService, "defaultDurationMinutes", 120);
        ReflectionTestUtils.setField(roomBookingService, "maxAttendees", 2000);
        ReflectionTestUtils.setField(roomBookingService, "responseTokenTtlHours", 72L);
    }

    @Test
    void requestBooking_validRequest_savesPendingBookingAndSendsEmailWithRawToken() {
        AtomicInteger saveCount = new AtomicInteger();
        when(repository.save(any(RoomBooking.class))).thenAnswer(invocation -> {
            RoomBooking booking = invocation.getArgument(0);
            if (saveCount.getAndIncrement() == 0) {
                booking.setId("RB-001");
            }
            return booking;
        });

        String result = roomBookingService.requestBooking(
                42L,
                "lecturer.a",
                "Nguyen Van A",
                "0901234567",
                validCommand()
        );

        ArgumentCaptor<RoomBooking> bookingCaptor = ArgumentCaptor.forClass(RoomBooking.class);
        ArgumentCaptor<String> rawTokenCaptor = ArgumentCaptor.forClass(String.class);
        verify(repository).save(bookingCaptor.capture());
        verify(emailService).sendRequest(
                same(bookingCaptor.getValue()),
                eq("Nguyen Van A"),
                eq("0901234567"),
                rawTokenCaptor.capture(),
                eq(72L)
        );

        RoomBooking savedBooking = bookingCaptor.getValue();
        assertEquals("RB-001", savedBooking.getId());
        assertEquals(RoomBookingStatus.PENDING, savedBooking.getStatus());
        assertNotNull(savedBooking.getResponseTokenHash());
        assertNotNull(savedBooking.getResponseTokenExpiresAt());
        assertFalse(rawTokenCaptor.getValue().isBlank());
        assertNotEquals(rawTokenCaptor.getValue(), savedBooking.getResponseTokenHash());
        assertTrue(result.contains("Đã gửi yêu cầu đặt phòng họp"));
        assertTrue(result.contains("RB-001"));
        verifyNoInteractions(botNotificationService);
    }

    @Test
    void requestBooking_mailServerFails_marksBookingEmailFailedAndInvalidatesResponseToken() {
        AtomicInteger saveCount = new AtomicInteger();
        AtomicReference<RoomBookingStatus> firstSaveStatus = new AtomicReference<>();
        AtomicReference<RoomBookingStatus> secondSaveStatus = new AtomicReference<>();

        when(repository.save(any(RoomBooking.class))).thenAnswer(invocation -> {
            RoomBooking booking = invocation.getArgument(0);
            if (saveCount.getAndIncrement() == 0) {
                booking.setId("RB-002");
                firstSaveStatus.set(booking.getStatus());
            } else {
                secondSaveStatus.set(booking.getStatus());
            }
            return booking;
        });
        doThrow(new MailSendException("SMTP server unavailable"))
                .when(emailService).sendRequest(any(), any(), any(), anyString(), anyLong());

        String result = roomBookingService.requestBooking(
                42L, "lecturer.a", "Nguyen Van A", "0901234567", validCommand());

        ArgumentCaptor<RoomBooking> bookingCaptor = ArgumentCaptor.forClass(RoomBooking.class);
        verify(repository, times(2)).save(bookingCaptor.capture());
        RoomBooking finalBooking = bookingCaptor.getValue();

        assertEquals(RoomBookingStatus.PENDING, firstSaveStatus.get());
        assertEquals(RoomBookingStatus.EMAIL_FAILED, secondSaveStatus.get());
        assertEquals(RoomBookingStatus.EMAIL_FAILED, finalBooking.getStatus());
        assertNull(finalBooking.getResponseTokenHash());
        assertNull(finalBooking.getResponseTokenExpiresAt());
        assertTrue(result.contains("Không thể gửi email"));
        verify(emailService).sendRequest(any(), any(), any(), anyString(), eq(72L));
        verifyNoInteractions(botNotificationService);
    }

    @Test
    void requestBooking_invalidCommand_doesNotSaveOrSendEmail() {
        String result = roomBookingService.requestBooking(
                42L, "lecturer.a", "Nguyen Van A", "0901234567",
                "/datphong -ngay=khong-hop-le -gio=15:00 -soluong=50");

        assertTrue(result.contains("Ngày không hợp lệ"));
        verifyNoInteractions(repository, emailService, botNotificationService);
    }

    @Test
    void requestBooking_emailConfigurationFailure_marksBookingEmailFailed() {
        AtomicInteger saveCount = new AtomicInteger();
        when(repository.save(any(RoomBooking.class))).thenAnswer(invocation -> {
            RoomBooking booking = invocation.getArgument(0);
            if (saveCount.getAndIncrement() == 0) {
                booking.setId("RB-003");
            }
            return booking;
        });
        doThrow(new IllegalStateException("Thiếu cấu hình email đặt phòng"))
                .when(emailService).sendRequest(any(), any(), any(), anyString(), anyLong());

        String result = roomBookingService.requestBooking(
                42L, "lecturer.a", "Nguyen Van A", "0901234567", validCommand());

        assertTrue(result.contains("Không thể gửi email"));
        verify(repository, times(2)).save(any(RoomBooking.class));
        verify(emailService).sendRequest(any(), any(), any(), anyString(), eq(72L));
    }

    private static String validCommand() {
        LocalDate bookingDate = LocalDate.now(ZONE).plusDays(2);
        return "/datphong -ngay=" + bookingDate.format(COMMAND_DATE)
                + " -gio=15:00 -soluong=50";
    }
}
