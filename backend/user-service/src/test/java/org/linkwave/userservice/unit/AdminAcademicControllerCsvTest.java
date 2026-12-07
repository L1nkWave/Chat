
package org.linkwave.userservice.unit;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linkwave.shared.auth.DefaultUserDetails;
import org.linkwave.userservice.academic.*;
import org.linkwave.userservice.academic.AcademicImportService.ImportReport;
import org.linkwave.userservice.academic.AcademicImportService.Kind;
import org.linkwave.userservice.controller.AdminAcademicController;
import org.linkwave.userservice.exception.UnacceptableRequestDataException;
import org.linkwave.userservice.service.AccessPolicyService;
import org.linkwave.userservice.service.AuditService;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.InputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminAcademicControllerCsvTest {

    @Mock
    private AccessPolicyService access;

    @Mock
    private AuditService audit;

    @Mock
    private AcademicImportService importService;

    @Mock
    private AcademicCatalogService catalog;

    @Mock
    private AcademicRecordService records;

    @Mock
    private ManualEntryService manual;

    private AdminAcademicController controller;

    private final ImportReport report = new ImportReport(
            "SUBJECTS",
            true,
            1,
            1,
            0,
            0,
            0,
            List.of(),
            List.of()
    );

    @BeforeEach
    void setUp() {
        controller = new AdminAcademicController(
                access,
                audit,
                importService,
                catalog,
                records,
                manual
        );

        var authorities = List.of(
                new SimpleGrantedAuthority("ROLE_ROOT"),
                new SimpleGrantedAuthority("MFA_VERIFIED")
        );

        var principal = DefaultUserDetails.builder()
                .id(99L)
                .username("root")
                .authorities(authorities)
                .build();

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        principal,
                        null,
                        authorities
                )
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void importFile_csv_passesCsvFormatToService() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "subjects.csv",
                "text/csv",
                "Mã MH,Tên môn học\nJAVA01,Lập trình Java\n".getBytes()
        );

        when(importService.run(
                eq(Kind.SUBJECTS),
                any(InputStream.class),
                eq(true),
                eq(SpreadsheetReader.Format.CSV)
        )).thenReturn(report);

        ImportReport result = controller.importFile(
                "subjects",
                file,
                true,
                mock(HttpServletRequest.class)
        );

        assertSame(report, result);

        verify(access).require(
                99L,
                "import.run",
                org.linkwave.userservice.entity.ScopeType.SCHOOL,
                null
        );

        verify(importService).run(
                eq(Kind.SUBJECTS),
                any(InputStream.class),
                eq(true),
                eq(SpreadsheetReader.Format.CSV)
        );

        // dryRun=true nên không ghi audit log import.
        verifyNoInteractions(audit);
    }

    @Test
    void importFile_unsupportedExtension_throwsException() {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "subjects.txt",
                "text/plain",
                "test".getBytes()
        );

        assertThrows(
                UnacceptableRequestDataException.class,
                () -> controller.importFile(
                        "subjects",
                        file,
                        true,
                        mock(HttpServletRequest.class)
                )
        );

        verifyNoInteractions(importService);
    }
}

