package org.linkwave.userservice.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.linkwave.userservice.entity.AuditLogEntity;
import org.linkwave.userservice.repository.AuditLogRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogArchiveService {

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    private static final int BATCH_SIZE = 1000;

    private static final DateTimeFormatter FILE_DATE =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final AuditLogRepository repository;

    @Value("${audit.retention-days:90}")
    private int retentionDays;

    @Value("${audit.archive-directory:./audit-archives}")
    private String archiveDirectory;

    /**
     * Chạy mỗi ngày lúc 02:00 theo giờ Việt Nam.
     *
     * Nếu archive thất bại, không thực hiện xóa dữ liệu.
     */
    @Scheduled(
            cron = "${audit.archive-cron:0 0 2 * * *}",
            zone = "Asia/Ho_Chi_Minh"
    )
    public void scheduledArchive() {
        log.info("Audit archive scheduler triggered.");

        try {
            archiveExpiredLogs();
        } catch (Exception e) {
            log.error(
                    "Failed to archive expired audit logs. Database records are retained.",
                    e
            );
        }
    }

    /**
     * Quy trình:
     * 1. Xác định thời điểm hết hạn.
     * 2. Lấy giới hạn ID của các log đã hết hạn.
     * 3. Xuất các log vào file CSV.
     * 4. Ghi file hoàn chỉnh bằng atomic move.
     * 5. Chỉ sau khi file đã tồn tại mới xóa log khỏi database.
     */
    public void archiveExpiredLogs() {

        if (retentionDays < 1) {
            throw new IllegalStateException(
                    "audit.retention-days must be greater than 0"
            );
        }

        final ZonedDateTime cutoff =
                ZonedDateTime.now(VN).minusDays(retentionDays);

        // Lấy ID lớn nhất trong nhóm log cũ tại thời điểm bắt đầu.
        final long maxId = repository.findMaxIdBefore(cutoff);

        if (maxId == 0) {
            log.info(
                    "No expired audit logs found. cutoff={}",
                    cutoff
            );
            return;
        }

        final Path directory = Path.of(archiveDirectory)
                .toAbsolutePath()
                .normalize();

        final String fileName =
                "audit-logs-before-" + cutoff.format(FILE_DATE)
                        + "-through-id-" + maxId + ".csv";

        final Path archiveFile = directory.resolve(fileName);

        try {
            Files.createDirectories(directory);

            // Nếu file đã được tạo từ lần chạy trước,
            // có thể tiếp tục bước xóa mà không cần ghi lại.
            if (!Files.exists(archiveFile)) {
                writeArchiveFile(archiveFile, cutoff, maxId);
            }

        } catch (IOException e) {
            // Không xóa database nếu không thể lưu file.
            throw new IllegalStateException(
                    "Cannot create audit archive file: " + archiveFile,
                    e
            );
        }

        // Chỉ chạy sau khi archive file đã được ghi thành công.
        final int deleted = repository.deleteArchivedBefore(cutoff, maxId);

        log.info(
                "Audit archive completed. File={}, deletedRows={}",
                archiveFile,
                deleted
        );
    }

    /**
     * Xuất dữ liệu thành CSV.
     *
     * File tạm được ghi hoàn chỉnh trước, sau đó mới đổi tên
     * thành file chính thức.
     */
    private void writeArchiveFile(
            Path archiveFile,
            ZonedDateTime cutoff,
            long maxId
    ) throws IOException {

        final Path tempFile = archiveFile.resolveSibling(
                archiveFile.getFileName() + "." + UUID.randomUUID() + ".tmp"
        );

        try {
            try (BufferedWriter writer = Files.newBufferedWriter(
                    tempFile,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE
            )) {

                // UTF-8 BOM để Excel nhận diện tiếng Việt tốt hơn.
                writer.write('\uFEFF');

                writeCsvRow(
                        writer,
                        "id",
                        "actor_id",
                        "action",
                        "target_type",
                        "target_id",
                        "detail",
                        "ip",
                        "created_at"
                );

                long lastId = 0L;

                while (true) {

                    final List<AuditLogEntity> batch =
                            repository.findNextBatch(
                                    cutoff,
                                    maxId,
                                    lastId,
                                    PageRequest.of(0, BATCH_SIZE)
                            );

                    if (batch.isEmpty()) {
                        break;
                    }

                    for (AuditLogEntity entry : batch) {

                        writeCsvRow(
                                writer,
                                entry.getId(),
                                entry.getActorId(),
                                entry.getAction(),
                                entry.getTargetType(),
                                entry.getTargetId(),
                                entry.getDetail(),
                                entry.getIp(),
                                entry.getCreatedAt()
                        );

                        lastId = entry.getId();
                    }

                    writer.flush();

                    if (batch.size() < BATCH_SIZE) {
                        break;
                    }
                }
            }

            // Đổi tên file tạm thành file chính thức.
            try {
                Files.move(
                        tempFile,
                        archiveFile,
                        StandardCopyOption.ATOMIC_MOVE
                );
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tempFile, archiveFile);
            } catch (FileAlreadyExistsException e) {
                // Một instance khác đã tạo cùng file archive.
                Files.deleteIfExists(tempFile);
            }

        } catch (IOException e) {
            Files.deleteIfExists(tempFile);
            throw e;
        }
    }

    /**
     * Ghi một record CSV.
     *
     * Xử lý dấu phẩy, dấu nháy kép và ký tự xuống dòng
     * bên trong trường detail.
     */
    private static void writeCsvRow(
            BufferedWriter writer,
            Object... values
    ) throws IOException {

        for (int i = 0; i < values.length; i++) {

            if (i > 0) {
                writer.write(',');
            }

            writer.write(escapeCsv(values[i]));
        }

        writer.newLine();
    }

    private static String escapeCsv(Object value) {

        if (value == null) {
            return "";
        }

        final String text = value.toString();

        final boolean needsQuotes =
                text.contains(",")
                        || text.contains("\"")
                        || text.contains("\n")
                        || text.contains("\r");

        if (!needsQuotes) {
            return text;
        }

        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
}
