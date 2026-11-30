package no.digdir.forsystem.billing;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.ListCrudRepository;
import org.springframework.data.repository.query.Param;

public interface FakturaRepository extends ListCrudRepository<Faktura, Long> {

    List<Faktura> findByKjoringIdOrderByOrdreNr(Long kjoringId);

    /**
     * The invoices a credit-and-new correction credits for these organisations (specs/019 story 5, OQ-29 h): every
     * exported invoice of the month's runs (the first run and its corrections) that is not itself a credit note and
     * has not been credited by an exported credit note. Oldest run first.
     */
    @Query("""
            select f.* from faktura f
              join fakturakjoring k on k.id = f.kjoring_id
             where k.periode = :periode and k.type in ('ORDINAER', 'KORRIGERING') and k.status = 'EKSPORTERT'
               and f.organisasjonsnummer in (:orgnr)
               and f.krediterer_faktura_id is null
               and not exists (select 1 from faktura c join fakturakjoring ck on ck.id = c.kjoring_id
                                where c.krediterer_faktura_id = f.id and ck.status = 'EKSPORTERT')
             order by f.organisasjonsnummer, k.versjon, f.ordre_nr
            """)
    List<Faktura> ukrediterteFakturaer(@Param("periode") LocalDate periode,
                                       @Param("orgnr") Collection<String> orgnr);
}
