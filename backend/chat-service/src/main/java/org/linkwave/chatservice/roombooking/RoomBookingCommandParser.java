package org.linkwave.chatservice.roombooking;

import org.springframework.stereotype.Component;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class RoomBookingCommandParser {

    private static final Pattern OPTION = Pattern.compile("^-([a-z]+)=(.+)$", Pattern.CASE_INSENSITIVE);
    private static final DateTimeFormatter DATE_WITH_YEAR = DateTimeFormatter.ofPattern("dd/MM/uuuu")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final Set<String> REQUIRED = Set.of("ngay", "gio", "soluong");
    private static final Set<String> OPTIONAL = Set.of("thoiluong");
    private static final String SYNTAX = "Sai cú pháp. Dùng:\n/datphong -ngay=dd/MM -gio=HH:mm -soluong=<số sinh viên> [-thoiluong=<phút>]\n"
            + "Có thể ghi ngày kèm năm, ví dụ -ngay=07/12/2026. Nếu bỏ -thoiluong, hệ thống dùng thời lượng mặc định.";

    public BookingRequest parse(String input, LocalDate today) {
        if (input == null || input.isBlank()) {
            throw new IllegalArgumentException(SYNTAX);
        }

        final String[] parts = input.trim().split("\\s+");
        if (parts.length < 2 || !"/datphong".equalsIgnoreCase(parts[0])) {
            throw new IllegalArgumentException(SYNTAX);
        }

        final Map<String, String> options = new HashMap<>();
        for (int i = 1; i < parts.length; i++) {
            final Matcher matcher = OPTION.matcher(parts[i]);
            if (!matcher.matches()) {
                throw new IllegalArgumentException("Tham số không hợp lệ: " + parts[i] + "\n" + SYNTAX);
            }
            final String key = matcher.group(1).toLowerCase(Locale.ROOT);
            if (!REQUIRED.contains(key) && !OPTIONAL.contains(key)) {
                throw new IllegalArgumentException("Tham số không được hỗ trợ: -" + key + "\n" + SYNTAX);
            }
            if (options.putIfAbsent(key, matcher.group(2)) != null) {
                throw new IllegalArgumentException("Tham số -" + key + " bị lặp.\n" + SYNTAX);
            }
        }

        for (String key : REQUIRED) {
            if (!options.containsKey(key)) {
                throw new IllegalArgumentException("Thiếu tham số -" + key + ".\n" + SYNTAX);
            }
        }

        final LocalDate date = parseDate(options.get("ngay"), today);
        final LocalTime time = parseTime(options.get("gio"));
        final int attendees;
        try {
            attendees = Integer.parseInt(options.get("soluong"));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("-soluong phải là số nguyên dương.");
        }
        if (attendees <= 0) {
            throw new IllegalArgumentException("-soluong phải lớn hơn 0.");
        }

        Integer durationMinutes = null;
        if (options.containsKey("thoiluong")) {
            try {
                durationMinutes = Integer.parseInt(options.get("thoiluong"));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("-thoiluong phải là số phút nguyên.");
            }
            if (durationMinutes < 15 || durationMinutes > 480) {
                throw new IllegalArgumentException("-thoiluong phải trong khoảng từ 15 đến 480 phút.");
            }
        }

        return new BookingRequest(date, time, attendees, durationMinutes);
    }

    private LocalDate parseDate(String value, LocalDate today) {
        try {
            final LocalDate parsed;
            if (value.matches("\\d{2}/\\d{2}")) {
                final String[] dateParts = value.split("/");
                parsed = LocalDate.of(today.getYear(), Integer.parseInt(dateParts[1]), Integer.parseInt(dateParts[0]));
            } else if (value.matches("\\d{2}/\\d{2}/\\d{4}")) {
                parsed = LocalDate.parse(value, DATE_WITH_YEAR);
            } else {
                throw new DateTimeParseException("invalid date format", value, 0);
            }
            return parsed;
        } catch (DateTimeException | NumberFormatException e) {
            throw new IllegalArgumentException("Ngày không hợp lệ. Hãy dùng dd/MM hoặc dd/MM/yyyy, ví dụ 07/12.");
        }
    }

    private LocalTime parseTime(String value) {
        try {
            if (!value.matches("\\d{2}:\\d{2}")) {
                throw new DateTimeParseException("invalid time format", value, 0);
            }
            return LocalTime.parse(value, TIME);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Giờ không hợp lệ. Hãy dùng định dạng 24 giờ HH:mm, ví dụ 15:00.");
        }
    }

    public record BookingRequest(LocalDate date, LocalTime startTime, int attendeeCount, Integer durationMinutes) {
    }
}
