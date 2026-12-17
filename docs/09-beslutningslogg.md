# 09 — Beslutningslogg og korrespondanse

Kronologisk oversikt over alle avklaringer, beslutninger og e-poster i prosjektet, fra
analysen av dagens løsning til ferdig MVP. Skrevet på norsk fordi dette er
presentasjons- og forvaltningsdokumentasjon; de tekniske dokumentene (01–08) er på engelsk.

## Korrespondanse (kronologisk)

### 2026-07-07 — Analyse av dagens løsning (`../agresso`)

Dybdeanalyse av dagens faktureringsverktøy (FEL). Hovedfunn: løsningen fungerer, men
er operativt manuell (psql-import av CSV, manuell kjøring per profil, iconv-konvertering,
manuell sending); forretningslogikken ligger i SQL-funksjoner som ikke er versjonert;
faktureringsperioden avledes av klokka; kontering og ansvarlige er hardkodet. Mest verdifulle
artefakt: LG04-skriveren med golden-file-tester som låser formatet tegn for tegn.

### 2026-07-07 — Spørsmålsmail sendt (8 temaer)

Omfang, datavarehus, CRM, Unit4-kanal, priser/produkter, kontroller/godkjenning/
detaljvisning, avregning, dokumentasjon.

### 2026-07-07 — «Løsningsbeskrivelse for fakturering» mottatt (fra prosjektleder)

Definerer målbildet: kildedata → datavarehus (avgjør *hva* som er fakturerbart) →
**forsystem** (avgjør *hvordan* det faktureres: henter kunder fra CRM, bruksdata fra
varehuset, benytter prisliste, utfører kontroller, sender fakturagrunnlag til Unit4) →
Unit4 → tjenesteeier (faktura + detaljvisning). Prinsipper: én autoritativ kilde per
dataelement; alt sporbart tilbake til bruksdata, avtaler og priser. Midlertidig
produkttabell i forsystemet. Åpne avklaringer med eiere: CRM↔Unit4-kobling (VIS), CRM som
autoritativ kilde (Økonomi og Kunde), avregning (Økonomi og VIS).

Samtidig: tilgang til FinMod dataelement-arket. Viktigste innhold: obligatoriske
dataelementer med mastere; Ivars forretningsregler (avvikende fakturamottaker,
produktspesifikke fakturareferanser, flere/delte kundenumre med servicekode/tilleggstekst,
flere fakturalinjer per kunde); BRREG-validering av orgnr/navn er dagens praksis;
kundedata ligger i dag i Excel (3 ark + websak).

### 2026-07-07 — Svar fra prosjektlederen (omfang, CRM, priser, PDF)

- **Omfang**: kun Altinn-produktene i denne fasen — melding, formidling, varsling,
  autorisasjon og Studio inkl. applikasjonsinfrastruktur. Prisene er publisert.
- **CRM**: Dynamics 365. Uavklart om CRM rekker første fakturering — møte 10. august.
  Uansett må vedlikeholdsprosesser etableres; midlertidig løsning om CRM ikke rekker det.
- **Priser/produkter**: ingen autoritativ produktkatalog kommer tidsnok — produkter og
  priser registreres og vedlikeholdes direkte i forsystemet. Prisjustering én gang i året
  (statsbudsjettet); prisene for kommende år settes i april året før.
- **Detaljvisning**: fortsatt PDF, samme linje som resten av Digdir; FEL-kontakten gjør dette som
  del av FEL-arbeidet.

### 2026-07-08 — Svar fra prosjektlederen (tidslinje)

Den nye prismodellen gjelder **fra 1. januar 2027** — bruksvolum og Azure-kostnader inngår
fra denne datoen. 1.1.2027 = oppstart måling og datainnsamling; **begynnelsen av februar
2027 = første kjøring av forsystemet og første fakturering**, basert på faktisk bruk i
januar. Overføring til Unit4 følger dagens FEL-rutiner; FEL-kontakten svarer på tekniske detaljer.

### 2026-07-08 — Vår plan-mail (MVP) + infrastruktursak

MVP speiler dagens FEL-rutiner i skyen: registre i applikasjonen (i stedet for Excel),
bruksdata via filopplasting inntil DWH-kontrakt finnes, generering med kontroller og
manuelt godkjenningssteg, LG04 og PDF lastes ned og sendes manuelt. Kundedata-delen
flagget eksplisitt som *vår tolkning* av den midlertidige løsningen, til bekreftelse.
Infrastruktursak opprettet: [altinn-platform#3809](https://github.com/Altinn/altinn-platform/issues/3809)
(testmiljø september, produksjon november).

### 2026-07-08 — Svar fra DVH-kontakten (datavarehus, CRM)

- Datavarehuset er PostgreSQL-basert og heter **finopsdevsa** («BOD» i diagrammet er
  feil navn). Bygget/driftet av plattformteamet. Innhenting: Logic App → Blob → Azure
  Data Factory → PostgreSQL.
- Datagrunnlag som **materialiserte views** + Data API Builder-endepunkt
  (`…/api/mv_altinn_usage_monthly`). Sikkerhetslag uavklart (FEL↔plattform, pauset pga.
  ferie).
- **Komplett fakturerbart grunnlag den 6. i hver måned** (Azure-kostnader er endelige
  fem dager ut i påfølgende måned).
- Tilgang søkes via platform-bordet ([Altinn/projects/117](https://github.com/orgs/Altinn/projects/117)).
  Historikk varierer per produkt (Altinn 2→3-overgangen); suksesskriterium: fakturerbar
  historikk fra 1.1.2027.
- CRM bekreftet: digdir.crm4.dynamics.com; integrasjonsgrensesnitt ikke kartlagt.
  Referansetabellene som allerede vedlikeholdes i varehuset kan brukes som midlertidig
  kilde for fakturareferanser — eierskap for oppdatering er ubesluttet.

### 2026-07-08 — Svar fra FEL-kontakten (leveranse til Unit4)

LG04-fila sendes **per e-post til regnskap i VIS**. E-posten angir periode, antall
fakturaer og samlet beløp inkl. mva. Regnskap importerer i Unit4; importen gir en rapport
(antall, beløp, gyldighet av kundenumre). Er alt korrekt, sendes fakturaene som
**EHF-faktura**. (Reiste nytt spørsmål: mva-behandling, OQ-11. Fortsatt ubesvart: flere
beløpslinjer per ordre, OQ-1.)

### 2026-08-18 — Oppdatert løsningsbeskrivelse (fra prosjektleder)

Utvidet versjon med logisk løsningsarkitektur, komponentbeskrivelser, tabell over
autoritative kilder, midlertidige løsninger og en liste over gjenstående avklaringer med
ansvarlige. Bekrefter det vi har bygget på, og legger til flere konkrete fakta:

- **Autoritative kilder** som tabell: kunde/avtale = CRM, bruks- og kostnadsdata =
  datavarehus, **priser og produkter = forsystemet (produkter midlertidig)**,
  **kundenummer og artikkel-ID = Unit4**, faktura/bokføring = Unit4.
- **Kundenummerflyt**: nye kunder må først opprettes i Unit4 for å få kundenummer, som
  deretter registreres i CRM. Kundenummer skal ikke endres i CRM uten grunnlag i Unit4.
- **Artikkel-ID**: opprettes i Unit4 og *registreres* i forsystemet. Regnskap oppretter
  nødvendige artikkelnumre via DFØ **innen desember 2026**; foreløpig vurdering er **unikt
  artikkelnummer per Altinn-produkt** — som er nøyaktig `produkt.artikkel_id`. Endelig
  behov avklares av økonomi som del av konteringsarbeidet for FinMod (OQ-2).
- **Kundenummerkontroll**: forsystemet kontrollerer kundenummer før grunnlaget sendes
  videre; ved LG04-import markeres kundenummer som **mangler, er ukjent, feil eller
  deaktivert**. De tre siste krever Unit4s kundeliste — utenfor forsystemets rekkevidde.
- **Datavarehuset** kobler bruk til riktig tjenesteeier, kontrollerer mot aktive avtaler og
  filtrerer bort ikke-fakturerbar bruk. Vår INAKTIV_AVTALE-kontroll er dermed andre nett,
  ikke første.
- **Nye gjenstående avklaringer** med eiere: avregning (Økonomi og VIS), bokføring
  (Økonomi og VIS), kundenummer Unit4↔CRM (VIS, økonomi, kunde), datavalidering i CRM
  (Kunde og Økonomi) og **kobling mellom bruk og kunde** (Datavarehus og kunde) — sistnevnte
  er ny for oss (OQ-12).

### 2026-08-18 — CRM-tråd: felter og datavalidering (prosjektleder, Økonomi, CRM-forvalter, FEL)

CRM-forvalteren har lagt til rette for registrering av fakturainformasjon på
**Altinn-integrasjonen i CRM (testmiljø)**: organisasjonsnummer, fakturaadresse/
fakturamottaker, referanse, kundens PO-/ordrenummer, kundenummer i Unit4 og avtalestatus.
Økonomi ble bedt om å bekrefte at feltene dekker behovet. Utfallet av tråden:

- **Feltnavn**: «kundens PO-/ordrenummer» heter **Bestillingsnummer** i Unit4 og i FinMod-
  arket (Økonomi) — samme navn som vår `bestillingsnummer`-kolonne.
- **Organisasjonsnummer**: 9 siffer (Økonomi). I CRM er feltet i dag fritekst (100 tegn) og
  påkrevd ved opprettelse av virksomhet; 9-sifferregel er *ikke* satt, «blant anna pga
  utanlandske virksomheter» (CRM-forvalteren) → nytt spørsmål OQ-14, siden vår modell
  krever 9 siffer og BRREG-treff.
- **Kundenummer**: **4 tegn** (FEL: «kan låses til dette antall»; Økonomi: «4 siffer»).
  Feltet er nytt i CRM, ikke obligatorisk (ikke alle rader skal ha det), og kan låses for
  skriving med endringsrett til utvalgte personer siden Unit4 er autoritativ kilde.
- **Obligatoriske felter**: alle unntatt bestillingsnummer bør være obligatoriske før
  fakturering (Økonomi), men kundeteamet må svare på om det hindrer Servicedesk. CRM kan
  sette betinget krav, f.eks. obligatorisk når type = Altinn (CRM-forvalteren) → OQ-15.
- **Avtalestatus**: kun definerte verdier — i CRM **aktiv eller inaktiv** (CRM-forvalteren).
  Økonomi påpeker at semantikken må avklares: hvem som helst kan signere bruksvilkår, men
  ikke alle kan være tjenesteeier → OQ-13.
- **Fakturaadresse/fakturamottaker**: noen av feltene inneholder **annet enn et
  organisasjonsnummer** (CRM-forvalteren) → relevant for OQ-7; vi legger ingen formatregel på
  `fakturamottaker_orgnr`.
- **Kundenummer i Unit4** kontrolleres i eget løp, blant annet om ett organisasjonsnummer
  kan være knyttet til flere kundenumre (prosjektleder) → OQ-10.
- **Kundeteamet** laster inn korrekt fakturainformasjon for Altinn-kundene i CRM
  når feltene er avklart.

Viktigste konsekvens: den avtalte kortsiktige løsningen for kundedata ligger **i CRM**, ikke
i forsystemet (B-14). OQ-5 er dermed besvart på *kilde*; grensesnittet CRM→forsystem er
fortsatt ukartlagt.

### 2026-11-24 — Sak fra Økonomi: kunderegisteret fjernes (specs/018)

Økonomi: «Det skal ikke være mulig å opprette kunder direkte fra forsystemet. Videre skal det
ikke være avvik mellom kunderegister og DWH, da kunderegister = DWH (=integrasjon mot CRM).
Fjerne kunderegister fra forsystem.» Bakgrunnen var forhåndsvisningen av DWH-eksporten, som
tilbød å opprette manglende kunder fra fila og varslet når DWH og kunderegisteret hadde ulik
fakturareferanse eller ulikt kundenummer.

Dermed er også den åpne delen av OQ-5 besvart: grensesnittet CRM → forsystem *er*
datavarehuset. To avklaringer samme dag (B-24): det registeret kunne som DWH ikke leverer,
faller bort (→ OQ-28), og kontrollene som hvilte på registeret, går ut eller endres.

## Beslutninger

| # | Beslutning | Kilde / dato | Konsekvens |
|---|---|---|---|
| B-01 | Dagens løsning røres ikke; nytt system bygges i eget repo, `../agresso` er kun lesereferanse | Oss, 2026-07-07 | FEL fortsetter uforstyrret; LG04-skriver + golden-tester gjenbrukes |
| B-02 | Omfang fase 1: kun Altinn-produktene under ny prismodell | prosjektleder, 2026-07-07 | dp/e-signering/gammel Altinn/BOD blir på gammel løsning |
| B-03 | Produkter og priser er forsystemets ansvar (midlertidig master), med versjonert prisliste | Løsningsbeskrivelse + prosjektlederen | Register-UI med UTKAST→AKTIV→ARKIVERT-livssyklus |
| B-04 | Månedlig fakturering basert på faktisk bruk; første kjøring februar 2027 | prosjektleder, 2026-07-08 | Tidsplan: dry-run desember, måling fra 1.1.2027 |
| B-05 | Kjøring tidligst den 6. i måneden (Azure-kostnader endelige) | DVH-kontakt, 2026-07-08 | Premiss for månedsrutinen og fremtidig scheduler |
| B-06 | MVP: manuell sending (e-post til regnskap i VIS), CSV-opplasting, PDF-nedlasting | Oss (bekreftet av FEL-kontaktens rutinebeskrivelse) | Ingen leveranseautomatikk/kvitteringsinnlesing i MVP |
| B-07 | Stack: Java 21, Spring Boot, PostgreSQL 16 + Flyway, Spring Data JDBC, Thymeleaf + htmx, Designsystemet | Oss, docs/02 | Gjenbruk av LG04-kode; én deploybar enhet; skjema versjonert |
| B-08 | Azure-klar, ikke Azure-låst: porter/adaptere (UsageDataSource, CustomerSource, FileArchive, BrregOppslag), OIDC, 12-faktor-konfig, alt kjører offline med docker compose | Oss, docs/02 | Ingen Azure-SDK i kjernen; miljøvalg er en driftsbeslutning |
| B-09 | Faktura grupperes per ~~(kunde, kundenummer)~~ organisasjonsnummer (endret med B-24); ordre_nr ligger på faktura | Oss, docs/03 (av Ivars regler) | ~~Ivars spesialtilfeller håndteres~~ Flere kundenumre per orgnr støttes ikke lenger (OQ-28); OQ-1-sikker eksport |
| B-10 | Full sporbarhet som struktur: linje → bruksdata + pris; kjøring → prisversjon; snapshots ved generering | Løsningsbeskrivelsens prinsipp | Historikk skrives aldri om; revisjon mulig |
| B-11 | ~~Eksport: én LG04-ordre per linje inntil OQ-1 er avklart (trygt standardvalg)~~ Erstattet av B-16 | Oss | — |
| B-12 | ~~BRREG-validering ved registrering av kunde (ikke-eksisterende orgnr blokkerer; navneavvik varsler)~~ Bortfalt med B-24: forsystemet registrerer ikke kunder | FinMod-arket («valideres mot BRREG i dag») | — |
| B-13 | ~~Ingen mva-beregning før OQ-11 er avklart; sammendrag viser filbeløp merket «mva uavklart»~~ Erstattet av B-17 | Oss, etter FEL-kontaktens svar | — |
| B-14 | ~~CRM er den avtalte kortsiktige løsningen for kunde- og avtaleinformasjon; forsystemets kunderegister er cache, dry-run-kilde og reserveløsning — ikke midlertidig master~~ Erstattet av B-24 | Løsningsbeskrivelsen + CRM-tråden, 2026-08-18 | — |
| B-15 | Testmiljøet får «Nullstill periode»: sletter en måneds kjøringer (også eksporterte) og bruksdataimporter for godt, bak flagget `forsystem.testverktoy.enabled` (lokalt og tt02, aldri prod) | Testerne, 2026-10-26 | Måneder kan testes ende-til-ende flere ganger med samme fil. Bryter med vilje B-10 og «eksportert er endelig», derfor bare der flagget er på; hendelsesloggen beholdes og registrerer nullstillingen |
| B-16 | LG04 følger FELs Altinn-format (`test_3`): én ordre per faktura med hodelinje (linjenummer 0) og ett linjepar per produkt (1, 2, 3 …); produktnavn som artikkeltekst, VALUE_1 = antall × 100, buntnummer = datoen filen lages. FELs eksempelfil er golden-fil | FEL-kontakten, 2026-11-04 | Erstatter B-11. Kunden får én faktura med alle produktene; enhetskode (STK/KR) venter på regnskaps test (OQ-23) |
| B-17 | Ulike referanser på én faktura gir én LG04-ordre per referanse og en advarsel (`DELT_REFERANSE`), ikke blokkering; ~~VALUE_1 står tomt uten antall (Unit4 bruker 1,0)~~ (erstattet av B-26); sum inkl. mva = Σ per faktura (sum × 1,25, avrundet til øre) | Oss + FEL-kontakten, 2026-11-04 (specs/008) | Produktspesifikke referanser (docs/01) virker; splitting testes i dry-run i desember fordi FEL ikke har testet den. E-posten til regnskap viser mva-tallene |
| B-18 | Topptekst, bunntekst og «Vår referanse» lagres per kjøring med Økonomis standardtekster, kan endres av FORVALTER mens kjøringen er GENERERT og låses ved godkjenning; hver endring logges. LG04-breddene (120/120/25) håndheves, regnskaps 90/65 for trykt faktura vises bare som advarsel | Økonomi, 2026-11-04 (specs/009) | Erstatter den konfigurerte ansvarlige og den per-faktura lenken i bunnteksten. Eksporterte kjøringer får ikke tekster i ettertid. Trykt grense avklares med FEL (OQ-23) |
| B-19 | Terskelverdi: kunder med samlet beløp for måneden lik eller under terskelverdien (40,00 kr eksl. mva) får ingen faktura; summen tas per kunde (organisasjonsnummer) over alle produkter og kundenumre. Terskelverdien står på prisversjonen og låses ved aktivering. Utelatte kunder gir én advarsel (`UNDER_TERSKEL`) og egen liste under Fakturaer; beløpene faller bort | Økonomi (kickoff-listen) + FEL-kontakten, 2026-11-04 (specs/011) | Samme regel som FELs program for DPI/eSignering. Om beløp under terskelen skal overføres til neste måned, er fortsatt åpent (OQ-22). Korrigeringskjøringer har ingen terskel |
| B-20 | Tomt bestillingsnummer får fakturareferansen (Deres referanse) som bestillingsnummer. Det gjøres når kjøringen genereres (på fakturalinjen), ikke i kunderegisteret, så registeret viser det CRM/datavarehuset leverte og en rettet fakturareferanse følger med ved ny generering. Regelen slår bare sammen referanser og gir aldri flere LG04-ordrer (`DELT_REFERANSE`). Faktura med linje uten fakturareferanse gir advarselen `MANGLER_FAKTURAREFERANSE` (ikke blokkering) og står i listen «Fakturaer uten fakturareferanse» på fanen Kontroller (CSV/XLSX) | Økonomi (kickoff-listen, 2026-11) (specs/012) | Alvorlighet som `AKTIV_KUNDE_UTEN_BRUK`, slik Økonomi ba om; endelig liste over obligatoriske felt er fortsatt OQ-15. Om en produktrad uten fakturareferanse skal arve kundens standard, og om det trengs en liste over alle aktive kunder, er åpent (OQ-24) |
| B-21 | Advarsler må sjekkes ut («Funn akseptert») før godkjenning. Bare advarsler kan sjekkes ut; blokkerende funn rettes og kjøringen genereres på nytt. Både FORVALTER og GODKJENNER kan krysse av; hvem og når lagres på funnet og hver endring logges på kjøringen. Enheten er funnet, men alle advarsler med samme kode kan sjekkes ut i én handling. Avkrysningene låses ved godkjenning; en ny generering starter uten. Listene på fanen Kontroller kan lastes ned som CSV/XLSX; PDF via nettleserens utskrift | Økonomi (kickoff-listen, rad 34 og 35, 2026-11) (specs/013) | Godkjenning krever nå at en navngitt person har sett på hver advarsel. FORVALTER får krysse av fordi FEL ofte undersøker funnene; godkjenningen er fortsatt GODKJENNERs egen handling. Ingen kommentar ved avkrysning før Økonomi ber om det |
| B-22 | Hendelsesloggen vises i sin helhet med blaing (50 per side) og filtre (dato, bruker, entitet, handling), og kan lastes ned komplett eller filtrert som XLSX/CSV. Tidspunkter vises i norsk tid; detaljene (jsonb) gjøres om til lesbar tekst, med `periode` som egen kolonne og rå JSON bevart. Nedlastingen logges | Økonomi (kickoff-listen, rad 24, 2026-11) (specs/014) | Ingen migrering eller indeks: loggen er liten (noen tusen rader i året). Ingen fritekstsøk i detaljene ennå — regnearket dekker det. Alle XLSX-nedlastinger har nå filterpiler og fast overskriftsrad. |
| B-23 | Brukerveiledningen bor i appen som et læringssenter på `/hjelp`: Markdown-filer i repoet (`src/main/resources/hjelp/`), tegnet med commonmark ved oppstart. Ingen CMS og ingen skjermbilder. Oppstart og bygg feiler ved ødelagte lenker, manglende menyoppføring eller en kontrollkode uten løsningstekst, og en endring brukerne ser skal oppdatere artikkelen i samme PR | Produkteier (kickoff-ønsket om «veiledning i appen»), 2026-11 (specs/016) | Innholdet kan foreslås rettet i GitHub uten å kjøre appen, og leses like godt der. `docs/brukerveiledning.md` er nå bare en henvisning. Økonomi leser innholdet for riktighet før frigivelse |
| B-24 | Forsystemet har ikke eget kunderegister. CRM er eneste master for kundedata og når forsystemet gjennom datavarehuset («kunderegister = DWH = integrasjon mot CRM»). Hver import lagrer kundedataene DWH leverte per organisasjonsnummer (navn, kundenummer, fakturareferanse, bestillingsnummer); genereringen bruker dem fra kjøringens import, én faktura per orgnr med organisasjonen selv som fakturamottaker. Avklaringer: (1) produktspesifikke fakturareferanser, flere kundenumre per orgnr (servicekode/tilleggstekst) og avvikende fakturamottaker faller bort — trengs de, må CRM/DWH levere dem (OQ-28); (2) `MANGLER_KUNDE`, `INAKTIV_AVTALE` og `AKTIV_KUNDE_UTEN_BRUK` går ut (DWH-flagget filtrerer allerede bort bruk uten aktiv avtale, og DWH leverer bare organisasjoner med bruk); `MANGLER_KUNDENUMMER` (blokkerende) gjelder nå orgnr der DWH ikke leverte kundenummer; ny blokkerende `MOTSTRIDENDE_KUNDEDATA` når importens rader for ett orgnr er uenige om kundenummer, fakturareferanse eller bestillingsnummer — forsystemet velger aldri én av dem | Økonomi (sak), 2026-11-24 (specs/018) | Erstatter B-14 og B-12; endrer B-09. OQ-5 besvart. Knappen «Opprett kunder fra fila», avviksvarslene i forhåndsvisningen, kundesiden og BRREG-oppslaget er fjernet; tabellene `kunde`, `kunde_referanse` og `kundenummer_regel` droppes i V18 (historikken ligger i hendelsesloggen og fakturaenes snapshots). Feil kundedata rettes i CRM og importeres på nytt. Egen CSV får fire valgfrie kundekolonner (bekreftet 2026-12-01: ekstra kolonner går fint så lenge kolonnenavnene ikke endres) |
| B-25 | En korrigering med kreditering leveres som **to LG04-filer**: én med kreditnotaene og én med de nye fakturaene (OQ-29 b). Erstatter svaret «samme fil» fra 2026-11-26 | Økonomi etter møte med Regnskap, 2026-12-03 | Bygget 2026-12-03 (`…-kreditnotaer.txt` og `…-nye-fakturaer.txt`, avstemt hver for seg, ordrenumre fortsetter fra den første fila). Eksport av korrigeringer er fortsatt av i prod til VIS har avklart hvordan en kreditnota skrives i LG04 (OQ-6); i tt02 kan den slås på for testing. Filene kan lastes opp i hvilken som helst rekkefølge (VIS, 2026-12-03) |
| B-26 | En linje uten antall (Applikasjonsinfrastruktur) sendes med VALUE_1 = `100`, altså antall 1 til beløpet, ikke tomt. Erstatter VALUE_1-delen av B-17 | Oss, etter test-importen i Unit4 2026-12-16 (Økonomi) | Med tomt VALUE_1 manglet Applikasjonsinfrastruktur på alle 63 testfakturaene, selv om linjene sto i LG04-fila (avstemt mot kjøringen). Unit4 regner enhetspris som beløp ÷ antall. `../agresso` sender alltid en fast `100` på hver linje, og alle linjene der er beløpslinjer (amount_set 1). Regnskaps eget eksempel bruker antall 1 for infrastrukturkostnaden (specs/008, R3). En kreditert kostnadslinje får `100` med negativt beløp, mens volumlinjer på samme kreditnota får negativt antall; avklares med VIS (OQ-6). Bekreftes i ny test-import; artikkel 20009 i Unit4 test sjekkes samtidig |

## Antakelser til bekreftelse

| Antakelse | Status |
|---|---|
| ~~Forsystemets register-UI er den midlertidige løsningen for kundedata~~ | **Avkreftet 2026-08-18**: den kortsiktige løsningen ligger i CRM (B-14). Registeret ble cache/fallback, og er fjernet 2026-11-24 (B-24): kundedata kommer fra CRM via DWH |
| Kundenummer er 4 tegn og bør valideres som det i forsystemet | Faktum bekreftet (FEL/Økonomi); ikke implementert — kolliderer med demodataenes tydelige fakes (`KN-1001`) |
| Alle Altinn-tjenesteeiere har 9-sifret norsk organisasjonsnummer | Til bekreftelse (OQ-14); CRM åpner for utenlandske virksomheter |
| LG04 støtter i praksis dagens format uendret for nye produkter | Verifiseres i test-import med regnskap i desember |
| Produktkodene våre matcher navngivingen i `mv_altinn_usage_monthly` | Verifiseres når kolonnekontrakten mottas (OQ-4) |
