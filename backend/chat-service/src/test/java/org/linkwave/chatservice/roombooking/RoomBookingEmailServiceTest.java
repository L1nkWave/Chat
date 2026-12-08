package org.linkwave.chatservice.roombooking;

import jakarta.mail.Message;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.mail.javamail.JavaMailSender;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
class RoomBookingEmailServiceTest {

    @Mock
    private JavaMailSender mailSender;

    private RoomBookingEmailService emailService;
    private MimeMessage mimeMessage;

    @BeforeEach
    void setUp() throws Exception {
        emailService = new RoomBookingEmailService(mailSender);
        ReflectionTestUtils.setField(emailService, "mailTo", "booking-office@sgu.edu.vn");
        ReflectionTestUtils.setField(emailService, "mailFrom", "sgu-bot@sgu.edu.vn");
        ReflectionTestUtils.setField(emailService, "publicBaseUrl", "https://chat.example.edu.vn/");

        mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        lenient().when(mailSender.createMimeMessage()).thenReturn(mimeMessage);
    }

    @Test
    void sendRequest_validBooking_sendsEmailWithRequesterContactAndDecisionLinks() throws Exception {
        RoomBooking booking = booking();

        emailService.sendRequest(
                booking,
                "Nguyen Van A",
                "0901234567",
                "raw+/token=",
                72L
        );

        verify(mailSender).send(mimeMessage);
        assertEquals("sgu-bot@sgu.edu.vn", mimeMessage.getFrom()[0].toString());
        assertEquals("booking-office@sgu.edu.vn",
                mimeMessage.getRecipients(Message.RecipientType.TO)[0].toString());
        assertEquals("Yêu cầu đặt phòng họp #RB-001", mimeMessage.getSubject());

        String allText = extractText(readSerializedMessage());
        assertTrue(allText.contains("Nguyen Van A"));
        assertTrue(allText.contains("lecturer.a"));
        assertTrue(allText.contains("0901234567"));
        assertTrue(allText.contains("08/12/2026"));
        assertTrue(allText.contains("15:00"));
        assertTrue(allText.contains("17:00"));
        assertTrue(allText.contains("50"));
        assertTrue(allText.contains("token=raw%2B%2Ftoken%3D&action=APPROVE"));
        assertTrue(allText.contains("token=raw%2B%2Ftoken%3D&action=REJECT"));
        assertTrue(allText.contains("72 giờ"));

        // The email itself must only link to a read-only GET preview page.
        // The decision POST form is rendered by the application after the link is opened.
        String html = extractHtml(readSerializedMessage());
        assertTrue(html.contains("href=\"https://chat.example.edu.vn/api/v1/room-bookings/respond?token=raw%2B%2Ftoken%3D&amp;action=APPROVE\""));
        assertTrue(html.contains("href=\"https://chat.example.edu.vn/api/v1/room-bookings/respond?token=raw%2B%2Ftoken%3D&amp;action=REJECT\""));
        assertFalse(html.toLowerCase().contains("<form"));
    }

    @Test
    void sendRequest_htmlEscapesRequesterProvidedFields() throws Exception {
        emailService.sendRequest(booking(), "<script>alert(1)</script>", "<b>0900</b>", "token", 72L);

        String html = extractHtml(readSerializedMessage());
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;"));
        assertTrue(html.contains("&lt;b&gt;0900&lt;/b&gt;"));
        assertFalse(html.contains("<script>alert(1)</script>"));
    }

    @Test
    void sendRequest_missingRequesterContact_usesSafeFallbackValues() throws Exception {
        RoomBooking booking = booking();
        booking.setRequesterUsername(null);

        emailService.sendRequest(booking, " ", null, "token", 72L);

        String allText = extractText(readSerializedMessage());
        assertTrue(allText.contains("ID 42"));
        assertTrue(allText.contains("Chưa cập nhật trong hồ sơ"));
        assertTrue(allText.contains("Không có"));
    }

    @Test
    void sendRequest_missingMailConfiguration_throwsBeforeCreatingMessage() {
        ReflectionTestUtils.setField(emailService, "mailTo", " ");

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> emailService.sendRequest(booking(), "Nguyen Van A", "0901234567", "token", 72L));

        assertTrue(error.getMessage().contains("Thiếu cấu hình email đặt phòng"));
        verify(mailSender, never()).createMimeMessage();
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    private static RoomBooking booking() {
        return RoomBooking.builder()
                .id("RB-001")
                .requesterId(42L)
                .requesterUsername("lecturer.a")
                .date(LocalDate.of(2026, 12, 8))
                .startTime(LocalTime.of(15, 0))
                .durationMinutes(120)
                .attendeeCount(50)
                .status(RoomBookingStatus.PENDING)
                .build();
    }

    /**
     * Read back the serialized MIME message rather than inspecting only the
     * in-memory object. This mirrors what an SMTP server actually receives.
     */
    private MimeMessage readSerializedMessage() throws Exception {
        mimeMessage.saveChanges();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        mimeMessage.writeTo(output);
        return new MimeMessage(Session.getInstance(new Properties()),
                new ByteArrayInputStream(output.toByteArray()));
    }

    private static String extractText(Part part) throws Exception {
        return extractMimeType(part, "text/plain");
    }

    private static String extractHtml(Part part) throws Exception {
        return extractMimeType(part, "text/html");
    }

    private static String extractMimeType(Part part, String expectedMimeType) throws Exception {
        Object content = part.getContent();
        if (content instanceof Multipart multipart) {
            StringBuilder result = new StringBuilder();
            for (int i = 0; i < multipart.getCount(); i++) {
                String childContent = extractMimeType(multipart.getBodyPart(i), expectedMimeType);
                if (!childContent.isEmpty()) {
                    result.append(childContent).append('\n');
                }
            }
            return result.toString();
        }

        if (part.isMimeType(expectedMimeType)) {
            return content == null ? "" : content.toString();
        }
        return "";
    }

}
