package no.digdir.forsystem.billing;

/**
 * How a correction run corrects the ticked customers (specs/019 FR-018, OQ-29 a answered 2026-11-26: chosen per
 * correction run, credit and new invoice preferred).
 */
public enum Korrigeringsmetode {
    /** Signed differences against what was invoiced: one invoice per customer with the deltas. */
    DIFFERANSE("Differanse"),
    /** A credit note per earlier invoice of the customer for the period, and one new invoice from the candidate. */
    KREDIT_OG_NY("Krediter og fakturer på nytt");

    private final String tekst;

    Korrigeringsmetode(String tekst) {
        this.tekst = tekst;
    }

    public String tekst() {
        return tekst;
    }
}
