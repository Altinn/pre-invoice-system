# Feature inventory — forsystem

A complete, stable-ID inventory of everything the forsystem MVP does, so it can be **cross-referenced
against the product owner's requirements**. Descriptions are in English; domain/UI terms are kept in
Norwegian exactly as they appear in the app (e.g. *fakturakjøring*, *kontrollfunn*, *prisversjon*).

**How to use this for mapping:** each feature has a stable ID (`F-<AREA>-<n>`). For every PO
requirement, find the feature(s) that satisfy it and record the ID. Anything in a requirement with no
matching feature is a gap; anything here with no matching requirement is either scope we added for
correctness or a candidate to confirm. The [Not built / deferred](#not-built--deferred) and
[Open questions](#open-questions-affecting-scope) sections are deliberately included so gaps are
explicit.

**Column legend:** *Where* = the UI page, HTTP endpoint, and/or the main class. *Role* = minimum role
required (— = read/none). *Ref* = source doc / open question.

Status of the whole MVP: **Phases 0–5 complete** (docs/04). All features below are implemented and
covered by automated tests (152 tests; byte-exact LG04 golden) unless the row says otherwise.

---

## Registry — Produkt (products)

| ID | Feature | Description | Where | Role | Ref |
|---|---|---|---|---|---|
| F-REG-PROD-01 | List products | View the six Altinn products with kode, navn, enhet, kontering, aktiv. | GET `/produkter` · `ProduktController` | LESER | docs/03 V1 |
| F-REG-PROD-02 | Seeded product catalog | Six products preloaded: melding, formidling, varsling, autorisasjon, studio, appinfra. | Flyway `V6` | — | docs/03 V6 |
| F-REG-PROD-03 | Create product | Add a product (kode, navn, enhet). | POST `/produkter` | FORVALTER | docs/04 P1 |
| F-REG-PROD-04 | Edit product + kontering | Edit navn, enhet, aktiv, and kontering: artikkel_id, konto, dim_1/2/4. | GET/POST `/produkter/{id}` | FORVALTER | docs/04 P1 |
| F-REG-PROD-06 | Product list order and dimensions | Active products first; Dim1 Koststed / Dim2 Prosjekt/formål / Dim4 Kappost by default (Økonomi, specs/010), overridable via `PRODUKT_DIMn_NAVN`. | `ProduktService.oversikt`, `Dimensjonsnavn` | LESER | specs/003, BF1 F01/F03 |
| F-REG-PROD-05 | Kontering nullable until OQ-2 | Kontering stays NULL until Økonomi delivers values; NULL is deliberately allowed here and blocked at generation. | `ProduktService` | — | OQ-2 |

## Registry — Prisversjon / Pris (price versions & prices)

| ID | Feature | Description | Where | Role | Ref |
|---|---|---|---|---|---|
| F-REG-PRIS-01 | List price versions | All versions with navn, gyldig fra/til, status. | GET `/prisversjoner` | LESER | docs/03 V1 |
| F-REG-PRIS-02 | Create draft version | New prisversjon (UTKAST) with navn, gyldig_fra, optional gyldig_til. | POST `/prisversjoner` | FORVALTER | docs/04 P1 |
| F-REG-PRIS-03 | Set unit price | Set/update enhetspris per product — only while UTKAST. | POST `/prisversjoner/{id}/pris` | FORVALTER | docs/04 P1 |
| F-REG-PRIS-04 | Lifecycle UTKAST→AKTIV→ARKIVERT | One-way status transitions. | `PrisversjonService` | FORVALTER | docs/04 P1 |
| F-REG-PRIS-05 | Activate with validation | Activation requires every *active* product to have a price. | POST `/prisversjoner/{id}/aktiver` | FORVALTER | docs/04 P1 |
| F-REG-PRIS-06 | One active version per date range | Activation blocked if another AKTIV version overlaps the date range. | `PrisversjonService` | FORVALTER | docs/04 P1 |
| F-REG-PRIS-07 | Archive active version | AKTIV → ARKIVERT. | POST `/prisversjoner/{id}/arkiver` | FORVALTER | docs/04 P1 |
| F-REG-PRIS-08 | Prices locked outside draft | enhetspris editable only in UTKAST. | `PrisversjonService` | — | docs/04 P1 |
| F-REG-PRIS-09 | Only products that need a price | A version lists active products, plus inactive ones it already prices (tagged «inaktiv»). | `PrisversjonService.produkterFor` | LESER | specs/003, BF1 F06 |
| F-REG-PRIS-11 | Invoice threshold | `terskelverdi` per version (kr ex. mva per customer per month), 40,00 for new versions; editable only while UTKAST, audited, locked on activation. | POST `/prisversjoner/{id}/terskelverdi` | FORVALTER | specs/011, OQ-22 |
| F-REG-PRIS-10 | Coverage in words | Each version states which billing periods it covers (a period is covered when its first day is within the dates); the new-version form explains the rule. | `Prisdekning` | LESER | specs/003, BF1 F05 |

## Customer data — from CRM through the DWH (no registry)

Forsystem has no customer registry (Økonomi, 2026-11-24; docs/09 B-24, specs/018). The former
F-REG-KUN-01…12 (customer list/create/edit, fakturareferanser, kundenummer rules, product-specific
references, several kundenummer per orgnr, shared kundenummer with tilleggstekst, deviating
fakturamottaker, `kilde`, BRREG validation) were **removed**; their IDs are not reused. What the DWH
does not deliver is OQ-28.

| ID | Feature | Description | Where | Role | Ref |
|---|---|---|---|---|---|
| F-KUN-01 | No customer maintenance | No page, form, button or endpoint creates or changes customer data; the former `/kunder/{id}` pages and POST `/bruksdata/last-opp/opprett-kunder` return 404. Wrong customer values are corrected in CRM and imported again. | — | — | specs/018 FR-001 |
| F-KUN-02 | Customer values per import | Each import stores, per orgnr with used usage, the name, kundenummer, fakturareferanse and bestillingsnummer the source delivered, plus any values that disagreed between its rows. Insert-only; a superseded import keeps its rows. | `bruksdata_kunde` · `BruksdataKunde`, `UsageImportService` | — | docs/03 V17, specs/018 D1/D2 |
| F-KUN-03 | Customer values from every source | DWH flagged/older file (organisation name, kundenummer, fakturareferanse, bestillingsnummer), DWH API (now also `organisation_name`, `bestillingsnummer`), and forsystem's own CSV (four optional columns). | `DwhCsv`, `DwhRespons`, `CsvUploadUsageSource` | — | `docs/csv-format.md`, specs/018 D3/D4 |

## Usage import — Bruksdata

| ID | Feature | Description | Where | Role | Ref |
|---|---|---|---|---|---|
| F-USG-01 | CSV upload per period | Upload a period's usage as CSV. One upload takes forsystem's format and the DWH export; the header row decides, and an unrecognised file is refused with the columns it has (and an Excel/semicolon hint). | GET `/bruksdata`, POST `/bruksdata/last-opp` · `Bruksdatafil`, `CsvUploadUsageSource` | FORVALTER | docs/04 P2 |
| F-USG-02 | UsageDataSource port | Source behind a port so a datavarehus adapter can slot in later; same validation pipeline. | `UsageDataSource` | — | OQ-4, docs/06 §1 |
| F-USG-03 | Documented CSV contract | Column contract; SMS/Azure marked provisional. | `docs/csv-format.md` | — | OQ-3 |
| F-USG-04 | Staging report before commit | Per-product sums, valid/rejected counts, rejects with line numbers — shown before persisting. | POST `/bruksdata/last-opp` · `Forhaandsvisning` | FORVALTER | docs/04 P2 |
| F-USG-05 | Validation: wrong period | Row periode ≠ declared period → rejected. | `UsageImportService` | — | docs/04 P2 |
| F-USG-06 | Validation: malformed orgnr | Not 9 digits → rejected. | `UsageImportService` | — | docs/04 P2 |
| F-USG-07 | Validation: unknown product | produktkode not registered → rejected. | `UsageImportService` | — | docs/04 P2 |
| F-USG-08 | Validation: invalid type | type not BRUKSVOLUM/AZURE_KOSTNAD/SMS_KOSTNAD → rejected. | `UsageImportService` | — | docs/04 P2 |
| F-USG-09 | Validation: amount rules | Missing/non-numeric/negative antall (volume) or belop (cost) → rejected. | `UsageImportService` | — | docs/04 P2 |
| F-USG-10 | Validation: duplicates | Duplicate (periode, orgnr, produkt, type) → rejected. | `UsageImportService` | — | docs/04 P2 |
| F-USG-11 | All-or-nothing import | Any reject blocks the whole file; a rejected file leaves zero rows. | POST `/bruksdata/bekreft` | FORVALTER | docs/04 P2 |
| F-USG-12 | Re-import replacement | Re-importing a period marks the old import AVVIST; its rows are **kept** (read-only), so a discarded run stays traceable. The period's usage is the latest VALIDERT import's rows; each run records its import. (Before specs/002 the rows were deleted, which crashed after any generated run.) | `UsageImportService.gjeldendeImport` | FORVALTER | docs/03 §4, specs/002 D1 |
| F-USG-13 | Block import on active run | Import blocked if a non-FORKASTET kjøring exists for the period. | `KjoringStatusPort` (billing adapter) | — | docs/04 P2 |
| F-USG-14 | Import detail view | View an import's rows. | GET `/bruksdata/{id}` | LESER | docs/04 P2 |
| F-USG-15 | Pass-through cost rows | AZURE_KOSTNAD and SMS_KOSTNAD carried as belop. | `Bruksdatatype` | — | OQ-3 |
| F-USG-16 | Fetch from datavarehus | Fetch a period from the DWH API; daily rows summed to monthly per orgnr/product/type; same preview and commit as CSV. | POST `/bruksdata/hent-dwh` · `DwhImportService`, `DabUsageClient` | FORVALTER | specs/001, OQ-4 |
| F-USG-17 | DWH completeness guard | Response with `nextLink`, non-2xx, malformed JSON or missing fields fails the fetch; empty month reported as not ready. | `DwhRespons`, `DabUsageClient` | — | OQ-19 |
| F-USG-18 | Product-name mapping | DWH `product_name` → produkt + type, maintained in the UI; unmapped names reject. | GET/POST `/produkter/kildenavn` · `ProduktKildenavnService` | FORVALTER (LESER reads) | OQ-18 |
| F-USG-19 | Raw-payload archive | Every DWH import archives the exact response with SHA-256 and fetch time; downloadable. | GET `/bruksdata/{id}/raadata` | LESER | K-09 |
| F-USG-20 | Preview warnings | Non-blocking: product total ±50 % vs previous period or missing. (The DWH-vs-registry kundenummer/fakturareferanse warnings were removed in specs/018.) | `Forhaandsvisning.advarsler` | — | OQ-12 |
| F-USG-22 | Upload of a DWH CSV export | The datavarehus's own CSV export of `mv_altinn_usage_monthly` (quoted, `NULL`, date column `maaned`, `transaction_month` or `transaction_date`) goes through the same aggregation and Kildenavn mapping as an API fetch; the file is archived as the raw payload. Fallback while the API is unreachable (OQ-19). | POST `/bruksdata/last-opp` · `DwhCsv`, `DwhImportService.forhaandsvisFil` | FORVALTER | OQ-19 |
| F-USG-23 | «Kundedata» in the preview | The upload/fetch preview lists organisations the source delivered without kundenummer and organisations whose rows carry conflicting customer values. A plain import fact: it never blocks the import and compares nothing with forsystem. (Replaces the «Opprett N kunder fra fila» action, removed in specs/018.) | POST `/bruksdata/last-opp`, POST `/bruksdata/hent-dwh` · `Forhaandsvisning.kunder` | FORVALTER | specs/018 FR-002 |
| F-USG-21 | Scheduled staging | Optional: stage previous month at 06:00 on the 7th as `MOTTATT`; FORVALTER confirms after re-validation. Never auto-commits. | `DwhImportScheduler`, POST `/bruksdata/{id}/bekreft` | FORVALTER | docs/06 §4 |

## Generation engine — fakturagrunnlag

| ID | Feature | Description | Where | Role | Ref |
|---|---|---|---|---|---|
| F-GEN-01 | Generate run for a period | For a period + the active prisversjon covering it, build fakturaer + fakturalinjer. | POST `/kjoringer` · `FakturakjoringService.generer` | FORVALTER | docs/04 P3 |
| F-GEN-02 | Customer values from the run's import | Name, kundenummer, fakturareferanse and bestillingsnummer per orgnr come from `bruksdata_kunde` of the run's import (a correction run: its kandidat import). The name is shown as delivered (the DWH sends lower case), else the orgnr. | `FakturakjoringService` | — | specs/018 FR-006 |
| F-GEN-03 | One invoice per orgnr | Each orgnr gets one invoice; fakturamottaker = the orgnr itself; `tilleggstekst` and line `servicekode` are empty. (Before specs/018: grouped by (kunde, kundenummer) via kundenummer rules.) | `FakturakjoringService` | — | docs/03 §2, specs/018 FR-009 |
| F-GEN-04 | ~~Assign kundenummer by product~~ | Removed in specs/018: one kundenummer per orgnr from the DWH (OQ-28). | — | — | OQ-10, OQ-28 |
| F-GEN-05 | BRUKSVOLUM lines | belop = antall × enhetspris, rounded half-up to 2 decimals. | `FakturakjoringService` | — | docs/04 P3 |
| F-GEN-06 | Pass-through cost lines | Azure/SMS cost lines from bruksdata.belop (no price/antall). | `FakturakjoringService` | — | docs/04 P3 |
| F-GEN-07 | Line description | e.g. «Bruk av melding januar 2027» (period label from the run parameter). | `FakturakjoringService` | — | docs/03 |
| F-GEN-08 | Snapshots at generation | kundenummer, tilleggstekst, fakturamottaker, fakturareferanse, bestillingsnummer, servicekode snapshotted so a later import or edit doesn't rewrite history. | `Faktura`/`Fakturalinje` | — | docs/03 §1 |
| F-GEN-09 | Structural traceability | Each line links to its bruksdata_id and pris_id; run links to prisversjon. | `Fakturalinje` | — | docs/03 §1 |
| F-GEN-10 | Deterministic ordering | Invoices ordered by (orgnr, kundenummer); lines by (produkt kode, type); ordre_nr sequential. | `FakturakjoringService` | — | docs/05 |
| F-GEN-11 | ordre_nr on faktura | Order id per invoice; enables splitting into LG04 orders at export. | `Faktura.ordre_nr` | — | docs/03 §5, OQ-1 |
| F-GEN-12 | UUIDv7 faktura_uuid | Time-ordered UUID; also the PDF filename. | `common.UuidV7` | — | docs/03 |
| F-GEN-13 | Totals = exact sum of lines | faktura.sum_belop = exact sum of line belop. | `FakturakjoringService` | — | docs/04 P3 |
| F-GEN-15 | Run summary + email block | Run page: antall fakturaer, antall LG04-ordrer, antall linjer, sum labelled «eksl./inkl. mva uavklart» (OQ-11); a copyable block for the covering email to regnskap (OQ-8). | `FakturakjoringService.sammendrag`, GET `/kjoringer/{id}` | LESER | specs/002 US1, BF1 T15 |
| F-GEN-16 | Usage reconciliation view | Per product × type: imported vs invoiced (rows, sum); every usage row kept off the invoice with the finding that blocked it (linked at generation); active products without usage listed. | GET `/kjoringer/{id}/avstemming` · `BruksdataavstemmingService` | LESER | specs/002 US2, BF1 T06/T10 |
| F-GEN-17 | Customer name snapshot | `faktura.kundenavn` and `faktura.organisasjonsnummer` frozen at generation; pages and exports read them from the invoice, never a live lookup (invoices from before V11 were backfilled in V17). | `FakturakjoringService.kundenavn` | — | specs/002 D9, specs/018 FR-013 |
| F-GEN-18 | Invoice threshold | Ordinary runs give no invoice to a customer whose total over all its would-be invoices is not over the version's threshold; they are stored as `faktura_under_terskel`, listed on the Fakturaer tab and downloadable (CSV/XLSX) together with the invoice list. Correction runs are exempt. | `FakturakjoringService.bygg`, GET `/kjoringer/{id}/{fakturaliste,under-terskel}.{csv,xlsx}` | LESER (view), FORVALTER (generate) | specs/011, OQ-22 |
| F-GEN-19 | Bestillingsnummer fallback | An empty or blank bestillingsnummer is snapshotted as the line's fakturareferanse; the stored import values are unchanged. Never adds an LG04 split. | `FakturakjoringService.Referansepar` | — | specs/012 |
| F-GEN-14 | Run + faktura screens | Run overview (invoices + findings) and faktura drill-down to lines/bruksdata. | GET `/kjoringer/{id}`, `/kjoringer/{id}/faktura/{fid}` | LESER | docs/04 P3 |

## Controls — kontrollfunn

| ID | Feature | Description | Where | Role | Ref |
|---|---|---|---|---|---|
| F-CTRL-01 | ~~MANGLER_KUNDE (blocking)~~ retired | No longer raised (specs/018); kept so old runs show it. | `Kontrollkode` (`utgatt`) | — | docs/04 P3, specs/018 |
| F-CTRL-02 | MANGLER_KUNDENUMMER (blocking) | The DWH delivered no kundenummer for an orgnr with usage; one finding per orgnr, linked to the usage kept off the invoice. | `FakturakjoringService` | — | docs/04 P3, specs/018 FR-007 |
| F-CTRL-03 | ~~INAKTIV_AVTALE (blocking)~~ retired | No longer raised (specs/018): the DWH flag filters out usage without an active agreement. Old runs still show it. | `Kontrollkode` (`utgatt`) | — | docs/04 P3, OQ-13 |
| F-CTRL-04 | MANGLER_PRIS (blocking) | Product without a price in the active version. | `FakturakjoringService` | — | docs/04 P3 |
| F-CTRL-05 | MANGLER_KONTERING (blocking) | Product with NULL kontering. | `FakturakjoringService` | — | OQ-2 |
| F-CTRL-06 | STORT_AVVIK (warning) | Customer sum deviates > ±30 % vs the previous period. | `FakturakjoringService` | — | docs/04 P3 |
| F-CTRL-07 | NULLBELOP (warning) | Invoice has a zero-amount line. | `FakturakjoringService` | — | docs/04 P3 |
| F-CTRL-08 | NY_KUNDE (warning) | Customer not invoiced in the previous period. | `FakturakjoringService` | — | docs/04 P3 |
| F-CTRL-10 | ~~AKTIV_KUNDE_UTEN_BRUK (warning)~~ retired | No longer raised (specs/018): the DWH delivers only organisations with usage. Old runs still show it. | `Kontrollkode` (`utgatt`) | — | specs/003, BF1 T10 |
| F-CTRL-11 | DELT_REFERANSE (warning) | Invoice lines carry different references; the LG04 export splits the invoice into one order per reference. Since specs/018 only possible on older runs (one reference per orgnr). | `FakturakjoringService` | — |
| F-CTRL-13 | UNDER_TERSKEL (warning) | One per run when customers are left out under the threshold: count, total and threshold; linked to every left-out usage row so the usage reconciliation explains them. | `FakturakjoringService` | — | specs/011, OQ-22 |
| F-CTRL-14 | MANGLER_FAKTURAREFERANSE (warning) + list | One per invoice with a line without fakturareferanse (customer, orgnr, kundenummer, products). The Kontroller tab lists those invoices under «Fakturaer uten fakturareferanse», downloadable as CSV/XLSX. | `FakturakjoringService.utenFakturareferanse`, GET `/kjoringer/{id}/uten-fakturareferanse.{csv,xlsx}` | LESER | specs/012, OQ-15, OQ-24 |
| F-CTRL-17 | MOTSTRIDENDE_KUNDEDATA (blocking) | The import's rows for one orgnr disagree on kundenummer, fakturareferanse or bestillingsnummer; lists the values, puts none of the orgnr's usage on an invoice. Forsystem never picks one. | `FakturakjoringService` | — | specs/018 FR-008 |
| F-CTRL-18 | FOR_LANG_REFERANSE (blocking) | The import's fakturareferanse or bestillingsnummer for an orgnr is longer than its 25-character LG04 field; names the value and length, puts none of the orgnr's usage on an invoice. Replaces the registry's input check; the writer would otherwise shorten it with `...`. | `FakturakjoringService` | — | specs/018 |
| F-CTRL-09 | Findings surfaced in UI | Blocking + warnings shown on the run and per-faktura. | GET `/kjoringer/{id}` | LESER | docs/04 P3 |
| F-CTRL-12 | Control codes explained | Kontroller tab explains both severities and every code (definition and severity live on `Kontrollkode`); generation refuses a code raised with the wrong severity. | `Kontrollkode`, `kjoring/kontroller.html` | LESER | specs/010 |
| F-CTRL-15 | Accept warnings («Funn akseptert») | A FORVALTER or GODKJENNER ticks off an ADVARSEL finding while the run is GENERERT, per finding or for every warning of one code; who and when are stored on the finding (`akseptert_av`/`akseptert_at`) and each change is logged on the run (`AKSEPTERTE_FUNN` / `ANGRET_AKSEPT`). Blocking findings cannot be accepted (service and DB check). Accepted warnings no longer count on the Kontroller badge or the run list; the Oversikt says «N advarsler, gjennomgått og sjekket ut. Hindrer ikke godkjenning». Frozen from approval on; a regenerated run starts with none accepted. | `FakturakjoringService.settAksept`/`settAkseptForKode`, POST `/kjoringer/{id}/kontrollfunn/{funnId}/aksept`, POST `/kjoringer/{id}/kontrollfunn/aksept` | FORVALTER, GODKJENNER | specs/013 |
| F-CTRL-16 | Kontroller lists downloadable | Kontrollfunn (with acceptance), Avstemming bruksdata (per product and type) and Ikke fakturert as CSV/XLSX from the Kontroller tab; logged `LASTET_NED`. Correction runs have no usage reconciliation to download. | `EksportService.liste`, GET `/kjoringer/{id}/{kontrollfunn,avstemming-bruksdata,ikke-fakturert}.{csv,xlsx}` | LESER | specs/013 |

## Approval & state machine — fakturakjøring

| ID | Feature | Description | Where | Role | Ref |
|---|---|---|---|---|---|
| F-APPR-01 | Status GENERERT→GODKJENT→EKSPORTERT | Run lifecycle. | `FakturakjoringService` | — | docs/04 P3 |
| F-APPR-02 | Approve | Move GENERERT → GODKJENT. | POST `/kjoringer/{id}/godkjenn` | GODKJENNER | docs/04 P3 |
| F-APPR-03 | Findings gate approval | Approval blocked while any BLOKKERENDE finding exists or any ADVARSEL is not accepted. | `FakturakjoringService.godkjenn` | — | docs/04 P3, specs/013 |
| F-APPR-04 | Forkast (pre-export) | Discard a GENERERT/GODKJENT run. | POST `/kjoringer/{id}/forkast` | FORVALTER | docs/04 P3 |
| F-APPR-05 | One active run per period | Partial unique index; re-run requires forkasting the previous. | Flyway `V4` + `FakturakjoringService` | — | docs/03 §3 |
| F-APPR-07 | Four-eyes approval (sidemannskontroll) | The user who generated a run cannot approve it; the run page says so and disables Godkjenn. On by default (`FORSYSTEM_SIDEMANNSKONTROLL`), off only in the single-user `local` profile. | `FakturakjoringService.godkjenn`, `GodkjenningKonfig` | GODKJENNER | Økonomi 2026-10-13, BF1 T13 |
| F-APPR-06 | Exported run immutable | An EKSPORTERT run cannot be forkastet. | `FakturakjoringService.forkast` | — | docs/04 P3 |
| F-APPR-07 | Nullstill periode (test only) | Permanently delete a month's runs (also exported), invoices, findings, export files and usage imports so it can be run again. Only when `forsystem.testverktoy.enabled` (local, tt02); absent in prod. | POST `/testverktoy/nullstill-periode`, `NullstillingService` | FORVALTER | B-15 |

## Export — LG04, PDF, CSV, XLSX

| ID | Feature | Description | Where | Role | Ref |
|---|---|---|---|---|---|
| F-EXP-01 | Export from GODKJENT only | Export allowed only from GODKJENT; sets EKSPORTERT. | POST `/kjoringer/{id}/eksporter` · `EksportService` | GODKJENNER | docs/04 P4 |
| F-EXP-02 | LG04 fixed-width writer | 4324-char lines, fields at fixed byte offsets; byte-identical to FEL's Altinn sample. | `export.lg04.Lg04Skriver` | — | docs/05 golden |
| F-EXP-03 | LG04 Windows-1252, no iconv | Written directly as Windows-1252. | `Lg04Eksport` | — | docs/02 |
| F-EXP-04 | LG04 assembly (one order per invoice) | One header line per invoice, then one line pair per product numbered 1, 2, 3…; split by fakturareferanse/bestillingsnummer if they differ within an invoice (warned as DELT_REFERANSE). VALUE_1 = 100 (one unit) without quantity (B-26). | `EksportService.byggOrdrer` | — | OQ-1 |
| F-EXP-05 | Øre conversion in export only | ×100, round half-up, only here. | `EksportService` | — | docs/02 |
| F-EXP-06 | Kontering from product | account/dims/article from produkt (not hardcoded). | `EksportService` | — | docs/04 P4 |
| F-EXP-07 | Invoice texts per run | Header (`long_info1`), footer (`long_info2`) and «Vår referanse» (`responsible`/`responsible2`) stored on the run with Økonomi's defaults; editable while GENERERT, locked from approval on, each change logged (`ENDRET`). Limits 120/120/25 enforced; printed-invoice limit 90/65 is a warning only. | `Fakturatekster`, `FakturakjoringService.endreTekster`, POST `/kjoringer/{id}/tekster` | FORVALTER (edit), LESER (view) | specs/009, OQ-23 |
| F-EXP-08 | PDF detail per invoice | XHTML→PDF, zipped, named `<kundenummer>-<faktura_uuid>.pdf`. | `PdfEksport` | GODKJENNER | docs/04 P4 |
| F-EXP-09 | CSV export of lines | Run's lines as CSV, same columns as F-EXP-15. | `RegnearkEksport.csv`, `FakturagrunnlagRegneark` | GODKJENNER | docs/04 P4 |
| F-EXP-10 | XLSX export of lines | Run's lines as XLSX; numbers are numeric cells. | `RegnearkEksport.xlsx`, `FakturagrunnlagRegneark` | GODKJENNER | docs/04 P4 |
| F-EXP-11 | FileArchive port + local adapter | Artifacts archived behind a port; local filesystem adapter with SHA-256. | `archive.FileArchive` / `LocalFileArchive` | — | docs/02 |
| F-EXP-12 | eksportfil records | Each artifact recorded (type, filnavn, blob_url, sha256). | `EksportfilRepository` | — | docs/03 V4 |
| F-EXP-14 | LG04 read-back reconciliation | At export the LG04 is read back by an independent reader and compared with the run (orders, øre sum) before anything is archived. Mismatch: export stopped, nothing written, run stays GODKJENT, `EKSPORT_STOPPET` logged, explanation on the run page. Match: stored as `lg04_avstemming` and shown; runs exported earlier are reconciled from the archive; a read-only re-check re-hashes the archived file. | `Lg04Leser`, `EksportService.eksporter`, GET `/kjoringer/{id}/lg04-kontroll` | GODKJENNER (export), LESER (view) | specs/002 US1, BF1 T15 |
| F-EXP-16 | Export-file download logging | Every download of an archived export file is logged (`LASTET_NED`, type, file name); a file id from another run is refused. | `EksportService.lastNedEksportfil` | LESER | specs/003, BF1 T09/T14 |
| F-EXP-15 | Spreadsheet before approval | Fakturagrunnlag as XLSX/CSV for GENERERT/GODKJENT/EKSPORTERT runs; status in file name; no export file recorded; `LASTET_NED` logged. | GET `/kjoringer/{id}/fakturagrunnlag.{xlsx,csv}` | LESER | specs/002 US3, BF1 T01 |
| F-EXP-13 | Download export files | Download LG04/PDF/CSV/XLSX from the run page. | GET `/kjoringer/{id}/eksportfil/{filId}` | LESER | docs/04 P4 |

## Cross-cutting — audit, security, period, architecture

| ID | Feature | Description | Where | Role | Ref |
|---|---|---|---|---|---|
| F-AUD-01 | Audit log (hendelseslogg) | Every state change recorded (who/what/when/details as jsonb); also stopped exports (`EKSPORT_STOPPET`) and spreadsheet downloads (`LASTET_NED`). | `common.AuditService`, GET `/hendelseslogg` | LESER | docs/02 |
| F-AUD-02 | Complete log: paging, filters, download | The audit page shows the whole log, 50 rows a page, newest first, in Norwegian time with readable details; filters on date range (Oslo days, inclusive), user (contains), entity and action. The complete or filtered log downloads as XLSX/CSV (date-time cells, autofilter, frozen header; `periode` lifted from the details; raw JSON kept), and the download is logged (`LASTET_NED`, `HENDELSESLOGG`). | `common.HendelsesloggSok`, `common.Detaljtekst`, `export.HendelsesloggEksport`, GET `/hendelseslogg`, GET `/hendelseslogg.{xlsx,csv}` | LESER | specs/014 |
| F-SEC-01 | Roles LESER/FORVALTER/GODKJENNER | Authorization: writes require FORVALTER, approve/export require GODKJENNER, reads LESER. | `web.security.SecurityConfig` | — | docs/02 |
| F-SEC-02 | OIDC login (prod) | OIDC against any issuer (Entra ID); wired when an issuer is configured. Users are recorded by `preferred_username`, else `email`, `upn`, then `sub` — a missing claim never fails the login (specs/010). | `SecurityConfig`, `EntraBrukernavnUserService` | — | docs/02 |
| F-SEC-03 | Stubbed login (local) | Fixed dev user with all roles for offline use. | `StubAuthenticationFilter` (profile `local`) | — | docs/04 P0 |
| F-SEC-04 | CSRF protection | CSRF enforced on forms; multipart handled via query-string token. A stale token (logged out or redeployed while the form was open) shows «Siden er utløpt» with a reload link; a missing role shows «Ingen tilgang». | `SecurityConfig`, `TilgangNektetHandler` | — | docs/04 P2 |
| F-SEC-05 | Session warning | The session ends after 30 minutes without a request (`FORSYSTEM_OKT_TIDSAVBRUDD`). Every page counts down from the last request (shared across tabs) and warns 5 minutes before the end with «Fortsett å jobbe»; at the end it says «Du er logget ut», and a failed htmx request says «Fikk ikke kontakt med forsystem» instead of leaving the page frozen. | `Okt`, `layout.html`, `forsystem.js` | — | Kickoff row 33 |
| F-CORE-01 | Periode value type | Billing period is always an explicit first-of-month parameter, never derived from the clock. | `common.Periode` | — | docs/02 |
| F-ARCH-01 | Modulith layout | registry / usage / billing / export / archive / web / common with a defined dependency direction. | package layout | — | docs/02 |
| F-ARCH-02 | Runs fully offline | `docker compose up` = app + PostgreSQL + local archive + stubbed login, no Azure. | `docker-compose.yaml` | — | docs/02 |
| F-ARCH-03 | Config via environment | 12-factor; no value requires Azure. Profiles local/test/prod/demo. | `application*.yaml` | — | docs/02 |
| F-UI-01 | One number format | Every amount `1 234 567,89`, count `1 234 567`, unit price with all decimals; every amount labelled eksl. mva. | `Tallformat` (`@tall`) | LESER | specs/010 |
| F-UI-02 | Start page dashboard | Greeting, status sentence and one next-step button for the dashboard period (oldest unfinished ordinary run, else the newest period with data — never the clock), progress strip, key numbers, per-product bars, «Trenger oppmerksomhet», recent activity, learning card. Read-only. | GET `/` · `ForsideService` | LESER | specs/015 |

## Non-functional & tooling

| ID | Feature | Description | Where | Role | Ref |
|---|---|---|---|---|---|
| F-NFR-01 | Flyway schema migrations | V1–V11 versioned in git; applied on start. | `db/migration` | — | docs/03 |
| F-NFR-02 | Testcontainers tests | 152 tests (103 integration on real PostgreSQL 16, no H2; 49 unit). | `src/test` | — | docs/05 |
| F-NFR-03 | LG04 golden-file tests | Byte-identical whole file against FEL's sample, 4324 invariant, Windows-1252, field offsets. | `Lg04SkriverTest` | — | docs/05 |
| F-NFR-04 | End-to-end scenario test | import→generate→approve→export verified. | `E2eScenarioIT` | — | docs/04 P5 |
| F-NFR-05 | Load sanity | 5000 customers × 6 products generate in < 1 min (~16 s measured). | `LoadIT` (`-Dload=true`) | — | docs/04 P5 |
| F-NFR-06 | CI: build/test/image | GitHub Actions: mvn verify + image publish (configurable registry). | `.github/workflows/ci.yml` | — | docs/04 P0 |
| F-NFR-07 | Actuator health | Liveness/readiness/health endpoints. | `/actuator/health` | — | docs/04 P0 |
| F-NFR-08 | Structured JSON logging | ECS JSON logs. | `application.yaml` | — | docs/02 |
| F-DEMO-01 | Demo dataset | `demo` profile seeds fake data covering every special case + imported usage. | `demo.Demodata` | — | docs/04 P5 |
| F-DEMO-02 | Ops runbook | Monthly procedure, re-run, DFØ-error handling, demo walkthrough. | `docs/runbook.md` | — | docs/04 P5 |
| F-DEMO-03 | User guide | Step-by-step onboarding for end users. Now lives in the learning center (F-HJELP-*); `docs/brukerveiledning.md` is only a pointer. | `/hjelp` | — | specs/016 |

---

## Læringssenter — help and onboarding

| ID | Feature | Description | Where | Role | Ref |
|---|---|---|---|---|---|
| F-HJELP-01 | Hjelp link | A **Hjelp** link at the right end of the top bar on every page, outside the main menu; marked current inside the learning center. | `layout.html` | LESER | specs/016 FR-001 |
| F-HJELP-02 | Start page | Four entry cards (*Ny her? Start her*, *Månedsrutinen steg for steg*, *Noe gikk galt*, *Oppslag*) and a *Jeg vil …* list. | GET `/hjelp` · `HjelpController` | LESER | specs/016 FR-002 |
| F-HJELP-03 | Articles | Three-column article page: section menu, article with breadcrumbs, and *På denne siden* / *Gå til i appen* / *Relatert*. Menu folds into *Innhold* on narrow screens; prints as the article only. | GET `/hjelp/{seksjon}/{side}` | LESER | specs/016 FR-003–FR-009 |
| F-HJELP-04 | Content as Markdown | Articles are Markdown with YAML front matter under `src/main/resources/hjelp/`, rendered with commonmark at startup. Raw HTML is escaped; alerts, tables, button names (`[Label](knapp:)`) and live blocks are supported. | `Hjelpebibliotek`, `HjelpRenderer` | — | specs/016 R1, R5 |
| F-HJELP-05 | Månedsrutinen as a path | Six numbered steps with «Steg n av N», a progress strip and Forrige/Neste. | `meny.yml` (`sti: true`) | LESER | specs/016 FR-010 |
| F-HJELP-06 | Lifecycle state rows | Run and price-version lifecycles as script-free state rows. | blocks `livslop-kjoring`, `livslop-prisversjon` | LESER | specs/016 FR-011 |
| F-HJELP-07 | Kontrollfunn reference | Every `Kontrollkode` with severity and definition from the enum plus a hand-written *Slik løser du det* from `kontrollfunn.yml`; linked from the Kontroller tab. | `/hjelp/oppslag/kontrollfunn` | LESER | specs/016 FR-012/013 |
| F-HJELP-08 | Drift checks | Startup fails, and so does every integration test, when an article is missing from the menu, a link between articles or an anchor is broken, an external link is used, a block is unknown, or a control code has no solution text. `HjelpLenkerIT` checks that every link into the app matches a real GET route. | `HjelpebibliotekTest`, `HjelpLenkerIT` | — | specs/016 FR-014–017 |
| F-HJELP-09 | Friendly 404 | An unknown address shows «Fant ikke siden» with links to Forside and Læringssenter. | `error.html` | — | specs/016 |
| F-HJELP-10 | Help in context | *Hjelp til denne siden* on each main page links to its article; a test checks every such id exists. | `layout :: hjelp(id)` | LESER | specs/016 FR-021 |
| F-HJELP-11 | Search | In-memory search over titles, summaries and text (title hits first, at most 20). | GET `/hjelp/sok?q=` · `Hjelpesok` | LESER | specs/016 FR-022 |

---

## Not built / deferred

Explicit gaps, so the mapping shows them clearly. These are intentional per docs/04 «Explicitly NOT in
MVP» and docs/06.

| ID | Item | Why | Ref |
|---|---|---|---|
| N-01 | Azure deployment (Container Apps/AKS, managed identity, Entra ID, Key Vault) | No environment available yet; seams are ready. | docs/06, runbook |
| N-02 | AzureBlobArchive adapter | Deliberately not shipped to avoid an untested Azure SDK dependency; `FileArchive` port is ready. | docs/02, docs/06 |
| N-03 | Direct CRM / Dynamics 365 import | Not planned: CRM reaches forsystem through the DWH (F-KUN-02). Customer data the DWH does not deliver is unsupported. | OQ-5, OQ-28, docs/06 §2 |
| N-04 | Datavarehus direct read | Contract undefined; CSV is source + fallback. | OQ-4, docs/06 §1 |
| N-05 | Automated delivery to DFØ + receipt ingestion | Manual download/send in MVP. | OQ-8, docs/06 §3 |
| N-06 | Scheduling (cron generation) | Manual «Generer» in MVP; generation is a service method with an explicit period. | docs/06 §4 |
| N-07 | Avregning (corrections/crediting/retroactive prices) | Partly built: settlement of real transaction price per year on the Avregning tab (specs/020, OQ-30). Crediting and retroactive prices remain undefined. | OQ-6, docs/06 §5 |
| N-09 | Hosted PDF detail views for tjenesteeiere | PDFs are downloaded/distributed manually in MVP. | OQ-9, docs/06 §8 |
| N-10 | Onboarding old services (dp, e-signering, Altinn current, BOD) | Out of scope; period type isolated for future extension. | docs/06 §6 |
| N-11 | UX pass with real approvers | Needs the actual people. | docs/04 P5 |

## Open questions affecting scope

Facts not yet decided; the design stays safe while they are open (never invent answers — docs/07).

| OQ | Question | Affects features |
|---|---|---|
| OQ-1 | Does LG04 support multiple amount lines per order? (Answered: yes, FEL format adopted) | F-EXP-04 |
| OQ-2 | Kontering (konto, dims, artikkel_id) per product | F-REG-PROD-05, F-CTRL-05, F-EXP-06 |
| OQ-3 | SMS cost source & format | F-USG-03, F-USG-15 |
| OQ-4 | Datavarehus contract | F-USG-02, N-04 |
| OQ-5 | CRM interface (answered: the DWH) | F-KUN-01..03, N-03 |
| OQ-6 | Avregning mechanism | N-07 |
| OQ-7 | Rules for deviating invoice recipient | F-GEN-03 (fakturamottaker = orgnr) |
| OQ-8 | DFØ delivery channel + receipts; LG04 line separator | F-EXP-*, N-05 |
| OQ-9 | PDF retention / hosting | F-EXP-08, N-09 |
| OQ-10 | orgnr ↔ kundenummer mapping | F-GEN-03, F-CTRL-02, F-CTRL-17 |
| OQ-15 | Mandatory customer fields (fakturareferanse as warning for now) | F-CTRL-14 |
| OQ-24 | Fakturareferanse: run list vs a list of all customers ((a) moot since specs/018) | F-CTRL-14 |
| OQ-28 | Customer data the DWH does not deliver (product references, several kundenummer, deviating recipient) | F-GEN-03, F-KUN-02 |
