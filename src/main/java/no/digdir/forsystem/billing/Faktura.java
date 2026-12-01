package no.digdir.forsystem.billing;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/**
 * One invoice within a run (docs/03 V4). Since specs/018 a run has one invoice per organisation, with the
 * customer values its usage import delivered; runs made earlier may have several per organisation (one per
 * kundenummer). {@code organisasjonsnummer}, {@code kundenummer}, {@code kundenavn}, {@code fakturamottakerOrgnr}
 * and {@code tilleggstekst} are snapshotted at generation so a later import never rewrites history;
 * {@code tilleggstekst} is only set on invoices from before specs/018. {@code ordreNr} is the order id within the
 * LG04 file. A credit note ({@code kreditererFakturaId}) reverses one earlier invoice and carries the Unit4 invoice
 * number it settles against, entered by hand ({@code kreditertFakturanummer}, specs/019 story 6).
 */
@Table("faktura")
public record Faktura(
        @Id Long id,
        Long kjoringId,
        String organisasjonsnummer,
        UUID fakturaUuid,
        Integer ordreNr,
        String kundenummer,
        String kundenavn,
        String tilleggstekst,
        String fakturamottakerOrgnr,
        BigDecimal sumBelop,
        Long kreditererFakturaId,
        String kreditertFakturanummer) {

    /** The LG04 field text1 holds 100 characters (OQ-6, confirmed 2026-11-24). */
    public static final int MAKS_KREDITERT_FAKTURANUMMER = 100;

    /** An ordinary invoice (not a credit note). */
    public Faktura(Long id, Long kjoringId, String organisasjonsnummer, UUID fakturaUuid, Integer ordreNr,
                   String kundenummer, String kundenavn, String tilleggstekst, String fakturamottakerOrgnr,
                   BigDecimal sumBelop) {
        this(id, kjoringId, organisasjonsnummer, fakturaUuid, ordreNr, kundenummer, kundenavn, tilleggstekst,
                fakturamottakerOrgnr, sumBelop, null, null);
    }

    /** A credit note reverses {@code kreditererFakturaId} in full (specs/019 story 5). */
    public boolean erKreditnota() {
        return kreditererFakturaId != null;
    }

    public Faktura medKreditertFakturanummer(String nummer) {
        return new Faktura(id, kjoringId, organisasjonsnummer, fakturaUuid, ordreNr, kundenummer, kundenavn,
                tilleggstekst, fakturamottakerOrgnr, sumBelop, kreditererFakturaId, nummer);
    }
}
