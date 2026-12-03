package no.digdir.forsystem.export;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

import no.digdir.forsystem.billing.Lg04Avstemming;

/**
 * The LG04 reconciliation as the run page shows it (specs/002 D6, FR-006/007). {@code kilde} says where
 * it came from: stored at export, computed now from the archived file (runs exported before
 * reconciliation existed, or a manual re-check), or a failure to read or trust the archived file — which
 * is shown as an error, never as a match. A credit correction has one per LG04 file ({@code del},
 * OQ-29 b); {@link #samlet} adds them up for the run page's checklist and the covering e-mail.
 */
public record Lg04AvstemmingVisning(
        Kilde kilde,
        Integer antallOrdrerFil,
        Long sumOreFil,
        Integer antallOrdrerKjoring,
        Long sumOreKjoring,
        Integer antallFakturaer,
        String sha256,
        String avstemtAv,
        OffsetDateTime avstemtAt,
        String feil,
        String del) {

    public enum Kilde { LAGRET, BEREGNET_FRA_ARKIV, FEIL }

    static Lg04AvstemmingVisning lagret(Lg04Avstemming a) {
        return new Lg04AvstemmingVisning(Kilde.LAGRET, a.antallOrdrerFil(), a.sumOreFil(), a.antallOrdrerKjoring(),
                a.sumOreKjoring(), a.antallFakturaer(), a.sha256(), a.avstemtAv(), a.avstemtAt(), null, a.del());
    }

    static Lg04AvstemmingVisning fraArkiv(int ordrerFil, long oreFil, int ordrerKjoring, long oreKjoring,
                                          int fakturaer, String sha256, String del) {
        return new Lg04AvstemmingVisning(Kilde.BEREGNET_FRA_ARKIV, ordrerFil, oreFil, ordrerKjoring, oreKjoring,
                fakturaer, sha256, null, null, null, del);
    }

    static Lg04AvstemmingVisning feil(String grunn) {
        return feil(grunn, null);
    }

    static Lg04AvstemmingVisning feil(String grunn, String del) {
        return new Lg04AvstemmingVisning(Kilde.FEIL, null, null, null, null, null, null, null, null, grunn, del);
    }

    /**
     * One reconciliation for the whole run: the single file's own, or the files added up. A failed file makes
     * the whole a failure; the checksum is only shown per file.
     */
    static Lg04AvstemmingVisning samlet(List<Lg04AvstemmingVisning> filer) {
        if (filer.size() == 1) {
            return filer.getFirst();
        }
        List<String> feil = filer.stream().filter(f -> f.kilde() == Kilde.FEIL)
                .map(f -> f.delNavn() + ": " + f.feil()).toList();
        if (!feil.isEmpty()) {
            return feil(String.join("; ", feil));
        }
        Lg04AvstemmingVisning forste = filer.getFirst();
        return new Lg04AvstemmingVisning(forste.kilde(),
                filer.stream().mapToInt(Lg04AvstemmingVisning::antallOrdrerFil).sum(),
                filer.stream().mapToLong(Lg04AvstemmingVisning::sumOreFil).sum(),
                filer.stream().mapToInt(Lg04AvstemmingVisning::antallOrdrerKjoring).sum(),
                filer.stream().mapToLong(Lg04AvstemmingVisning::sumOreKjoring).sum(),
                filer.stream().mapToInt(Lg04AvstemmingVisning::antallFakturaer).sum(),
                null, forste.avstemtAv(), forste.avstemtAt(), null, null);
    }

    /** What the file holds, for headings: «Kreditnotaer», «Nye fakturaer», or «Hele kjøringen». */
    public String delNavn() {
        if (del == null) {
            return "Hele kjøringen";
        }
        return "KREDITNOTAER".equals(del) ? "Kreditnotaer" : "Nye fakturaer";
    }

    public boolean stemmer() {
        return kilde != Kilde.FEIL
                && antallOrdrerFil.equals(antallOrdrerKjoring) && sumOreFil.equals(sumOreKjoring);
    }

    /**
     * The file's buntnummer for the covering e-mail: the export date, which is what the export writes at
     * offset 881 (FEL). Null when the export time is not known (not stored at export).
     */
    public String buntnummer() {
        return avstemtAt == null ? null
                : avstemtAt.atZoneSameInstant(ZoneId.of("Europe/Oslo")).format(DateTimeFormatter.ofPattern("yyyyMMdd"));
    }

    public BigDecimal belopFil() {
        return sumOreFil == null ? null : BigDecimal.valueOf(sumOreFil, 2);
    }

    public BigDecimal belopKjoring() {
        return sumOreKjoring == null ? null : BigDecimal.valueOf(sumOreKjoring, 2);
    }
}
