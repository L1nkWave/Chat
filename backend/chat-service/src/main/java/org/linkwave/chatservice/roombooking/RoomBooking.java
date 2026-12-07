package org.linkwave.chatservice.roombooking;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

/** A room request created by a lecturer through SGU Bot. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "room_bookings")
@CompoundIndexes({
        @CompoundIndex(name = "idx_room_booking_requester_date",
                def = "{'requesterId': 1, 'status': 1, 'date': 1, 'startTime': 1}")
})
public class RoomBooking {

    @Id
    private String id;

    private Long requesterId;
    private String requesterUsername;

    private LocalDate date;
    private LocalTime startTime;
    private int durationMinutes;
    private int attendeeCount;

    private String room;
    private RoomBookingStatus status;

    /** SHA-256 hash only. The raw one-time token is sent to the booking office by email. */
    @Indexed(name = "idx_room_booking_response_token")
    private String responseTokenHash;
    private Instant responseTokenExpiresAt;

    private Instant createdAt;
    private Instant respondedAt;
}
