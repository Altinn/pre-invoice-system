package no.digdir.forsystem.export;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import no.digdir.forsystem.archive.FileArchive;
import no.digdir.forsystem.billing.Bruksdataavstemming;
import no.digdir.forsystem.billing.BruksdataavstemmingService;
import no.digdir.forsystem.billing.Eksportfil;
import no.digdir.forsystem.billing.EksportfilRepository;
import no.digdir.forsystem.billing.Faktura;
import no.digdir.forsystem.billing.FakturaUnderTerskel;
import no.digdir.forsystem.billing.FakturaUtenReferanse;
import no.digdir.forsystem.billing.FakturakjoringService;
import no.digdir.forsystem.billing.Fakturakjoring;
import no.digdir.forsystem.billing.Fakturalinje;
import no.digdir.forsystem.billing.Kontrollfunn;
import no.digdir.forsystem.billing.Lg04Avstemming;
import no.digdir.forsystem.billing.Lg04AvstemmingRepository;
import no.digdir.forsystem.common.AuditService;
import no.digdir.forsystem.common.BrukerContext;
import no.digdir.forsystem.common.Handling;
import no.digdir.forsystem.common.Regelbrudd;
import no.digdir.forsystem.export.PdfEksport.FakturaPdf;
import no.digdir.forsystem.export.lg04.Lg04Leser;
import no.digdir.forsystem.export.lg04.Lg04Ordre;
import no.digdir.forsystem.registry.Produkt;
import no.digdir.forsystem.registry.ProduktRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orchestrates export of an approved run (docs/04 Phase 4): builds the LG04 file, per-invoice PDF zip,
 * and CSV/XLSX of the lines; archives each via {@link FileArchive} with a sha256 {@code eksportfil}
 * row; then moves the run to EKSPORTERT. Export is allowed only from GODKJENT, and only after the LG04
 * file has been read back and reconciled against the run (specs/002 D3) — the reconciliation is stored
 * as {@code lg04_avstemming}.
 *
 * <p>LG04 orders follow FEL's Altinn format (OQ-1): one order per invoice, with one line pair per
 * product. An invoice whose lines carry different fakturareferanse/bestillingsnummer is split into one
 * order per reference, since the reference sits on the order's header line.
 */
@Service
public class EksportService {

    private static final DateTimeFormatter BATCH = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final ZoneId OSLO = ZoneId.of("Europe/Oslo");
    private static final DateTimeFormatter TIDSPUNKT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final FakturakjoringService kjoringer;
    private final ProduktRepository produkter;
    private final Lg04Eksport lg04;
    private final PdfEksport pdf;
    private final RegnearkEksport regneark;
    private final FileArchive arkiv;
    private final EksportfilRepository eksportfiler;
    private final AuditService audit;
    private final BrukerContext brukerContext;
    private final Lg04AvstemmingRepository avstemminger;
    private final FakturagrunnlagRegneark grunnlag;
    private final KorrigeringEksportKonfig korrigeringKonfig;
    private final BruksdataavstemmingService bruksdataavstemming;
    private final Lg04Leser leser = new Lg04Leser();

    EksportService(FakturakjoringService kjoringer, ProduktRepository produkter, Lg04Eksport lg04,
                   PdfEksport pdf, RegnearkEksport regneark, FileArchive arkiv,
                   EksportfilRepository eksportfiler, AuditService audit, BrukerContext brukerContext,
                   Lg04AvstemmingRepository avstemminger,
                   FakturagrunnlagRegneark grunnlag,
                   KorrigeringEksportKonfig korrigeringKonfig,
                   BruksdataavstemmingService bruksdataavstemming) {
        this.kjoringer = kjoringer;
        this.produkter = produkter;
        this.lg04 = lg04;
        this.pdf = pdf;
        this.regneark = regneark;
        this.arkiv = arkiv;
        this.eksportfiler = eksportfiler;
        this.audit = audit;
        this.brukerContext = brukerContext;
        this.avstemminger = avstemminger;
        this.grunnlag = grunnlag;
        this.korrigeringKonfig = korrigeringKonfig;
        this.bruksdataavstemming = bruksdataavstemming;
    }

    /**
     * Export an approved run (D3): build the LG04, read it back and reconcile it against the run, and
     * only then archive anything. A mismatch throws {@link Lg04Avvik} before the first file is written,
     * so the run stays GODKJENT with no export files; the caller logs it via {@link #loggStoppetEksport}.
     */
    @Transactional
    public void eksporter(Long kjoringId) {
        Fakturakjoring kj = kjoringer.hent(kjoringId);
        if (!"GODKJENT".equals(kj.status())) {
            throw new Regelbrudd("Bare en godkjent kjøring kan eksporteres (status er " + kj.status() + ")");
        }
        if (kj.erKorrigering() && !korrigeringKonfig.eksportEnabled()) {
            // TODO(OQ-6): whether a credit note may be an ordinary order with negative amounts, or needs another
            // transaction type, is for DFØ to answer from a test import. Until then the switch is on only where
            // Regnskap tests the files (tt02): a credit note is an ordinary order with negative amounts and the
            // credited invoice number in text1 on its header line (FEL, 2026-12-08).
            throw new Regelbrudd("Korrigeringen kan ikke eksporteres før det er avklart hvordan en kreditnota "
                    + "skrives i LG04-filen, og det er testet med regnskap (OQ-6). Eksport av korrigeringer er "
                    + "deaktivert i dette miljøet.");
        }
        if (kj.erAvregning() && kjoringer.fakturaer(kjoringId).stream()
                .anyMatch(f -> f.sumBelop().signum() < 0)) {
            throw new Regelbrudd("Avregningen har fakturaer med negativt beløp. Hvordan kreditt skal leveres til "
                    + "Unit4 er ikke avklart (OQ-6), så avregningen kan ikke eksporteres.");
        }
        if (kj.tekster() == null) {
            throw new Regelbrudd("Kjøringen har ingen tekster på fakturaen (topptekst, bunntekst, Vår referanse)");
        }
        Map<Long, Produkt> produktById = produktById();
        List<Faktura> fakturaer = kjoringer.fakturaer(kjoringId);
        String periode = kj.erAvregning() ? kj.periodeFilnavn() : kj.periode().toString();

        // Buntnummer is the date the file is made (FEL); the billing period comes from the run.
        OffsetDateTime naa = OffsetDateTime.now(OSLO);

        // 1–4: build, read back, compare — nothing is archived until every file is proven to match. A credit
        // correction gives two files (OQ-29 b); order numbers run on from the first file into the second.
        record Bygget(Lg04Del del, byte[] bytes, Lg04Leser.Lg04Innhold fil, int antallOrdrer, long sumOreKjoring,
                      String sha256) {
        }
        List<Bygget> bygget = new ArrayList<>();
        int nesteOrdreNr = 1;
        for (Lg04Del del : deler(kj, fakturaer)) {
            List<Lg04Ordre> ordrer = byggOrdrer(del.fakturaer(), produktById, kj, naa.format(BATCH), nesteOrdreNr);
            nesteOrdreNr += ordrer.size();
            byte[] lg04Bytes = lg04.bygg(ordrer);
            Lg04Leser.Lg04Innhold fil = leser.les(lg04Bytes);
            long sumOreDel = sumOre(del.fakturaer());
            if (!fil.gyldig() || fil.antallOrdrer() != ordrer.size() || fil.sumOre() != sumOreDel) {
                throw new Lg04Avvik(periode, fil.antallOrdrer(), fil.sumOre(), ordrer.size(), sumOreDel, fil.feil());
            }
            bygget.add(new Bygget(del, lg04Bytes, fil, ordrer.size(), sumOreDel, sha256(lg04Bytes)));
        }

        byte[] pdfZip = pdf.byggZip(byggPdfer(kj, fakturaer, produktById));
        FakturagrunnlagRegneark.Tabell tabell = grunnlag.bygg(kj);
        byte[] csvBytes = regneark.csv(tabell.kolonner(), tabell.rader());
        byte[] xlsxBytes = regneark.xlsx("fakturagrunnlag", tabell.kolonner(), tabell.rader());

        String mappe = "kjoring-" + kjoringId + "/";
        for (Bygget b : bygget) {
            Eksportfil lg04Fil = arkiver(kjoringId, "LG04",
                    mappe + "lg04-" + periode + (kj.erKorrigering() ? kj.versjonFilnavn() : "") + b.del().filsuffiks()
                            + ".txt", b.bytes());
            if (!b.sha256().equals(lg04Fil.sha256())) {
                // The archive stored something other than the bytes that were checked.
                throw new Lg04Avvik(periode, b.fil().antallOrdrer(), b.fil().sumOre(), b.antallOrdrer(),
                        b.sumOreKjoring(), List.of("Arkivert LG04 har en annen sjekksum enn filen som ble avstemt"));
            }
            avstemminger.save(new Lg04Avstemming(null, kjoringId, lg04Fil.id(), b.fil().antallOrdrer(),
                    b.fil().sumOre(), b.antallOrdrer(), b.sumOreKjoring(), b.del().fakturaer().size(), b.sha256(),
                    brukerContext.naavaerendeBruker(), naa, b.del().del()));
        }
        arkiver(kjoringId, "PDF", mappe + "pdf-" + periode + ".zip", pdfZip);
        arkiver(kjoringId, "CSV", mappe + "fakturagrunnlag-" + periode + ".csv", csvBytes);
        arkiver(kjoringId, "XLSX", mappe + "fakturagrunnlag-" + periode + ".xlsx", xlsxBytes);

        kjoringer.settEksportert(kjoringId);
        Map<String, Object> detaljer = new LinkedHashMap<>();
        detaljer.put("periode", periode);
        detaljer.put("antallFakturaer", fakturaer.size());
        detaljer.put("antallOrdrer", bygget.stream().mapToInt(Bygget::antallOrdrer).sum());
        detaljer.put("sumOre", bygget.stream().mapToLong(Bygget::sumOreKjoring).sum());
        detaljer.put("antallLg04Filer", bygget.size());
        detaljer.put("lg04Sha256", String.join(",", bygget.stream().map(Bygget::sha256).toList()));
        audit.logg(Handling.EKSPORTERTE, "FAKTURAKJORING", kjoringId, detaljer);
    }

    /**
     * Which LG04 files a run is exported as. A credit correction (KREDIT_OG_NY) is two files — credit notes and
     * new invoices — Økonomi with Regnskap, 2026-12-03 (OQ-29 b); a part without invoices gives no file. Every
     * other run is one file with all its invoices.
     */
    private static List<Lg04Del> deler(Fakturakjoring kj, List<Faktura> fakturaer) {
        if (!kj.erKreditering()) {
            return List.of(new Lg04Del(null, fakturaer));
        }
        List<Lg04Del> deler = new ArrayList<>();
        List<Faktura> kreditnotaer = fakturaer.stream().filter(Faktura::erKreditnota).toList();
        List<Faktura> nye = fakturaer.stream().filter(f -> !f.erKreditnota()).toList();
        if (!kreditnotaer.isEmpty()) {
            deler.add(new Lg04Del("KREDITNOTAER", kreditnotaer));
        }
        if (!nye.isEmpty()) {
            deler.add(new Lg04Del("NYE_FAKTURAER", nye));
        }
        return deler;
    }

    /** The invoices of one LG04 file and its {@code lg04_avstemming.del} (null = the whole run). */
    private record Lg04Del(String del, List<Faktura> fakturaer) {
        String filsuffiks() {
            if (del == null) {
                return "";
            }
            return "KREDITNOTAER".equals(del) ? "-kreditnotaer" : "-nye-fakturaer";
        }
    }

    /** Whether this environment exports corrections at all (tt02 only until OQ-6; never prod). */
    public boolean korrigeringEksportPaa() {
        return korrigeringKonfig.eksportEnabled();
    }

    /** A spreadsheet download: file name, media type and content. */
    public record Nedlasting(String filnavn, String mediatype, byte[] innhold) {
    }

    /**
     * The fakturagrunnlag as CSV or XLSX for any run that is not discarded — also before approval, so
     * Økonomi can sample it in a spreadsheet (specs/002 US3). Changes nothing, records no export file, and
     * logs the download. The file name carries the run's status so a draft is never taken for the
     * approved basis.
     */
    @Transactional   // not read-only: it writes the LASTET_NED audit row
    public Nedlasting regneark(Long kjoringId, String format) {
        Fakturakjoring kj = kjoringer.hent(kjoringId);
        if ("FORKASTET".equals(kj.status())) {
            throw new Regelbrudd("Forkastede kjøringer kan ikke lastes ned som fakturagrunnlag");
        }
        FakturagrunnlagRegneark.Tabell tabell = grunnlag.bygg(kj);
        String versjon = kj.versjonFilnavn();
        String navn = "fakturagrunnlag-" + kj.periodeFilnavn()
                + versjon + "-" + kj.status();
        Nedlasting n = switch (format) {
            case "csv" -> new Nedlasting(navn + ".csv", "text/csv",
                    regneark.csv(tabell.kolonner(), tabell.rader()));
            case "xlsx" -> new Nedlasting(navn + ".xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    regneark.xlsx("fakturagrunnlag", tabell.kolonner(), tabell.rader()));
            default -> throw new Regelbrudd("Ukjent format: " + format + " (csv eller xlsx)");
        };
        audit.logg(Handling.LASTET_NED, "FAKTURAKJORING", kjoringId,
                Map.of("periode", kj.periode().toString(), "format", format.toUpperCase(), "status", kj.status()));
        return n;
    }

    /**
     * The run's invoices, the would-be invoices it left out under the threshold (specs/011), the invoices
     * without fakturareferanse (specs/012), or the Kontroller tab's lists — findings with their acceptance,
     * the usage reconciliation per product and type, and the usage not invoiced (specs/013) — as CSV or XLSX,
     * so Økonomi can sort and filter them. Changes nothing; logged.
     */
    @Transactional   // not read-only: it writes the LASTET_NED audit row
    public Nedlasting liste(Long kjoringId, String liste, String format) {
        Fakturakjoring kj = kjoringer.hent(kjoringId);
        String periode = kj.periodeFilnavn();
        List<String> kolonner;
        List<List<Object>> rader = new ArrayList<>();
        String navn;
        switch (liste) {
            case "fakturaliste" -> {
                navn = "fakturaer";
                List<Faktura> fakturaer = kjoringer.fakturaer(kjoringId);
                Map<Long, String> kundenavn = kjoringer.kundenavn(fakturaer);
                if (kj.erKreditering()) {
                    // Credit and new invoice (specs/019): which invoice each credit note reverses, and the Unit4
                    // number entered for it.
                    kolonner = List.of("periode", "ordre", "kundenummer", "kundenavn", "fakturamottaker",
                            "sum_eksl_mva", "kreditnota", "krediterer", "kreditert_fakturanummer");
                    for (Faktura f : fakturaer) {
                        String krediterer = null;
                        if (f.erKreditnota()) {
                            Faktura kreditert = kjoringer.hentFaktura(f.kreditererFakturaId());
                            krediterer = "ordre " + kreditert.ordreNr() + " i "
                                    + kjoringer.hent(kreditert.kjoringId()).versjonLabel();
                        }
                        rader.add(Arrays.asList(periode, f.ordreNr(), f.kundenummer(), kundenavn.get(f.id()),
                                f.fakturamottakerOrgnr(), f.sumBelop(), f.erKreditnota() ? "ja" : "nei", krediterer,
                                f.kreditertFakturanummer()));
                    }
                } else {
                    kolonner = List.of("periode", "ordre", "kundenummer", "kundenavn", "fakturamottaker",
                            "sum_eksl_mva");
                    for (Faktura f : fakturaer) {
                        rader.add(Arrays.asList(periode, f.ordreNr(), f.kundenummer(), kundenavn.get(f.id()),
                                f.fakturamottakerOrgnr(), f.sumBelop()));
                    }
                }
            }
            case "under-terskel" -> {
                navn = "under-terskel";
                kolonner = List.of("periode", "kundenummer", "kundenavn", "organisasjonsnummer", "tilleggstekst",
                        "antall_linjer", "sum_eksl_mva", "kundens_sum_eksl_mva", "terskelverdi");
                for (FakturaUnderTerskel u : kjoringer.underTerskel(kjoringId)) {
                    rader.add(Arrays.asList(periode, u.kundenummer(), u.kundenavn(), u.organisasjonsnummer(),
                            u.tilleggstekst(), u.antallLinjer(), u.sumBelop(), u.kundesum(), u.terskelverdi()));
                }
            }
            case "uten-fakturareferanse" -> {
                navn = "uten-fakturareferanse";
                kolonner = List.of("periode", "ordre", "kundenummer", "kundenavn", "organisasjonsnummer",
                        "produkter_uten_fakturareferanse", "linjer_uten_fakturareferanse", "sum_eksl_mva");
                for (FakturaUtenReferanse u : kjoringer.utenFakturareferanse(kjoringId)) {
                    rader.add(Arrays.asList(periode, u.ordreNr(), u.kundenummer(), u.kundenavn(),
                            u.organisasjonsnummer(), String.join(", ", u.produkter()), u.antallLinjer(),
                            u.sumBelop()));
                }
            }
            case "kontrollfunn" -> {
                navn = "kontrollfunn";
                kolonner = List.of("periode", "alvorlighet", "kode", "beskrivelse", "ordre", "kundenummer",
                        "kundenavn", "funn_akseptert", "akseptert_av", "akseptert_tidspunkt");
                List<Faktura> fakturaer = kjoringer.fakturaer(kjoringId);
                Map<Long, Faktura> fakturaById = fakturaer.stream()
                        .collect(Collectors.toMap(Faktura::id, Function.identity()));
                Map<Long, String> kundenavn = kjoringer.kundenavn(fakturaer);
                List<Kontrollfunn> funn = kjoringer.funn(kjoringId).stream()
                        .sorted(Comparator.comparing((Kontrollfunn f) -> !f.blokkerende())
                                .thenComparing(Kontrollfunn::kode).thenComparing(Kontrollfunn::id))
                        .toList();
                for (Kontrollfunn f : funn) {
                    Faktura fa = f.fakturaId() == null ? null : fakturaById.get(f.fakturaId());
                    rader.add(Arrays.asList(periode, f.alvorlighet(), f.kode(), f.melding(),
                            fa == null ? null : fa.ordreNr(), fa == null ? null : fa.kundenummer(),
                            fa == null ? null : kundenavn.get(fa.id()),
                            f.blokkerende() ? null : (f.erAkseptert() ? "ja" : "nei"),
                            f.akseptertAv(),
                            f.akseptertAt() == null ? null
                                    : TIDSPUNKT.format(f.akseptertAt().atZoneSameInstant(OSLO))));
                }
            }
            case "avstemming-bruksdata" -> {
                navn = "avstemming-bruksdata";
                kolonner = List.of("periode", "produkt", "produktnavn", "type", "importerte_rader",
                        "importert_bruksdata", "fakturerte_linjer", "fakturert_bruksdata", "ikke_fakturerte_rader");
                for (Bruksdataavstemming.Rad r : avstemmingForListe(kj).rader()) {
                    rader.add(Arrays.asList(periode, r.produktKode(), r.produktNavn(), r.type(), r.importertRader(),
                            r.importertSum(), r.fakturertLinjer(), r.fakturertSum(), r.ikkeFakturertRader()));
                }
            }
            case "ikke-fakturert" -> {
                navn = "ikke-fakturert";
                kolonner = List.of("periode", "organisasjonsnummer", "produkt", "type", "antall", "belop_eksl_mva",
                        "kode", "arsak");
                for (Bruksdataavstemming.IkkeFakturert u : avstemmingForListe(kj).ikkeFakturert()) {
                    rader.add(Arrays.asList(periode, u.organisasjonsnummer(), u.produktKode(), u.type(), u.antall(),
                            u.belop(), u.kode(), u.melding()));
                }
            }
            default -> throw new Regelbrudd("Ukjent liste: " + liste);
        }
        String filnavn = navn + "-" + periode + kj.versjonFilnavn() + "-" + kj.status();
        Nedlasting n = switch (format) {
            case "csv" -> new Nedlasting(filnavn + ".csv", "text/csv", regneark.csv(kolonner, rader));
            case "xlsx" -> new Nedlasting(filnavn + ".xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    regneark.xlsx(navn, kolonner, rader));
            default -> throw new Regelbrudd("Ukjent format: " + format + " (csv eller xlsx)");
        };
        audit.logg(Handling.LASTET_NED, "FAKTURAKJORING", kjoringId, Map.of("periode", kj.periode().toString(),
                "liste", navn, "format", format.toUpperCase(), "status", kj.status()));
        return n;
    }

    /** One invoice's lines as CSV or XLSX, with a sum row last. Changes nothing; logged. */
    @Transactional   // not read-only: it writes the LASTET_NED audit row
    public Nedlasting fakturalinjer(Long kjoringId, Long fakturaId, String format) {
        Fakturakjoring kj = kjoringer.hent(kjoringId);
        Faktura f = kjoringer.hentFaktura(fakturaId);
        if (!kjoringId.equals(f.kjoringId())) {
            throw new Regelbrudd("Fakturaen hører ikke til denne kjøringen.");
        }
        Map<Long, Produkt> produktById = produkter.findAll().stream()
                .collect(Collectors.toMap(Produkt::id, Function.identity()));
        List<String> kolonner = List.of("ordre", "produkt", "beskrivelse", "antall", "enhetspris", "belop_eksl_mva");
        List<List<Object>> rader = new ArrayList<>();
        for (Fakturalinje l : kjoringer.linjer(fakturaId)) {
            Produkt p = produktById.get(l.produktId());
            rader.add(Arrays.asList(f.ordreNr(), p == null ? null : p.navn(), l.beskrivelse(), l.antall(),
                    l.enhetspris(), l.belop()));
        }
        rader.add(Arrays.asList(f.ordreNr(), "Sum eksl. mva", null, null, null, f.sumBelop()));
        String periode = kj.periodeFilnavn();
        String filnavn = "faktura-" + f.ordreNr() + "-" + periode + kj.versjonFilnavn();
        Nedlasting n = switch (format) {
            case "csv" -> new Nedlasting(filnavn + ".csv", "text/csv", regneark.csv(kolonner, rader));
            case "xlsx" -> new Nedlasting(filnavn + ".xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    regneark.xlsx("faktura", kolonner, rader));
            default -> throw new Regelbrudd("Ukjent format: " + format + " (csv eller xlsx)");
        };
        audit.logg(Handling.LASTET_NED, "FAKTURAKJORING", kjoringId, Map.of("periode", kj.periode().toString(),
                "liste", "faktura-" + f.ordreNr(), "format", format.toUpperCase(), "status", kj.status()));
        return n;
    }

    /** A correction run is built from chosen differences and has no usage reconciliation (specs/007). */
    private Bruksdataavstemming avstemmingForListe(Fakturakjoring kj) {
        if (kj.erKorrigering()) {
            throw new Regelbrudd("En korrigeringskjøring har ingen avstemming av bruksdata. Se sammenligningen i stedet.");
        }
        return bruksdataavstemming.forKjoring(kj.id());
    }

    /**
     * Download one of a run's archived export files (specs/003 D6, BF1 T09/T14). The file must belong to
     * the run in the request — an id from another run is refused with the same message as an unknown one —
     * and every download is logged, so "has this LG04 been fetched (and sent) already?" can be answered.
     */
    @Transactional   // not read-only: it writes the LASTET_NED audit row
    public Nedlasting lastNedEksportfil(Long kjoringId, Long filId) {
        Fakturakjoring kj = kjoringer.hent(kjoringId);
        Eksportfil fil = eksportfiler.findById(filId)
                .filter(f -> f.kjoringId().equals(kjoringId))
                .orElseThrow(() -> new Regelbrudd("Fant ikke eksportfil " + filId + " for kjøring " + kjoringId));
        byte[] innhold = arkiv.hent(fil.blobUrl());
        audit.logg(Handling.LASTET_NED, "FAKTURAKJORING", kjoringId,
                Map.of("periode", kj.periode().toString(), "type", fil.type(), "filnavn", fil.filnavn()));
        return new Nedlasting(fil.filnavn(), mediatype(fil.type()), innhold);
    }

    private static String mediatype(String type) {
        return switch (type) {
            case "PDF" -> "application/zip";
            case "CSV" -> "text/csv";
            case "XLSX" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            default -> "text/plain";
        };
    }

    /**
     * Record a stopped export (D7). Deliberately not transactional: it runs after {@link #eksporter}
     * rolled back, so the audit row is not lost with the rest.
     */
    public void loggStoppetEksport(Long kjoringId, Lg04Avvik avvik) {
        audit.logg(Handling.EKSPORT_STOPPET, "FAKTURAKJORING", kjoringId, avvik.detaljer());
    }

    /** How many LG04 orders the export will write for this run, from the export's own assembly (D5, OQ-1). */
    @Transactional(readOnly = true)
    public int forventetAntallOrdrer(Long kjoringId) {
        Fakturakjoring kj = kjoringer.hent(kjoringId);
        return ordrerFor(kj, kjoringer.fakturaer(kjoringId), produktById(), "").size();
    }

    /**
     * The LG04 reconciliation to show on the run page (D6), for the whole run: the stored one, or — for a run
     * exported before reconciliation existed — one computed now from the archived file, not stored. A credit
     * correction's two files are added up (see {@link #avstemmingerFor} for each file). Empty for runs that are
     * not exported.
     */
    @Transactional(readOnly = true)
    public Optional<Lg04AvstemmingVisning> avstemmingFor(Long kjoringId) {
        List<Lg04AvstemmingVisning> filer = avstemmingerFor(kjoringId);
        return filer.isEmpty() ? Optional.empty() : Optional.of(Lg04AvstemmingVisning.samlet(filer));
    }

    /** The reconciliation of each LG04 file of an exported run — two for a credit correction. */
    @Transactional(readOnly = true)
    public List<Lg04AvstemmingVisning> avstemmingerFor(Long kjoringId) {
        Fakturakjoring kj = kjoringer.hent(kjoringId);
        if (!"EKSPORTERT".equals(kj.status())) {
            return List.of();
        }
        List<Lg04Avstemming> lagret = avstemminger.findByKjoringIdOrderById(kjoringId);
        if (lagret.isEmpty()) {
            return fraArkiv(kj);
        }
        return lagret.stream().map(Lg04AvstemmingVisning::lagret).toList();
    }

    /** Re-read and re-hash every archived LG04 file of an exported run (FR-007). Read-only. */
    @Transactional(readOnly = true)
    public List<Lg04AvstemmingVisning> kontrollerArkiv(Long kjoringId) {
        Fakturakjoring kj = kjoringer.hent(kjoringId);
        if (!"EKSPORTERT".equals(kj.status())) {
            throw new Regelbrudd("Bare en eksportert kjøring har en LG04-fil å kontrollere");
        }
        return fraArkiv(kj);
    }

    private List<Lg04AvstemmingVisning> fraArkiv(Fakturakjoring kj) {
        List<Eksportfil> lg04Filer = kjoringer.eksportfiler(kj.id()).stream()
                .filter(f -> "LG04".equals(f.type())).toList();
        if (lg04Filer.isEmpty()) {
            return List.of(Lg04AvstemmingVisning.feil("Kjøringen har ingen arkivert LG04-fil"));
        }
        // Which part of the run each file holds was stored at export; a file without a row holds all of it.
        Map<Long, String> delPerFil = new HashMap<>();
        avstemminger.findByKjoringIdOrderById(kj.id()).forEach(a -> delPerFil.put(a.eksportfilId(), a.del()));
        List<Lg04Del> deler = deler(kj, kjoringer.fakturaer(kj.id()));
        List<Lg04AvstemmingVisning> ut = new ArrayList<>();
        for (Eksportfil lg04Fil : lg04Filer) {
            String del = delPerFil.get(lg04Fil.id());
            List<Faktura> fakturaer = del == null ? kjoringer.fakturaer(kj.id())
                    : deler.stream().filter(d -> del.equals(d.del())).findFirst()
                            .map(Lg04Del::fakturaer).orElse(List.of());
            ut.add(fraArkiv(kj, lg04Fil, del, fakturaer));
        }
        return ut;
    }

    private Lg04AvstemmingVisning fraArkiv(Fakturakjoring kj, Eksportfil lg04Fil, String del, List<Faktura> fakturaer) {
        byte[] bytes;
        try {
            bytes = arkiv.hent(lg04Fil.blobUrl());
        } catch (RuntimeException e) {
            return Lg04AvstemmingVisning.feil("Den arkiverte LG04-filen kunne ikke leses: " + e.getMessage(), del);
        }
        String sha256 = sha256(bytes);
        if (lg04Fil.sha256() != null && !lg04Fil.sha256().equals(sha256)) {
            return Lg04AvstemmingVisning.feil("Den arkiverte LG04-filen har endret seg siden eksport (sjekksummen stemmer ikke)", del);
        }
        Lg04Leser.Lg04Innhold fil = leser.les(bytes);
        if (!fil.gyldig()) {
            return Lg04AvstemmingVisning.feil("Den arkiverte LG04-filen er ikke gyldig: " + String.join("; ", fil.feil()), del);
        }
        return Lg04AvstemmingVisning.fraArkiv(fil.antallOrdrer(), fil.sumOre(),
                ordrerFor(kj, fakturaer, produktById(), "").size(), sumOre(fakturaer), fakturaer.size(), sha256, del);
    }

    /**
     * The run's order assembly — the single place that decides how lines become LG04 orders (D5). The
     * texts are the run's own (specs/009); a run exported before they were stored has none, which only
     * the counting paths ever see.
     */
    private List<Lg04Ordre> ordrerFor(Fakturakjoring kj, List<Faktura> fakturaer, Map<Long, Produkt> produktById,
                                      String batchId) {
        return byggOrdrer(fakturaer, produktById, kj, batchId, 1);
    }

    /** The run's amount in øre, with the export's own rounding: Σ over lines, not over invoices. */
    private long sumOre(List<Faktura> fakturaer) {
        long sum = 0;
        for (Faktura f : fakturaer) {
            for (Fakturalinje l : kjoringer.linjer(f.id())) {
                sum = Math.addExact(sum, Long.parseLong(ore(l.belop())));
            }
        }
        return sum;
    }

    private Map<Long, Produkt> produktById() {
        Map<Long, Produkt> produktById = new LinkedHashMap<>();
        produkter.findAllByOrderByKode().forEach(p -> produktById.put(p.id(), p));
        return produktById;
    }

    private static String sha256(byte[] innhold) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(innhold));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 mangler i JVM-en", e);
        }
    }

    private List<Lg04Ordre> byggOrdrer(List<Faktura> fakturaer, Map<Long, Produkt> produktById, Fakturakjoring kj,
                                       String batchId, int forsteOrdreNr) {
        List<Lg04Ordre> ordrer = new ArrayList<>();
        int ordreNr = forsteOrdreNr;
        for (Faktura f : fakturaer) {
            // One order per reference pair on the invoice — almost always exactly one.
            Map<List<String>, List<Lg04Ordre.Lg04Ordrelinje>> perReferanse = new LinkedHashMap<>();
            for (Fakturalinje l : kjoringer.linjer(f.id())) {
                Produkt p = produktById.get(l.produktId());
                perReferanse.computeIfAbsent(Arrays.asList(l.fakturareferanse(), l.bestillingsnummer()),
                        k -> new ArrayList<>()).add(new Lg04Ordre.Lg04Ordrelinje(
                        p.konto(),
                        p.artikkelId() == null ? null : String.valueOf(p.artikkelId()),
                        p.dim1(), p.dim2(), p.dim4(),
                        p.navn(), ore(l.belop()), l.antall()));
            }
            for (var e : perReferanse.entrySet()) {
                // «Vår referanse» goes in both responsible fields (Økonomi, OQ-23).
                // A credit note carries the Unit4 invoice number it settles against (text1, OQ-29 c).
                ordrer.add(new Lg04Ordre(f.kundenummer(), e.getKey().get(0), e.getKey().get(1), kj.topptekst(),
                        ordreNr++, kj.bunntekst(), kj.varReferanse(), kj.varReferanse(), batchId,
                        f.erKreditnota() ? f.kreditertFakturanummer() : null, e.getValue()));
            }
        }
        return ordrer;
    }

    private List<FakturaPdf> byggPdfer(Fakturakjoring kj, List<Faktura> fakturaer, Map<Long, Produkt> produktById) {
        Map<Long, String> kundenavn = kjoringer.kundenavn(fakturaer);
        List<FakturaPdf> pdfer = new ArrayList<>();
        for (Faktura f : fakturaer) {
            String filnavn = f.kundenummer() + "-" + f.fakturaUuid() + ".pdf";
            pdfer.add(new FakturaPdf(filnavn, pdfHtml(kj, f, kundenavn.get(f.id()), produktById)));
        }
        return pdfer;
    }

    private Eksportfil arkiver(Long kjoringId, String type, String sti, byte[] innhold) {
        FileArchive.Arkivert a = arkiv.lagre(sti, innhold);
        String filnavn = sti.substring(sti.lastIndexOf('/') + 1);
        return eksportfiler.save(new Eksportfil(null, kjoringId, type, filnavn, a.blobUrl(), a.sha256(),
                brukerContext.naavaerendeBruker(), OffsetDateTime.now()));
    }

    private String pdfHtml(Fakturakjoring kj, Faktura f, String kundenavn, Map<Long, Produkt> produktById) {
        StringBuilder rader = new StringBuilder();
        for (Fakturalinje l : kjoringer.linjer(f.id())) {
            Produkt p = produktById.get(l.produktId());
            rader.append("<tr><td>").append(esc(p.navn())).append("</td><td>").append(esc(l.beskrivelse()))
                    .append("</td><td class='h'>").append(tekst(l.antall()))
                    .append("</td><td class='h'>").append(tekst(l.enhetspris()))
                    .append("</td><td class='h'>").append(l.belop().toPlainString()).append("</td></tr>");
        }
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <html xmlns="http://www.w3.org/1999/xhtml"><head><style>
                body { font-family: sans-serif; font-size: 11pt; }
                h1 { font-size: 16pt; } table { width: 100%%; border-collapse: collapse; }
                th, td { border-bottom: 1px solid #ccc; text-align: left; padding: 4px; }
                .h { text-align: right; }
                </style></head><body>
                <h1>Fakturagrunnlag</h1>
                <p>Kunde: %s<br/>Periode: %s<br/>Kundenummer: %s<br/>Fakturamottaker (orgnr): %s<br/>Ordre: %d</p>
                <table><thead><tr><th>Produkt</th><th>Beskrivelse</th><th class='h'>Antall</th>
                <th class='h'>Enhetspris</th><th class='h'>Beløp</th></tr></thead>
                <tbody>%s</tbody></table>
                <p><strong>Sum: %s</strong></p>
                </body></html>
                """.formatted(esc(kundenavn), esc(kj.erAvregning() ? kj.periodeLabel() : kj.periode().toString()), esc(f.kundenummer()),
                esc(f.fakturamottakerOrgnr()), f.ordreNr(), rader, f.sumBelop().toPlainString());
    }

    private static String ore(BigDecimal belop) {
        return belop.movePointRight(2).setScale(0, RoundingMode.HALF_UP).toBigInteger().toString();
    }

    private static String tekst(BigDecimal b) {
        return b == null ? "" : b.toPlainString();
    }

    private static String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
