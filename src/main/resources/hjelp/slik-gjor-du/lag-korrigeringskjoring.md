---
tittel: Lag en korrigeringskjøring
sammendrag: Slik sammenligner du ny bruksdata med det som allerede er eksportert, velger kunder og metode og lager en korrigeringskjøring.
oppdatert: 2026-12-03
rolle: FORVALTER
apne-i-appen: /bruksdata
apne-i-appen-tekst: Åpne Bruksdata
relatert: [forsta-systemet/korrigering-og-avregning, slik-gjor-du/forkast-og-generer-pa-nytt, slik-gjor-du/last-opp-csv]
nokkelord: [korrigering, V2, V3, avregning, endret bruksdata, sammenligning, differanse, kunde, fakturareferanse, bestillingsnummer, avvis, sammenlign på nytt, kreditering, kreditnota, fakturanummer]
---
Er bruksdata eller kundedata for en måned endret etter at kjøringen ble eksportert, kan du lage en korrigeringskjøring. Du velger om kundene skal krediteres og faktureres på nytt, eller bare få differansen. Den første kjøringen blir stående uendret.

> [!WARNING]
> Du kan lage, kontrollere og godkjenne en korrigeringskjøring, men ikke eksportere den i produksjon. Hvordan en kreditnota skal skrives i LG04-filen til Unit4, er ikke avklart (OQ-6). Les [Korrigering og avregning](../forsta-systemet/korrigering-og-avregning.md) før du starter.

## Før du starter

- Måneden har en kjøring med status «Eksportert». Er kjøringen ikke eksportert, bruker du i stedet [Forkast og generer på nytt](forkast-og-generer-pa-nytt.md).
- Du har rollen FORVALTER.
- Du har en komplett ny bruksdatafil for måneden fra datavarehuset. Forsystems eget CSV-format kan ikke brukes til korrigering.
- Det finnes ingen kjøring for måneden som venter på godkjenning eller eksport. Forkast eller eksporter den først.

## Gjør slik

1. Åpne [Bruksdata](/bruksdata).
2. Hent måneden på nytt med [Hent fra datavarehus](knapp:) (finnes når datavarehuset er koblet til), eller last opp datavarehusets eksport og trykk [Forhåndsvis](knapp:). Velg samme periode som den eksporterte kjøringen.
3. Fordi måneden allerede er eksportert, havner du på siden **Endringer i bruksdata**. Du finner den også igjen med [Sammenligning](knapp:) på raden i tabellen **Importer**.
4. Se på tabellen **Avvik per kunde**. Den har én rad per kunde med avvik: navn, organisasjonsnummer, U4 kundenummer, hva som er endret, antall produkter og differansen i kroner. Kunder uten avvik er skjult. Trykk [+](knapp:) foran navnet for å se produktene, med verdi før, verdi nå og differanse.
5. Se på merkene i kolonnen **Endring**:
   - **Lagt til**, **Endret** og **Fjernet** gjelder bruken av et produkt. **Endret** betyr at antall eller beløp er endret.
   - **Endret fakturareferanse**, **Endret bestillingsnummer** og **Endret kundenummer** betyr at CRM har en annen verdi enn den kunden ble fakturert med. Gammel og ny verdi står under navnet. Differansen kan være 0.
   - **Endret navn** vises, men navnet står ikke i fakturafila og korrigeres ikke.
6. Bruk filtrene Kunde eller orgnr, Kundenummer, Produkt, Endring og Differanse, og trykk [Filtrer](knapp:).
7. Velg under **Hvordan skal kundene korrigeres?**:
   - **Krediter og fakturer på nytt** (valgt på forhånd): hver faktura kunden har fått for måneden, krediteres i sin helhet, og kunden får én ny faktura med riktige tall og referanser. Dette er den eneste måten å rette endret fakturareferanse, bestillingsnummer eller kundenummer på.
   - **Differanse**: kunden får én faktura med bare tillegget eller fradraget. Kunder med endret referanse eller kundenummer kan ikke krysses av.
8. Kryss av kundene som skal med, eller trykk [Velg alle](knapp:). Ingenting er valgt på forhånd. En kunde tas med med alle produktene sine. «Bare med «Krediter og fakturer på nytt»» står ved kunder som bare kan tas med med den metoden. Er det flere sider, velger [Velg alle](knapp:) kundene på alle sidene.
9. Skriv en begrunnelse i **Hvorfor opprettes korrigeringen?**. Den er påkrevd.
10. Trykk [Opprett korrigering V2](knapp:). Versjonsnummeret øker for hver korrigering.

## Skriv inn fakturanummeret som krediteres

Med **Krediter og fakturer på nytt** får hver kreditnota en advarsel til du har skrevet inn fakturanummeret fra Unit4 som den krediterer. Forsystem kjenner ikke Unit4s fakturanumre.

1. Åpne fanen **Fakturaer** i korrigeringskjøringen. Kreditnotaene er merket **Kreditnota**.
2. Trykk [Linjer](knapp:) på en kreditnota. Øverst står hvilken faktura og versjon den krediterer.
3. Skriv nummeret i **Fakturanummer som krediteres** og trykk [Lagre](knapp:). Ett nummer, høyst 100 tegn.

Nummeret skrives i LG04-filen, i feltet text1 på første linje i kreditnotaens ordre. Advarselen forsvinner når nummeret er lagret. Feltet er ønsket, men ikke påkrevd: finner du ikke nummeret, kan du krysse av for **Funn akseptert**. Nummeret kan endres til kjøringen er godkjent.

## Korriger resten senere

Kunder du ikke tok med, blir ikke borte. Når korrigeringen er eksportert (eller forkastet):

1. Åpne sammenligningen igjen, for eksempel med [Sammenligning](knapp:) i tabellen **Importer** på [Bruksdata](/bruksdata).
2. Trykk [Sammenlign på nytt](knapp:). Forsystem sammenligner den siste hentede bruksdataen med det som nå er fakturert. Du trenger ikke hente eller laste opp på nytt.
3. Kundene som var med i forrige korrigering, er borte fra listen. De andre står der fortsatt. Velg dem og lag neste versjon (V3, V4 …) på samme måte.

Knappen finnes ikke mens en korrigering venter på godkjenning eller eksport.

## Avvis en kunde

Skal en kunde ikke korrigeres, kan du avvise den, slik at den ikke står i listen over kunder som venter:

1. Trykk [Avvis](knapp:) på raden til kunden.
2. Skriv hvorfor i **Hvorfor avvises kunden?**. Det er påkrevd.
3. Trykk [Avvis kunden](knapp:).

Kunden flyttes til **Avvist** nederst, med hvem som avviste, når og hvorfor. Den kan ikke tas med i en korrigering. Ombestemmer du deg, trykker du [Gjenopprett](knapp:). Avvisningen gjelder også etter [Sammenlign på nytt](knapp:), så lenge kunden har nøyaktig de samme endringene. Henter du nye bruksdata, er ingen kunder avvist i den nye sammenligningen.

## Slik ser du at det gikk bra

Du kommer til en ny kjøring som heter «Korrigering» med måned og versjon. Øverst står metoden og begrunnelsen, med lenker til forrige versjon og de valgte endringene. Kjøringen følger de samme kontrollene og trinnene som en vanlig kjøring: [sjekk kontrollfunn](../oppslag/kontrollfunn.md), sjekk ut advarsler, godkjenn.

- Med **Krediter og fakturer på nytt** har hver valgt kunde én kreditnota per faktura den har fått for måneden, med negativt beløp og verdiene den ble fakturert med, og én ny faktura. Er kunden fjernet, får den bare kreditnota. En faktura som allerede er kreditert, krediteres ikke igjen.
- Med **Differanse** har fakturalinjene fortegn, så en reduksjon blir et negativt beløp.

Korrigeringen bruker prisene fra den opprinnelige kjøringen, ikke en nyere prisversjon. Terskelverdien gjelder ikke.

## Hvis noe går galt

- **Du kommer ikke til sammenligningen, men får forhåndsvisning:** måneden har ingen eksportert kjøring. Da er det en vanlig import.
- **«Korrigering krever en komplett eksport fra datavarehuset»:** du lastet opp forsystems eget CSV-format. Bruk datavarehusets eksport eller hent fra datavarehuset.
- **«Grunnlaget er endret siden sammenligningen ble åpnet. Sammenlign på nytt»:** gjør sammenligningen på nytt og velg igjen.
- **«Det finnes allerede en pågående kjøring»:** forkast eller eksporter den først.
- **«Endret fakturareferanse, bestillingsnummer eller kundenummer kan ikke korrigeres med differanser …»:** du valgte **Differanse**, og en av kundene har fått ny referanse eller nytt kundenummer i CRM. En differanse ville fått den nye verdien, mens fakturaen den retter, hadde den gamle. Velg **Krediter og fakturer på nytt**, eller fjern krysset for kundene som er nevnt i meldingen.
- **«Disse kundene har ingen endring i bruk som kan korrigeres»:** kunden har bare fått nytt navn. Navnet står ikke i fakturafila, så det er ingenting å korrigere. Fjern krysset.
- **«Fakturanummeret er … tegn»:** LG04-filen har plass til 100 tegn. Sjekk at du har kopiert bare fakturanummeret.
- **Eksporter-knappen mangler:** i stedet står det at korrigeringen ikke kan eksporteres før det er avklart hvordan en kreditnota skrives i LG04-filen, og det er testet med regnskap (OQ-6). Det er forventet i produksjon. I testmiljøet er eksporten slått på for at regnskap skal teste filene. Da står det «Testeksport» over knappen, og en korrigering med kreditering gir to LG04-filer.
- **Du valgte feil:** [Forkast](knapp:) korrigeringen. Sammenligningen åpnes igjen, og et nytt utkast får neste versjonsnummer.
- **«En nyere versjon er eksportert etter denne sammenligningen»:** trykk [Sammenlign på nytt](knapp:).
- **«Disse kundene er avvist og kan ikke tas med»:** gjenopprett kunden under **Avvist** først.
