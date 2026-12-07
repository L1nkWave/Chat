package org.linkwave.chatservice.bot;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.linkwave.chatservice.api.ws.BotMessageNotification;
import org.linkwave.chatservice.api.ws.WSServiceClient;
import org.linkwave.chatservice.chat.ChatNotFoundException;
import org.linkwave.chatservice.chat.ChatService;
import org.linkwave.chatservice.common.RequestInitiator;
import org.linkwave.chatservice.message.MessageDto;
import org.linkwave.chatservice.message.MessageService;
import org.linkwave.chatservice.message.text.NewTextMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.lang.NonNull;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static java.util.stream.Collectors.toSet;
import static org.linkwave.chatservice.common.RequestUtils.userDetails;
import org.linkwave.chatservice.chat.duo.NewChatRequest;
import org.linkwave.chatservice.roombooking.RoomBookingBotHandler;

/**
 * Trợ lý hệ thống. Chỉ phản hồi trong chat 1-1 giữa người dùng và tài khoản bot.
 * Lệnh bắt đầu bằng "/". Danh sách lệnh lọc theo vai trò của người gọi.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BotService {

    private static final String BOT_NAME = "SGU Bot";
    private static final Set<String> STUDENT_OR_LECTURER = Set.of("ROLE_STUDENT", "ROLE_LECTURER");

    private final ChatService chatService;
    private final MessageService messageService;
    private final WSServiceClient wsClient;
    private final AcademicBotHandler academic;
    private final RoomBookingBotHandler roomBooking;

    /** ID tài khoản bot trong bảng users. 0 nghĩa là tắt bot. */
    @Value("${bot.user-id:0}")
    private Long botUserId;

    /** Lệnh và vai trò được phép. Tập rỗng nghĩa là mọi tài khoản đều dùng được. */
    private record Command(String name, Set<String> roles, String description) {
    }

    private static final List<Command> COMMANDS = List.of(
            new Command("/help", Set.of(), "Xem danh sách lệnh"),
            new Command("/tkb", STUDENT_OR_LECTURER, "Thời khóa biểu"),
            new Command("/lichthi", STUDENT_OR_LECTURER, "Lịch thi"),
            new Command("/lop", STUDENT_OR_LECTURER, "Các lớp/nhóm của tôi"),
            new Command("/lichgac", Set.of("ROLE_LECTURER"), "Lịch gác thi"),
            new Command("/datphong", Set.of("ROLE_LECTURER", "ROLE_ADMIN", "ROLE_ROOT"), "Yêu cầu đặt phòng họp"),
            new Command("/lichhop", Set.of("ROLE_LECTURER", "ROLE_ADMIN", "ROLE_ROOT"), "Lịch phòng họp đã được xác nhận"),
            new Command("/baocao", Set.of("ROLE_ADMIN", "ROLE_ROOT"), "Báo cáo chờ xử lý"),
            new Command("/role", Set.of("ROLE_ROOT"), "Gán/thu hồi vai trò")
    );

    /**
     * Gọi sau khi tin nhắn của người dùng đã được lưu. Không ném lỗi ra ngoài,
     * để lỗi của bot không làm hỏng tin nhắn gốc.
     */
    public void onUserMessage(@NonNull RequestInitiator initiator, String chatId, String text) {
        try {
            if (text == null || !text.startsWith("/")) {
                return;
            }
            if (botUserId == null || botUserId == 0L) {
                log.warn("Lệnh \"{}\" bị bỏ qua: bot.user-id chưa được cấu hình (biến BOT_USER_ID)", text);
                return;
            }
            if (initiator.userId().equals(botUserId)) {
                return;
            }
            if (!isBotDuoChat(chatId)) {
                log.warn("Lệnh \"{}\" bị bỏ qua: chat {} không phải chat với bot có id {}. Kiểm tra BOT_USER_ID",
                        text, chatId, botUserId);
                return;
            }

            final String reply = answer(text.trim(), currentAuthorities(), initiator.userId(), userDetails().username(), initiator.bearer());
            final MessageDto sent = messageService.saveTextMessage(botUserId, chatId, new NewTextMessage(reply));

            wsClient.notifyBotMessage(initiator.bearer(), new BotMessageNotification(
                    sent.getId(), chatId, botUserId, BOT_NAME, reply, Instant.now().truncatedTo(ChronoUnit.MILLIS)));
        } catch (RuntimeException e) {
            log.warn("bot failed to answer in chat {}: {}", chatId, e.getMessage());
        }
    }

    String answer(String input, Set<String> authorities, Long userId, String username, String bearer) {
        final String name = input.split("\\s+")[0].toLowerCase(Locale.ROOT);

        if (name.equals("/help")) {
            return helpText(authorities);
        }

        final Command command = COMMANDS.stream()
                .filter(c -> c.name().equals(name))
                .findFirst()
                .orElse(null);
        if (command == null) {
            return "Không nhận ra lệnh \"" + name + "\". Gõ /help để xem danh sách lệnh.";
        }
        if (!allowed(command, authorities)) {
            return "Bạn không có quyền sử dụng lệnh này.";
        }
        // Dữ liệu lấy theo người gọi (lớp hoặc mã giảng viên), không nhận tham số từ tin nhắn
        return switch (command.name()) {
            case "/tkb" -> academic.timetable(userId);
            case "/lichthi" -> academic.exams(userId);
            case "/lop" -> academic.classes(userId);
            case "/lichgac" -> academic.duties(userId);
            case "/datphong" -> roomBooking.request(userId, username, bearer, input);
            case "/lichhop" -> roomBooking.upcoming(userId);
            default -> "Lệnh " + command.name() + " đang được phát triển.";
        };
    }

    private String helpText(Set<String> authorities) {
        final StringBuilder sb = new StringBuilder("Các lệnh bạn có thể dùng:");
        for (Command command : COMMANDS) {
            if (allowed(command, authorities)) {
                sb.append("\n").append(command.name()).append(" - ").append(command.description());
            }
        }
        return sb.toString();
    }

    private boolean allowed(Command command, Set<String> authorities) {
        return command.roles().isEmpty() || command.roles().stream().anyMatch(authorities::contains);
    }

    /** Gửi cảnh báo vào chat riêng với bot (tạo chat nếu chưa có). Không ném lỗi ra ngoài. */
    public void warnUser(@NonNull RequestInitiator initiator, String text) {
        try {
            if (botUserId == null || botUserId == 0L) {
                return;
            }
            final String chatId = findOrCreateBotChat(initiator);
            final MessageDto sent = messageService.saveTextMessage(botUserId, chatId, new NewTextMessage(text));
            wsClient.notifyBotMessage(initiator.bearer(), new BotMessageNotification(
                    sent.getId(), chatId, botUserId, BOT_NAME, text, Instant.now().truncatedTo(ChronoUnit.MILLIS)));
        } catch (RuntimeException e) {
            log.warn("bot failed to send warning to user {}: {}", initiator.userId(), e.getMessage());
        }
    }

    private String findOrCreateBotChat(RequestInitiator initiator) {
        try {
            return chatService.findChat(initiator.userId(), botUserId).getId();
        } catch (ChatNotFoundException e) {
            return chatService.createChat(initiator, new NewChatRequest(botUserId)).getId();
        }
    }

    /** Cảnh báo người vi phạm theo quyết định của admin. Bỏ qua nếu người đó chưa có chat với bot. */
    public void warnAuthor(Long authorId, String bearer, String text) {
        try {
            if (botUserId == null || botUserId == 0L || authorId == null) {
                return;
            }
            final String chatId = findOrCreateBotChat(authorId, bearer);
            final MessageDto sent = messageService.saveTextMessage(botUserId, chatId, new NewTextMessage(text));
            wsClient.notifyBotMessage(bearer, new BotMessageNotification(
                    sent.getId(), chatId, botUserId, BOT_NAME, text, Instant.now().truncatedTo(ChronoUnit.MILLIS)));
        } catch (RuntimeException e) {
            log.warn("bot failed to warn author {}: {}", authorId, e.getMessage());
        }
    }

    /** Chưa có chat với bot thì tạo, rồi đăng ký người đó nhận realtime. */
    private String findOrCreateBotChat(Long userId, String bearer) {
        try {
            return chatService.findChat(userId, botUserId).getId();
        } catch (ChatNotFoundException e) {
            final String chatId = chatService.createBotChat(userId, botUserId).getId();
            wsClient.addMember(bearer, chatId, userId);
            return chatId;
        }
    }

    /** Chat riêng với trợ lý hệ thống: không được xóa đoạn chat. */
    public boolean isBotChat(String chatId) {
        return botUserId != null && botUserId != 0L && isBotDuoChat(chatId);
    }

    private boolean isBotDuoChat(String chatId) {
        try {
            chatService.findDuoChat(chatId);
        } catch (ChatNotFoundException e) {
            return false;
        }
        return chatService.isMember(botUserId, chatId);
    }

    private Set<String> currentAuthorities() {
        return userDetails().authorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(toSet());
    }

}