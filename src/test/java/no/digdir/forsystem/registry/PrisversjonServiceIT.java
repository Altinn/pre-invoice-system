package no.digdir.forsystem.registry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;

import no.digdir.forsystem.IntegrationTest;
import no.digdir.forsystem.common.HendelsesloggRepository;
import no.digdir.forsystem.common.Regelbrudd;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Price-version lifecycle and validation rules (docs/04 Phase 1). */
class PrisversjonServiceIT extends IntegrationTest {

    @Autowired PrisversjonService service;
    @Autowired ProduktRepository produkter;
    @Autowired HendelsesloggRepository hendelser;
    @Autowired ProduktKildenavnRepository kildenavn;

    @Test
    void versionPageListsActiveProductsAndInactiveOnesItAlreadyPrices() {
        Prisversjon v = service.opprettUtkast("f06", LocalDate.of(2032, 1, 1), null);
        Produkt studio = produkter.findByKode("studio").orElseThrow();
        Produkt varsling = produkter.findByKode("varsling").orElseThrow();
        service.settPris(v.id(), varsling.id(), new BigDecimal("0.5000"));
        deaktiver(studio);
        deaktiver(varsling);   // inactive, but already priced in this version

        var koder = service.produkterFor(v.id()).stream().map(Produkt::kode).toList();

        assertThat(koder).doesNotContain("studio").contains("varsling");
        assertThat(koder).containsAll(produkter.findByAktivTrue().stream().map(Produkt::kode).toList());
        assertThat(koder).isSorted();
    }

    private void deaktiver(Produkt p) {
        produkter.save(new Produkt(p.id(), p.kode(), p.navn(), p.artikkelId(), p.konto(), p.dim1(), p.dim2(),
                p.dim4(), p.enhet(), false));
    }

    @Test
    void activateSucceedsWhenAllActiveProductsPricedAndSetsStatusAndAudit() {
        Prisversjon v = service.opprettUtkast("2027", LocalDate.of(2027, 1, 1), null);
        prisAlleAktive(v.id(), "1.2500");

        service.aktiver(v.id());

        assertThat(service.hent(v.id()).statusEnum()).isEqualTo(PrisversjonStatus.AKTIV);
        boolean auditFinnes = hendelser.findTop200ByOrderByTidspunktDescIdDesc().stream()
                .anyMatch(h -> "AKTIVERTE".equals(h.handling()) && "PRISVERSJON".equals(h.entitet())
                        && v.id().equals(h.entitetId()));
        assertThat(auditFinnes).isTrue();
    }

    @Test
    void activateBlockedWhenAnActiveProductLacksPrice() {
        Prisversjon v = service.opprettUtkast("mangel", LocalDate.of(2030, 1, 1), null);
        // Price all but one active product.
        var aktive = produkter.findByAktivTrue();
        for (int i = 1; i < aktive.size(); i++) {
            service.settPris(v.id(), aktive.get(i).id(), new BigDecimal("1.0000"));
        }
        assertThatThrownBy(() -> service.aktiver(v.id()))
                .isInstanceOf(Regelbrudd.class)
                .hasMessageContaining("mangler pris");
    }

    @Test
    void costProductNeedsNoPriceToActivate() {
        // Kickoff row: Altinn Studio applikasjonsinfrastruktur is billed at the Azure cost, not a unit price.
        Produkt appinfra = produkter.findByKode("appinfra").orElseThrow();
        Produkt varsling = produkter.findByKode("varsling").orElseThrow();
        kildenavn.save(new ProduktKildenavn(null, "DWH", "test-azure", appinfra.id(), "AZURE_KOSTNAD"));
        // Mixed volume and cost still needs a price.
        kildenavn.save(new ProduktKildenavn(null, "DWH", "test-sms", varsling.id(), "SMS_KOSTNAD"));
        kildenavn.save(new ProduktKildenavn(null, "DWH", "test-epost", varsling.id(), "BRUKSVOLUM"));
        assertThat(service.kostnadsprodukter()).contains(appinfra.id()).doesNotContain(varsling.id());

        Prisversjon v = service.opprettUtkast("kostnad", LocalDate.of(2033, 1, 1), null);
        produkter.findByAktivTrue().stream().filter(p -> !p.id().equals(appinfra.id()))
                .forEach(p -> service.settPris(v.id(), p.id(), new BigDecimal("1.0000")));

        service.aktiver(v.id());

        assertThat(service.hent(v.id()).statusEnum()).isEqualTo(PrisversjonStatus.AKTIV);
    }

    @Test
    void copyMakesADraftWithTheSamePricesAndThreshold() {
        Prisversjon kilde = service.opprettUtkast("2034", LocalDate.of(2034, 1, 1), LocalDate.of(2034, 12, 31));
        prisAlleAktive(kilde.id(), "2.5000");
        service.settTerskelverdi(kilde.id(), new BigDecimal("55"));
        service.aktiver(kilde.id());

        Prisversjon kopi = service.kopierTilUtkast(kilde.id(), " 2035 ", LocalDate.of(2035, 1, 1), null);

        assertThat(kopi.statusEnum()).isEqualTo(PrisversjonStatus.UTKAST);
        assertThat(kopi.navn()).isEqualTo("2035");
        assertThat(kopi.terskelverdi()).isEqualByComparingTo("55");
        assertThat(service.priser(kopi.id())).hasSameSizeAs(service.priser(kilde.id()))
                .allSatisfy(p -> assertThat(p.enhetspris()).isEqualByComparingTo("2.5"));
        // The copy is a draft: its prices change without touching the source.
        Long produkt = service.priser(kopi.id()).getFirst().produktId();
        service.settPris(kopi.id(), produkt, new BigDecimal("3.0000"));
        assertThat(service.priser(kilde.id())).allSatisfy(p -> assertThat(p.enhetspris()).isEqualByComparingTo("2.5"));
    }

    @Test
    void draftDatesCanBeChangedUntilActivation() {
        Prisversjon v = service.opprettUtkast("feil dato", LocalDate.of(2036, 1, 1), null);

        service.endreDatoer(v.id(), LocalDate.of(2036, 2, 1), LocalDate.of(2036, 12, 31));

        assertThat(service.hent(v.id()).gyldigFra()).isEqualTo(LocalDate.of(2036, 2, 1));
        assertThat(service.hent(v.id()).gyldigTil()).isEqualTo(LocalDate.of(2036, 12, 31));
        assertThatThrownBy(() -> service.endreDatoer(v.id(), LocalDate.of(2036, 5, 1), LocalDate.of(2036, 4, 1)))
                .isInstanceOf(Regelbrudd.class).hasMessageContaining("før gyldig fra");

        prisAlleAktive(v.id(), "1.0000");
        service.aktiver(v.id());
        assertThatThrownBy(() -> service.endreDatoer(v.id(), LocalDate.of(2036, 3, 1), null))
                .isInstanceOf(Regelbrudd.class).hasMessageContaining("bare endres i et utkast");
    }

    @Test
    void settPrisBlockedAfterActivation() {
        Prisversjon v = service.opprettUtkast("laast", LocalDate.of(2031, 1, 1), null);
        prisAlleAktive(v.id(), "2.0000");
        service.aktiver(v.id());
        Long produktId = produkter.findByAktivTrue().get(0).id();
        assertThatThrownBy(() -> service.settPris(v.id(), produktId, new BigDecimal("9.0000")))
                .isInstanceOf(Regelbrudd.class)
                .hasMessageContaining("utkast");
    }

    @Test
    void activateBlockedWhenDateRangeOverlapsAnotherActiveVersion() {
        Prisversjon v1 = service.opprettUtkast("aapent-2027", LocalDate.of(2027, 1, 1), null);
        prisAlleAktive(v1.id(), "1.0000");
        service.aktiver(v1.id());

        Prisversjon v2 = service.opprettUtkast("overlapp", LocalDate.of(2027, 6, 1), LocalDate.of(2027, 12, 31));
        prisAlleAktive(v2.id(), "1.0000");
        assertThatThrownBy(() -> service.aktiver(v2.id()))
                .isInstanceOf(Regelbrudd.class)
                .hasMessageContaining("overlapper");
    }

    @Test
    void archiveMovesActiveToArkivert() {
        Prisversjon v = service.opprettUtkast("arkiv", LocalDate.of(2032, 1, 1), null);
        prisAlleAktive(v.id(), "1.0000");
        service.aktiver(v.id());
        service.arkiver(v.id());
        assertThat(service.hent(v.id()).statusEnum()).isEqualTo(PrisversjonStatus.ARKIVERT);
    }

    private void prisAlleAktive(Long versjonId, String pris) {
        produkter.findByAktivTrue().forEach(p -> service.settPris(versjonId, p.id(), new BigDecimal(pris)));
    }
}
