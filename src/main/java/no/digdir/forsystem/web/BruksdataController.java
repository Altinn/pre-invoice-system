package no.digdir.forsystem.web;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpSession;
import no.digdir.forsystem.common.Periode;
import no.digdir.forsystem.common.Regelbrudd;
import no.digdir.forsystem.registry.Produkt;
import no.digdir.forsystem.registry.ProduktService;
import no.digdir.forsystem.usage.BruksdataImport;
import no.digdir.forsystem.usage.BruksdataKandidatService;
import no.digdir.forsystem.usage.Bruksdatafil;
import no.digdir.forsystem.usage.DwhImportService;
import no.digdir.forsystem.usage.Forhaandsvisning;
import no.digdir.forsystem.usage.UsageImportService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

@Controller
@RequestMapping("/bruksdata")
class BruksdataController {

    /** Session key for the staged preview between upload and commit. */
    static final String STAGED = "stagetForhaandsvisning";
    static final String DWH_FIL = "dwhFil";

    private final UsageImportService service;
    private final DwhImportService dwh;
    private final BruksdataKandidatService kandidater;
    private final ProduktService produkter;
    /** Only for the unfinished-month warning; never used to pick a period. */
    private final Clock klokke = Clock.system(Tidstekst.OSLO);

    BruksdataController(UsageImportService service, DwhImportService dwh,
                        BruksdataKandidatService kandidater, ProduktService produkter) {
        this.service = service;
        this.dwh = dwh;
        this.kandidater = kandidater;
        this.produkter = produkter;
    }

    /** Product code → registry name, so the preview names products as the registry does (specs/010 FR-005). */
    @ModelAttribute("produktnavn")
    Map<String, String> produktnavn() {
        return produkter.alle().stream().collect(Collectors.toMap(Produkt::kode, Produkt::navn));
    }

    @GetMapping
    String liste(Model model) {
        var idag = LocalDate.now(klokke);
        // The first month whose basis is still incomplete today; the page warns for it and anything later.
        Periode forrige = Periode.fra(java.time.YearMonth.from(idag)).forrige();
        model.addAttribute("ufullstendigFra", forrige.erGrunnlagKomplett(idag) ? forrige.årMåned().plusMonths(1) : forrige.årMåned());
        var importer = service.alleImporter();
        model.addAttribute("importer", importer);
        var sammenligningPerImport = new LinkedHashMap<Long, Long>();
        importer.forEach(i -> kandidater.sisteSammenligningForKandidat(i.id())
                .ifPresent(s -> sammenligningPerImport.put(i.id(), s.id())));
        model.addAttribute("sammenligningPerImport", sammenligningPerImport);
        model.addAttribute("dwhAktiv", dwh.aktiv());
        model.addAttribute("venter", importer.stream().filter(i -> "MOTTATT".equals(i.status())).count());
        return "bruksdata/liste";
    }

    /** Fetch the period from the datavarehus and show the same preview as a CSV upload. */
    @PostMapping("/hent-dwh")
    String hentDwh(@RequestParam String periode, @RequestParam(defaultValue = "false") boolean likevel,
                   HttpSession session, Model model) {
        Periode p = parsePeriode(periode);
        if (!likevel && !p.erGrunnlagKomplett(LocalDate.now(klokke))) {
            // Warn, never block: the user can go on with «Hent likevel».
            model.addAttribute("uferdigPeriode", p);
            return liste(model);
        }
        Forhaandsvisning fv = dwh.forhaandsvis(p);
        var kandidat = kandidater.opprettHvisEksportert(fv);
        if (kandidat.isPresent()) {
            session.removeAttribute(STAGED);
            return "redirect:/bruksdata/sammenligninger/" + kandidat.get().sammenligning().id();
        }
        return visForhaandsvisning(fv, session, model);
    }

    /** Confirm a staged (MOTTATT) datavarehus import after re-validating it from its archived payload. */
    @PostMapping("/{id}/bekreft")
    String bekreftStaget(@PathVariable Long id) {
        dwh.bekreftStaget(id);
        return "redirect:/bruksdata";
    }

    /** The exact datavarehus response an import was built from (traceability, FR-006). */
    @GetMapping("/{id}/raadata")
    ResponseEntity<byte[]> raadata(@PathVariable Long id) {
        BruksdataImport imp = service.hentImport(id);
        byte[] innhold = service.raadata(id);
        boolean json = UsageImportService.erJson(innhold);
        return ResponseEntity.ok()
                .contentType(json ? MediaType.APPLICATION_JSON : MediaType.valueOf("text/csv"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("bruksdata-" + imp.periode() + "-import-" + id + (json ? ".json" : ".csv"))
                        .build().toString())
                .body(innhold);
    }

    /**
     * Upload a usage file. Either forsystem's own CSV format or the datavarehus's export of its view
     * (the fallback while the API is unreachable, OQ-19) — recognised from the header, so there is one
     * upload for both. An export is kept in the session so missing customers can be created from it
     * before confirming.
     */
    @PostMapping("/last-opp")
    String lastOpp(@RequestParam String periode, @RequestParam("fil") MultipartFile fil,
                   HttpSession session, Model model) {
        if (fil == null || fil.isEmpty()) {
            throw new Regelbrudd("Ingen fil ble lastet opp");
        }
        byte[] innhold;
        try {
            innhold = fil.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Kunne ikke lese filen", e);
        }
        Periode p = parsePeriode(periode);
        if (Bruksdatafil.gjenkjenn(innhold) == Bruksdatafil.Format.DATAVAREHUS) {
            session.setAttribute(DWH_FIL, new DwhFil(p, fil.getOriginalFilename(), innhold));
            return visDwhFil(session, model);
        }
        session.removeAttribute(DWH_FIL);
        try {
            return visForhaandsvisning(service.forhaandsvis(p, fil.getOriginalFilename(),
                    new ByteArrayInputStream(innhold)), session, model);
        } catch (IOException e) {
            throw new UncheckedIOException("Kunne ikke lese filen", e);
        }
    }

    private String visDwhFil(HttpSession session, Model model) {
        DwhFil f = (DwhFil) session.getAttribute(DWH_FIL);
        model.addAttribute("fraFil", true);
        Forhaandsvisning fv = dwh.forhaandsvisFil(f.periode(), f.filnavn(), f.innhold());
        var kandidat = kandidater.opprettHvisEksportert(fv);
        if (kandidat.isPresent()) {
            session.removeAttribute(STAGED);
            return "redirect:/bruksdata/sammenligninger/" + kandidat.get().sammenligning().id();
        }
        return visForhaandsvisning(fv, session, model);
    }

    /** An uploaded datavarehus export kept between preview and confirm. */
    record DwhFil(Periode periode, String filnavn, byte[] innhold) implements java.io.Serializable {
    }

    private static String visForhaandsvisning(Forhaandsvisning fv, HttpSession session, Model model) {
        // Stage only a committable preview; otherwise the confirm step has nothing valid to persist.
        if (fv.kanImporteres()) {
            session.setAttribute(STAGED, fv);
        } else {
            session.removeAttribute(STAGED);
        }
        model.addAttribute("fv", fv);
        return "bruksdata/forhandsvis";
    }

    @PostMapping("/bekreft")
    String bekreft(HttpSession session) {
        Object staged = session.getAttribute(STAGED);
        if (!(staged instanceof Forhaandsvisning fv)) {
            throw new Regelbrudd("Ingen gyldig forhåndsvisning å bekrefte. Last opp filen eller hent på nytt.");
        }
        service.importer(fv);
        session.removeAttribute(STAGED);
        return "redirect:/bruksdata";
    }

    @GetMapping("/{id}")
    String detalj(@PathVariable Long id, Model model) {
        BruksdataImport imp = service.hentImport(id);
        model.addAttribute("import", imp);
        model.addAttribute("rader", service.rader(id));
        // Source groups per usage row, keyed «orgnr|produktId|type» (specs/017).
        model.addAttribute("kilder", service.kilder(id).stream().collect(Collectors.groupingBy(
                k -> k.organisasjonsnummer() + "|" + k.produktId() + "|" + k.type(),
                LinkedHashMap::new, Collectors.toList())));
        model.addAttribute("produktnavnPerId", produkter.alle().stream()
                .collect(Collectors.toMap(Produkt::id, Produkt::navn)));
        kandidater.sisteSammenligningForKandidat(id)
                .ifPresent(s -> model.addAttribute("sammenligning", s));
        if ("MOTTATT".equals(imp.status()) && "DWH".equals(imp.kilde())) {
            // A staged import shows its preview, rebuilt now from the archived payload.
            model.addAttribute("fv", dwh.forhaandsvisStaget(id));
        }
        return "bruksdata/detalj";
    }

    private static Periode parsePeriode(String periode) {
        try {
            return Periode.parse(periode);
        } catch (DateTimeParseException e) {
            throw new Regelbrudd("Ugyldig periode: " + periode + " (forventet ÅÅÅÅ-MM)");
        }
    }
}
