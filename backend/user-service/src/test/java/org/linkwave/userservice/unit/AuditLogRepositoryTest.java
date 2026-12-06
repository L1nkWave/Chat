package org.linkwave.userservice.unit;

import org.junit.jupiter.api.Test;
import org.linkwave.userservice.entity.AuditLogEntity;
import org.linkwave.userservice.repository.AuditLogRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.data.domain.PageRequest;

import java.time.ZoneOffset;

import java.time.ZonedDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:audit-archive-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
})
class AuditLogRepositoryTest {

    @Autowired
    private AuditLogRepository repository;

    private AuditLogEntity createLog(
            String action,
            ZonedDateTime createdAt
    ) {
        return AuditLogEntity.builder()
                .actorId(1L)
                .action(action)
                .targetType("TEST")
                .targetId(action)
                .detail("Repository test")
                .ip("127.0.0.1")
                .createdAt(createdAt)
                .build();
    }

    @Test
    void deleteArchivedBefore_removesOnlyExpiredRows() {

        ZonedDateTime cutoff =
                ZonedDateTime.now(ZoneOffset.UTC).minusDays(90);

        // Hai log đã hết hạn.
        AuditLogEntity old1 = repository.save(
                createLog(
                        "OLD_LOG_1",
                        cutoff.minusDays(10)
                )
        );

        AuditLogEntity old2 = repository.save(
                createLog(
                        "OLD_LOG_2",
                        cutoff.minusDays(5)
                )
        );

        // Log chưa đủ 90 ngày.
        AuditLogEntity recent = repository.save(
                createLog(
                        "RECENT_LOG",
                        cutoff.plusDays(10)
                )
        );

        repository.flush();

        long maxId = repository.findMaxIdBefore(cutoff);

        assertEquals(old2.getId(), maxId);

        List<AuditLogEntity> batch = repository.findNextBatch(
                cutoff,
                maxId,
                0L,
                PageRequest.of(0, 100)
        );

        assertEquals(2, batch.size());
        assertEquals(
                List.of(old1.getId(), old2.getId()),
                batch.stream().map(AuditLogEntity::getId).toList()
        );

        int deleted = repository.deleteArchivedBefore(
                cutoff,
                maxId
        );

        assertEquals(2, deleted);

        assertFalse(repository.existsById(old1.getId()));
        assertFalse(repository.existsById(old2.getId()));

        // Log mới vẫn phải tồn tại.
        assertTrue(repository.existsById(recent.getId()));
    }
}

