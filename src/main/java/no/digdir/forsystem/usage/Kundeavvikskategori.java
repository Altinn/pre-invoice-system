package no.digdir.forsystem.usage;

/**
 * What changed for one customer between what was invoiced and the new candidate (specs/019 FR-004..FR-006).
 * The first three come from the product changes; the rest compare the customer values themselves and can
 * have a transaction difference of 0.
 */
public enum Kundeavvikskategori {
    LAGT_TIL("Lagt til", "Produktet er nytt for kunden.", false),
    // OQ-29 f (2026-11-26): Økonomi wants «Endret», with a description of what it covers.
    ENDRET("Endret", "Antall eller beløp er endret.", false),
    FJERNET("Fjernet", "Produktet er ikke lenger med for kunden.", false),
    ENDRET_FAKTURAREFERANSE("Endret fakturareferanse", "Fakturareferansen er en annen enn den som ble fakturert.",
            true),
    ENDRET_BESTILLINGSNUMMER("Endret bestillingsnummer",
            "Bestillingsnummeret er et annet enn det som ble fakturert.", true),
    ENDRET_KUNDENUMMER("Endret kundenummer", "Kundenummeret i Unit4 er et annet enn det som ble fakturert.", true),
    // The name is not in the LG04 file (Kundedata), so it is shown but does not stop a delta correction.
    ENDRET_NAVN("Endret navn", "Navnet er endret. Navnet står ikke i fakturafilen, så det korrigeres ikke.", false);

    private final String tekst;
    private final String beskrivelse;
    private final boolean hindrerDifferanse;

    Kundeavvikskategori(String tekst, String beskrivelse, boolean hindrerDifferanse) {
        this.tekst = tekst;
        this.beskrivelse = beskrivelse;
        this.hindrerDifferanse = hindrerDifferanse;
    }

    public String tekst() {
        return tekst;
    }

    /** One sentence on what the category means, shown with the tag. */
    public String beskrivelse() {
        return beskrivelse;
    }

    /**
     * Whether a delta correction cannot express this change (FR-011): a delta invoice would carry the new value
     * while the invoice it corrects carried the old one. Credit and new invoice can correct it (OQ-29 e).
     */
    public boolean hindrerDifferanse() {
        return hindrerDifferanse;
    }

    static Kundeavvikskategori fra(Endringstype endringstype) {
        return switch (endringstype) {
            case TILAGT -> LAGT_TIL;
            case ENDRET -> ENDRET;
            case FJERNET -> FJERNET;
        };
    }
}
