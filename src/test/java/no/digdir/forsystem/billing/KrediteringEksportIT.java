package no.digdir.forsystem.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;

import no.digdir.forsystem.archive.FileArchive;
import no.digdir.forsystem.export.EksportService;
import no.digdir.forsystem.usage.Bruksdata;
import no.digdir.forsystem.usage.BruksdataKandidatService;
import no.digdir.forsystem.usage.Bruksdatatype;
import no.digdir.forsystem.usage.Forhaandsvisning;
import no.digdir.forsystem.usage.Kilde;
import no.digdir.forsystem.usage.Raadata;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * A credit correction is exported as two LG04 files — credit notes and new invoices (OQ-29 b, Økonomi with
 * Regnskap 2026-12-03). Runs with the export switch on, as in tt02 where Regnskap tests the files.
 */
@AutoConfigureMockMvc
@TestPropertySource(properties = "forsystem.korrigering.eksport-enabled=true")
class KrediteringEksportIT extends BillingFixture {

    private static final String A = "100000001";
    private static final String B = "100000002";
    private static final Charset CP1252 = Charset.forName("windows-1252");

    @Autowired BruksdataKandidatService kandidater;
    @Autowired EksportService eksport;
    @Autowired EksportfilRepository eksportfiler;
    @Autowired Lg04AvstemmingRepository avstemminger;
    @Autowired FileArchive arkiv;
    @Autowired MockMvc mvc;
    @Autowired FakturaRepository fakturaer;

    @Test
    void creditCorrectionIsTwoLg04FilesEachReconciledOnItsOwn() throws Exception {
        // V1: A 100 × 2.00 and B 10 × 2.00, exported as one file.
        settKontoAlle();
        Long prisversjon = aktivVersjon(JAN.førsteDag(), null).id();
        pris(prisversjon, "melding", "2.0000");
        Long kundeA = kunde(A, "Kunde A", "AKTIV", null).id();
        Long kundeB = kunde(B, "Kunde B", "AKTIV", null).id();
        regel(kundeA, "KN1", null, null, null);
        regel(kundeB, "KN2", null, null, null);
        Long imp = nyImport(JAN);
        bruk(imp, JAN, A, "melding", Bruksdatatype.BRUKSVOLUM, "100", null);
        bruk(imp, JAN, B, "melding", Bruksdatatype.BRUKSVOLUM, "10", null);
        Fakturakjoring v1 = generer(JAN);
        kjoringer.save(kjoringer.findById(v1.id()).orElseThrow()
                .medStatus(Kjoringstatus.EKSPORTERT.name(), "test", OffsetDateTime.now()));

        // V2 credits A (−200.00) and invoices it again (120 × 2.00 = 240.00).
        var sammenligning = kandidater.opprettHvisEksportert(fraDwh(new Forhaandsvisning(JAN, "ny-dwh.csv", Kilde.DWH,
                List.of(volum(A, "120"), volum(B, "10")), List.of(), List.of(), List.of("eksportert kjøring finnes"),
                List.of(), new Raadata("k1".getBytes(StandardCharsets.UTF_8), OffsetDateTime.now(), null, null), null)))
                .orElseThrow();
        Fakturakjoring v2 = tjeneste.genererKorrigeringForKunder(sammenligning.sammenligning().id(), List.of(A),
                false, "Mer bruk", Korrigeringsmetode.KREDIT_OG_NY);
        Faktura kreditnota = fakturaer.findByKjoringIdOrderByOrdreNr(v2.id()).stream()
                .filter(Faktura::erKreditnota).findFirst().orElseThrow();
        tjeneste.settKreditertFakturanummer(v2.id(), kreditnota.id(), "2027000123");
        godkjennEtterAksept(v2.id());

        mvc.perform(get("/kjoringer/{id}", v2.id()).with(user("leser").roles("LESER")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Testeksport.")))
                .andExpect(content().string(containsString("hver sin LG04-fil")));

        eksport.eksporter(v2.id());

        List<Eksportfil> lg04 = eksportfiler.findByKjoringIdOrderByType(v2.id()).stream()
                .filter(f -> "LG04".equals(f.type())).toList();
        assertThat(lg04).extracting(Eksportfil::filnavn).containsExactlyInAnyOrder(
                "lg04-2027-01-01-v2-kreditnotaer.txt", "lg04-2027-01-01-v2-nye-fakturaer.txt");
        String kreditfil = new String(arkiv.hent(fil(lg04, "kreditnotaer").blobUrl()), CP1252);
        String nyfil = new String(arkiv.hent(fil(lg04, "nye-fakturaer").blobUrl()), CP1252);
        // Order numbers run on from the credit file into the new-invoice file: no number is used twice.
        assertThat(ordreNr(kreditfil)).isEqualTo("1");
        assertThat(ordreNr(nyfil)).isEqualTo("2");
        assertThat(kreditfil).contains("-20000").doesNotContain("24000");
        assertThat(nyfil).contains("24000").doesNotContain("-20000");
        // The credited invoice number is in text1 (offset 3544, c100) on the credit note's header line only.
        List<String> kreditlinjer = kreditfil.lines().toList();
        assertThat(kreditlinjer.get(0).substring(3544, 3644).strip()).isEqualTo("2027000123");
        assertThat(kreditlinjer.subList(1, kreditlinjer.size()))
                .allSatisfy(l -> assertThat(l.substring(3544, 3644).isBlank()).isTrue());
        assertThat(nyfil.lines()).allSatisfy(l -> assertThat(l.substring(3544, 3644).isBlank()).isTrue());

        assertThat(avstemminger.findByKjoringIdOrderById(v2.id()))
                .extracting(Lg04Avstemming::del, Lg04Avstemming::sumOreFil, Lg04Avstemming::antallOrdrerFil)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("KREDITNOTAER", -20000L, 1),
                        org.assertj.core.groups.Tuple.tuple("NYE_FAKTURAER", 24000L, 1));
        var samlet = eksport.avstemmingFor(v2.id()).orElseThrow();
        assertThat(samlet.stemmer()).isTrue();
        assertThat(samlet.sumOreFil()).isEqualTo(4000L);
        assertThat(eksport.kontrollerArkiv(v2.id())).hasSize(2)
                .allSatisfy(a -> assertThat(a.stemmer()).isTrue());

        mvc.perform(get("/kjoringer/{id}/kontroller", v2.id()).with(user("leser").roles("LESER")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("eksportert som to")))
                .andExpect(content().string(containsString("Nye fakturaer")));
        mvc.perform(get("/kjoringer/{id}", v2.id()).with(user("leser").roles("LESER")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("disse to LG04-filene")))
                .andExpect(content().string(containsString("Kreditnotaer: 1 fakturaer")));
        mvc.perform(get("/kjoringer/{id}/lg04-kontroll", v2.id()).with(user("leser").roles("LESER")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Kreditnotaer")));
    }

    private static Eksportfil fil(List<Eksportfil> filer, String del) {
        return filer.stream().filter(f -> f.filnavn().contains(del)).findFirst().orElseThrow();
    }

    /** Order number at offset 3130 (c15) of the first line. */
    private static String ordreNr(String fil) {
        return fil.lines().findFirst().orElseThrow().substring(3130, 3145).strip();
    }

    private Bruksdata volum(String orgnr, String antall) {
        return new Bruksdata(null, null, JAN.førsteDag(), orgnr, produktId("melding"),
                Bruksdatatype.BRUKSVOLUM.name(), new java.math.BigDecimal(antall), null);
    }
}
