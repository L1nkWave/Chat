package org.linkwave.chatservice.roombooking;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.linkwave.chatservice.api.ws.BotMessageNotification;
import org.linkwave.chatservice.api.ws.WSServiceClient;
import org.linkwave.chatservice.chat.ChatNotFoundException;
import org.linkwave.chatservice.chat.ChatService;
import org.linkwave.chatservice.message.MessageDto;
import org.linkwave.chatservice.message.MessageService;
import org.linkwave.chatservice.message.text.NewTextMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** Sends a bot message without retaining or reusing an end user's access token. */
@Slf4j
@Service
@RequiredArgsConstructor
public class BotNotificationService {

    private static final String BOT_NAME = "SGU Bot";

    private final ChatService chatService;
    private final MessageService messageService;
    private final WSServiceClient wsClient;

    @Value("${bot.user-id:0}")
    private Long botUserId;

    public void notifyUser(Long userId, String text) {
        try {
            if (botUserId == null || botUserId == 0L || userId == null) {
                log.warn("Không thể gửi thông báo đặt phòng: BOT_USER_ID chưa được cấu hình hoặc userId rỗng");
                return;
            }

            final String chatId;
            String chatIdTemp;
            try {
                chatIdTemp = chatService.findChat(userId, botUserId).getId();
            } catch (ChatNotFoundException e) {
                chatIdTemp = chatService.createBotChat(userId, botUserId).getId();
            }

            // Các API internal này chỉ chấp nhận lời gọi có X-Internal-Key từ chat-service.
            chatId = chatIdTemp;
            wsClient.addMemberInternal(chatId, userId);
            wsClient.addMemberInternal(chatId, botUserId);

            final MessageDto sent = messageService.saveTextMessage(botUserId, chatId, new NewTextMessage(text));
            wsClient.notifyBotMessageInternal(new BotMessageNotification(
                    sent.getId(), chatId, botUserId, BOT_NAME, text,
                    Instant.now().truncatedTo(ChronoUnit.MILLIS)));
        } catch (RuntimeException e) {
            // Phản hồi qua email đã được lưu; lỗi realtime không được đảo ngược quyết định của bộ phận đặt phòng.
            log.warn("Không thể gửi thông báo đặt phòng cho user {}: {}", userId, e.getMessage());
        }
    }
}
