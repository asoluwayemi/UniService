package com.uniservice.reports.pack;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * One report of the pack, laid out as titled tables, independent of the file format it is written to.
 * The CSV and PDF writers both draw from this.
 */
public record ReportDocument(ReportKind kind, String institution, LocalDate asAt, Period period,
                             String generatedBy, Instant generatedAt, List<Section> sections, List<String> notes) {

    /** The session year the movement, leave and training figures cover, already cut off at the "as at" date. */
    public record Period(String session, LocalDate from, LocalDate to) {}

    public enum RowStyle { DATA, GROUP, SUBTOTAL, TOTAL }

    public record Row(RowStyle style, List<String> cells) {
        public static Row data(List<String> cells) { return new Row(RowStyle.DATA, cells); }
        public static Row group(String label) { return new Row(RowStyle.GROUP, List.of(label)); }
        public static Row subtotal(List<String> cells) { return new Row(RowStyle.SUBTOTAL, cells); }
        public static Row total(List<String> cells) { return new Row(RowStyle.TOTAL, cells); }
    }

    /**
     * A table. {@code weights} gives each column's share of the page width in the PDF.
     */
    public record Section(String heading, List<String> columns, float[] weights, List<Row> rows, List<String> notes) {

        public static Builder builder(String heading) { return new Builder(heading); }

        /** The data rows only (no group headings or totals). */
        public List<Row> dataRows() { return rows.stream().filter(r -> r.style() == RowStyle.DATA).toList(); }

        public Row totalRow() {
            return rows.stream().filter(r -> r.style() == RowStyle.TOTAL).findFirst().orElse(null);
        }

        public static final class Builder {
            private final String heading;
            private final List<String> columns = new ArrayList<>();
            private final List<Float> weights = new ArrayList<>();
            private final List<Row> rows = new ArrayList<>();
            private final List<String> notes = new ArrayList<>();

            private Builder(String heading) { this.heading = heading; }

            public Builder column(String name, float weight) {
                columns.add(name);
                weights.add(weight);
                return this;
            }

            public Builder row(Row row) { rows.add(row); return this; }
            public Builder note(String note) { notes.add(note); return this; }

            public Section build() {
                float[] w = new float[weights.size()];
                for (int i = 0; i < w.length; i++) w[i] = weights.get(i);
                return new Section(heading, List.copyOf(columns), w, List.copyOf(rows), List.copyOf(notes));
            }
        }
    }

    public Section section(String heading) {
        return sections.stream().filter(s -> s.heading().equals(heading)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No section " + heading));
    }
}
