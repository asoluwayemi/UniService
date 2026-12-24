package com.uniservice.teaching.service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Small CSV reader and writer for the course catalogue upload and the load exports. */
public final class TeachingCsv {

    public static final long MAX_BYTES = 2L * 1024 * 1024;

    private TeachingCsv() {}

    /** The records of a CSV file (comma or semicolon separated, quoted cells allowed), byte-order mark removed. */
    public static List<List<String>> read(byte[] bytes) {
        if (bytes == null || bytes.length == 0) throw new IllegalArgumentException("The file is empty");
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("The file is larger than 2 MB");
        if (bytes.length >= 2 && bytes[0] == 'P' && bytes[1] == 'K') {
            throw new IllegalArgumentException("This looks like an Excel workbook. Save it as CSV and upload the .csv file");
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        int firstBreak = text.indexOf('\n');
        String firstLine = firstBreak < 0 ? text : text.substring(0, firstBreak);
        char sep = count(firstLine, ';') > count(firstLine, ',') ? ';' : ',';

        List<List<String>> records = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < text.length() && text.charAt(i + 1) == '"') { cell.append('"'); i++; }
                else if (c == '"') quoted = false;
                else cell.append(c);
            } else if (c == '"' && cell.isEmpty()) {
                quoted = true;
            } else if (c == sep) {
                row.add(cell.toString()); cell.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                row.add(cell.toString()); cell.setLength(0);
                records.add(row); row = new ArrayList<>();
            } else {
                cell.append(c);
            }
        }
        if (!cell.isEmpty() || !row.isEmpty()) { row.add(cell.toString()); records.add(row); }
        return records;
    }

    public static String write(List<List<?>> rows) {
        StringBuilder out = new StringBuilder();
        for (List<?> row : rows) {
            for (int i = 0; i < row.size(); i++) {
                if (i > 0) out.append(',');
                out.append(cell(row.get(i)));
            }
            out.append("\r\n");
        }
        return out.toString();
    }

    private static String cell(Object value) {
        String s = value == null ? "" : value.toString();
        // Keep spreadsheets from treating a cell as a formula.
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0 && !s.matches("-?\\d+(\\.\\d+)?")) s = "'" + s;
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) s = "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }

    private static int count(String s, char c) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == c) n++;
        return n;
    }
}
