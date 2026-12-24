package com.uniservice.staffimport.service;

import java.io.*;
import java.nio.charset.*;
import java.util.*;

/**
 * Reads and writes the staff import CSV. The file is read one record at a time (quoted cells, embedded line breaks,
 * comma or semicolon separators, UTF-8 with or without a byte-order mark, or the Windows-1252 that older Excel
 * writes), and reading stops as soon as the row limit is passed, so a huge upload never sits in memory as rows.
 */
public final class StaffImportCsv {

    public static final int MAX_ROWS = 5000;
    public static final long MAX_BYTES = 5L * 1024 * 1024;

    private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");

    private StaffImportCsv() {}

    /** One data row: its line number in the file (the header is line 1) and its filled-in cells. */
    public record SourceRow(int rowNumber, Map<ImportColumn, String> values) {
        public String get(ImportColumn column) { return values.get(column); }
    }

    /** The rows of a file, and the headers that were not recognised (their cells are ignored). */
    public record ParsedFile(List<ImportColumn> columns, List<String> ignoredHeaders, List<SourceRow> rows) {}

    public static ParsedFile parse(byte[] bytes) {
        if (bytes == null || bytes.length == 0) throw new IllegalArgumentException("The file is empty.");
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("The file is larger than 5 MB. Split it into smaller files.");
        if (bytes.length >= 2 && bytes[0] == 'P' && bytes[1] == 'K') {
            throw new IllegalArgumentException("This looks like an Excel workbook. In Excel choose File › Save As › "
                    + "CSV UTF-8 (comma delimited), then upload the .csv file.");
        }
        try {
            return parse(new InputStreamReader(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)));
        } catch (CharacterCodingException notUtf8) {
            try {
                return parse(new InputStreamReader(new ByteArrayInputStream(bytes), WINDOWS_1252));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ParsedFile parse(Reader source) throws IOException {
        BufferedReader in = new BufferedReader(source, 65536);
        in.mark(65536);
        int first = in.read();
        if (first != '\uFEFF' && first != -1) in.reset();
        char delimiter = detectDelimiter(in);
        RecordReader records = new RecordReader(in, delimiter);

        List<String> header = records.next();
        while (header != null && isBlank(header)) header = records.next();
        if (header == null) throw new IllegalArgumentException("The file is empty.");

        ImportColumn[] byIndex = new ImportColumn[header.size()];
        List<ImportColumn> columns = new ArrayList<>();
        List<String> ignored = new ArrayList<>();
        for (int i = 0; i < header.size(); i++) {
            String name = header.get(i).trim();
            if (name.isEmpty()) continue;
            ImportColumn column = ImportColumn.fromHeader(name);
            if (column == null) {
                ignored.add(name);
            } else if (columns.contains(column)) {
                throw new IllegalArgumentException("The column \"" + column.label() + "\" appears twice in the header row.");
            } else {
                byIndex[i] = column;
                columns.add(column);
            }
        }
        if (!columns.contains(ImportColumn.STAFF_NUMBER)) {
            throw new IllegalArgumentException("The header row has no \"Staff number\" column. Start from the template.");
        }

        List<SourceRow> rows = new ArrayList<>();
        while (true) {
            int line = records.line();
            List<String> cells = records.next();
            if (cells == null) break;
            if (isBlank(cells)) continue;
            if (rows.size() == MAX_ROWS) {
                throw new IllegalArgumentException("The file has more than " + MAX_ROWS + " rows. Split it into smaller files.");
            }
            Map<ImportColumn, String> values = new EnumMap<>(ImportColumn.class);
            for (int i = 0; i < cells.size() && i < byIndex.length; i++) {
                String value = cells.get(i).trim();
                if (byIndex[i] != null && !value.isEmpty()) values.put(byIndex[i], value);
            }
            rows.add(new SourceRow(line, values));
        }
        return new ParsedFile(List.copyOf(columns), List.copyOf(ignored), rows);
    }

    /** Excel in some regions writes semicolons: whichever separator the header line has more of wins. */
    private static char detectDelimiter(BufferedReader in) throws IOException {
        in.mark(65536);
        int commas = 0, semicolons = 0, c, read = 0;
        while ((c = in.read()) != -1 && c != '\n' && read++ < 65000) {
            if (c == ',') commas++;
            else if (c == ';') semicolons++;
        }
        in.reset();
        return semicolons > commas ? ';' : ',';
    }

    private static boolean isBlank(List<String> cells) {
        return cells.stream().allMatch(s -> s.isBlank());
    }

    /** RFC 4180 records, one at a time. */
    private static final class RecordReader {
        private final Reader in;
        private final char delimiter;
        private int line = 1;
        private boolean eof;

        RecordReader(Reader in, char delimiter) {
            this.in = in;
            this.delimiter = delimiter;
        }

        /** The line the next record starts on. */
        int line() { return line; }

        List<String> next() throws IOException {
            if (eof) return null;
            List<String> cells = new ArrayList<>();
            StringBuilder cell = new StringBuilder();
            boolean quoted = false, any = false;
            int startLine = line;
            while (true) {
                int c = in.read();
                if (c == -1) {
                    eof = true;
                    if (quoted) throw new IllegalArgumentException("Row " + startLine + " has a quote (\") that is never closed.");
                    if (!any && cells.isEmpty()) return null;
                    cells.add(cell.toString());
                    return cells;
                }
                any = true;
                if (quoted) {
                    if (c == '"') {
                        in.mark(1);
                        int nextChar = in.read();
                        if (nextChar == '"') {
                            cell.append('"');
                        } else {
                            quoted = false;
                            if (nextChar != -1) in.reset();
                        }
                    } else {
                        if (c == '\n') line++;
                        cell.append((char) c);
                    }
                } else if (c == '"' && cell.toString().isBlank()) {
                    cell.setLength(0);
                    quoted = true;
                } else if (c == delimiter) {
                    cells.add(cell.toString());
                    cell.setLength(0);
                } else if (c == '\r') {
                    // ignored: a CR LF pair ends the record at the LF
                } else if (c == '\n') {
                    line++;
                    cells.add(cell.toString());
                    return cells;
                } else {
                    cell.append((char) c);
                }
            }
        }
    }

    // ---- writing ----

    /** The empty template: a byte-order mark (so Excel reads it as UTF-8) and the header row. */
    public static byte[] template() {
        StringBuilder sb = new StringBuilder("\uFEFF");
        appendRow(sb, Arrays.stream(ImportColumn.values()).map(ImportColumn::label).toList());
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    public static void appendRow(StringBuilder sb, List<String> cells) {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(cell(cells.get(i)));
        }
        sb.append("\r\n");
    }

    /** Quotes a cell when needed, and defuses values Excel would run as a formula. */
    static String cell(String value) {
        if (value == null) return "";
        String v = value;
        if (!v.isEmpty() && "=+-@".indexOf(v.charAt(0)) >= 0) v = "'" + v;
        if (v.indexOf(',') >= 0 || v.indexOf('"') >= 0 || v.indexOf('\n') >= 0 || v.indexOf('\r') >= 0) {
            v = '"' + v.replace("\"", "\"\"") + '"';
        }
        return v;
    }
}
