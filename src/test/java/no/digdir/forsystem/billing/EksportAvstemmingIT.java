package no.digdir.forsystem.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import no.digdir.forsystem.common.HendelsesloggRepository;
import no.digdir.forsystem.common.Periode;
import no.digdir.forsystem.export.EksportService;
import no.digdir.forsystem.export.Lg04Avvik;
import no.digdir.forsystem.export.Lg04AvstemmingVisning;
import no.digdir.forsystem.export.Lg04Eksport;
import no.digdir.forsystem.export.lg04.Lg04Ordre;
import no.digdir.forsystem.usage.Bruksdatatype;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * LG04 read-back reconciliation at export (specs/002 US1, FR-004..008): a matching export is stored as
 * proof; a file that does not match the run stops the export before anything is written.
 */
@AutoConfigureMockMvc
class EksportAvstemmingIT extends BillingFixture {

    @Autowired EksportService eksport;
    @Autowired Lg04AvstemmingRepository avstemminger;
    @Autowired EksportfilRepository eksportfiler;
    @Autowired HendelsesloggRepository hendelser;
    @Autowired MockMvc mvc;
    @MockitoSpyBean Lg04Eksport lg04;

    /** One customer, two products → one invoice with two lines → one LG04 order with two products. 3.00 + 20.00. */
    private Fakturakjoring godkjentKjoring() {
        settKontoAlle();
        Long v = aktivVersjon(LocalDate.of(2027, 1, 1), null).id();
        pris(v, "melding", "1.0000");
        pris(v, "formidling", "2.0000");
        Long k = kunde("100000001", "Kunde", "AKTIV", null).id();
        regel(k, "KN1", null, null, null);
        Long imp = nyImport(JAN);
        bruk(imp, JAN, "100000001", "melding", Bruksdatatype.BRUKSVOLUM, "3", null);
        bruk(imp, JAN, "100000001", "formidling", Bruksdatatype.BRUKSVOLUM, "10", null);
        var kj = generer(JAN);
        godkjennEtterAksept(kj.id());
        return kj;
    }

    /** Simulate a writer defect: the file silently loses the last product of its last order. */
    @SuppressWarnings("unchecked")
    private void filenMisterSisteProdukt() {
        doAnswer(inv -> {
            List<Lg04Ordre> ordrer = new ArrayList<>((List<Lg04Ordre>) inv.getArgument(0));
            Lg04Ordre siste = ordrer.removeLast();
            ordrer.add(new Lg04Ordre(siste.kundenummer(), siste.fakturareferanse(), siste.bestillingsnummer(),
                    siste.topptekst(), siste.ordreNr(), siste.bunntekst(), siste.ansvarlig1(), siste.ansvarlig2(),
                    siste.batchId(), siste.linjer().subList(0, siste.linjer().size() - 1)));
            return new Lg04Eksport().bygg(ordrer);
        }).when(lg04).bygg(anyList());
    }

    /** FEL: mva per invoice (sum × 1.25, rounded to øre), then summed — not the total × 1.25. */
    @Test
    void inklMvaIsRoundedPerInvoice() {
        settKontoAlle();
        Long v = aktivVersjon(LocalDate.of(2027, 1, 1), null).id();
        pris(v, "melding", "10.0100");
        regel(kunde("100000001", "Kunde A", "AKTIV", null).id(), "KN1", null, null, null);
        regel(kunde("100000002", "Kunde B", "AKTIV", null).id(), "KN2", null, null, null);
        Long imp = nyImport(JAN);
        bruk(imp, JAN, "100000001", "melding", Bruksdatatype.BRUKSVOLUM, "1", null);
        bruk(imp, JAN, "100000002", "melding", Bruksdatatype.BRUKSVOLUM, "1", null);
        var s = tjeneste.sammendrag(generer(JAN).id());

        assertThat(s.sumBelop()).isEqualByComparingTo("20.02");
        assertThat(s.sumInklMva()).isEqualByComparingTo("25.02");   // 12.51 + 12.51; 20.02 × 1.25 would be 25.03
    }

    @Test
    void summaryAndExpectedOrdersComeFromTheRun() {
        var kj = godkjentKjoring();
        var s = tjeneste.sammendrag(kj.id());
        assertThat(s.antallFakturaer()).isEqualTo(1);
        assertThat(s.antallLinjer()).isEqualTo(2);
        assertThat(s.sumBelop()).isEqualByComparingTo("23.00");
        assertThat(s.konsistent()).isTrue();
        // One order per invoice, carrying both products (OQ-1).
        assertThat(eksport.forventetAntallOrdrer(kj.id())).isEqualTo(1);
    }

    @Test
    void matchingExportStoresTheReconciliation() {
        var kj = godkjentKjoring();
        eksport.eksporter(kj.id());

        var a = avstemminger.findByKjoringIdOrderById(kj.id()).getFirst();
        assertThat(a.del()).isNull();   // a monthly run is one file
        assertThat(a.antallOrdrerFil()).isEqualTo(1).isEqualTo(a.antallOrdrerKjoring());
        assertThat(a.sumOreFil()).isEqualTo(2300L).isEqualTo(a.sumOreKjoring());
        assertThat(a.antallFakturaer()).isEqualTo(1);
        Eksportfil lg04Fil = eksportfiler.findById(a.eksportfilId()).orElseThrow();
        assertThat(lg04Fil.type()).isEqualTo("LG04");
        assertThat(a.sha256()).isEqualTo(lg04Fil.sha256());

        Lg04AvstemmingVisning visning = eksport.avstemmingFor(kj.id()).orElseThrow();
        assertThat(visning.kilde()).isEqualTo(Lg04AvstemmingVisning.Kilde.LAGRET);
        assertThat(visning.stemmer()).isTrue();
        assertThat(eksport.kontrollerArkiv(kj.id())).singleElement().satisfies(k -> assertThat(k.stemmer()).isTrue());
    }

    @Test
    void runExportedBeforeReconciliationIsReconciledFromTheArchive() {
        var kj = godkjentKjoring();
        eksport.eksporter(kj.id());
        avstemminger.deleteAll();   // as if exported before V9

        Lg04AvstemmingVisning visning = eksport.avstemmingFor(kj.id()).orElseThrow();
        assertThat(visning.kilde()).isEqualTo(Lg04AvstemmingVisning.Kilde.BEREGNET_FRA_ARKIV);
        assertThat(visning.stemmer()).isTrue();
        assertThat(visning.belopFil()).isEqualByComparingTo(new BigDecimal("23.00"));
        assertThat(avstemminger.findByKjoringIdOrderById(kj.id())).isEmpty();   // a view never writes
    }

    @Test
    void mismatchStopsTheExportBeforeAnythingIsWritten() {
        var kj = godkjentKjoring();
        filenMisterSisteProdukt();

        assertThatThrownBy(() -> eksport.eksporter(kj.id()))
                .isInstanceOf(Lg04Avvik.class)
                .hasMessageContaining("LG04-filen har 1 ordrer / 20,00")   // formidling sorts first
                .hasMessageContaining("fakturagrunnlaget har 1 ordrer / 23,00")
                .hasMessageContaining("kjøringen er fortsatt godkjent")
                .hasMessageContaining("kontakt forsystem-teamet");
        assertThat(tjeneste.hent(kj.id()).status()).isEqualTo("GODKJENT");
        assertThat(eksportfiler.findByKjoringIdOrderByType(kj.id())).isEmpty();
        assertThat(avstemminger.findByKjoringIdOrderById(kj.id())).isEmpty();
    }

    @Test
    @WithMockUser(username = "godkjenner", roles = {"LESER", "GODKJENNER"})
    void stoppedExportReturnsToTheRunPageWithTheExplanationAndIsLogged() throws Exception {
        var kj = godkjentKjoring();
        filenMisterSisteProdukt();

        mvc.perform(post("/kjoringer/{id}/eksporter", kj.id()).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/kjoringer/" + kj.id()))
                .andExpect(flash().attribute("eksportStoppet",
                        org.hamcrest.Matchers.startsWith("Eksport stoppet: LG04-filen har 1 ordrer")));

        assertThat(hendelser.findAll()).anySatisfy(h -> {
            assertThat(h.handling()).isEqualTo("EKSPORT_STOPPET");
            assertThat(h.entitetId()).isEqualTo(kj.id());
            assertThat(h.detaljer().toString()).contains("\"antallOrdrerFil\": 1").contains("\"sumOreKjoring\": 2300");
        });
    }

    @Test
    @WithMockUser(username = "leser", roles = "LESER")
    void readerSeesSummaryEmailBlockAndReconciliation() throws Exception {
        var kj = godkjentKjoring();
        eksport.eksporter(kj.id());

        mvc.perform(get("/kjoringer/{id}", kj.id()))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("uavklart"))))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Til e-post til regnskap")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Samlet beløp eksl. mva: 23,00 kr")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Samlet beløp inkl. mva: 28,75 kr")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Hei, kan dere lese inn denne LG04-filen?")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Område: Altinn")))
                .andExpect(content().string(org.hamcrest.Matchers.matchesPattern("(?s).*Buntnummer: \\d{8}\\n.*")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Antall fakturaer: 1")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("LG04 stemmer med fakturagrunnlaget")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("23,00")));
        mvc.perform(get("/kjoringer/{id}/lg04-kontroll", kj.id()))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("LG04 stemmer med fakturagrunnlaget")));
    }

    @Test
    @WithMockUser(username = "leser", roles = "LESER")
    void exportFileDownloadsAreLoggedAndMustBelongToTheRun() throws Exception {
        var kj = godkjentKjoring();
        eksport.eksporter(kj.id());
        Eksportfil lg04 = eksportfiler.findByKjoringIdOrderByType(kj.id()).stream()
                .filter(f -> "LG04".equals(f.type())).findFirst().orElseThrow();

        mvc.perform(get("/kjoringer/{id}/eksportfil/{fid}", kj.id(), lg04.id())).andExpect(status().isOk());
        mvc.perform(get("/kjoringer/{id}/eksportfil/{fid}", kj.id(), lg04.id())).andExpect(status().isOk());
        assertThat(nedlastinger()).hasSize(2).allSatisfy(h -> {
            assertThat(h.entitetId()).isEqualTo(kj.id());
            assertThat(h.detaljer().json()).contains("\"type\": \"LG04\"").contains(lg04.filnavn());
        });

        // The same file id requested under another run is refused and not logged.
        Periode feb = Periode.av(2027, 2);
        Long imp = nyImport(feb);
        bruk(imp, feb, "100000001", "melding", Bruksdatatype.BRUKSVOLUM, "1", null);
        var annen = generer(feb);
        mvc.perform(get("/kjoringer/{id}/eksportfil/{fid}", annen.id(), lg04.id()))
                .andExpect(status().isBadRequest());
        assertThat(nedlastinger()).hasSize(2);
    }

    private List<no.digdir.forsystem.common.Hendelseslogg> nedlastinger() {
        return hendelser.findAll().stream().filter(h -> "LASTET_NED".equals(h.handling())).toList();
    }
}
