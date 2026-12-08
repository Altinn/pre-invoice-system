# Feature Specification: Corrections per customer — grouped deviations, reference changes, repeated corrections, credit and re-invoice

**Feature Branch**: `019-korrigering-per-kunde`

**Created**: 2026-11-24

**Status**: Stories 1–6 implemented (OQ-29 answered 2026-11-26); exporting a correction stays gated on how a credit
note is written in LG04 (OQ-6)

**Input**: Ticket from Økonomi about corrections (summarised in English; the ticket is the authority):

1. Import handling depends on where the period is in the invoicing process: before export, new data
   replaces what was loaded; after export, it is layered on top.
2. A list of deviations against the previous run, grouped by **customer**: customer name and U4
   kundenummer, with a «+» to expand the products under each customer.
3. Change categories: **Fjernet**, **Lagt til**, **Endret fakturareferanse**, **Endret
   bestillingsnummer**. A reference change has a transaction difference of 0 but must still show up.
4. Tick the customers to credit and re-invoice with the new information. Preferably a **full credit
   of the previous invoice plus a new invoice** with the corrected information («to kjøringer per
   endring»). Økonomi is unsure whether this is possible.
5. A field where the user can **manually enter the invoice number being credited** (its own field in
   LG04).
6. Several corrections can be run on the same dataset later, picking transactions that were not
   ticked or run before.

## Context

specs/007 built versioned correction runs: after a run is EKSPORTERT, a new complete DWH snapshot
becomes a *candidate*, is compared with the effective invoiced basis, and the user ticks changes to
generate V2, V3… containing **signed deltas only**. specs/018 made the DWH (CRM) the only customer
source; each import, and since PR #58 each candidate, stores its customer values per organisation
(name, kundenummer, fakturareferanse, bestillingsnummer).

Against the ticket, main has:

| Ticket item | State on main |
|---|---|
| 1. Replace before export, layer after | **Done.** Before export, re-import replaces (old import AVVIST); a GENERERT/GODKJENT run blocks import until discarded; after EKSPORTERT a re-fetch becomes a candidate. Not changed by this feature. |
| 2. Grouped by customer, name + U4 kundenummer, «+» | **Missing.** The list is flat, one row per (orgnr, produkt, type), orgnr only. |
| 3. Fjernet / Lagt til / Endret fakturareferanse / Endret bestillingsnummer | **Partial.** TILAGT/ENDRET/FJERNET on quantity/amount. A change with difference 0 counts as unchanged and is hidden; customer values are not compared. |
| 4. Tick customers; full credit + new invoice | **Missing by design.** Selection is per product row; V2 holds only deltas; a reference change cannot be a delta. |
| 5. Manual credited invoice number | **Missing.** |
| 6. Repeated corrections, unticked transactions later | **Partial.** Unticked changes reappear after the previous correction is exported, but only after a re-fetch/upload; no «compare again»; dismissal with a reason (specs/007 FR-018) has a column but no service or UI. |

Correction export is disabled in every environment (`forsystem.korrigering.eksport-enabled=false`,
OQ-6). No correction has reached Unit4, so the correction *mechanism* can still change without
migrating history.

This feature specifies what can be built now (stories 1–4) and the seams for what Økonomi + VIS
must decide first (stories 5–6). It never invents how Unit4 represents a credit, which LG04 field
holds the credited invoice number, or its format.

## Clarifications

### Session 2026-11-24 (from the ticket and existing decisions; business questions go to OQ-29)

- Q: What is a «customer» in the grouped list? → A: An organisation (orgnr). Since specs/018 an
  invoice is one orgnr with the DWH's one kundenummer, so customer = orgnr = one invoice per run.
- Q: Is the unit of selection the customer or the product row? → A: The customer, as the ticket
  says («krysse av for kundene»), and because a full credit + re-invoice can only be done per
  invoice. The «+» shows the products for review; they are not ticked one by one. Whether Økonomi
  ever needs partial selection within a customer is asked in OQ-29 (g).
- Q: Does the ticket's list of categories drop «changed quantity/amount»? → A: No category is
  dropped. The ticket names the categories the user must be able to see; a changed quantity or
  amount stays visible as **Endret** («Endret antall/beløp»). Confirmed or corrected under OQ-29 (f).
- Q: Must several corrections run in parallel? → A: No. The ticket asks for «several corrections
  on the same dataset later»; one correction in progress per period (specs/007 FR-012) stays.
- Q: Does versioning start at export or when a run is generated? → A: Unchanged for now: at export
  (ticket item 1 and the current code). Asked again in OQ-29 (d) because «avvik mot forrige
  kjøring» could also mean a generated, not yet exported run.

### Session 2026-11-26 (Økonomi's answers to OQ-29)

- Q (a): Credit + new invoice or delta? → A: If one must be chosen, full credit of the previous invoice and a new
  invoice; preferably a choice per correction run. Built: the method is chosen per run, credit preselected.
- Q (b): Same LG04 file or two? → A: Same file is fine, sent at the same time. Built: credit notes and new invoices
  in one run. Follow-up 2026-12-01: to be checked with Regnskap (Økonomi follows up); correction export stays
  disabled meanwhile.
- Q (c): Credited invoice number → A: Not mandatory, but wanted. One credit note could in principle settle several
  invoices, but forsystem does not support that: exactly one invoice number in the field. Built: one number per
  credit note, at most 100 characters; missing gives a warning (MANGLER_KREDITERT_FAKTURANUMMER), not a block.
- Q (d): Versioning start → A: At export, as today. A run that is not exported is discarded and the import replaced.
- Q (e): Reference-only change → A: Credit and new invoice if the customer requires it; Unit4 cannot be corrected
  directly. Built: such customers can be ticked with credit and new invoice; they are not corrected unless ticked.
- Q (f): Categories → A: «Endret» is wanted when quantity or amount changed, with a description saying so. A changed
  kundenummer or name is rather a combination of «Fjernet» and «Lagt til». Built: the description is shown; credit
  and new invoice credits the old kundenummer and invoices the new one, which is that combination. The category
  «Endret kundenummer» stays so the reason is visible. A name alone is not in the LG04 file and is not corrected.
- Q (g): Whole customer or products → A: The whole customer is enough with credit and new invoice (to be
  double-checked within Økonomi). Unchanged.
- Q (h): Customer invoiced more than once → A: Preferably one credit note per invoice, since only one invoice number
  goes in the field (to be confirmed by VIS); it must at least be possible to credit more than the latest invoice.
  Built: one credit note per invoice not yet credited.
  Follow-up 2026-12-01: when every correction credits, earlier invoices are already credited and zeroed, so only
  the latest is credited; `text1` is believed to hold one number. Both match what is built.
- Q (i): Price → A: Confirmed: the root run's prices.

## User Scenarios & Testing *(mandatory)*

### User Story 1 — See deviations per customer (Priority: P1)

A FORVALTER has fetched January again after V1 was exported. The comparison page lists one row per
**customer** that has at least one deviation: customer name, U4 kundenummer, orgnr, the categories
that apply (for example «Endret · Endret fakturareferanse»), the number of changed products and the
net amount difference. A «+» on each row expands the customer's changed products with old value,
new value and difference, as the flat list does today. Customers without deviations are counted
but hidden.

**Why this priority**: Økonomi works per customer: a customer is an invoice and a Unit4 kundenummer.
A flat product list makes them assemble that view by hand.

**Independent Test**: Exported V1 with three customers; a candidate where customer A has two changed
products, customer B one removed product and customer C nothing changed. The page shows two customer
rows (A with 2 products, B with 1), name and kundenummer from the candidate, C counted as unchanged;
expanding A shows its two product rows with correct old/new/difference.

**Acceptance Scenarios**:

1. **Given** a comparison with changes for several products of one customer, **When** the page
   opens, **Then** they appear under one customer row, collapsed, with name, U4 kundenummer, orgnr,
   categories, number of products and net difference in kroner.
2. **Given** a collapsed customer row, **When** the user activates «+», **Then** the products are
   shown with change category, type, old value, new value and difference; activating it again
   collapses them. It works with keyboard and screen reader (the control states expanded/collapsed).
3. **Given** a customer that exists only in the invoiced basis (all products removed), **Then** its
   name and kundenummer are those it was invoiced with, and the row is marked **Fjernet**.
4. **Given** a customer that exists only in the candidate, **Then** its row is marked **Lagt til**
   and shows the candidate's name and kundenummer.
5. **Given** filters for orgnr/name, kundenummer, product, category and sign, **Then** they filter
   customers (a customer matches if any of its products or customer-level changes match) and the
   page says how many customers are shown of how many.
6. **Given** more customers than fit on one page, **Then** paging is by customer, never splitting a
   customer's products across pages.

---

### User Story 2 — Reference changes show up even with difference 0 (Priority: P1)

CRM changed customer B's fakturareferanse after January was invoiced; the usage is the same. On the
comparison, B appears with category **Endret fakturareferanse**, the old and new reference side by
side, and a transaction difference of 0. The same holds for **Endret bestillingsnummer**.

**Why this priority**: The ticket says it explicitly. Today such a customer is invisible, so a
wrong reference on a sent invoice cannot be found from forsystem.

**Independent Test**: V1 invoiced customer B with reference «Ola Nordmann» and bestillingsnummer
«PO-1»; the candidate has identical usage, reference «Kari Nordmann» and bestillingsnummer «PO-2».
The comparison shows B with both categories, old → new for each, difference 0, and B is counted as
a deviation, not as unchanged.

**Acceptance Scenarios**:

1. **Given** identical usage and a changed fakturareferanse, **Then** the customer is listed with
   **Endret fakturareferanse**, «før» and «nå» values, and difference 0.
2. **Given** a changed bestillingsnummer, **Then** likewise with **Endret bestillingsnummer**.
3. **Given** both a reference change and a quantity change, **Then** the customer shows both
   categories once, and the product rows show the quantity change.
4. **Given** values that differ only in leading/trailing whitespace, or empty vs missing, **Then**
   it is not a change. Any other difference (including letter case) is a change, because it is
   printed on the invoice.
5. **Given** the old value is what the customer was **invoiced** with (the effective invoiced basis),
   **Then** a reference that changed in CRM and back again before the re-fetch is not a change.
6. **Given** a changed U4 kundenummer or name for the same orgnr, **Then** the customer is listed
   with **Endret kundenummer** or **Endret navn** so the change is never hidden; how it is to be
   invoiced is OQ-29 (f).
7. **Given** an identical candidate (usage and customer values), **Then** the page says nothing
   changed, as today.

---

### User Story 3 — Tick customers and generate the correction (Priority: P1)

The FORVALTER ticks customers (not product rows), sees the selected count and net difference,
writes the reason and generates the next version. Nothing is ticked by default; «Velg alle» ticks
every customer on the comparison. Until OQ-6/OQ-29 choose the mechanism, the correction is
generated as today (**delta**): each ticked customer contributes all its pending product changes.

**Why this priority**: The ticket's selection unit is the customer. It also prepares the full
credit + re-invoice (story 5), which can only work per invoice.

**Independent Test**: Tick customer A (two changed products) and leave B. Generate V2. V2 holds
exactly A's two product deltas; B's changes remain pending on the next comparison.

**Acceptance Scenarios**:

1. **Given** no customer ticked, **Then** no correction can be generated.
2. **Given** customer A ticked, **When** V2 is generated, **Then** V2 contains every pending product
   change of A and nothing from unticked customers; V2's selection records the customer and its
   product changes.
3. **Given** a ticked customer with a changed fakturareferanse, bestillingsnummer or kundenummer,
   **Then** delta generation is refused with «Endret fakturareferanse, bestillingsnummer eller
   kundenummer kan ikke korrigeres med differanser før avregningsmåten er avklart med Økonomi
   (OQ-6). Fjern krysset for …», naming the customers; the user can untick them or dismiss them
   (story 4). A changed **name** does not refuse: the name is not in the LG04 file. A customer whose
   only deviation is a name change has nothing to correct and is refused with «Disse kundene har
   ingen endring i bruk som kan korrigeres».
4. **Given** a ticked customer with both a reference change and product changes, **Then** delta
   generation is likewise refused for that customer, because the delta invoice would carry the new
   reference while the invoice it corrects carried the old one.
5. **Given** the existing rules (reason required, stale baseline rejected, one correction in progress,
   all deltas rounding to 0 refused), **Then** they still apply.

---

### User Story 4 — Correct later: compare again and dismiss (Priority: P2)

After V2 is exported, the FORVALTER opens Bruksdata for January and presses **«Sammenlign på
nytt»**. Forsystem compares the latest candidate with the new effective invoiced basis (V1 + V2)
without a new fetch or upload. Customers left unticked in V2 are still listed; those corrected in V2
are not. A customer the FORVALTER decides not to correct can be **dismissed** with a reason; it
disappears from the selectable list, is shown under «Avvist» with who, when and why, and can be
restored while the comparison is open.

**Why this priority**: Ticket item 6. Today the user must re-fetch or re-upload, and the only way to
stop seeing a deviation is to correct it.

**Independent Test**: Candidate with customers A, B, C changed. Generate and export V2 with A. Press
«Sammenlign på nytt»: B and C are listed, A is not. Dismiss C with a reason; generate and export V3
with B; compare again: nothing pending, C listed under «Avvist».

**Acceptance Scenarios**:

1. **Given** an exported correction and a retained candidate, **When** the user presses «Sammenlign
   på nytt», **Then** a new comparison against the current effective basis is created, the old one is
   marked ERSTATTET, and no data is fetched or uploaded.
2. **Given** the latest correction run was discarded, **Then** «Sammenlign på nytt» is offered too,
   and the customers of the discarded run are pending again.
3. **Given** a correction is GENERERT or GODKJENT, **Then** «Sammenlign på nytt» is not offered and
   the page says which version is in progress.
4. **Given** the current comparison's baseline is already current, **Then** pressing it again returns
   the same comparison (idempotent), as for a re-submitted payload today.
5. **Given** a customer is dismissed, **Then** a reason is required, the dismissal is audit-logged
   with user, time, reason and the customer's changes, and the customer cannot be ticked.
6. **Given** a dismissed customer and «Sammenlign på nytt» on the **same** candidate, **Then** the
   customer stays dismissed if its changes are identical (same old and new values); if they differ,
   it is pending again.
7. **Given** a **new** candidate (new fetch/upload), **Then** earlier dismissals do not carry over;
   every deviation is pending.
8. **Given** a dismissed customer on an open comparison, **When** the user restores it, **Then** it
   is pending again and the restore is audit-logged.

---

### User Story 5 — Full credit and new invoice per ticked customer (Priority: P2, built; export gated on OQ-6)

Once Økonomi + VIS confirm the mechanism, the FORVALTER can choose **«Krediter og fakturer på
nytt»** for a correction. For each ticked customer, forsystem produces a **credit invoice** that
reverses the customer's previously invoiced lines for the period in full, and a **new invoice** with
the candidate's complete usage and current customer values (references included). This is the only
way a reference-only change can be corrected.

**Why this priority**: Økonomi's preferred outcome, but they are unsure Unit4 supports it, and the
representation of a credit in LG04 is unknown (OQ-6). Building it before the answer would be
inventing accounting behaviour.

**Independent Test** (once enabled): V1 invoiced customer B 100 units at 2.00 with reference
«Ola». Candidate: 100 units, reference «Kari». Credit and re-invoice B: the correction holds a credit
invoice for B of −200.00 carrying V1's reference «Ola» and the credited invoice number, and a new
invoice of +200.00 carrying «Kari»; net 0; both trace to V1's lines and the candidate.

**Acceptance Scenarios** (the mechanism details are confirmed under OQ-6/OQ-29 before building):

1. **Given** the mechanism is not confirmed, **Then** the choice «Krediter og fakturer på nytt» is not
   offered, and the delta mode of story 3 is the only one.
2. **Given** it is confirmed and chosen, **Then** for every ticked customer the credit reverses
   exactly what the effective invoiced basis says was invoiced to that customer for the period
   (lines, quantities, amounts, kundenummer and references as invoiced), and the new invoice is
   built from the candidate as an ordinary invoice would be, priced at the root run's price version.
3. **Given** a credit and its new invoice, **Then** each links to the other and to the invoice(s) it
   credits, and the credit's net plus the new invoice's net equals the customer's selected delta.
4. **Given** OQ-29 (b) answers «two runs» (separate files or batches), **Then** the credit and the new
   invoice are delivered as the confirmed answer says; until then the domain keeps them as two linked
   invoices in one correction run.

---

### User Story 6 — Enter the invoice number being credited (Priority: P2, built; LG04 placement gated on OQ-6)

On each credit invoice, the FORVALTER enters, by hand, the Unit4 invoice number being credited
(«Fakturanummer som krediteres»). Forsystem does not know Unit4's invoice numbers; it is copied from
Unit4. The value is stored on the credit invoice, shown on its detail page and in the spreadsheet,
and written to the LG04 field VIS confirms.

**Why this priority**: The ticket asks for it, and OQ-6 records that Økonomi will need it. The LG04
field is confirmed (2026-11-24): `text1`, a 100-character text field at 0-based offset 3544–3643.
Still unconfirmed: whether it goes on the header line only or on every line of the order, the
allowed format of the value, and whether it is mandatory.

**Acceptance Scenarios** (field, format and rules confirmed under OQ-6 before building):

1. **Given** a credit invoice in a GENERERT correction, **Then** the FORVALTER can enter or change
   the credited invoice number; each change is audit-logged.
2. **Given** a credit invoice without a credited invoice number, **Then** approval is blocked by a
   BLOKKERENDE control (code and text to be added with the learning-center article), if OQ-6
   confirms the field is mandatory.
3. **Given** a value that does not fit the confirmed LG04 field, **Then** it is refused when entered,
   never shortened in the file.
4. **Given** the field is not yet confirmed, **Then** nothing is written to any LG04 offset; the code
   carries `TODO(OQ-6)` and the existing correction export gate stays closed.

### Edge Cases

- A customer whose changes are all on products the run could not invoice (for example missing
  price): shown like any other; generation reports the usual blocking control.
- A customer present in both bases whose candidate rows carry conflicting customer values
  (MOTSTRIDENDE_KUNDEDATA): shown with the conflict; ticking it gives the existing blocking finding.
- A removed customer with no customer values in the candidate: name, kundenummer and references come
  from what it was invoiced with (as specs/007 FR-014 and PR #58 do today).
- Invoiced references differ between a customer's lines (the old registry's product-specific
  references, before specs/018): the old value shown is the set of invoiced values; any value that
  differs from the candidate's counts as a change.
- An old run (before specs/018) without invoiced customer snapshots for some lines: the reference
  comparison for that customer is shown as «ukjent tidligere verdi» and never as unchanged.
- A customer exceeding one page of products when expanded: all its products are shown when expanded.
- Dismissing a customer with a pending reference change and product changes dismisses all of them;
  partial dismissal within a customer is not offered (same unit as selection).
- Version numbering, idempotency, superseding and stale-baseline rules are unchanged from specs/007.
- Credit and new invoice for a customer invoiced in V1 and in a delta correction V2: two credit notes (one per
  invoice) and one new invoice. A later credit run credits only the invoices not yet credited by an exported
  credit note, so the customer's live invoices always sum to what it is invoiced for.
- A customer removed from the candidate: credit notes only, no new invoice.
- An invoice from before specs/018 whose lines carry different references is split into several Unit4 invoices
  (DELT_REFERANSE); its credit note mirrors it and is split the same way, but has one credited-number field.

## Requirements *(mandatory)*

### Functional Requirements

**Customer-level comparison (stories 1–2)**

- **FR-001**: The comparison MUST group changes by customer (orgnr) and show per customer: name,
  U4 kundenummer, orgnr, categories, number of changed products and net amount difference in kroner.
- **FR-002**: Name and kundenummer shown MUST come from the candidate's customer values; for a
  customer absent from the candidate, from the values it was last invoiced with.
- **FR-003**: Each customer row MUST have an expand/collapse control («+»/«−») revealing its product
  changes with category, type, old value, new value and difference; the control MUST be keyboard
  operable and expose its expanded state to assistive technology.
- **FR-004**: The comparison MUST compare, per customer, the invoiced fakturareferanse and
  bestillingsnummer (from the effective invoiced basis) with the candidate's values, after trimming
  whitespace and treating empty as missing. A difference MUST be recorded as **Endret
  fakturareferanse** or **Endret bestillingsnummer** with old and new value and a transaction
  difference of 0.
- **FR-005**: A changed U4 kundenummer or name for the same orgnr MUST be recorded and shown as
  **Endret kundenummer** / **Endret navn**; it MUST NOT be hidden.
- **FR-006**: Product-level categories stay **Lagt til**, **Endret** and **Fjernet** (specs/007).
  A customer-level **Lagt til**/**Fjernet** applies when every product of the customer is added or
  removed. A customer with any category MUST count as a deviation, never as unchanged.
- **FR-007**: The summary MUST show the number of customers with deviations, customers unchanged,
  and the counts per category.
- **FR-008**: Filters (orgnr/name, kundenummer, product, category, sign) and paging MUST work on
  customers; a page never splits one customer.

**Selection and delta generation (story 3)**

- **FR-009**: Selection MUST be per customer. Ticking a customer selects all its pending changes;
  per-product checkboxes are removed. A customer a delta cannot correct (FR-011, or only a name
  change) cannot be ticked and says why. «Velg alle» selects every customer of the comparison that
  can be ticked (all pages), and the selected count and net difference update live.
- **FR-010**: A correction's recorded selection MUST name the selected customers and every product
  change included, linked to the comparison. (Implemented as: the selected product changes, each
  linked to its customer deviation; a customer is never selected without its changes.)
- **FR-011**: In delta mode, generation MUST be refused, naming the customers, if any ticked customer
  has a changed fakturareferanse, bestillingsnummer or kundenummer. The message MUST name «Krediter og
  fakturer på nytt», which can correct them; the page links the learning-center article. A changed name alone does not refuse (it is not
  in the LG04 file), but a customer with nothing but a name change has nothing to correct.
- **FR-012**: All specs/007 generation rules (reason, stale baseline, one run in progress, zero-krone
  refusal, price version of the root run, version numbering, audit) MUST still hold.

**Compare again and dismissal (story 4)**

- **FR-013**: When the period's latest run is EKSPORTERT or FORKASTET (no run in progress) and a
  candidate is retained, the comparison page (reached from Bruksdata) MUST offer «Sammenlign på nytt», which
  compares the latest candidate with the current effective invoiced basis without fetch or upload.
- **FR-014**: «Sammenlign på nytt» MUST be idempotent per (candidate, baseline) and MUST supersede
  the open comparison as a new fetch does today.
- **FR-015**: A FORVALTER MUST be able to dismiss customers on an open comparison (one at a time on
  the page) with a required reason, and restore a dismissed customer while the comparison is open. Dismissal and
  restore MUST be audit-logged with user, time, reason and the affected changes.
- **FR-016**: When a comparison is recreated from the **same** candidate, a dismissal MUST carry over
  for a customer whose changes are identical (same keys and same old and new values) and MUST NOT
  carry over otherwise. A new candidate MUST start with no dismissals.
- **FR-017**: Dismissed customers MUST NOT be selectable and MUST be listed separately with who,
  when and why.

**Credit and new invoice (stories 5–6)**

- **FR-018**: A correction run MUST record its method, **DIFFERANSE** or **KREDIT_OG_NY**, chosen per run
  (OQ-29 a); the page preselects KREDIT_OG_NY. With KREDIT_OG_NY, each ticked customer gets one credit note per
  exported invoice of the month not yet credited (OQ-29 h), reversing it line by line with the values it was
  invoiced with, and one new invoice built from the candidate's usage and customer values at the root run's prices
  (OQ-29 i). Credit notes and new invoices are in the same run (OQ-29 b). KREDIT_OG_NY also takes customers whose
  only change is a fakturareferanse, bestillingsnummer or kundenummer (OQ-29 e). Exporting a correction stays
  closed until OQ-6 settles how a credit note is written in LG04 and a representative tt02 import has succeeded.
- **FR-019**: The data recorded by FR-004/FR-010 (invoiced customer values per customer and the
  links from each change to the invoiced lines) MUST be sufficient to build a full credit of what
  was invoiced to a customer without reading anything that can change later.
- **FR-020**: The credited invoice number is entered by hand on each credit note while the run is GENERERT, one
  number, at most 100 characters (LG04 `text1`, 0-based offset 3544, confirmed 2026-11-24); a longer value or one
  that cannot be written in Windows-1252 is refused, never shortened. It is wanted but not mandatory (OQ-29 c): a
  credit note without it has the warning MANGLER_KREDITERT_FAKTURANUMMER, which goes away when a number is entered.
  Each change is audit-logged. Which lines of the order carry it and its format are not confirmed, so nothing is
  written to `text1` yet (`TODO(OQ-6)`); the correction export gate MUST remain closed.

**Documentation**

- **FR-021**: The learning-center articles for corrections (`slik-gjor-du/lag-korrigeringskjoring`,
  `forsta-systemet/korrigering-og-avregning`) MUST be updated in the same pull request as each
  visible change (grouped list, categories, customer selection, «Sammenlign på nytt», dismissal,
  the delta refusal message).
- **FR-022**: `docs/07-open-questions.md` MUST carry the questions in OQ-29 and link OQ-6 to this
  spec.

### Key Entities

- **Customer deviation** (new): one customer (orgnr) on a comparison, with its invoiced and
  candidate customer values (name, kundenummer, fakturareferanse, bestillingsnummer), its
  customer-level categories, its product changes, its status (pending, selected into a run,
  dismissed) and, if dismissed, who/when/why.
- **Usage change** (specs/007): one product change; now belongs to a customer deviation.
- **Correction run** (specs/007): gains a method (DIFFERANSE or KREDIT_OG_NY) and records the selected
  customers' product changes.
- **Credit note** (story 5–6): an invoice in a correction that reverses one earlier invoice in full, linked to it
  (and each line to the line it reverses), carrying the manually entered credited invoice number.

## Success Criteria *(mandatory)*

- **SC-001**: For a comparison fixture with 300 customers and 2 000 product changes, the first page
  of customers renders in under 2 seconds and expanding a customer shows its products at once.
- **SC-002**: In every comparison fixture, 100 % of reference and bestillingsnummer changes are
  listed, including those with difference 0; no customer with any category is counted as unchanged.
- **SC-003**: A FORVALTER can go from the comparison to a generated correction for chosen customers
  in under 3 minutes, without exporting to a spreadsheet to group by customer.
- **SC-004**: After a correction is exported, the remaining deviations can be compared again in one
  action, with zero re-fetches or uploads, and no unticked customer is lost.
- **SC-005**: Every dismissal and restore is in the audit log with a reason; no dismissed customer
  can enter a correction run.
- **SC-006**: Ordinary runs and their LG04 output stay byte-identical; all existing tests pass.

## Assumptions

- Customer = orgnr, and one customer is one invoice per run (specs/018). If OQ-28 brings back several
  kundenummer per orgnr, grouping moves to (orgnr, kundenummer).
- The candidate's customer values are what CRM says now; the invoiced values are those on the
  exported invoice lines (fakturareferanse, bestillingsnummer, kundenummer snapshots).
- Item 1 of the ticket is already done and unchanged here; whether versioning should start before
  export is OQ-29 (d).
- One correction in progress per period remains; the ticket asks for corrections in sequence, not in
  parallel.
- Correction export stays behind the existing gate until OQ-6 settles the LG04 form of a credit note; stories
  1–6 are useful without it (review, dry-run, entering the credited invoice numbers).

## Open questions for Økonomi / VIS (recorded as OQ-29 in docs/07)

Answered 2026-11-26 (see Clarifications). Still open, for VIS/DFØ: how a credit note is written in LG04 (negative
amounts on an ordinary invoice, or another transaction or order type; FEL has not tried it, so DFØ answers from
a test import); the format of the `text1` value (the bare Unit4 number, or a prefix); ~~whether `text1` goes on
the order's header line or every line~~ — answered 2026-12-08 (FEL): header line (`line_no` 0) only; confirmation of (h) one credit note per invoice. For Økonomi: confirmation of
(g). The original questions:

- **(a) Mechanism**: full credit of the previous invoice + new invoice, or a delta invoice (only the
  difference, positive or negative)? One for all cases, or chosen per correction?
- **(b) «To kjøringer per endring»**: should the credit and the new invoice be in the same LG04 file,
  in two files, or in two separately approved runs? In which order must Unit4 receive them?
  **Answered 2026-12-03 (Økonomi, after a meeting with Regnskap): two LG04 files**, one with the credit
  notes and one with the new invoices (it was «same file» on 2026-11-26). The order is not stated.
  Built 2026-12-03: a KREDIT_OG_NY run is exported as `lg04-<periode>-v<n>-kreditnotaer.txt` and
  `…-nye-fakturaer.txt`, each read back and reconciled on its own (`lg04_avstemming.del`, V23), with order
  numbers running on from the first file into the second. Export of corrections stays behind
  `forsystem.korrigering.eksport-enabled` (off in prod) until VIS settles how a credit note is written
  (OQ-6); with it on (tt02, switched on 2026-12-08), a credit note is an ordinary order with negative amounts and
  the credited invoice number, as typed, in `text1` on its header line only.
- **(c) Credited invoice number**: ~~which LG04 field and its length~~ — answered 2026-11-24:
  `text1`, 100 characters, positions 3545–3644 counted from 1 (offset 3544 from 0), unused by FEL
  today. Still open: header line only or every line of the order, the allowed format, whether it
  is mandatory on every credit, and whether one credit can settle several invoices.
- **(d) Versioning start**: corrections start after **export** today (before export, a re-import
  replaces). Should a generated but not exported run also count as «forrige kjøring»?
- **(e) Reference-only change**: should it be invoiced as full credit + new invoice with the same
  amounts, corrected directly in Unit4, or not corrected at all?
- **(f) Categories**: the ticket lists Fjernet, Lagt til, Endret fakturareferanse, Endret
  bestillingsnummer. Is «Endret antall/beløp» wanted (assumed yes)? How should a changed kundenummer
  or name be handled?
- **(g) Granularity**: is the customer always the unit, or must individual products be corrected or
  dismissed?
- **(h) «Previous invoice»**: if a customer has been invoiced more than once for the period (V1 and a
  later correction), does the full credit reverse all of them, only the latest, or one credit per
  invoice, each with its own credited invoice number?
- **(i) Price**: the new invoice uses the root run's price version (as delta corrections do). Confirm.
