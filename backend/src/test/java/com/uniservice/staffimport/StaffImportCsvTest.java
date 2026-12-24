package com.uniservice.staffimport;

import com.uniservice.staffimport.service.ImportColumn;
import com.uniservice.staffimport.service.StaffImportCsv;
import com.uniservice.staffimport.service.StaffImportCsv.ParsedFile;
import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StaffImportCsvTest {

    private static ParsedFile parse(String text) {
        return StaffImportCsv.parse(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void readsHeadersLooselyQuotedCellsAndLineNumbers() {
        ParsedFile f = parse("\uFEFFStaff Number,first_name,Surname,Department,Notes\r\n"
                + "UNI/001,Ada,\"Obi, Jr\",ICT,ignored\r\n"
                + "\r\n"
                + ",,,,\r\n"
                + "UNI/002,\"Bola \"\"B\"\"\",\"Line\nbreak\",REG,\n"
                + "UNI/003,Chi,Eze,,");

        assertThat(f.columns()).containsExactly(ImportColumn.STAFF_NUMBER, ImportColumn.FIRST_NAME,
                ImportColumn.LAST_NAME, ImportColumn.UNIT);
        assertThat(f.ignoredHeaders()).containsExactly("Notes");
        assertThat(f.rows()).hasSize(3);
        assertThat(f.rows().get(0).rowNumber()).isEqualTo(2);
        assertThat(f.rows().get(0).get(ImportColumn.LAST_NAME)).isEqualTo("Obi, Jr");
        assertThat(f.rows().get(1).rowNumber()).isEqualTo(5);
        assertThat(f.rows().get(1).get(ImportColumn.FIRST_NAME)).isEqualTo("Bola \"B\"");
        assertThat(f.rows().get(1).get(ImportColumn.LAST_NAME)).isEqualTo("Line\nbreak");
        assertThat(f.rows().get(2).rowNumber()).isEqualTo(7);
        assertThat(f.rows().get(2).values()).doesNotContainKey(ImportColumn.UNIT);
    }

    @Test
    void readsSemicolonFilesAndWindows1252() {
        byte[] bytes = "Staff number;First name\nUNI/9;Zoë\n".getBytes(Charset.forName("windows-1252"));
        ParsedFile f = StaffImportCsv.parse(bytes);
        assertThat(f.rows().get(0).get(ImportColumn.FIRST_NAME)).isEqualTo("Zoë");
    }

    @Test
    void refusesFilesItCannotUse() {
        assertThatThrownBy(() -> parse("First name,Email\nAda,a@x.org\n"))
                .hasMessageContaining("no \"Staff number\" column");
        assertThatThrownBy(() -> parse("Staff number,Staff No\n1,2\n")).hasMessageContaining("appears twice");
        assertThatThrownBy(() -> parse("")).hasMessageContaining("empty");
        assertThatThrownBy(() -> StaffImportCsv.parse(new byte[]{'P', 'K', 3, 4})).hasMessageContaining("Excel workbook");
        assertThatThrownBy(() -> parse("Staff number,First name\n1,\"open\n")).hasMessageContaining("never closed");
    }

    @Test
    void stopsAtTheRowLimit() {
        StringBuilder sb = new StringBuilder("Staff number\n");
        for (int i = 0; i <= StaffImportCsv.MAX_ROWS; i++) sb.append("S").append(i).append('\n');
        assertThatThrownBy(() -> parse(sb.toString())).hasMessageContaining("more than 5000 rows");

        StringBuilder ok = new StringBuilder("Staff number\n");
        for (int i = 0; i < StaffImportCsv.MAX_ROWS; i++) ok.append("S").append(i).append('\n');
        assertThat(parse(ok.toString()).rows()).hasSize(StaffImportCsv.MAX_ROWS);
    }

    @Test
    void templateHasEveryColumnAndReadsBack() {
        byte[] template = StaffImportCsv.template();
        ParsedFile f = StaffImportCsv.parse(template);
        assertThat(f.columns()).containsExactly(ImportColumn.values());
        assertThat(f.rows()).isEmpty();
    }

    @Test
    void writtenCellsAreQuotedAndFormulasDefused() {
        StringBuilder sb = new StringBuilder();
        StaffImportCsv.appendRow(sb, List.of("a,b", "say \"hi\"", "=SUM(A1)"));
        assertThat(sb.toString()).isEqualTo("\"a,b\",\"say \"\"hi\"\"\",'=SUM(A1)\r\n");
    }
}
