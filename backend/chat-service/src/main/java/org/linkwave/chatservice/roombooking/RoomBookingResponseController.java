package org.linkwave.chatservice.roombooking;

import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@RestController
@RequestMapping("/api/v1/room-bookings")
@RequiredArgsConstructor
public class RoomBookingResponseController {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private final RoomBookingService service;

    /** Email scanners may open this page; it is deliberately read-only until the form is submitted. */
    @GetMapping(value = "/respond", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> preview(@RequestParam String token, @RequestParam String action) {
        try {
            final RoomBooking booking = service.preview(token);
            final RoomBookingDecision decision = parseDecision(action);
            return html(HttpStatus.OK, formPage(booking, token, decision, null));
        } catch (IllegalArgumentException e) {
            return html(HttpStatus.BAD_REQUEST, messagePage("Liên kết không hợp lệ", e.getMessage()));
        } catch (IllegalStateException e) {
            return html(HttpStatus.GONE, messagePage("Không thể xử lý yêu cầu", e.getMessage()));
        }
    }

    @PostMapping(value = "/respond", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> submit(@RequestParam String token,
                                         @RequestParam String action,
                                         @RequestParam(required = false) String room) {
        try {
            final RoomBookingDecision decision = parseDecision(action);
            final RoomBooking updated = service.respond(token, decision, room);
            final String detail = decision == RoomBookingDecision.APPROVE
                    ? "Đã xác nhận đồng ý. Phòng " + updated.getRoom() + " đã được gửi về SGU Bot."
                    : "Đã xác nhận từ chối yêu cầu đặt phòng. SGU Bot đã được thông báo.";
            return html(HttpStatus.OK, messagePage("Đã ghi nhận phản hồi", detail));
        } catch (IllegalArgumentException e) {
            // Nếu số phòng chưa hợp lệ, render lại biểu mẫu để có thể sửa mà không tạo yêu cầu mới.
            try {
                final RoomBookingDecision decision = parseDecision(action);
                final RoomBooking booking = service.preview(token);
                return html(HttpStatus.BAD_REQUEST, formPage(booking, token, decision, e.getMessage()));
            } catch (RuntimeException ignored) {
                return html(HttpStatus.BAD_REQUEST, messagePage("Thông tin chưa hợp lệ", e.getMessage()));
            }
        } catch (IllegalStateException e) {
            return html(HttpStatus.GONE, messagePage("Không thể xử lý yêu cầu", e.getMessage()));
        }
    }

    private static RoomBookingDecision parseDecision(String value) {
        try {
            return RoomBookingDecision.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Thao tác phải là APPROVE hoặc REJECT.");
        }
    }

    private static String formPage(RoomBooking booking, String token, RoomBookingDecision decision, String error) {
        final String title = decision == RoomBookingDecision.APPROVE ? "Chấp thuận đặt phòng" : "Từ chối đặt phòng";
        final String formControl = decision == RoomBookingDecision.APPROVE
                ? "<label for=\"room\">Số phòng phù hợp</label>"
                    + "<input id=\"room\" name=\"room\" maxlength=\"32\" required "
                    + "placeholder=\"Ví dụ: B.203\" style=\"display:block;width:100%%;padding:10px;margin:8px 0 18px\">"
                    + "<button type=\"submit\">Xác nhận đồng ý</button>"
                : "<p>Bạn có chắc chắn muốn từ chối yêu cầu này không?</p>"
                    + "<button type=\"submit\" style=\"background:#a52a2a\">Xác nhận từ chối</button>";
        final String errorHtml = error == null ? "" : "<p role=\"alert\">" + escape(error) + "</p>";
        return page(title, """
                <p><b>Mã yêu cầu:</b> %s</p>
                <p><b>Người yêu cầu:</b> %s (ID %d)</p>
                <p><b>Ngày:</b> %s</p>
                <p><b>Thời gian:</b> %s – %s</p>
                <p><b>Số lượng sinh viên:</b> %d</p>
                %s
                <!-- This page is served by the API Gateway; the POST therefore stays same-origin. -->
                <form method="post" action="/api/v1/room-bookings/respond">
                  <input type="hidden" name="token" value="%s">
                  <input type="hidden" name="action" value="%s">
                  %s
                </form>
                """.formatted(escape(booking.getId()), escape(booking.getRequesterUsername()),
                booking.getRequesterId(), booking.getDate().format(DATE), booking.getStartTime().format(TIME),
                booking.getStartTime().plusMinutes(booking.getDurationMinutes()).format(TIME),
                booking.getAttendeeCount(), errorHtml, escape(token), decision.name(), formControl));
    }

    private static String messagePage(String title, String detail) {
        return page(title, "<p>" + escape(detail) + "</p>");
    }

    private static String page(String title, String body) {
        return """
                <!doctype html><html lang="vi"><head><meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>%s</title>
                <style>
                  body{font-family:Arial,sans-serif;background:#f5f6f8;color:#222;margin:0;padding:28px}
                  main{max-width:560px;margin:30px auto;background:white;padding:28px;border-radius:10px}
                  button{border:0;border-radius:5px;padding:12px 18px;background:#176b43;color:white;cursor:pointer}
                  label{font-weight:bold}p{line-height:1.5}
                </style></head><body><main><h2>%s</h2>%s</main></body></html>
                """.formatted(escape(title), escape(title), body);
    }

    private static ResponseEntity<String> html(HttpStatus status, String body) {
        return ResponseEntity.status(status)
                .contentType(new MediaType("text", "html", StandardCharsets.UTF_8))
                .cacheControl(CacheControl.noStore())
                .header("Referrer-Policy", "no-referrer")
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy",
                        "default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; "
                                + "frame-ancestors 'none'; base-uri 'none'")
                .body(body);
    }

    private static String escape(String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value);
    }
}
