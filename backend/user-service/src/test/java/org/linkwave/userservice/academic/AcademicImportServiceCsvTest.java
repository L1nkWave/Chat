
package org.linkwave.userservice.academic;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.linkwave.userservice.academic.AcademicImportService.ImportReport;
import org.linkwave.userservice.academic.AcademicImportService.Kind;
import org.linkwave.userservice.repository.RoleCatalogRepository;
import org.linkwave.userservice.repository.UserRepository;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AcademicImportServiceCsvTest {

    @Mock
    private JdbcTemplate jdbc;

    @Mock
    private UserRepository userRepository;

    @Mock
    private RoleCatalogRepository roleRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private CccdCipher cipher;

    @Mock
    private UserProfileService profiles;

    private AcademicImportService service;

    @BeforeEach
    void setUp() {
        service = new AcademicImportService(
                jdbc,
                userRepository,
                roleRepository,
                passwordEncoder,
                cipher,
                profiles
        );
    }

    private InputStream csv(String content) {
        return new ByteArrayInputStream(
                content.getBytes(StandardCharsets.UTF_8)
        );
    }

    @Test
    void importCsv_dryRun_doesNotWriteDatabase() throws Exception {
        String content = """
                Mã MH,Tên môn học
                JAVA01,Lập trình Java
                DB01,Cơ sở dữ liệu
                """;

        ImportReport report = service.run(
                Kind.SUBJECTS,
                csv(content),
                true,
                SpreadsheetReader.Format.CSV
        );

        assertTrue(report.dryRun());
        assertEquals(2, report.total());
        assertEquals(2, report.valid());
        assertEquals(0, report.written());
        assertEquals(0, report.inserted());
        assertEquals(0, report.updated());
        assertTrue(report.errors().isEmpty());

        verifyNoInteractions(
                jdbc,
                userRepository,
                roleRepository,
                passwordEncoder,
                cipher,
                profiles
        );
    }

    @Test
    void importCsv_invalidRows_doesNotWriteDatabase() throws Exception {
        String content = """
                Mã MH,Tên môn học
                JAVA01,Lập trình Java
                JAVA01,Lập trình Java bị trùng
                """;

        ImportReport report = service.run(
                Kind.SUBJECTS,
                csv(content),
                false,
                SpreadsheetReader.Format.CSV
        );

        assertFalse(report.dryRun());
        assertEquals(2, report.total());

        assertEquals(1, report.errors().size());
        assertEquals(3, report.errors().get(0).row());

        assertEquals(0, report.written());
        assertEquals(0, report.inserted());
        assertEquals(0, report.updated());

        verify(jdbc, never()).batchUpdate(
                anyString(),
                ArgumentMatchers.<List<Object[]>>any()
        );
    }

    @Test
    void importCsv_validRows_upsertsExistingSubjects() throws Exception {
        String content = """
                Mã MH,Tên môn học
                JAVA01,Lập trình Java phiên bản mới
                """;

        // Môn học JAVA01 đã tồn tại.
        when(jdbc.queryForObject(
                anyString(),
                eq(Long.class),
                any(Object[].class)
        )).thenReturn(1L);

        doReturn(new int[]{1}).when(jdbc).batchUpdate(
                anyString(),
                ArgumentMatchers.<List<Object[]>>any()
        );

        ImportReport report = service.run(
                Kind.SUBJECTS,
                csv(content),
                false,
                SpreadsheetReader.Format.CSV
        );

        assertFalse(report.dryRun());
        assertEquals(1, report.total());
        assertEquals(1, report.valid());
        assertEquals(1, report.written());

        assertEquals(0, report.inserted());
        assertEquals(1, report.updated());
        assertTrue(report.errors().isEmpty());

        verify(jdbc).batchUpdate(
                anyString(),
                ArgumentMatchers.<List<Object[]>>any()
        );
    }

    @Test
    void importCsv_validNewSubject_insertsRecord() throws Exception {
        String content = """
                Mã MH,Tên môn học
                JAVA99,Lập trình Java thử nghiệm
                """;

        when(jdbc.queryForObject(
                anyString(),
                eq(Long.class),
                any(Object[].class)
        )).thenReturn(0L);

        doReturn(new int[]{1}).when(jdbc).batchUpdate(
                anyString(),
                ArgumentMatchers.<List<Object[]>>any()
        );

        ImportReport report = service.run(
                Kind.SUBJECTS,
                csv(content),
                false,
                SpreadsheetReader.Format.CSV
        );

        assertEquals(1, report.written());
        assertEquals(1, report.inserted());
        assertEquals(0, report.updated());
    }
}

