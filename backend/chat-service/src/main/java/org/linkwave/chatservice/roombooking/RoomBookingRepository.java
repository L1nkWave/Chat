package org.linkwave.chatservice.roombooking;

import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface RoomBookingRepository extends MongoRepository<RoomBooking, String> {

    Optional<RoomBooking> findByResponseTokenHashAndStatus(String responseTokenHash, RoomBookingStatus status);

    List<RoomBooking> findTop100ByRequesterIdAndStatusAndDateGreaterThanEqualOrderByDateAscStartTimeAsc(
            Long requesterId, RoomBookingStatus status, LocalDate fromDate);
}
