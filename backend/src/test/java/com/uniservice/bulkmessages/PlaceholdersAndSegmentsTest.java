package com.uniservice.bulkmessages;

import com.uniservice.bulkmessages.service.Placeholders;
import com.uniservice.bulkmessages.sms.SmsSegments;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import org.junit.jupiter.api.Test;

import static com.uniservice.bulkmessages.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlaceholdersAndSegmentsTest {

    private final StaffProfile ada = profile(1L, user(5L, "Ada", "Obi", "ada@uni.edu"), "UI/001", StaffCategory.ACADEMIC,
            unit(2L, "Department of Physics", null), 12, "0803 123 4567");

    @Test
    void fillsEachPlaceholderWithTheRecipientsDetails() {
        String out = Placeholders.fill("Dear {firstName} {lastName} ({staffNumber}), {unit}: {fullName}, {designation}. {firstName}!", ada);
        assertThat(out).isEqualTo("Dear Ada Obi (UI/001), Department of Physics: Ada Obi, Lecturer. Ada!");
    }

    @Test
    void textWithDollarSignsAndBackslashesIsKeptAsWritten() {
        assertThat(Placeholders.fill("Pay $1 \\ {firstName}", ada)).isEqualTo("Pay $1 \\ Ada");
    }

    @Test
    void anUnknownPlaceholderIsRefusedByName() {
        assertThatThrownBy(() -> Placeholders.check("Hello {firstname} {salary}", "message"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("{firstname}").hasMessageContaining("{salary}");
        Placeholders.check("Hello {firstName}, see {unit}", "message");
    }

    @Test
    void plainTextUses160CharacterSegmentsThen153() {
        assertThat(SmsSegments.of("").segments()).isZero();
        assertThat(SmsSegments.of("a".repeat(160))).isEqualTo(new SmsSegments(160, 1, false, 160));
        assertThat(SmsSegments.of("a".repeat(161))).isEqualTo(new SmsSegments(161, 2, false, 153));
        assertThat(SmsSegments.of("a".repeat(306)).segments()).isEqualTo(2);
        assertThat(SmsSegments.of("a".repeat(307)).segments()).isEqualTo(3);
    }

    @Test
    void someSymbolsCountTwiceAndOtherCharactersSwitchToUnicode() {
        assertThat(SmsSegments.of("a".repeat(158) + "{").characters()).isEqualTo(160);
        assertThat(SmsSegments.of("a".repeat(159) + "€").segments()).isEqualTo(2);
        assertThat(SmsSegments.of("\u1EB8" + "a".repeat(69))).isEqualTo(new SmsSegments(70, 1, true, 70));
        SmsSegments unicode = SmsSegments.of("\u1EB8" + "a".repeat(70));
        assertThat(unicode.unicode()).isTrue();
        assertThat(unicode.segments()).isEqualTo(2);
        assertThat(unicode.perSegment()).isEqualTo(67);
    }
}
