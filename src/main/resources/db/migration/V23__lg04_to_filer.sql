-- OQ-29 (b), changed 2026-12-03: a correction with credit notes is exported as two LG04 files — the
-- credit notes in one, the new invoices in the other. Each file is reconciled on its own, so a run can
-- have two lg04_avstemming rows; `del` says which part of the run the file holds (NULL = the whole run).
alter table lg04_avstemming drop constraint lg04_avstemming_kjoring_id_key;
alter table lg04_avstemming
    add column del text check (del in ('KREDITNOTAER', 'NYE_FAKTURAER'));
alter table lg04_avstemming
    add constraint lg04_avstemming_kjoring_del_key unique nulls not distinct (kjoring_id, del);
