package com.uniservice.reports.pack;

import com.uniservice.reports.pack.ReportDocument.Row;
import com.uniservice.reports.pack.ReportDocument.Section;

import java.util.*;

/** Counts kept in rows with fixed columns, turned into a report table with totals. */
final class Tally {

    private Tally() {}

    /** One row per label, in a fixed or first-seen order, then a total row. */
    static final class ByKey {
        private final List<String> columns;
        private final Map<String, long[]> rows = new LinkedHashMap<>();

        ByKey(List<String> columns, List<String> fixedOrder) {
            this.columns = columns;
            for (String k : fixedOrder) rows.put(k, new long[columns.size()]);
        }

        long[] row(String key) { return rows.computeIfAbsent(key, k -> new long[columns.size()]); }

        void add(String key, int column, long by) { row(key)[column] += by; }

        /** Drops rows that stayed at zero, keeping the order. */
        ByKey dropEmpty() {
            rows.values().removeIf(v -> Arrays.stream(v).allMatch(x -> x == 0));
            return this;
        }

        ByKey sort(Comparator<String> order) {
            List<Map.Entry<String, long[]>> list = new ArrayList<>(rows.entrySet());
            list.sort(Map.Entry.comparingByKey(order));
            rows.clear();
            list.forEach(e -> rows.put(e.getKey(), e.getValue()));
            return this;
        }

        /**
         * @param totalColumns indexes of columns summed into the total row; others are left blank there
         *                     (e.g. distinct staff counts, which do not add up)
         */
        Section toSection(String heading, String keyColumn, float keyWeight, Set<Integer> totalColumns, String totalLabel) {
            Section.Builder b = Section.builder(heading).column(keyColumn, keyWeight);
            for (String c : columns) b.column(c, 1);
            long[] total = new long[columns.size()];
            rows.forEach((k, v) -> {
                b.row(Row.data(cells(k, v)));
                for (int i = 0; i < v.length; i++) total[i] += v[i];
            });
            List<String> t = new ArrayList<>(List.of(totalLabel));
            for (int i = 0; i < total.length; i++) t.add(totalColumns.contains(i) ? String.valueOf(total[i]) : "");
            b.row(Row.total(t));
            return b.build();
        }

        Section toSection(String heading, String keyColumn, float keyWeight) {
            Set<Integer> all = new HashSet<>();
            for (int i = 0; i < columns.size(); i++) all.add(i);
            return toSection(heading, keyColumn, keyWeight, all, "Total");
        }
    }

    /** One row per department, grouped by faculty with a subtotal after each faculty, then a grand total. */
    static final class ByUnit {
        private final List<String> columns;
        private final TreeMap<String, TreeMap<String, long[]>> faculties = new TreeMap<>(FACULTY_ORDER);

        ByUnit(List<String> columns) { this.columns = columns; }

        long[] row(UnitPlacement.Place place) {
            return faculties.computeIfAbsent(place.faculty(), f -> new TreeMap<>(String.CASE_INSENSITIVE_ORDER))
                    .computeIfAbsent(place.department(), d -> new long[columns.size()]);
        }

        Section toSection(String heading) {
            Section.Builder b = Section.builder(heading).column("Faculty / college", 2.2f).column("Department / unit", 2.2f);
            for (String c : columns) b.column(c, 1);
            long[] grand = new long[columns.size()];
            faculties.forEach((faculty, depts) -> {
                long[] sub = new long[columns.size()];
                depts.forEach((dept, v) -> {
                    List<String> cells = new ArrayList<>(List.of(faculty, dept));
                    for (long x : v) cells.add(String.valueOf(x));
                    b.row(Row.data(cells));
                    for (int i = 0; i < v.length; i++) sub[i] += v[i];
                });
                b.row(Row.subtotal(cells2("Total: " + faculty, "", sub)));
                for (int i = 0; i < sub.length; i++) grand[i] += sub[i];
            });
            b.row(Row.total(cells2("Grand total", "", grand)));
            return b.build();
        }
    }

    /** Faculties by name, with units outside any faculty and staff with no unit at the end. */
    static final Comparator<String> FACULTY_ORDER = Comparator.comparing((String f) ->
            f.equals(UnitPlacement.UNASSIGNED) ? 2 : f.equals(UnitPlacement.NON_FACULTY) ? 1 : 0)
            .thenComparing(String.CASE_INSENSITIVE_ORDER);

    static List<String> cells(String first, long[] values) {
        List<String> out = new ArrayList<>(values.length + 1);
        out.add(first);
        for (long v : values) out.add(String.valueOf(v));
        return out;
    }

    static List<String> cells2(String first, String second, long[] values) {
        List<String> out = new ArrayList<>(values.length + 2);
        out.add(first);
        out.add(second);
        for (long v : values) out.add(String.valueOf(v));
        return out;
    }
}
