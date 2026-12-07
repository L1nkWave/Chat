package org.linkwave.chatservice.roombooking;

import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.linkwave.chatservice.api.users.UserServiceClient;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class RoomBookingBotHandler {

    private final RoomBookingService roomBookingService;
    private final UserServiceClient userServiceClient;

    public String request(Long userId, String username, String bearer, String command) {
        try {
            // Use the caller's own authenticated profile endpoint; do not fetch arbitrary users' private data.
            final UserServiceClient.RoomBookingContactDto profile = userServiceClient.getRoomBookingContact(bearer);
            final String requesterName = profile == null ? null : profile.name();
            final String requesterPhone = profile == null ? null : profile.phone();
            return roomBookingService.requestBooking(
                    userId, username, requesterName, requesterPhone, command);
        } catch (FeignException e) {
            log.warn("Could not load profile for room booking requester {}: HTTP {}", userId, e.status());
            return "Không thể lấy thông tin hồ sơ của bạn để gửi yêu cầu đặt phòng. "
                    + "Yêu cầu chưa được tạo; vui lòng thử lại sau.";
        }
    }

    public String upcoming(Long userId) {
        return roomBookingService.upcomingBookings(userId);
    }
}
