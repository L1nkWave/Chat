
package org.linkwave.userservice.academic;

import org.junit.jupiter.api.Test;
import org.linkwave.userservice.exception.UnacceptableRequestDataException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class SpreadsheetReaderCsvTest {

    private SpreadsheetReader.Table read(String csv) throws IOException {
        return SpreadsheetReader.read(
                new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)),
                SpreadsheetReader.Format.CSV
        );
    }

    @Test
    void readCsv_commaDelimiter_success() throws IOException {
        String csv = """
                Mã MH,Tên môn học
                JAVA01,Lập trình Java
                DB01,Cơ sở dữ liệu
                """;

        var table = read(csv);

        assertEquals(2, table.rows().size());
        assertEquals("JAVA01", table.rows().get(0).get("Mã MH"));
        assertEquals("Lập trình Java", table.rows().get(0).get("Tên môn học"));
        assertEquals("DB01", table.rows().get(1).get("Mã MH"));
    }

    @Test
    void readCsv_semicolonDelimiter_success() throws IOException {
        String csv = """
                Mã MH;Tên môn học
                JAVA01;Lập trình Java
                DB01;Cơ sở dữ liệu
                """;

        var table = read(csv);

        assertEquals(2, table.rows().size());
        assertEquals("JAVA01", table.rows().get(0).get("Mã MH"));
        assertEquals("Cơ sở dữ liệu", table.rows().get(1).get("Tên môn học"));
    }

    @Test
    void readCsv_utf8Bom_success() throws IOException {
        String csv = "\uFEFFMã khoa,Tên khoa\n"
                + "CNTT,Công nghệ thông tin\n";

        var table = read(csv);

        assertEquals(1, table.rows().size());
        assertEquals("CNTT", table.rows().get(0).get("Mã khoa"));
        assertEquals("Công nghệ thông tin",
                table.rows().get(0).get("Tên khoa"));
    }

    @Test
    void readCsv_quotedComma_success() throws IOException {
        String csv = """
                Mã MH,Tên môn học
                DB01,"Cơ sở dữ liệu, thiết kế và truy vấn"
                """;

        var table = read(csv);

        assertEquals(
                "Cơ sở dữ liệu, thiết kế và truy vấn",
                table.rows().get(0).get("Tên môn học")
        );
    }

    @Test
    void readCsv_escapedQuotes_success() throws IOException {
        String csv =
                "Mã MH,Tên môn học\n" +
                        "JAVA01,\"Lập trình \"\"nâng cao\"\"\"\n";

        var table = read(csv);

        assertEquals(
                "Lập trình \"nâng cao\"",
                table.rows().get(0).get("Tên môn học")
        );
    }

    @Test
    void readCsv_multilineField_success() throws IOException {
        String csv = """
                Mã khoa,Tên khoa,Ghi chú
                CNTT,Công nghệ thông tin,"Dòng 1
                Dòng 2"
                """;

        var table = read(csv);

        assertEquals(1, table.rows().size());
        assertEquals(
                "Dòng 1\nDòng 2",
                table.rows().get(0).get("Ghi chú")
        );
    }

    @Test
    void readCsv_normalizesVietnameseHeaders_success() throws IOException {
        String csv = """
                Mã khoa,Tên khoa
                CNTT,Công nghệ thông tin
                """;

        var table = read(csv);
        var row = table.rows().get(0);

        assertEquals("CNTT", row.get("ma khoa"));
        assertEquals("Công nghệ thông tin", row.get("TEN KHOA"));
    }

    @Test
    void readCsv_unclosedQuote_throwsException() {
        String csv = """
                Mã MH,Tên môn học
                JAVA01,"Lập trình Java
                """;

        assertThrows(
                UnacceptableRequestDataException.class,
                () -> read(csv)
        );
    }

    @Test
    void readCsv_moreThan5000Rows_throwsException() {
        StringBuilder csv = new StringBuilder("Mã MH,Tên môn học\n");

        // Tạo 5001 dòng dữ liệu.
        for (int i = 1; i <= SpreadsheetReader.MAX_ROWS + 1; i++) {
            csv.append("SUB")
                    .append(i)
                    .append(",Subject ")
                    .append(i)
                    .append("\n");
        }

        assertThrows(
                UnacceptableRequestDataException.class,
                () -> read(csv.toString())
        );
    }

    @Test
    void readCsv_emptyFile_returnsEmptyTable() throws IOException {
        var table = read("");

        assertTrue(table.headers().isEmpty());
        assertTrue(table.rows().isEmpty());
    }
}

