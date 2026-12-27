package com.uniservice.research.service;

import java.util.List;

/** Writes the research office's CSV exports. */
final class ResearchCsv {

    private ResearchCsv() {}

    static String write(List<List<?>> rows) {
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

    static String cell(Object value) {
        String s = value == null ? "" : value.toString();
        // Keep spreadsheets from treating a cell as a formula.
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0 && !s.matches("-?\\d+(\\.\\d+)?")) s = "'" + s;
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) s = "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }
}
