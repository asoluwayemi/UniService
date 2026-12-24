package com.uniservice.teaching;

import com.uniservice.teaching.dto.TeachingDtos.Clash;
import com.uniservice.teaching.dto.TeachingDtos.SlotResponse;
import com.uniservice.teaching.entity.AcademicRank;
import com.uniservice.teaching.entity.SlotKind;
import com.uniservice.teaching.service.IcsCalendar;
import com.uniservice.teaching.service.TeachingCsv;
import com.uniservice.teaching.service.TimetableClashes;
import com.uniservice.teaching.service.TimetableClashes.PlacedSlot;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TeachingHelpersTest {

    @Test
    void ranksAreReadFromDesignations() {
        assertThat(AcademicRank.fromDesignation("Graduate Assistant")).isEqualTo(AcademicRank.GRADUATE_ASSISTANT);
        assertThat(AcademicRank.fromDesignation("Assistant Lecturer")).isEqualTo(AcademicRank.ASSISTANT_LECTURER);
        assertThat(AcademicRank.fromDesignation("Lecturer II")).isEqualTo(AcademicRank.LECTURER_II);
        assertThat(AcademicRank.fromDesignation("lecturer 1")).isEqualTo(AcademicRank.LECTURER_I);
        assertThat(AcademicRank.fromDesignation("Lecturer I (Physics)")).isEqualTo(AcademicRank.LECTURER_I);
        assertThat(AcademicRank.fromDesignation("Senior Lecturer")).isEqualTo(AcademicRank.SENIOR_LECTURER);
        assertThat(AcademicRank.fromDesignation("Associate Professor")).isEqualTo(AcademicRank.READER);
        assertThat(AcademicRank.fromDesignation("Reader")).isEqualTo(AcademicRank.READER);
        assertThat(AcademicRank.fromDesignation("Professor of Physics")).isEqualTo(AcademicRank.PROFESSOR);
        assertThat(AcademicRank.fromDesignation("Registrar")).isEqualTo(AcademicRank.OTHER);
        assertThat(AcademicRank.fromDesignation(null)).isEqualTo(AcademicRank.OTHER);
    }

    @Test
    void clashesNeedAnOverlapInTimeAndASharedVenueOrLecturer() {
        PlacedSlot a = placed(1L, "PHY101", DayOfWeek.MONDAY, 8, 10, "LT 1", Map.of(10L, "Ada Obi"));
        PlacedSlot touching = placed(2L, "PHY102", DayOfWeek.MONDAY, 10, 12, "LT 1", Map.of(10L, "Ada Obi"));
        PlacedSlot otherDay = placed(3L, "PHY103", DayOfWeek.TUESDAY, 8, 10, "LT 1", Map.of(10L, "Ada Obi"));
        PlacedSlot elsewhere = placed(4L, "CHM101", DayOfWeek.MONDAY, 9, 11, "Chem Lab", Map.of(20L, "Bola Ade"));
        PlacedSlot sameRoom = placed(5L, "CHM102", DayOfWeek.MONDAY, 9, 10, " lt 1 ", Map.of(30L, "Chi Eze"));

        assertThat(TimetableClashes.find(List.of(a, touching, otherDay, elsewhere), p -> true)).isEmpty();

        List<Clash> clashes = TimetableClashes.find(List.of(a, touching, otherDay, elsewhere, sameRoom), p -> true);
        assertThat(clashes).extracting(Clash::kind).containsExactly("VENUE");
        assertThat(clashes.get(0).message()).isEqualTo("LT 1 is booked for PHY101 and CHM102 at the same time on Monday");

        PlacedSlot adaTwice = placed(6L, "PHY201", DayOfWeek.MONDAY, 9, 11, "LT 3", Map.of(10L, "Ada Obi"));
        List<Clash> lecturer = TimetableClashes.find(List.of(a, adaTwice, elsewhere), p -> p.slot().id() == 6L);
        assertThat(lecturer).extracting(Clash::kind, Clash::subject).containsExactly(org.assertj.core.groups.Tuple.tuple("LECTURER", "Ada Obi"));
        assertThat(TimetableClashes.find(List.of(a, adaTwice, elsewhere), p -> p.slot().id() == 4L)).isEmpty();
    }

    @Test
    void icsEscapesTextAndFoldsLongLines() {
        SlotResponse s = new SlotResponse(9L, 1L, "PHY101", "A very long course title; with commas, semicolons and more words to fold the line",
                SlotKind.TUTORIAL, DayOfWeek.FRIDAY, LocalTime.of(14, 0), LocalTime.of(15, 30), "Room 1", List.of("Ada Obi", "Bola Ade"));
        String ics = IcsCalendar.write("Teaching 2026/2027 First", LocalDate.of(2026, 10, 5), LocalDate.of(2027, 2, 12), List.of(s),
                Instant.parse("2026-12-24T09:00:00Z"));

        assertThat(ics).contains("DTSTART:20261009T140000\r\n").contains("DTEND:20261009T153000\r\n");
        assertThat(ics).contains("DESCRIPTION:Lecturers: Ada Obi\\, Bola Ade\r\n");
        String unfolded = ics.replace("\r\n ", "");
        assertThat(unfolded).contains("SUMMARY:PHY101 Tutorial - A very long course title\\; with commas\\, semicolons and more words to fold the line\r\n");
        for (String line : ics.split("\r\n")) assertThat(line.getBytes(StandardCharsets.UTF_8).length).isLessThanOrEqualTo(75);
    }

    @Test
    void csvReadsQuotedCellsAndSemicolonsAndWritesSafeCells() {
        List<List<String>> rows = TeachingCsv.read("\uFEFFcode;title\r\nPHY101;\"Physics; \"\"basic\"\"\"\n".getBytes(StandardCharsets.UTF_8));
        assertThat(rows).containsExactly(List.of("code", "title"), List.of("PHY101", "Physics; \"basic\""));
        assertThat(TeachingCsv.write(List.of(List.of("=SUM(A1)", "a,b", -1.5)))).isEqualTo("'=SUM(A1),\"a,b\",-1.5\r\n");
    }

    private static PlacedSlot placed(Long id, String code, DayOfWeek day, int from, int to, String venue, Map<Long, String> lecturers) {
        return new PlacedSlot(new SlotResponse(id, id, code, code, SlotKind.LECTURE, day, LocalTime.of(from, 0), LocalTime.of(to, 0),
                venue, List.copyOf(lecturers.values())), lecturers);
    }
}
