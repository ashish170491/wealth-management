package com.example.trading.analyst;

import com.example.trading.analyst.FeedSubjectCheck.Decision;
import com.example.trading.analyst.FeedSubjectCheck.Entry;
import com.example.trading.analyst.FeedSubjectCheck.Kind;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the check that a research note's feed id points at the company the note is about (B-200).
 *
 * <p><b>Every heading, link and label here is verbatim from the live ledger and id map</b>, with the
 * row id named, because the invented cases for the headline parser all passed while real headlines
 * did not (Gotcha 126a). The one exception is HCI's label: that id has never been looked up, because
 * the code this fixes stopped at the first id that resolved, and it is marked where used.
 *
 * <p>Several cases are built so the rule and its most plausible alternative disagree (the B-138
 * lesson): "refuse any disagreement" would refuse the Zomato note, and "re-file to the best match"
 * would move Kalpataru Projects to Kalpataru Ltd. The rule must do neither.
 */
class FeedSubjectCheckTest {

    // The live id map, the parts these cases touch.
    private static final Entry SANDHAR = new Entry("STL05", "SANDHAR", "Sandhar Technol");
    private static final Entry THYROCARE = new Entry("TT14", "THYROCARE", "Thyrocare Techn");
    private static final Entry ATMASTCO = new Entry("AL19", "ATMASTCO", "Atmastco");
    private static final Entry ACC = new Entry("ACC", "ACC", "ACC");
    private static final Entry RAJPUTANA = new Entry("RBL02", "RAJPUTANA", "Rajputana Bio");
    private static final Entry ROSSARI = new Entry("RB04", "ROSSARI", "Rossari");
    private static final Entry DIVISLAB = new Entry("DL03", "DIVISLAB", "Divis Labs");
    private static final Entry DRREDDY = new Entry("DRL", "DRREDDY", "Dr Reddys Labs");
    private static final Entry JSWCEMENT = new Entry("JCL02", "JSWCEMENT", "JSW Cement");
    private static final Entry JKCEMENT = new Entry("JKC03", "JKCEMENT", "J. K. Cement");
    private static final Entry SOLARINDS = new Entry("SE20", "SOLARINDS", "Solar Ind");
    private static final Entry SAFARI = new Entry("SII01", "SAFARI", "Safari Ind");
    private static final Entry DABUR = new Entry("DI", "DABUR", "Dabur India");
    private static final Entry SHOPER_RE = new Entry("SS55", "SHOPER-RE", "Shoppers St-RE");
    private static final Entry SHOPERSTOP = new Entry("SS51", "SHOPERSTOP", "Shoppers Stop");
    private static final Entry AIRTELPP = new Entry("BAP03", "AIRTELPP", "Bharti Air PP");
    private static final Entry BHARTIARTL = new Entry("BTV", "BHARTIARTL", "Bharti Airtel");
    private static final Entry ABREL = new Entry("CTI", "ABREL", "Aditya Birla Re");
    private static final Entry ABB = new Entry("ABB", "ABB", "ABB India");
    private static final Entry HIKAL = new Entry("HCI", "HIKAL", "Hikal");   // label assumed: never looked up
    private static final Entry ETERNAL = new Entry("Z01", "ETERNAL", "Eternal");
    private static final Entry TMPV = new Entry("TEL", "TMPV", "TMPV");
    private static final Entry TMCV = new Entry("TML02", "TMCV", "Tata Motors Com");
    private static final Entry KPIL = new Entry("KPT", "KPIL", "KPIL");
    private static final Entry KALPATARU = new Entry("KL02", "KALPATARU", "Kalpataru");
    private static final Entry ABCAPITAL = new Entry("ABC07", "ABCAPITAL", "AB Capital");
    private static final Entry ABFRL = new Entry("PFR", "ABFRL", "Aditya Birla F");
    private static final Entry MMFIN = new Entry("MMF04", "M&MFIN", "MM Financial");
    private static final Entry IGL = new Entry("IG04", "IGL", "IGL");
    private static final Entry LTTS = new Entry("LTS", "LTTS", "LT Technology");
    private static final Entry KIOCL = new Entry("KIO", "KIOCL", "KIOCL");
    private static final Entry IOC = new Entry("IOC", "IOC", "IOC");

    private static final List<Entry> DIRECTORY = List.of(
            SANDHAR, THYROCARE, ATMASTCO, ACC, RAJPUTANA, ROSSARI, DIVISLAB, DRREDDY, JSWCEMENT, JKCEMENT,
            SOLARINDS, SAFARI, DABUR, SHOPER_RE, SHOPERSTOP, AIRTELPP, BHARTIARTL, ABREL, ABB, HIKAL,
            ETERNAL, TMPV, TMCV, KPIL, KALPATARU, ABCAPITAL, ABFRL, MMFIN, IGL, LTTS, KIOCL, IOC);

    private static Decision decide(String heading, String url, Entry... ids) {
        return FeedSubjectCheck.decide(heading, url, List.of(ids), DIRECTORY);
    }

    @Nested
    @DisplayName("A note filed under another company's id is refused")
    class WrongCompany {

        @Test
        @DisplayName("#743: a Thyrocare note on Sandhar's id - the one that was scored as a hit for ICICI Securities")
        void thyrocareUnderSandhar() {
            Decision d = decide("Buy Thyrocare Technologies; target of Rs 650: ICICI Securities",
                    "https://images.moneycontrol.com/static-mcnews/2026/07/20260724075319_Thyrocare-Technologies-2407026-icici.pdf",
                    SANDHAR);
            assertThat(d.kind()).isEqualTo(Kind.REFUSE_OTHER_COMPANY);
            assertThat(d.others()).containsExactly("THYROCARE");
            assertThat(d.reason()).contains("Thyrocare Technologies").contains("SANDHAR");
        }

        @Test
        @DisplayName("#6810: an ACC note on Atmastco's id - a label that spells its ticker in mixed case is still a name")
        void accUnderAtmastco() {
            Decision d = decide("Neutral ACC; target of Rs 2550: Motilal Oswal",
                    "https://images.moneycontrol.com/static-mcnews/2024/01/ACC-2612024-moti.pdf", ATMASTCO);
            assertThat(d.kind()).isEqualTo(Kind.REFUSE_OTHER_COMPANY);
            assertThat(d.others()).containsExactly("ACC");
        }

        @Test
        @DisplayName("#6841: Rossari Biotech on Rajputana Bio's id - a shared industry word is not agreement")
        void rossariUnderRajputana() {
            Decision d = decide("Buy Rossari Biotech; target of Rs 925: KR Choksey",
                    "https://images.moneycontrol.com/static-mcnews/2024/01/Rossari-Biotech-2612024-kr.pdf", RAJPUTANA);
            assertThat(d.kind()).isEqualTo(Kind.REFUSE_OTHER_COMPANY);
            assertThat(d.others()).containsExactly("ROSSARI");
        }

        @Test
        @DisplayName("#4762: Dr. Reddy's on Divi's id, matched to the truncated 'Dr Reddys Labs' label")
        void drReddysUnderDivis() {
            Decision d = decide("Reduce Dr. Reddy's Laboratories; target of Rs 1335 Prabhudas Lilladher",
                    "https://images.moneycontrol.com/static-mcnews/2024/11/20241106102609_Dr.-Reddys-Laboratories-06112024-prabhu.pdf",
                    DIVISLAB);
            assertThat(d.kind()).isEqualTo(Kind.REFUSE_OTHER_COMPANY);
            assertThat(d.others()).containsExactly("DRREDDY");
        }

        @Test
        @DisplayName("#6844: JK Cement on JSW Cement's id - 'cement' in both names proves nothing")
        void jkCementUnderJswCement() {
            Decision d = decide("Buy JK Cement; target of Rs 4700: Motilal Oswal",
                    "https://images.moneycontrol.com/static-mcnews/2024/01/JK-Cement-24012024-moti.pdf", JSWCEMENT);
            assertThat(d.kind()).isEqualTo(Kind.REFUSE_OTHER_COMPANY);
            assertThat(d.others()).containsExactly("JKCEMENT");
        }

        @Test
        @DisplayName("#1883: Safari Industries on Solar Industries' id - 'Industries' and 'Ind' are not a match")
        void safariUnderSolar() {
            Decision d = decide("Hold Safari Industries India; target of Rs 2191: Prabhudas Lilladher",
                    "https://images.moneycontrol.com/static-mcnews/2026/02/20260211063900_Safari-Industries-India-1102026-prabhu.pdf",
                    SOLARINDS);
            assertThat(d.kind()).isEqualTo(Kind.REFUSE_OTHER_COMPANY);
            assertThat(d.others()).containsExactly("SAFARI");
        }
    }

    @Nested
    @DisplayName("A note on a company filed under its rights-entitlement or partly-paid line is refused")
    class TemporaryLines {

        @Test
        @DisplayName("#774: Shoppers Stop on the rights-entitlement line - the names agree, the instrument does not")
        void shoppersStopRightsEntitlement() {
            Decision d = decide("Hold Shoppers Stop; target of Rs 360: ICICI Securities",
                    "https://images.moneycontrol.com/static-mcnews/2026/07/20260723072608_Shoppers-Stop-2307026-icici.pdf",
                    SHOPER_RE);
            assertThat(d.kind()).isEqualTo(Kind.REFUSE_TEMPORARY_LINE);
            assertThat(d.symbol()).isNull();
        }

        @Test
        @DisplayName("#1711: Bharti Airtel on the partly-paid line, whose PDF link names Hyundai - the heading decides")
        void bhartiPartlyPaid() {
            Decision d = decide("Buy Bharti Airtel; target of Rs 2355: Motilal Oswal",
                    "https://images.moneycontrol.com/static-mcnews/2026/03/20260302051924_Hyundai-Motor-0203026-moti.pdf",
                    AIRTELPP);
            assertThat(d.kind()).isEqualTo(Kind.REFUSE_TEMPORARY_LINE);
            assertThat(d.subject()).isEqualTo("Bharti Airtel");
        }

        @Test
        @DisplayName("'Aditya Birla Re' is Aditya Birla Real Estate: temporary is judged on the symbol, not the label")
        void realEstateIsNotARightsLine() {
            assertThat(FeedSubjectCheck.temporary(ABREL)).isFalse();
            assertThat(FeedSubjectCheck.temporary(SHOPER_RE)).isTrue();
            assertThat(FeedSubjectCheck.temporary(AIRTELPP)).isTrue();
        }
    }

    @Nested
    @DisplayName("On a row carrying two ids, the one the note names is chosen")
    class MultipleIds {

        @Test
        @DisplayName("#7666: a Dabur note on [Safari, Dabur] is Dabur, though Safari's id comes first")
        void daburNotSafari() {
            Decision d = decide("Neutral Dabur; target of Rs 425: Motilal Oswal",
                    "https://images.moneycontrol.com/static-mcnews/2026/11/20261107105528_Dabur_06112026_Motilal-Oswal.pdf",
                    SAFARI, DABUR);
            assertThat(d.kind()).isEqualTo(Kind.USE);
            assertThat(d.symbol()).isEqualTo("DABUR");
            assertThat(d.entry().scid()).isEqualTo("DI");
        }

        @Test
        @DisplayName("#6474: a Hikal note on [ABB, Hikal] is Hikal")
        void hikalNotAbb() {
            Decision d = decide("Buy Hikal; target of Rs 390: Anand Rathi",
                    "https://images.moneycontrol.com/static-mcnews/2024/04/Anand-Rathi_Hical_180424.pdf", ABB, HIKAL);
            assertThat(d.symbol()).isEqualTo("HIKAL");
        }
    }

    @Nested
    @DisplayName("Renames and abbreviations are kept: a different spelling is not evidence")
    class GenuineNotes {

        @Test
        @DisplayName("#4878: a Zomato note on Eternal's id is kept - refusing every disagreement would lose it")
        void zomatoRename() {
            Decision d = decide("Buy Zomato; target of Rs 284: Geojit Financial Services",
                    "https://images.moneycontrol.com/static-mcnews/2024/10/20241029041002_Zomato-29102024-geo.pdf", ETERNAL);
            assertThat(d.kind()).isEqualTo(Kind.USE);
            assertThat(d.symbol()).isEqualTo("ETERNAL");
        }

        @Test
        @DisplayName("#228: Kalpataru Projects stays on KPIL - re-filing to the best match would move it to Kalpataru Ltd")
        void kalpataruIsNotReFiled() {
            Decision d = decide("Buy Kalpataru Projects International; target of Rs 1600: Motilal Oswal",
                    "https://images.moneycontrol.com/static-mcnews/2026/08/20260812083248_Kalpataru-Projects-International_12082026_Motilal-Oswal.pdf",
                    KPIL);
            assertThat(d.kind()).isEqualTo(Kind.USE);
            assertThat(d.symbol()).isEqualTo("KPIL");
        }

        @Test
        @DisplayName("A pre-demerger 'Tata Motors' note stays on TMPV though TMCV's label is 'Tata Motors Com'")
        void tataMotorsIsNotMovedToTheDemergedCompany() {
            Decision d = decide("Buy Tata Motors; target of Rs 1200: Motilal Oswal", null, TMPV);
            assertThat(d.kind()).isEqualTo(Kind.USE);
            assertThat(d.symbol()).isEqualTo("TMPV");
        }

        @Test
        @DisplayName("#499, #792, #3: initials and short labels agree ('AB Capital', 'MM Financial', IGL)")
        void abbreviationsAgree() {
            assertThat(decide("Buy Aditya Birla Capital; target of Rs 480: Motilal Oswal", null, ABCAPITAL).reason())
                    .isEqualTo("the id's company matches the note");
            assertThat(decide("Buy Mahindra and Mahindra Financial; target of Rs 405: Motilal Oswal", null, MMFIN).reason())
                    .isEqualTo("the id's company matches the note");
            assertThat(decide("Buy Indraprastha Gas; target of Rs 195: Motilal Oswal", null, IGL).symbol())
                    .isEqualTo("IGL");
        }

        @Test
        @DisplayName("#499: 'Aditya Birla Capital' is not refused because 'Aditya Birla F' shares a prefix")
        void sharedGroupPrefixIsNotAnotherCompany() {
            assertThat(FeedSubjectCheck.strongMatch("Aditya Birla Capital", "Aditya Birla F")).isFalse();
            assertThat(FeedSubjectCheck.strongMatch("Aditya Birla Fashion and Retail", "Aditya Birla F")).isTrue();
        }

        @Test
        @DisplayName("#5734: the feed's '&amp;' is decoded, so L&T Technology is not cut at the semicolon")
        void htmlEntity() {
            Decision d = decide("Buy L&amp;T Technology Services; target of Rs 5,500: Sharekhan",
                    "https://images.moneycontrol.com/static-mcnews/2024/07/20240722071141_LTTS-Jul19_2024.pdf", LTTS);
            assertThat(d.subject()).isEqualTo("L&T Technology Services");
            assertThat(d.kind()).isEqualTo(Kind.USE);
        }
    }

    @Nested
    @DisplayName("Reading the note")
    class Reading {

        @Test
        @DisplayName("The three heading shapes on file: semicolon, colon, and 'target' with no separator")
        void headingShapes() {
            assertThat(FeedSubjectCheck.headingCompany("Buy Fortis Healthcare: target of Rs 1200: ICICI Securities"))
                    .isEqualTo("Fortis Healthcare");
            assertThat(FeedSubjectCheck.headingCompany("Accumulate Voltamp Transformers target of Rs 11,003: Prabhudas Lilladher"))
                    .isEqualTo("Voltamp Transformers");
            assertThat(FeedSubjectCheck.headingCompany("Reducde Dr. Reddy's Laboratories; target of Rs 1335"))
                    .isEqualTo("Dr. Reddy's Laboratories");
        }

        @Test
        @DisplayName("With no heading, the PDF file name is read instead")
        void slugFallback() {
            assertThat(FeedSubjectCheck.slugCompany(
                    "https://images.moneycontrol.com/static-mcnews/2024/01/Rossari-Biotech-2612024-kr.pdf"))
                    .isEqualTo("Rossari Biotech");
            Decision d = decide(null,
                    "https://images.moneycontrol.com/static-mcnews/2024/01/JK-Cement-24012024-moti.pdf", JSWCEMENT);
            assertThat(d.kind()).isEqualTo(Kind.REFUSE_OTHER_COMPANY);
        }

        @Test
        @DisplayName("A note that names no company is filed on its id - there is nothing to check, not a disagreement")
        void noSubject() {
            Decision d = decide(null, null, SANDHAR);
            assertThat(d.kind()).isEqualTo(Kind.USE);
            assertThat(d.symbol()).isEqualTo("SANDHAR");
        }

        @Test
        @DisplayName("No id resolved: the caller falls back to the heading, as before")
        void noId() {
            assertThat(decide("Buy ACC; target of Rs 2550: Motilal Oswal", null).kind()).isEqualTo(Kind.NO_ID);
        }
    }

    @Test
    @DisplayName("KNOWN LIMIT, #476: IOCL notes on KIOCL's id pass, because the label is only the ticker. "
            + "A failure here may be a fix - the repair moved these rows by hand")
    void knownLimitTickerOnlyLabel() {
        Decision d = decide("Neutral IOCL; target of Rs 150: Motilal Oswal",
                "https://images.moneycontrol.com/static-mcnews/2026/08/20260804050755_IOCL-0407026-moti.pdf", KIOCL);
        assertThat(d.kind()).isEqualTo(Kind.USE);
        assertThat(d.symbol()).isEqualTo("KIOCL");
    }
}
