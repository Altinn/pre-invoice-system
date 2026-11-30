package no.digdir.forsystem.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;

import no.digdir.forsystem.common.Regelbrudd;
import no.digdir.forsystem.export.EksportService;
import no.digdir.forsystem.usage.Bruksdata;
import no.digdir.forsystem.usage.BruksdataKandidatService;
import no.digdir.forsystem.usage.Bruksdatatype;
import no.digdir.forsystem.usage.Forhaandsvisning;
import no.digdir.forsystem.usage.KjoringStatusPort;
import no.digdir.forsystem.usage.Kilde;
import no.digdir.forsystem.usage.Raadata;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/** Credit and new invoice (specs/019 stories 5-6, OQ-29 answered 2026-11-26). */
@AutoConfigureMockMvc
class KrediteringIT extends BillingFixture {

    private static final String A = "100000001";
    private static final String B = "100000002";

    @Autowired BruksdataKandidatService kandidater;
    @Autowired KorrigeringskjoringEndringRepository valgte;
    @Autowired FakturaRepository fakturaer;
    @Autowired KjoringStatusPort status;
    @Autowired EksportService eksport;
    @Autowired MockMvc mvc;

    private Long kundeA;

    /** V1 invoiced A 100 × 2.00 with «REF-V1» and B 10 × 2.00; exported. */
    private Fakturakjoring v1() {
        settKontoAlle();
        Long prisversjon = aktivVersjon(JAN.førsteDag(), null).id();
        pris(prisversjon, "melding", "2.0000");
        kundeA = kunde(A, "Kunde A", "AKTIV", null).id();
        Long kundeB = kunde(B, "Kunde B", "AKTIV", null).id();
        regel(kundeA, "KN1", null, null, null);
        regel(kundeB, "KN2", null, null, null);
        referanse(kundeA, null, "REF-V1", null);
        Long imp = nyImport(JAN);
        bruk(imp, JAN, A, "melding", Bruksdatatype.BRUKSVOLUM, "100", null);
        bruk(imp, JAN, B, "melding", Bruksdatatype.BRUKSVOLUM, "10", null);
        Fakturakjoring v1 = generer(JAN);
        eksporter(v1);
        return v1;
    }

    @Test
    void creditReversesTheInvoiceWithItsOldValuesAndTheNewInvoiceCarriesTheNewOnes() throws Exception {
        Fakturakjoring v1 = v1();
        referanse(kundeA, null, "REF-NY", null);
        var sammenligning = kandidater.opprettHvisEksportert(fraDwh(kandidat("c1", "120", "10"))).orElseThrow();

        Fakturakjoring v2 = tjeneste.genererKorrigeringForKunder(sammenligning.sammenligning().id(), List.of(A),
                false, "Ny referanse fra kunden", Korrigeringsmetode.KREDIT_OG_NY);

        assertThat(v2.erKreditering()).isTrue();
        assertThat(v2.korrigeringsmetode()).isEqualTo("KREDIT_OG_NY");
        List<Faktura> fs = tjeneste.fakturaer(v2.id());
        assertThat(fs).hasSize(2);
        Faktura kreditnota = fs.get(0);
        Faktura ny = fs.get(1);
        Faktura v1Faktura = tjeneste.fakturaer(v1.id()).stream()
                .filter(f -> f.organisasjonsnummer().equals(A)).findFirst().orElseThrow();

        assertThat(kreditnota.ordreNr()).isEqualTo(1);
        assertThat(kreditnota.kreditererFakturaId()).isEqualTo(v1Faktura.id());
        assertThat(kreditnota.sumBelop()).isEqualByComparingTo("-200.00");
        assertThat(kreditnota.kundenummer()).isEqualTo("KN1");
        Fakturalinje kreditlinje = tjeneste.linjer(kreditnota.id()).getFirst();
        Fakturalinje v1Linje = tjeneste.linjer(v1Faktura.id()).getFirst();
        assertThat(kreditlinje.kreditererLinjeId()).isEqualTo(v1Linje.id());
        assertThat(kreditlinje.antall()).isEqualByComparingTo("-100");
        assertThat(kreditlinje.belop()).isEqualByComparingTo("-200.00");
        assertThat(kreditlinje.fakturareferanse()).isEqualTo("REF-V1");
        assertThat(kreditlinje.bruksdataId()).isNull();

        assertThat(ny.ordreNr()).isEqualTo(2);
        assertThat(ny.erKreditnota()).isFalse();
        assertThat(ny.sumBelop()).isEqualByComparingTo("240.00");
        Fakturalinje nyLinje = tjeneste.linjer(ny.id()).getFirst();
        assertThat(nyLinje.fakturareferanse()).isEqualTo("REF-NY");
        assertThat(nyLinje.beskrivelse()).startsWith("Bruk av");
        assertThat(nyLinje.bruksdataEndringId()).isNull();
        assertThat(bruksdata.findById(nyLinje.bruksdataId()).orElseThrow().importId())
                .isEqualTo(sammenligning.kandidat().id());
        // Net: what a delta would have invoiced.
        assertThat(kreditnota.sumBelop().add(ny.sumBelop())).isEqualByComparingTo("40.00");
        // The customer's product changes are recorded, so the effective basis after export is the candidate.
        assertThat(valgte.endringIder(v2.id())).hasSize(1);
        // One warning per credit note until the Unit4 number is entered.
        assertThat(tjeneste.funn(v2.id())).filteredOn(f -> f.kode().equals("MANGLER_KREDITERT_FAKTURANUMMER"))
                .singleElement().satisfies(f -> {
                    assertThat(f.fakturaId()).isEqualTo(kreditnota.id());
                    assertThat(f.alvorlighet()).isEqualTo("ADVARSEL");
                    assertThat(f.melding()).contains("ordre 1 i V1");
                });

        mvc.perform(get("/kjoringer/{id}/faktura/{fid}", v2.id(), kreditnota.id())
                        .with(user("leser").roles("LESER")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Kreditnota ordre 1")))
                .andExpect(content().string(containsString("ordre 1 i V1")))
                .andExpect(content().string(containsString("Fakturanummer som krediteres")));
        mvc.perform(get("/kjoringer/{id}/fakturaer", v2.id()).with(user("leser").roles("LESER")))
                .andExpect(content().string(containsString("Kreditnota")));
        mvc.perform(get("/kjoringer/{id}", v2.id()).with(user("leser").roles("LESER")))
                .andExpect(content().string(containsString("Krediter og fakturer på nytt")));
        String liste = new String(eksport.liste(v2.id(), "fakturaliste", "csv").innhold(), StandardCharsets.UTF_8);
        assertThat(liste.lines().findFirst().orElseThrow()).endsWith("kreditnota,krediterer,kreditert_fakturanummer");
        assertThat(liste).contains("ordre 1 i V1");
    }

    @Test
    void referenceOnlyChangeIsCreditedAndInvoicedAgainWithTheSameAmount() {
        v1();
        referanse(kundeA, null, "REF-NY", null);
        var sammenligning = kandidater.opprettHvisEksportert(fraDwh(kandidat("c2", "100", "10"))).orElseThrow();
        Long id = sammenligning.sammenligning().id();
        assertThat(sammenligning.endringer()).isEmpty();

        // A delta cannot correct it, and the message names the method that can.
        assertThatThrownBy(() -> tjeneste.genererKorrigeringForKunder(id, List.of(A), false, "Ref",
                Korrigeringsmetode.DIFFERANSE))
                .isInstanceOf(Regelbrudd.class)
                .hasMessageContaining("Krediter og fakturer på nytt");

        // «Velg alle» with credit takes the customer whose only change is the reference.
        Fakturakjoring v2 = tjeneste.genererKorrigeringForKunder(id, null, true, "Ref",
                Korrigeringsmetode.KREDIT_OG_NY);
        List<Faktura> fs = tjeneste.fakturaer(v2.id());
        assertThat(fs).extracting(Faktura::sumBelop).usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("-200.00"), new BigDecimal("200.00"));
        assertThat(fs).extracting(Faktura::organisasjonsnummer).containsOnly(A);
        assertThat(valgte.endringIder(v2.id())).isEmpty();

        // After export the customer stands with the new invoice's values only.
        eksporter(v2);
        assertThat(status.fakturerteKunder(JAN.førsteDag()).get(A).fakturareferanse()).containsExactly("REF-NY");
    }

    @Test
    void eachInvoiceIsCreditedOnceAndOnlyUntilItHasBeenCredited() {
        v1();
        // V2: a delta for A, exported.
        var forste = kandidater.opprettHvisEksportert(fraDwh(kandidat("c3", "110", "10"))).orElseThrow();
        Fakturakjoring v2 = tjeneste.genererKorrigeringForKunder(forste.sammenligning().id(), List.of(A), false,
                "Delta", Korrigeringsmetode.DIFFERANSE);
        assertThat(v2.korrigeringsmetode()).isEqualTo("DIFFERANSE");
        eksporter(v2);

        // V3: credit A: one credit note for the V1 invoice and one for the V2 delta invoice (OQ-29 h), one new.
        var andre = kandidater.opprettHvisEksportert(fraDwh(kandidat("c4", "130", "10"))).orElseThrow();
        Fakturakjoring v3 = tjeneste.genererKorrigeringForKunder(andre.sammenligning().id(), List.of(A), false,
                "Kreditering", Korrigeringsmetode.KREDIT_OG_NY);
        List<Faktura> v3Fakturaer = tjeneste.fakturaer(v3.id());
        assertThat(v3Fakturaer).extracting(Faktura::sumBelop).usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("-200.00"), new BigDecimal("-20.00"), new BigDecimal("260.00"));
        assertThat(tjeneste.funn(v3.id())).filteredOn(f -> f.kode().equals("MANGLER_KREDITERT_FAKTURANUMMER"))
                .hasSize(2);
        eksporter(v3);

        // V4: credit A again: only V3's new invoice is still to credit.
        var tredje = kandidater.opprettHvisEksportert(fraDwh(kandidat("c5", "140", "10"))).orElseThrow();
        Fakturakjoring v4 = tjeneste.genererKorrigeringForKunder(tredje.sammenligning().id(), List.of(A), false,
                "Igjen", Korrigeringsmetode.KREDIT_OG_NY);
        List<Faktura> v4Fakturaer = tjeneste.fakturaer(v4.id());
        assertThat(v4Fakturaer).extracting(Faktura::sumBelop).usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("-260.00"), new BigDecimal("280.00"));
        assertThat(v4Fakturaer.getFirst().kreditererFakturaId()).isEqualTo(v3Fakturaer.get(2).id());
    }

    @Test
    void aRemovedCustomerIsOnlyCredited() {
        v1();
        Forhaandsvisning fv = new Forhaandsvisning(JAN, "ny-dwh.csv", Kilde.DWH,
                List.of(volum(A, produktId("melding"), "100")), List.of(), List.of(),
                List.of("eksportert kjøring finnes"), List.of(),
                new Raadata("c6".getBytes(StandardCharsets.UTF_8), OffsetDateTime.now(), null, null), null);
        var sammenligning = kandidater.opprettHvisEksportert(fraDwh(fv)).orElseThrow();

        Fakturakjoring v2 = tjeneste.genererKorrigeringForKunder(sammenligning.sammenligning().id(), List.of(B),
                false, "Kunden skulle ikke faktureres", Korrigeringsmetode.KREDIT_OG_NY);

        assertThat(tjeneste.fakturaer(v2.id())).singleElement().satisfies(f -> {
            assertThat(f.erKreditnota()).isTrue();
            assertThat(f.organisasjonsnummer()).isEqualTo(B);
            assertThat(f.sumBelop()).isEqualByComparingTo("-20.00");
        });
        eksporter(v2);
        assertThat(status.fakturerteKunder(JAN.førsteDag())).doesNotContainKey(B);
    }

    @Test
    void aNameChangeAloneIsNotCorrectedByEitherMethod() {
        v1();
        navn(kundeA, "Kunde A AS");
        var sammenligning = kandidater.opprettHvisEksportert(fraDwh(kandidat("c7", "100", "10"))).orElseThrow();
        for (Korrigeringsmetode m : Korrigeringsmetode.values()) {
            assertThatThrownBy(() -> tjeneste.genererKorrigeringForKunder(sammenligning.sammenligning().id(),
                    List.of(A), false, "Navn", m))
                    .isInstanceOf(Regelbrudd.class)
                    .hasMessageContaining("ingen endring i bruk som kan korrigeres");
        }
    }

    @Test
    void theCreditedInvoiceNumberIsEnteredByHandAndReplacesTheWarning() throws Exception {
        v1();
        referanse(kundeA, null, "REF-NY", null);
        var sammenligning = kandidater.opprettHvisEksportert(fraDwh(kandidat("c8", "120", "10"))).orElseThrow();
        Fakturakjoring v2 = tjeneste.genererKorrigeringForKunder(sammenligning.sammenligning().id(), List.of(A),
                false, "Ref", Korrigeringsmetode.KREDIT_OG_NY);
        Faktura kreditnota = tjeneste.fakturaer(v2.id()).get(0);
        Faktura ny = tjeneste.fakturaer(v2.id()).get(1);

        assertThatThrownBy(() -> tjeneste.settKreditertFakturanummer(v2.id(), kreditnota.id(), "1".repeat(101)))
                .isInstanceOf(Regelbrudd.class).hasMessageContaining("101 tegn");
        assertThatThrownBy(() -> tjeneste.settKreditertFakturanummer(v2.id(), ny.id(), "123"))
                .isInstanceOf(Regelbrudd.class).hasMessageContaining("Bare en kreditnota");

        mvc.perform(post("/kjoringer/{id}/faktura/{fid}/kreditert-fakturanummer", v2.id(), kreditnota.id())
                        .param("nummer", " 40012345 ").with(csrf()).with(user("forvalter").roles("FORVALTER")))
                .andExpect(status().is3xxRedirection());
        assertThat(fakturaer.findById(kreditnota.id()).orElseThrow().kreditertFakturanummer()).isEqualTo("40012345");
        assertThat(tjeneste.funn(v2.id())).noneMatch(f -> f.kode().equals("MANGLER_KREDITERT_FAKTURANUMMER"));
        assertThat(jdbc.queryForObject("select count(*) from hendelseslogg where handling = "
                + "'ENDRET_KREDITERT_FAKTURANUMMER' and entitet_id = ?", Integer.class, v2.id())).isOne();

        // Removed again: the warning is back, not accepted.
        tjeneste.settKreditertFakturanummer(v2.id(), kreditnota.id(), " ");
        assertThat(fakturaer.findById(kreditnota.id()).orElseThrow().kreditertFakturanummer()).isNull();
        assertThat(tjeneste.funn(v2.id())).filteredOn(f -> f.kode().equals("MANGLER_KREDITERT_FAKTURANUMMER"))
                .singleElement().satisfies(f -> assertThat(f.erAkseptert()).isFalse());

        // Not mandatory: accepting the warning lets the run be approved; then the number is fixed.
        godkjennEtterAksept(v2.id());
        assertThatThrownBy(() -> tjeneste.settKreditertFakturanummer(v2.id(), kreditnota.id(), "1"))
                .isInstanceOf(Regelbrudd.class).hasMessageContaining("venter på godkjenning");
        // Export stays closed until the LG04 form of a credit note is settled (OQ-6); here the test profile's switch
        // already refuses it.
        assertThatThrownBy(() -> eksport.eksporter(v2.id()))
                .isInstanceOf(Regelbrudd.class).hasMessageContaining("orrigering");
    }

    @Test
    void theComparisonPageOffersBothMethodsAndCreditsByDefault() throws Exception {
        v1();
        referanse(kundeA, null, "REF-NY", null);
        var sammenligning = kandidater.opprettHvisEksportert(fraDwh(kandidat("c9", "100", "12"))).orElseThrow();
        Long id = sammenligning.sammenligning().id();

        mvc.perform(get("/bruksdata/sammenligninger/{id}", id).with(user("leser").roles("LESER")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Hvordan skal kundene korrigeres?")))
                .andExpect(content().string(containsString("Bare med «Krediter og fakturer på nytt».")))
                .andExpect(content().string(containsString("antall eller beløp er endret")))
                .andExpect(content().string(org.hamcrest.Matchers.matchesPattern(
                        "(?s).*value=\"KREDIT_OG_NY\"[^>]*checked.*")));

        String sted = mvc.perform(post("/bruksdata/sammenligninger/{id}/kjoring", id)
                        .param("orgnr", A, B).param("aarsak", "Begge").param("metode", "KREDIT_OG_NY")
                        .param("grunnlagKjoringId", sammenligning.sammenligning().grunnlagKjoringId().toString())
                        .with(csrf()).with(user("forvalter").roles("FORVALTER")))
                .andExpect(status().is3xxRedirection())
                .andReturn().getResponse().getRedirectedUrl();
        Long kjoringId = Long.valueOf(sted.substring(sted.lastIndexOf('/') + 1));
        assertThat(tjeneste.hent(kjoringId).erKreditering()).isTrue();
        // A credit note and a new invoice per customer.
        assertThat(tjeneste.fakturaer(kjoringId)).extracting(Faktura::erKreditnota)
                .containsExactly(true, true, false, false);
    }

    private void eksporter(Fakturakjoring kjoring) {
        kjoringer.save(kjoringer.findById(kjoring.id()).orElseThrow()
                .medStatus(Kjoringstatus.EKSPORTERT.name(), "test", OffsetDateTime.now()));
    }

    private Forhaandsvisning kandidat(String innhold, String antallA, String antallB) {
        Long melding = produktId("melding");
        return new Forhaandsvisning(JAN, "ny-dwh.csv", Kilde.DWH,
                List.of(volum(A, melding, antallA), volum(B, melding, antallB)),
                List.of(), List.of(), List.of("eksportert kjøring finnes"), List.of(),
                new Raadata(innhold.getBytes(StandardCharsets.UTF_8), OffsetDateTime.now(), null, null), null);
    }

    private static Bruksdata volum(String orgnr, Long produktId, String antall) {
        return new Bruksdata(null, null, JAN.førsteDag(), orgnr, produktId,
                Bruksdatatype.BRUKSVOLUM.name(), new BigDecimal(antall), null);
    }
}
