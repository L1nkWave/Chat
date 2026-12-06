
package org.linkwave.userservice.unit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.extension.ExtendWith;
import org.linkwave.userservice.entity.AuditLogEntity;
import org.linkwave.userservice.repository.AuditLogRepository;
import org.linkwave.userservice.service.AuditLogArchiveService;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuditLogArchiveServiceTest {

    @Mock
    private AuditLogRepository repository;

    @TempDir
    Path tempDir;

    private AuditLogArchiveService service;

    private Path archiveDirectory;

    @BeforeEach
    void setUp() {
        service = new AuditLogArchiveService(repository);

        archiveDirectory = tempDir.resolve("archives");

        ReflectionTestUtils.setField(service, "retentionDays", 90);
        ReflectionTestUtils.setField(
                service,
                "archiveDirectory",
                archiveDirectory.toString()
        );
    }

    private AuditLogEntity log(
            Long id,
            String action,
            String detail
    ) {
        return AuditLogEntity.builder()
                .id(id)
                .actorId(1L)
                .action(action)
                .targetType("TEST")
                .targetId("TEST-" + id)
                .detail(detail)
                .ip("127.0.0.1")
                .createdAt(
                        ZonedDateTime.now(ZoneOffset.UTC).minusDays(120)
                )
                .build();
    }

    private Path findArchiveFile() throws IOException {
        try (Stream<Path> files = Files.list(archiveDirectory)) {
            return files
                    .filter(path -> path.toString().endsWith(".csv"))
                    .findFirst()
                    .orElseThrow();
        }
    }

    @Test
    void archiveExpiredLogs_noExpiredLogs_doesNothing() {
        when(repository.findMaxIdBefore(any()))
                .thenReturn(0L);

        service.archiveExpiredLogs();

        verify(repository, never())
                .findNextBatch(any(), any(), any(), any());

        verify(repository, never())
                .deleteArchivedBefore(any(), any());

        assertFalse(Files.exists(archiveDirectory));
    }

    @Test
    void archiveExpiredLogs_success_exportsToCsv() throws IOException {
        AuditLogEntity entry = log(
                1L,
                "USER_EDIT",
                "Updated user information"
        );

        when(repository.findMaxIdBefore(any()))
                .thenReturn(1L);

        when(repository.findNextBatch(
                any(),
                eq(1L),
                eq(0L),
                any(Pageable.class)
        )).thenReturn(List.of(entry));

        when(repository.deleteArchivedBefore(any(), eq(1L)))
                .thenReturn(1);

        service.archiveExpiredLogs();

        assertTrue(Files.exists(archiveDirectory));

        Path file = findArchiveFile();

        String content = Files.readString(
                file,
                StandardCharsets.UTF_8
        );

        assertTrue(content.contains("id"));
        assertTrue(content.contains("actor_id"));
        assertTrue(content.contains("action"));
        assertTrue(content.contains("USER_EDIT"));
        assertTrue(content.contains("Updated user information"));
        assertTrue(content.contains("127.0.0.1"));

        verify(repository).deleteArchivedBefore(any(), eq(1L));
    }

    @Test
    void archiveExpiredLogs_deletesOnlyAfterArchiveFileExists()
            throws IOException {

        AuditLogEntity entry = log(
                1L,
                "USER_EDIT",
                "Archive ordering test"
        );

        when(repository.findMaxIdBefore(any()))
                .thenReturn(1L);

        when(repository.findNextBatch(
                any(),
                eq(1L),
                eq(0L),
                any(Pageable.class)
        )).thenReturn(List.of(entry));

        doAnswer(invocation -> {
            // Tại thời điểm gọi delete, file CSV phải tồn tại.
            assertTrue(Files.exists(findArchiveFile()));
            return 1;
        }).when(repository).deleteArchivedBefore(any(), eq(1L));

        service.archiveExpiredLogs();

        verify(repository).deleteArchivedBefore(any(), eq(1L));
    }

    @Test
    void archiveExpiredLogs_archiveFailure_keepsDatabaseLogs()
            throws IOException {

        when(repository.findMaxIdBefore(any()))
                .thenReturn(1L);

        // Tạo một file thường để làm thư mục cha.
        Path blocker = tempDir.resolve("not-a-directory");
        Files.writeString(blocker, "blocker");

        ReflectionTestUtils.setField(
                service,
                "archiveDirectory",
                blocker.resolve("archives").toString()
        );

        assertThrows(
                IllegalStateException.class,
                () -> service.archiveExpiredLogs()
        );

        // Không được xóa log nếu không tạo được archive.
        verify(repository, never())
                .deleteArchivedBefore(any(), any());
    }

    @Test
    void archiveExpiredLogs_moreThan1000Logs_processesAllBatches()
            throws IOException {

        List<AuditLogEntity> firstBatch =
                IntStream.rangeClosed(1, 1000)
                        .mapToObj(i -> log(
                                (long) i,
                                "BATCH_TEST",
                                "Batch record " + i
                        ))
                        .toList();

        AuditLogEntity last = log(
                1001L,
                "BATCH_TEST",
                "Batch record 1001"
        );

        when(repository.findMaxIdBefore(any()))
                .thenReturn(1001L);

        when(repository.findNextBatch(
                any(),
                eq(1001L),
                anyLong(),
                any(Pageable.class)
        )).thenAnswer(invocation -> {
            Long afterId = invocation.getArgument(2);

            if (afterId == 0L) {
                return firstBatch;
            }

            if (afterId == 1000L) {
                return List.of(last);
            }

            return List.of();
        });

        when(repository.deleteArchivedBefore(any(), eq(1001L)))
                .thenReturn(1001);

        service.archiveExpiredLogs();

        Path file = findArchiveFile();

        List<String> lines = Files.readAllLines(file);

        // 1 dòng header + 1001 dòng dữ liệu.
        assertEquals(1002, lines.size());

        verify(repository, times(2)).findNextBatch(
                any(),
                eq(1001L),
                anyLong(),
                any(Pageable.class)
        );

        verify(repository).deleteArchivedBefore(
                any(),
                eq(1001L)
        );
    }

    @Test
    void archiveExpiredLogs_includesAuthServiceLogs()
            throws IOException {

        // OTP_LOGIN_OK là action được ghi từ auth-service.
        AuditLogEntity authLog = log(
                10L,
                "OTP_LOGIN_OK",
                "Authentication event"
        );

        when(repository.findMaxIdBefore(any()))
                .thenReturn(10L);

        when(repository.findNextBatch(
                any(),
                eq(10L),
                eq(0L),
                any(Pageable.class)
        )).thenReturn(List.of(authLog));

        when(repository.deleteArchivedBefore(any(), eq(10L)))
                .thenReturn(1);

        service.archiveExpiredLogs();

        String content = Files.readString(findArchiveFile());

        assertTrue(content.contains("OTP_LOGIN_OK"));
        assertTrue(content.contains("Authentication event"));
    }

    @Test
    void archiveExpiredLogs_invalidRetentionDays_throwsException() {
        ReflectionTestUtils.setField(
                service,
                "retentionDays",
                0
        );

        assertThrows(
                IllegalStateException.class,
                () -> service.archiveExpiredLogs()
        );

        verifyNoInteractions(repository);
    }
}

