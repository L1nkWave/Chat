package org.linkwave.userservice.controller;

import lombok.RequiredArgsConstructor;
import org.linkwave.shared.auth.DefaultUserDetails;
import org.linkwave.userservice.academic.UserProfileService;
import org.linkwave.userservice.exception.ResourceNotFoundException;
import org.linkwave.userservice.repository.UserRepository;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Exposes only the authenticated user's name and phone for room-booking request emails. */
@RestController
@RequestMapping("/api/v1/users/me")
@RequiredArgsConstructor
public class MyRoomBookingContactController {

    private final UserRepository userRepository;
    private final UserProfileService profiles;

    public record RoomBookingContactView(String name, String phone) {
    }

    @GetMapping("/room-booking-contact")
    @Transactional(readOnly = true)
    public RoomBookingContactView get() {
        final Long userId = ((DefaultUserDetails) SecurityContextHolder.getContext()
                .getAuthentication().getPrincipal()).id();
        final var user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản"));
        return new RoomBookingContactView(user.getName(), profiles.find(userId).phone());
    }
}
