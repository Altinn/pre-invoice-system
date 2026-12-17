package no.digdir.forsystem.export.lg04;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Byte-exact LG04 line renderer. Each line is exactly {@link #LINJELENGDE} characters, space-filled, with
 * fields at fixed byte offsets. An order is a header line (line number 0) followed by one line pair per
 * product, numbered 1, 2, 3… within the order — the Altinn format FEL's LG04 program writes for FinMod
 * (OQ-1, OQ-23). The format is contractual — the golden-file test locks it byte-by-byte against FEL's
 * sample, so any change here must be a conscious golden-file update (docs/05).
 *
 * <p>Ported from the reference system (../agresso Linje1/2/3), whose one-product-per-order layout is the
 * DPI/eSignering format. Values are parameterized rather than derived from the clock or hardcoded —
 * kontering comes from the product, the texts and responsible («Vår referanse») from the run, and
 * {@code batchId} from the caller.
 */
public final class Lg04Skriver {

    public static final int LINJELENGDE = 4324;

    // Format constants (not accounting codes — part of the LG04 layout itself).
    private static final String KLIENT = padRight("AR", 25);
    private static final String BETALINGSBETINGELSE = padRight("30", 25);
    private static final String TRANSTYPE = "42";
    private static final String BILAGSTYPE = "SO";
    private static final String ORDRETYPE = "FS";
    private static final String STATUS = "N";
    private static final String BELOP_SATT = "1";
    private static final String SEKVENSNR = "8";
    private static final int TEKSTFELT = 120;   // long_info1 and long_info2 are c120 (LG04_55)
    private static final int ANSVARLIGFELT = 25; // responsible and responsible2 are c25
    private static final int TEXT1 = 3544;       // text1, c100 (OQ-6, confirmed 2026-11-24)
    private static final int TEXT1FELT = 100;
    private static final String LINJE_NULL = "0";
    private static final String EN_ENHET = "100";     // value_1 for a line without quantity: 1.0 × 100

    /** Header line (line number 0): references, recipient, order metadata. */
    public String renderLinje1(Lg04Ordre o) {
        char[] buf = tomLinje();
        plasser(buf, 25, forkort(o.fakturareferanse(), 25));
        plasser(buf, 233, padRight(nn(o.kundenummer()), 25));
        plasser(buf, 881, o.batchId());
        plasser(buf, 906, KLIENT);
        plasser(buf, 2368, forkort(o.bestillingsnummer(), 25));
        plasser(buf, 2493, LINJE_NULL);
        felles(buf, o);
        plasser(buf, 3264, fast(o.ansvarlig1(), ANSVARLIGFELT));
        plasser(buf, 3289, fast(o.ansvarlig2(), ANSVARLIGFELT));
        // A credit note's settled invoice number goes on the header line only, not on the line pairs
        // (FEL, 2026-12-08). Blank on ordinary invoices, so their lines stay byte-identical.
        String kreditert = nn(o.kreditertFakturanummer()).strip();
        if (!kreditert.isEmpty()) {
            plasser(buf, TEXT1, fast(kreditert, TEXT1FELT));
        }
        return new String(buf);
    }

    /** Amount line of product {@code linjenr} (1-based): account, dimensions, article, amount in øre, quantity. */
    public String renderLinje2(Lg04Ordre o, int linjenr) {
        Lg04Ordre.Lg04Ordrelinje l = o.linjer().get(linjenr - 1);
        char[] buf = tomLinje();
        plasser(buf, 0, padRight(nn(l.konto()), 25));
        plasser(buf, 212, padLeft(nn(l.belopOre()), 20));
        plasser(buf, 232, BELOP_SATT);
        plasser(buf, 538, nn(l.produktnavn()));
        plasser(buf, 793, padRight(nn(l.artikkel()), 25));
        plasser(buf, 881, o.batchId());
        plasser(buf, 906, KLIENT);
        plasser(buf, 965, padLeft(nn(l.belopOre()), 20));
        plasser(buf, 1908, padRight(nn(l.dim1()), 25));
        plasser(buf, 1933, padRight(nn(l.dim2()), 25));
        plasser(buf, 1983, padRight(nn(l.dim4()), 25));
        plasser(buf, 2493, String.valueOf(linjenr));
        felles(buf, o);
        plasser(buf, 4224, padLeft(verdi1(l.antall()), 20));
        return new String(buf);
    }

    /** Second line of product {@code linjenr}'s pair, with the fixed sequence number. */
    public String renderLinje3(Lg04Ordre o, int linjenr) {
        char[] buf = tomLinje();
        plasser(buf, 881, o.batchId());
        plasser(buf, 906, KLIENT);
        plasser(buf, 2493, String.valueOf(linjenr));
        felles(buf, o);
        plasser(buf, 3314, SEKVENSNR);
        return new String(buf);
    }

    /** Fields every line of the order carries. */
    private static void felles(char[] buf, Lg04Ordre o) {
        plasser(buf, 2509, fast(o.topptekst(), TEKSTFELT));
        plasser(buf, 2629, fast(o.bunntekst(), TEKSTFELT));
        plasser(buf, 3130, padRight(String.valueOf(o.ordreNr()), 15));
        plasser(buf, 3145, ORDRETYPE);
        plasser(buf, 3410, STATUS);
        plasser(buf, 3519, BETALINGSBETINGELSE);
        plasser(buf, 3944, TRANSTYPE);
        plasser(buf, 4259, BILAGSTYPE);
    }

    /**
     * VALUE_1: the quantity in hundredths. A line without a quantity (a cost line such as
     * Applikasjonsinfrastruktur) is sent as quantity 1, {@code 100}, so the amount stands as one unit. A blank
     * field should mean 1.0 by LG04_55, but Unit4 dropped every such line in the December 2026 test import
     * (B-26). ../agresso sends a constant {@code 100} on every line, all of them amount lines (amount_set 1),
     * and regnskap's own example uses quantity 1 for the infrastructure cost (specs/008 R3). FEL writes -100
     * there, but only as its own import-error marker.
     */
    private static String verdi1(BigDecimal antall) {
        if (antall == null) {
            return EN_ENHET;
        }
        return antall.movePointRight(2).setScale(0, RoundingMode.HALF_UP).toPlainString();
    }

    /** Exactly {@code bredde} characters: padded, or cut so it never spills into the next field. */
    private static String fast(String s, int bredde) {
        String v = padRight(nn(s), bredde);
        return v.substring(0, bredde);
    }

    private static char[] tomLinje() {
        char[] buf = new char[LINJELENGDE];
        java.util.Arrays.fill(buf, ' ');
        return buf;
    }

    private static void plasser(char[] buf, int delta, String verdi) {
        for (int i = 0; i < verdi.length() && delta + i < buf.length; i++) {
            buf[delta + i] = verdi.charAt(i);
        }
    }

    private static String nn(String s) {
        return s == null ? "" : s;
    }

    private static String padRight(String s, int n) {
        return String.format("%-" + n + "s", s);
    }

    private static String padLeft(String s, int n) {
        return String.format("%" + n + "s", s);
    }

    /** Mirrors commons-lang {@code StringUtils.abbreviate}: keep short values, ellipsize longer ones. */
    private static String forkort(String s, int maks) {
        String v = nn(s);
        if (v.length() <= maks) {
            return v;
        }
        return v.substring(0, maks - 3) + "...";
    }
}
