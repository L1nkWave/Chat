package org.linkwave.chatservice.roombooking;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;

class RoomBookingCommandParserTest {

    private final RoomBookingCommandParser parser = new RoomBookingCommandParser();
    private final LocalDate today = LocalDate.of(2026, 12, 6);

    @Test
    void parse_validCommandWithoutYear_usesCurrentYear() {
        final var request = parser.parse("/datphong -ngay=07/12 -gio=15:00 -soluong=50", today);

        assertEquals(LocalDate.of(2026, 12, 7), request.date());
        assertEquals(LocalTime.of(15, 0), request.startTime());
        assertEquals(50, request.attendeeCount());
        assertNull(request.durationMinutes());
    }

    @Test
    void parse_validCommandWithYear_acceptsExplicitYear() {
        final var request = parser.parse("/datphong -soluong=50 -gio=15:00 -ngay=07/12/2027", today);

        assertEquals(LocalDate.of(2027, 12, 7), request.date());
    }

    @Test
    void parse_optionalDuration_isAccepted() {
        final var request = parser.parse(
                "/datphong -ngay=07/12 -gio=15:00 -soluong=50 -thoiluong=90", today);

        assertEquals(90, request.durationMinutes());
    }

    @Test
    void parse_invalidCalendarDate_throwsHelpfulException() {
        final var error = assertThrows(IllegalArgumentException.class,
                () -> parser.parse("/datphong -ngay=31/02 -gio=15:00 -soluong=50", today));

        assertTrue(error.getMessage().contains("Ngày không hợp lệ"));
    }

    @Test
    void parse_missingArgument_throwsSyntaxException() {
        final var error = assertThrows(IllegalArgumentException.class,
                () -> parser.parse("/datphong -ngay=07/12 -gio=15:00", today));

        assertTrue(error.getMessage().contains("Thiếu tham số -soluong"));
    }

    @Test
    void parse_unknownArgument_isRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> parser.parse("/datphong -ngay=07/12 -gio=15:00 -soluong=50 -phong=A101", today));
    }

    @Test
    void parse_duplicateArgument_isRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> parser.parse("/datphong -ngay=07/12 -ngay=08/12 -gio=15:00 -soluong=50", today));
    }

    @Test
    void parse_invalidTime_isRejected() {
        final var error = assertThrows(IllegalArgumentException.class,
                () -> parser.parse("/datphong -ngay=07/12 -gio=25:00 -soluong=50", today));

        assertTrue(error.getMessage().contains("Giờ không hợp lệ"));
    }

    @Test
    void parse_nonPositiveAttendeeCount_isRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> parser.parse("/datphong -ngay=07/12 -gio=15:00 -soluong=0", today));
    }
}
