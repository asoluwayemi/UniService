package com.uniservice.research;

import com.uniservice.research.service.AuthorNames;
import com.uniservice.research.service.BibliographyParser;
import com.uniservice.research.service.BibliographyParser.Entry;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BibliographyParserTest {

    private static List<Entry> parse(String text, String name) {
        return BibliographyParser.parse(text.getBytes(StandardCharsets.UTF_8), name);
    }

    // ---- BibTeX ----

    @Test
    void readsAnOrdinaryBibtexArticle() {
        List<Entry> e = parse("""
                @article{obi2024,
                  author  = {Obi, Ada and Bello, Tunde K. and Smith, John},
                  title   = {Malaria Vectors in {Ibadan}},
                  journal = {African Journal of Medicine},
                  year    = {2024},
                  volume  = {13},
                  number  = {2},
                  pages   = {101--115},
                  doi     = {10.1234/ajm.2024.13},
                }
                """, "refs.bib");
        assertThat(e).hasSize(1);
        Entry a = e.get(0);
        assertThat(a.category()).isEqualTo("JOURNAL");
        assertThat(a.title()).isEqualTo("Malaria Vectors in Ibadan");
        assertThat(a.authors()).containsExactly("Obi, Ada", "Bello, Tunde K.", "Smith, John");
        assertThat(a.venue()).isEqualTo("African Journal of Medicine");
        assertThat(a.year()).isEqualTo(2024);
        assertThat(a.volume()).isEqualTo("13");
        assertThat(a.issue()).isEqualTo("2");
        assertThat(a.pages()).isEqualTo("101-115");
        assertThat(a.doi()).isEqualTo("10.1234/ajm.2024.13");
        assertThat(a.problems()).isEmpty();
    }

    @Test
    void copesWithOddBibtexFormatting() {
        List<Entry> e = parse("""
                \uFEFFThis file was exported by a reference manager. @ signs in prose are fine.
                @String{ajm = "African Journal of Medicine"}
                @COMMENT{ ignore me }
                @ARTICLE{key1,AUTHOR="Ad{\\'e}y{\\'e}m{\\'i} Oluwa AND J. Doe and others",TITLE="On {N}igerian {\\emph{Soils}}",
                JOURNAL=ajm,YEAR=2021,MONTH=jan,PAGES="5 -- 9",DOI="https://doi.org/10.5555/XYZ.1"}

                @InProceedings( conf22 ,
                  title = "Solar " # "Drying of Cassava",
                  booktitle={Proceedings of the {IEEE} Conference \\& Expo},
                  author={Bello, Tunde},
                  year = 2022
                )
                @inbook{ch, title={A Chapter}, booktitle={Big Book}, publisher={Spectrum}, author={Ada Obi}, year={c. 2019}}
                @misc{nodate, title={Undated working paper}, author={Ada Obi}}
                @book{notitle, author={Nobody}, year=2020}
                """, "export.txt");
        assertThat(e).extracting(Entry::title).containsExactly(
                "On Nigerian Soils", "Solar Drying of Cassava", "A Chapter", "Undated working paper");
        Entry first = e.get(0);
        assertThat(first.authors()).containsExactly("Adeyemi Oluwa", "J. Doe");
        assertThat(first.venue()).isEqualTo("African Journal of Medicine");
        assertThat(first.pages()).isEqualTo("5-9");
        assertThat(first.doi()).isEqualTo("10.5555/XYZ.1");
        assertThat(first.year()).isEqualTo(2021);

        Entry conf = e.get(1);
        assertThat(conf.category()).isEqualTo("CONFERENCE");
        assertThat(conf.venue()).isEqualTo("Proceedings of the IEEE Conference & Expo");
        assertThat(conf.year()).isEqualTo(2022);

        assertThat(e.get(2).category()).isEqualTo("BOOK_CHAPTER");
        assertThat(e.get(2).venue()).isEqualTo("Big Book");
        assertThat(e.get(2).year()).isEqualTo(2019);

        assertThat(e.get(3).category()).isEqualTo("OTHER");
        assertThat(e.get(3).year()).isNull();
        assertThat(e.get(3).problems()).containsExactly("No year");
    }

    @Test
    void readsAnUnterminatedLastBibtexEntry() {
        List<Entry> e = parse("@article{x, title={Cut short}, year={2020}, author={A. Obi}", "x.bib");
        assertThat(e).extracting(Entry::title).containsExactly("Cut short");
    }

    // ---- RIS ----

    @Test
    void readsOrdinaryRis() {
        List<Entry> e = parse("""
                TY  - JOUR
                AU  - Obi, Ada
                AU  - Bello, Tunde
                TI  - Malaria vectors in Ibadan
                JO  - African Journal of Medicine
                PY  - 2024/03/01/
                VL  - 13
                IS  - 2
                SP  - 101
                EP  - 115
                DO  - 10.1234/AJM.2024.13
                UR  - https://example.org/a~1
                ER  -
                TY  - CHAP
                TI  - A chapter
                T2  - The big book
                A1  - Ada Obi
                PY  - 2019
                ER  -
                """, "refs.ris");
        assertThat(e).hasSize(2);
        Entry a = e.get(0);
        assertThat(a.category()).isEqualTo("JOURNAL");
        assertThat(a.authors()).containsExactly("Obi, Ada", "Bello, Tunde");
        assertThat(a.venue()).isEqualTo("African Journal of Medicine");
        assertThat(a.year()).isEqualTo(2024);
        assertThat(a.pages()).isEqualTo("101-115");
        assertThat(a.doi()).isEqualTo("10.1234/AJM.2024.13");
        assertThat(a.url()).isEqualTo("https://example.org/a~1");
        assertThat(e.get(1).category()).isEqualTo("BOOK_CHAPTER");
        assertThat(e.get(1).venue()).isEqualTo("The big book");
    }

    @Test
    void copesWithOddRisFormatting() {
        // Windows line ends, a tag with one space, a title continued on the next line, semicolon-separated authors,
        // a conference paper and no ER at the very end.
        String text = "TY - CPAPER\r\nT1 - Solar drying of\r\n   cassava chips\r\nAU - Bello, Tunde; Obi, Ada\r\n"
                + "Y1  - 2022///\r\nBT  - Proc. Energy Conf.\r\nSP  - 12-18\r\nEP  - 18\r\n\r\n"
                + "TY  - PAT\r\nTI  - Grain dryer\r\nPY  - 2023\r\n";
        List<Entry> e = parse(text, "scopus.txt");
        assertThat(e).hasSize(2);
        assertThat(e.get(0).title()).isEqualTo("Solar drying of cassava chips");
        assertThat(e.get(0).category()).isEqualTo("CONFERENCE");
        assertThat(e.get(0).authors()).containsExactly("Bello, Tunde", "Obi, Ada");
        assertThat(e.get(0).pages()).isEqualTo("12-18");
        assertThat(e.get(0).venue()).isEqualTo("Proc. Energy Conf.");
        assertThat(e.get(1).category()).isEqualTo("PATENT");
        assertThat(e.get(1).problems()).containsExactly("No authors");
    }

    @Test
    void refusesEmptyOrReferenceFreeFiles() {
        assertThatThrownBy(() -> BibliographyParser.parse(new byte[0], "x.bib")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> parse("just some text", "notes.txt"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("No references");
    }

    // ---- author names ----

    @Test
    void matchesAuthorNamesToStaffNames() {
        assertThat(AuthorNames.matches("Obi, Ada", "Ada", "Obi")).isTrue();
        assertThat(AuthorNames.matches("A. C. Obi", "Ada", "Obi")).isTrue();
        assertThat(AuthorNames.matches("Obi", "Ada", "Obi")).isTrue();
        assertThat(AuthorNames.matches("Adéyemí Oluwa", "Adeyemi", "Oluwa")).isTrue();
        assertThat(AuthorNames.matches("B. Obi", "Ada", "Obi")).isFalse();
        assertThat(AuthorNames.matches("Obi, Ada", "Ada", "Okafor")).isFalse();
    }
}
