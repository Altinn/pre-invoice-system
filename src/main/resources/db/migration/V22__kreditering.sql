-- Credit and new invoice (specs/019 stories 5-6, OQ-29 answered 2026-11-26).
-- A correction run has a method: DIFFERANSE (signed differences, the only method until now) or KREDIT_OG_NY
-- (a credit note per earlier invoice of each ticked customer, plus one new invoice from the candidate).
alter table fakturakjoring add column korrigeringsmetode text
    check (korrigeringsmetode in ('DIFFERANSE', 'KREDIT_OG_NY'));
update fakturakjoring set korrigeringsmetode = 'DIFFERANSE' where type = 'KORRIGERING';
alter table fakturakjoring add constraint fakturakjoring_korrigeringsmetode_krav
    check ((type = 'KORRIGERING') = (korrigeringsmetode is not null));

-- A credit note reverses one earlier invoice in full and points at it. The Unit4 invoice number it settles
-- against is entered by hand (forsystem does not know Unit4's numbers); one number, at most 100 characters
-- (LG04 text1). Only a credit note has one.
alter table faktura add column krediterer_faktura_id bigint references faktura;
alter table faktura add column kreditert_fakturanummer text;
alter table faktura add constraint faktura_kreditert_fakturanummer check (
    kreditert_fakturanummer is null
    or (krediterer_faktura_id is not null and length(kreditert_fakturanummer) between 1 and 100));
create index faktura_krediterer on faktura (krediterer_faktura_id) where krediterer_faktura_id is not null;

-- One ordinary invoice per (run, orgnr, kundenummer) still; a credit note sits beside the new invoice of the same
-- customer, so it is unique per invoice it credits instead.
alter table faktura drop constraint faktura_unik_orgnr;
create unique index faktura_unik_orgnr on faktura (kjoring_id, organisasjonsnummer, kundenummer)
    where krediterer_faktura_id is null;
create unique index faktura_unik_kreditnota on faktura (kjoring_id, krediterer_faktura_id)
    where krediterer_faktura_id is not null;

-- Each credit line reverses one invoiced line.
alter table fakturalinje add column krediterer_linje_id bigint references fakturalinje;
