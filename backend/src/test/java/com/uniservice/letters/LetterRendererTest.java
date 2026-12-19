package com.uniservice.letters;

import com.uniservice.letters.service.LetterRenderer;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LetterRendererTest {

    @Test
    void fillsKnownValuesAndKeepsMissingOnesVisible() {
        var r = LetterRenderer.render("Dear {{ staffName }}, grade {{gradeLevel}}, cost $5 {{purpose}}",
                Map.of("staffName", "Ada Obi", "gradeLevel", "12"));
        assertThat(r.text()).isEqualTo("Dear Ada Obi, grade 12, cost $5 {{purpose}}");
        assertThat(r.missing()).containsExactly("purpose");
    }

    @Test
    void reportsPlaceholdersItDoesNotKnow() {
        assertThat(LetterRenderer.unknownPlaceholders("{{staffName}} {{salary}}", null, "{{salary}} {{bank}}"))
                .containsExactly("salary", "bank");
        assertThat(LetterRenderer.hasPlaceholders("no placeholders { here }")).isFalse();
    }
}
