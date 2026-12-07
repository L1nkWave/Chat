package org.linkwave.userservice.academic;

import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.ss.usermodel.*;
import org.linkwave.userservice.exception.UnacceptableRequestDataException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Đọc sheet đầu tiên của file .xlsx. Dòng đầu là tiêu đề.
 * Tên cột so khớp không phân biệt hoa thường, dấu tiếng Việt và khoảng trắng: "Mã MH" = "ma mh" = "MAMH".
 * Ô ngày được đổi về dd/MM/yyyy, ô giờ về HH:mm, còn lại lấy đúng chữ hiển thị trong Excel (giữ số 0 đầu).
 */
public final class SpreadsheetReader {

    public static final int MAX_ROWS = 5000;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    public enum Format {
        XLSX,
        CSV
    }

    /** Các cột có trong file. Tên đã chuẩn hóa. */
    public record Table(Set<String> headers, List<RawRow> rows) {
    }

    /**
     * number:
     * - XLSX: số dòng vật lý trong Excel.
     * - CSV: số thứ tự record trong file.
     */
    public record RawRow(int number, Map<String, String> cells) {
        public String get(String... headers) {
            for (String header : headers) {
                final String value = cells
                        .getOrDefault(normalize(header), "")
                        .trim();

                if (!value.isEmpty()) {
                    return value;
                }
            }
            return "";
        }
    }

    private SpreadsheetReader() {
    }

    /**
     * Mặc định sử dụng XLSX.
     */
    public static Table read(InputStream in) throws IOException {
        return read(in, Format.XLSX);
    }

    /**
     * Chọn reader dựa trên định dạng file.
     */
    public static Table read(InputStream in, Format format) throws IOException {

        return switch (format) {
            case XLSX -> readXlsx(in);
            case CSV -> readCsv(in);
        };
    }

    // XLSX
    public static Table readXlsx(InputStream in) throws IOException {
        try (Workbook workbook = WorkbookFactory.create(in)) {
            final Sheet sheet = workbook.getSheetAt(0);
            final DataFormatter formatter = new DataFormatter(Locale.ROOT);
            final FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();

            final org.apache.poi.ss.usermodel.Row header = sheet.getRow(sheet.getFirstRowNum());
            if (header == null) {
                return new Table(Set.of(), List.of());
            }

            final Map<Integer, String> columns = new LinkedHashMap<>();

            for (
                    int c = header.getFirstCellNum();
                    c >= 0 && c < header.getLastCellNum();
                    c++
            ) {
                final String name =
                        normalize(formatter.formatCellValue(header.getCell(c)));

                if (!name.isEmpty()) {
                    columns.putIfAbsent(c, name);
                }
            }

            final List<RawRow> rows = new ArrayList<>();
            for (
                    int r = sheet.getFirstRowNum() + 1;
                    r <= sheet.getLastRowNum();
                    r++
            ) {
                final org.apache.poi.ss.usermodel.Row row =
                        sheet.getRow(r);

                if (row == null) {
                    continue;
                }

                final Map<String, String> cells = new HashMap<>();

                boolean blank = true;

                for (Map.Entry<Integer, String> column : columns.entrySet()) {

                    final String value = cellText(
                            row.getCell(column.getKey()),
                            formatter,
                            evaluator
                    );

                    if (!value.isEmpty()) {
                        blank = false;
                    }

                    cells.put(column.getValue(), value);
                }

                if (blank) {
                    continue;
                }

                if (rows.size() >= MAX_ROWS) {
                    throw new UnacceptableRequestDataException(
                            "File có quá " + MAX_ROWS + " dòng dữ liệu"
                    );
                }

                rows.add(new RawRow(r + 1, cells));
            }
            return new Table(new HashSet<>(columns.values()), rows);

        } catch (EncryptedDocumentException | IllegalArgumentException e) {
            throw new UnacceptableRequestDataException(
                    "Không đọc được file XLSX đúng mẫu."
            );
        }
    }

    // =========================================================
    // CSV
    // =========================================================

    private static Table readCsv(InputStream in) throws IOException {

        String content = new String(
                in.readAllBytes(),
                StandardCharsets.UTF_8
        );

        // Bỏ UTF-8 BOM nếu file được xuất từ Excel.
        if (content.startsWith("\uFEFF")) {
            content = content.substring(1);
        }

        if (content.isBlank()) {
            return new Table(Set.of(), List.of());
        }

        // Tự nhận diện delimiter.
        final char delimiter = detectDelimiter(content);

        final List<List<String>> records =
                parseCsvRecords(content, delimiter);

        if (records.isEmpty()) {
            return new Table(Set.of(), List.of());
        }

        // Dòng đầu tiên là header.
        final List<String> header = records.get(0);

        final Map<Integer, String> columns =
                new LinkedHashMap<>();

        for (int c = 0; c < header.size(); c++) {

            final String name = normalize(header.get(c));

            if (!name.isEmpty()) {
                columns.putIfAbsent(c, name);
            }
        }

        final List<RawRow> rows = new ArrayList<>();

        for (int r = 1; r < records.size(); r++) {

            final List<String> record = records.get(r);

            final Map<String, String> cells = new HashMap<>();

            boolean blank = true;

            for (Map.Entry<Integer, String> column : columns.entrySet()) {

                final int index = column.getKey();

                final String value = index < record.size()
                        ? record.get(index).trim()
                        : "";

                if (!value.isEmpty()) {
                    blank = false;
                }

                cells.put(column.getValue(), value);
            }

            if (blank) {
                continue;
            }

            if (rows.size() >= MAX_ROWS) {
                throw new UnacceptableRequestDataException(
                        "File có quá " + MAX_ROWS + " dòng dữ liệu"
                );
            }

            // Header nằm ở record đầu tiên nên record dữ liệu đầu tiên là dòng 2.
            rows.add(new RawRow(r + 1, cells));
        }

        return new Table(new HashSet<>(columns.values()), rows);
    }

    /**
     * Nhận diện dấu phân cách dựa trên header đầu tiên.
     *
     * Hỗ trợ:
     * - CSV dùng dấu phẩy.
     * - CSV dùng dấu chấm phẩy.
     *
     * Không đếm delimiter nằm bên trong chuỗi được quote.
     */
    private static char detectDelimiter(String content) {

        int commas = 0;
        int semicolons = 0;

        boolean inQuotes = false;

        for (int i = 0; i < content.length(); i++) {

            final char c = content.charAt(i);

            if (c == '"') {

                if (inQuotes
                        && i + 1 < content.length()
                        && content.charAt(i + 1) == '"') {

                    i++;

                } else {
                    inQuotes = !inQuotes;
                }

                continue;
            }

            if (!inQuotes) {

                if (c == ',') {
                    commas++;
                } else if (c == ';') {
                    semicolons++;
                } else if (c == '\n' || c == '\r') {
                    break;
                }
            }
        }

        return semicolons > commas ? ';' : ',';
    }

    /**
     * CSV parser hỗ trợ:
     * - Giá trị có dấu phân cách bên trong dấu ngoặc kép.
     * - Dấu ngoặc kép được escape bằng "".
     * - Nội dung nhiều dòng trong một ô.
     * - CRLF và LF.
     */
    private static List<List<String>> parseCsvRecords(
            String content,
            char delimiter
    ) {

        final List<List<String>> records = new ArrayList<>();

        final List<String> record = new ArrayList<>();

        final StringBuilder field = new StringBuilder();

        boolean inQuotes = false;

        for (int i = 0; i < content.length(); i++) {

            final char c = content.charAt(i);

            if (inQuotes) {

                if (c == '"') {

                    // Escape dấu ngoặc kép.
                    if (i + 1 < content.length()
                            && content.charAt(i + 1) == '"') {

                        field.append('"');
                        i++;

                    } else {
                        inQuotes = false;
                    }

                } else {
                    field.append(c);
                }

                continue;
            }

            if (c == '"' && field.toString().isBlank()) {

                field.setLength(0);
                inQuotes = true;

            } else if (c == delimiter) {

                record.add(field.toString().trim());
                field.setLength(0);

            } else if (c == '\n' || c == '\r') {

                record.add(field.toString().trim());
                field.setLength(0);

                if (!isBlankRecord(record)) {
                    records.add(new ArrayList<>(record));
                }

                record.clear();

                // Bỏ qua LF khi gặp CRLF.
                if (c == '\r'
                        && i + 1 < content.length()
                        && content.charAt(i + 1) == '\n') {

                    i++;
                }

            } else {

                field.append(c);
            }
        }

        if (inQuotes) {
            throw new UnacceptableRequestDataException(
                    "File CSV không hợp lệ: có dấu ngoặc kép chưa đóng."
            );
        }

        // Xử lý record cuối cùng nếu file không kết thúc bằng newline.
        if (field.length() > 0 || !record.isEmpty()) {

            record.add(field.toString().trim());

            if (!isBlankRecord(record)) {
                records.add(new ArrayList<>(record));
            }
        }

        return records;
    }

    private static boolean isBlankRecord(List<String> record) {
        return record.stream().allMatch(String::isBlank);
    }


    // COMMON UTILITIES
    /** Chuẩn hóa tên cột/tiêu đề để so khớp: bỏ dấu, bỏ khoảng trắng và ký tự đặc biệt, chữ thường */
    public static String normalize(String text) {
        if (text == null) {
            return "";
        }
        final String decomposed = Normalizer.normalize(text.replace('đ', 'd').replace('Đ', 'D'), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static String cellText(Cell cell, DataFormatter formatter, FormulaEvaluator evaluator) {
        if (cell == null) {
            return "";
        }
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            final LocalDateTime when =
                    cell.getLocalDateTimeCellValue();

            // Ô chỉ có giờ thì số nhỏ hơn 1 (phần ngày bằng 0)
            return cell.getNumericCellValue() < 1.0 ?
                    when.format(TIME) :
                    when.toLocalDate().format(DATE);
        }
        return formatter.formatCellValue(cell, evaluator).trim();
    }
}