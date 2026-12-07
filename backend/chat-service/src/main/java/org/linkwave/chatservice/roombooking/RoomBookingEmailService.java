package org.linkwave.chatservice.roombooking;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;

@Service
@RequiredArgsConstructor
public class RoomBookingEmailService {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final JavaMailSender mailSender;

    @Value("${room-booking.mail-to:}")
    private String mailTo;

    @Value("${room-booking.mail-from:}")
    private String mailFrom;

    @Value("${room-booking.public-base-url:}")
    private String publicBaseUrl;

    public void sendRequest(RoomBooking booking, String requesterName, String requesterPhone,
                            String rawToken, long tokenTtlHours) {
        if (isBlank(mailTo) || isBlank(mailFrom) || isBlank(publicBaseUrl)) {
            throw new IllegalStateException("Thiếu cấu hình email đặt phòng (ROOM_BOOKING_EMAIL_TO, "
                    + "ROOM_BOOKING_EMAIL_FROM, ROOM_BOOKING_PUBLIC_BASE_URL).");
        }

        final String baseUrl = publicBaseUrl.replaceAll("/+$", "");
        final String encodedToken = URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
        // Email links are GET-only previews. The actual decision is submitted by
        // a POST form rendered by RoomBookingResponseController on this same origin.
        final String approveUrl = baseUrl + "/api/v1/room-bookings/respond?token=" + encodedToken + "&action=APPROVE";
        final String rejectUrl = baseUrl + "/api/v1/room-bookings/respond?token=" + encodedToken + "&action=REJECT";
        final String approveUrlHtml = HtmlUtils.htmlEscape(approveUrl);
        final String rejectUrlHtml = HtmlUtils.htmlEscape(rejectUrl);

        final String requesterNameText = valueOr(requesterName,
                valueOr(booking.getRequesterUsername(), "ID " + booking.getRequesterId()));
        final String requesterUsernameText = valueOr(booking.getRequesterUsername(), "Không có");
        final String requesterPhoneText = valueOr(requesterPhone, "Chưa cập nhật trong hồ sơ");
        final String requesterNameHtml = HtmlUtils.htmlEscape(requesterNameText);
        final String requesterUsernameHtml = HtmlUtils.htmlEscape(requesterUsernameText);
        final String requesterPhoneHtml = HtmlUtils.htmlEscape(requesterPhoneText);
        final String bookingId = HtmlUtils.htmlEscape(booking.getId());
        final String date = booking.getDate().format(DATE);
        final String start = booking.getStartTime().format(TIME);
        final String end = booking.getStartTime().plusMinutes(booking.getDurationMinutes()).format(TIME);
        final String subject = "Yêu cầu đặt phòng họp #" + booking.getId();

        final String html = """
                <!doctype html>
                <html lang="vi"><head><meta charset="UTF-8"></head>
                <body style="font-family:Arial,sans-serif;color:#222;line-height:1.55">
                  <h2>Yêu cầu đặt phòng họp</h2>
                  <p>SGU Bot nhận được yêu cầu đặt phòng với thông tin sau:</p>
                  <table cellpadding="7" cellspacing="0" style="border-collapse:collapse">
                    <tr><td><b>Mã yêu cầu</b></td><td>%s</td></tr>
                    <tr><td><b>Người yêu cầu</b></td><td>%s</td></tr>
                    <tr><td><b>Tên đăng nhập</b></td><td>%s (ID %d)</td></tr>
                    <tr><td><b>Số điện thoại</b></td><td>%s</td></tr>
                    <tr><td><b>Ngày</b></td><td>%s</td></tr>
                    <tr><td><b>Thời gian</b></td><td>%s – %s</td></tr>
                    <tr><td><b>Số lượng sinh viên</b></td><td>%d</td></tr>
                  </table>
                  <p>Vui lòng chọn phương án xử lý:</p>
                  <p><a href="%s" style="display:inline-block;background:#176b43;color:#fff;padding:11px 18px;text-decoration:none;border-radius:5px">Đồng ý và nhập số phòng</a></p>
                  <p><a href="%s" style="display:inline-block;background:#a52a2a;color:#fff;padding:11px 18px;text-decoration:none;border-radius:5px">Từ chối yêu cầu</a></p>
                  <p style="font-size:12px;color:#666">Liên kết có thời hạn %d giờ. Mở liên kết chưa làm thay đổi yêu cầu; cần xác nhận trên trang tiếp theo.</p>
                </body></html>
                """.formatted(bookingId, requesterNameHtml, requesterUsernameHtml, booking.getRequesterId(),
                requesterPhoneHtml, date, start, end, booking.getAttendeeCount(),
                approveUrlHtml, rejectUrlHtml, tokenTtlHours);

        final String text = "Yêu cầu đặt phòng họp #" + booking.getId() + "\n"
                + "Người yêu cầu: " + requesterNameText + "\n"
                + "Tên đăng nhập: " + requesterUsernameText + " (ID " + booking.getRequesterId() + ")\n"
                + "Số điện thoại: " + requesterPhoneText + "\n"
                + "Ngày: " + date + "\nThời gian: " + start + " - " + end + "\n"
                + "Số lượng sinh viên: " + booking.getAttendeeCount() + "\n\n"
                + "Liên kết có hiệu lực " + tokenTtlHours + " giờ.\n"
                + "Đồng ý và nhập phòng: " + approveUrl + "\nTừ chối: " + rejectUrl;

        try {
            final MimeMessage message = mailSender.createMimeMessage();
            final MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(mailFrom);
            helper.setTo(mailTo);
            helper.setSubject(subject);
            helper.setText(text, html);
            mailSender.send(message);
        } catch (MessagingException e) {
            throw new IllegalStateException("Không thể tạo email yêu cầu đặt phòng.", e);
        }
    }

    private static String valueOr(String value, String fallback) {
        return isBlank(value) ? fallback : value;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
