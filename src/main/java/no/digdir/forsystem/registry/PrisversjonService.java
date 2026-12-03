package no.digdir.forsystem.registry;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import no.digdir.forsystem.common.AuditService;
import no.digdir.forsystem.common.Handling;
import no.digdir.forsystem.common.Regelbrudd;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Price-version lifecycle and validation (docs/04 Phase 1):
 * <ul>
 *   <li>prices may only be set on an UTKAST version;</li>
 *   <li>activation requires that every <em>active</em> product has a price in the version, and that
 *       no other AKTIV version overlaps this one's date range. A cost product (every source name maps to
 *       a cost type, e.g. Altinn Studio applikasjonsinfrastruktur on AZURE_KOSTNAD) needs no price: it is
 *       invoiced at the amount that comes in, and generation never looks up its price;</li>
 *   <li>lifecycle is one-way UTKAST → AKTIV → ARKIVERT.</li>
 * </ul>
 */
@Service
@Transactional
public class PrisversjonService {

    static final String ENTITET = "PRISVERSJON";

    private final PrisversjonRepository prisversjoner;
    private final PrisRepository priser;
    private final ProduktRepository produkter;
    private final ProduktKildenavnRepository kildenavn;
    private final AuditService audit;

    PrisversjonService(PrisversjonRepository prisversjoner, PrisRepository priser,
                       ProduktRepository produkter, ProduktKildenavnRepository kildenavn, AuditService audit) {
        this.prisversjoner = prisversjoner;
        this.priser = priser;
        this.produkter = produkter;
        this.kildenavn = kildenavn;
        this.audit = audit;
    }

    /**
     * Products invoiced at the cost that comes in, not at a unit price: every source name mapped to the
     * product has a cost type (AZURE_KOSTNAD, SMS_KOSTNAD). A product with no mapping, or with any
     * BRUKSVOLUM mapping, is priced per unit.
     */
    @Transactional(readOnly = true)
    public Set<Long> kostnadsprodukter() {
        Map<Long, Boolean> bareKostnad = new LinkedHashMap<>();
        for (ProduktKildenavn k : kildenavn.findAll()) {
            boolean kostnad = !"BRUKSVOLUM".equals(k.type());
            bareKostnad.merge(k.produktId(), kostnad, Boolean::logicalAnd);
        }
        return bareKostnad.entrySet().stream().filter(Map.Entry::getValue).map(Map.Entry::getKey)
                .collect(Collectors.toSet());
    }

    @Transactional(readOnly = true)
    public List<Prisversjon> alle() {
        return prisversjoner.findAllByOrderByGyldigFraDesc();
    }

    @Transactional(readOnly = true)
    public Prisversjon hent(Long id) {
        return prisversjoner.findById(id)
                .orElseThrow(() -> new Regelbrudd("Fant ikke prisversjon " + id));
    }

    @Transactional(readOnly = true)
    public List<Pris> priser(Long prisversjonId) {
        return priser.findByPrisversjonId(prisversjonId);
    }

    /**
     * The products a price version's page lists (specs/003 D1, BF1 F06): every active product — the ones
     * activation needs a price for — plus any inactive product this version already prices, so no
     * existing price is hidden. Ordered by code.
     */
    @Transactional(readOnly = true)
    public List<Produkt> produkterFor(Long versjonId) {
        Set<Long> priset = priser.findByPrisversjonId(versjonId).stream().map(Pris::produktId)
                .collect(Collectors.toSet());
        return produkter.findAllByOrderByKode().stream()
                .filter(p -> p.aktiv() || priset.contains(p.id()))
                .toList();
    }

    /** Which billing periods the version is used for — the same rule generation applies (D2). */
    public Prisdekning dekning(Prisversjon versjon) {
        return Prisdekning.fra(versjon.gyldigFra(), versjon.gyldigTil());
    }

    public Prisversjon opprettUtkast(String navn, LocalDate gyldigFra, LocalDate gyldigTil) {
        sjekkDatoer(gyldigFra, gyldigTil);
        Prisversjon lagret = prisversjoner.save(new Prisversjon(
                null, navn, gyldigFra, gyldigTil, PrisversjonStatus.UTKAST.name(),
                Prisversjon.STANDARD_TERSKELVERDI));
        audit.logg(Handling.OPPRETTET, ENTITET, lagret.id(), Map.of("navn", navn));
        return lagret;
    }

    /**
     * Copy a version of any status into a new UTKAST (kickoff row «kopiere prisversjon»): same prices and
     * terskelverdi, a new name and date range. Everything stays editable in the draft.
     */
    public Prisversjon kopierTilUtkast(Long kildeId, String navn, LocalDate gyldigFra, LocalDate gyldigTil) {
        Prisversjon kilde = hent(kildeId);
        if (navn == null || navn.isBlank()) {
            throw new Regelbrudd("Gi den nye prisversjonen et navn");
        }
        sjekkDatoer(gyldigFra, gyldigTil);
        Prisversjon ny = prisversjoner.save(new Prisversjon(
                null, navn.strip(), gyldigFra, gyldigTil, PrisversjonStatus.UTKAST.name(), kilde.terskelverdi()));
        List<Pris> kopier = priser.findByPrisversjonId(kildeId).stream()
                .map(p -> new Pris(null, ny.id(), p.produktId(), p.enhetspris()))
                .toList();
        priser.saveAll(kopier);
        Map<String, Object> detaljer = new LinkedHashMap<>();
        detaljer.put("navn", ny.navn());
        detaljer.put("kopiertFra", kildeId);
        detaljer.put("antallPriser", kopier.size());
        audit.logg(Handling.OPPRETTET, ENTITET, ny.id(), detaljer);
        return ny;
    }

    /** Change the date range of an UTKAST (kickoff row «endre dato i prisutkast»). Locked from activation on. */
    public void endreDatoer(Long prisversjonId, LocalDate gyldigFra, LocalDate gyldigTil) {
        Prisversjon versjon = hent(prisversjonId);
        if (versjon.statusEnum() != PrisversjonStatus.UTKAST) {
            throw new Regelbrudd("Datoene kan bare endres i et utkast (versjonen er " + versjon.status() + ")");
        }
        sjekkDatoer(gyldigFra, gyldigTil);
        prisversjoner.save(new Prisversjon(versjon.id(), versjon.navn(), gyldigFra, gyldigTil,
                versjon.status(), versjon.terskelverdi()));
        Map<String, Object> detaljer = new LinkedHashMap<>();
        detaljer.put("gyldigFraFra", versjon.gyldigFra());
        detaljer.put("gyldigFraTil", gyldigFra);
        detaljer.put("gyldigTilFra", versjon.gyldigTil() == null ? "" : versjon.gyldigTil());
        detaljer.put("gyldigTilTil", gyldigTil == null ? "" : gyldigTil);
        audit.logg(Handling.ENDRET, ENTITET, prisversjonId, detaljer);
    }

    private static void sjekkDatoer(LocalDate gyldigFra, LocalDate gyldigTil) {
        if (gyldigFra == null) {
            throw new Regelbrudd("Gyldig fra må angis");
        }
        if (gyldigTil != null && gyldigTil.isBefore(gyldigFra)) {
            throw new Regelbrudd("Gyldig til kan ikke være før gyldig fra");
        }
    }

    /** Insert or update the unit price for a product in an UTKAST version. */
    public void settPris(Long prisversjonId, Long produktId, BigDecimal enhetspris) {
        Prisversjon versjon = hent(prisversjonId);
        if (versjon.statusEnum() != PrisversjonStatus.UTKAST) {
            throw new Regelbrudd("Priser kan bare endres i et utkast (versjonen er " + versjon.status() + ")");
        }
        if (enhetspris == null || enhetspris.signum() < 0) {
            throw new Regelbrudd("Enhetspris må være null eller positiv");
        }
        Pris pris = priser.findByPrisversjonIdAndProduktId(prisversjonId, produktId)
                .map(p -> new Pris(p.id(), p.prisversjonId(), p.produktId(), enhetspris))
                .orElseGet(() -> new Pris(null, prisversjonId, produktId, enhetspris));
        Pris lagret = priser.save(pris);
        audit.logg(Handling.ENDRET, ENTITET, prisversjonId,
                Map.of("prisId", lagret.id(), "produktId", produktId, "enhetspris", enhetspris));
    }

    /**
     * Set the invoice threshold of an UTKAST version (specs/011): kroner ex. mva, at least 0. Locked from
     * activation on, like the prices, so a period is always generated with the same rule.
     */
    public void settTerskelverdi(Long prisversjonId, BigDecimal terskelverdi) {
        Prisversjon versjon = hent(prisversjonId);
        if (versjon.statusEnum() != PrisversjonStatus.UTKAST) {
            throw new Regelbrudd("Terskelverdien kan bare endres i et utkast (versjonen er " + versjon.status() + ")");
        }
        if (terskelverdi == null || terskelverdi.signum() < 0) {
            throw new Regelbrudd("Terskelverdien må være 0 eller mer");
        }
        BigDecimal ny = terskelverdi.setScale(2, RoundingMode.HALF_UP);
        prisversjoner.save(new Prisversjon(versjon.id(), versjon.navn(), versjon.gyldigFra(), versjon.gyldigTil(),
                versjon.status(), ny));
        Map<String, Object> detaljer = new LinkedHashMap<>();
        detaljer.put("terskelverdiFra", versjon.terskelverdi());
        detaljer.put("terskelverdiTil", ny);
        audit.logg(Handling.ENDRET, ENTITET, prisversjonId, detaljer);
    }

    public void aktiver(Long id) {
        Prisversjon versjon = hent(id);
        if (versjon.statusEnum() != PrisversjonStatus.UTKAST) {
            throw new Regelbrudd("Bare et utkast kan aktiveres (versjonen er " + versjon.status() + ")");
        }
        sjekkIngenOverlappendeAktiv(versjon);
        sjekkAlleAktiveProdukterHarPris(versjon);

        prisversjoner.save(versjon.medStatus(PrisversjonStatus.AKTIV));
        audit.logg(Handling.AKTIVERTE, ENTITET, id, Map.of("navn", versjon.navn()));
    }

    public void arkiver(Long id) {
        Prisversjon versjon = hent(id);
        if (versjon.statusEnum() != PrisversjonStatus.AKTIV) {
            throw new Regelbrudd("Bare en aktiv versjon kan arkiveres (versjonen er " + versjon.status() + ")");
        }
        prisversjoner.save(versjon.medStatus(PrisversjonStatus.ARKIVERT));
        audit.logg(Handling.ARKIVERTE, ENTITET, id, Map.of("navn", versjon.navn()));
    }

    private void sjekkIngenOverlappendeAktiv(Prisversjon kandidat) {
        for (Prisversjon aktiv : prisversjoner.findByStatus(PrisversjonStatus.AKTIV.name())) {
            if (!aktiv.id().equals(kandidat.id()) && overlapper(kandidat, aktiv)) {
                throw new Regelbrudd("Datointervallet overlapper med aktiv prisversjon: " + aktiv.navn());
            }
        }
    }

    private void sjekkAlleAktiveProdukterHarPris(Prisversjon versjon) {
        List<Long> medPris = priser.findByPrisversjonId(versjon.id()).stream().map(Pris::produktId).toList();
        Set<Long> kostnad = kostnadsprodukter();
        List<String> mangler = produkter.findByAktivTrue().stream()
                .filter(p -> !medPris.contains(p.id()) && !kostnad.contains(p.id()))
                .map(Produkt::kode)
                .sorted()
                .toList();
        if (!mangler.isEmpty()) {
            throw new Regelbrudd("Aktive produkter mangler pris i versjonen: " + String.join(", ", mangler));
        }
    }

    /** Two versions overlap when each starts on or before the other's end (null end = open-ended). */
    private static boolean overlapper(Prisversjon a, Prisversjon b) {
        boolean aStarterFørBSlutter = b.gyldigTil() == null || !a.gyldigFra().isAfter(b.gyldigTil());
        boolean bStarterFørASlutter = a.gyldigTil() == null || !b.gyldigFra().isAfter(a.gyldigTil());
        return aStarterFørBSlutter && bStarterFørASlutter;
    }
}
