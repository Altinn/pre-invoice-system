---
tittel: Korrigering og avregning
sammendrag: Forklarer hvordan en måned korrigeres etter eksport, hva som fungerer i dag, og hva som ikke er tilgjengelig i produksjon ennå.
oppdatert: 2026-12-03
rolle: LESER
apne-i-appen: /bruksdata
apne-i-appen-tekst: Åpne Bruksdata
relatert: [slik-gjor-du/lag-korrigeringskjoring, slik-gjor-du/avregn-et-ar, nar-noe-gar-galt/eksportert-kan-ikke-forkastes, forsta-systemet/sporbarhet]
nokkelord: [avregning, korrigering, kreditering, kreditnota, negativ, V1, V2, OQ-6]
---
En eksportert kjøring er endelig. Du kan ikke forkaste den eller generere måneden på nytt. Endres bruksdata etter eksport, brukes en korrigeringskjøring.

## Avregning av reell transaksjonspris

Som et eget spor kan du avregne et helt år til reell transaksjonspris: du velger måneder og legger inn en prisjustering per produkt, og får et utkast til fakturakjøring. Applikasjonsinfrastruktur avregnes ikke. Se [Avregn et år](../slik-gjor-du/avregn-et-ar.md).

## Hva som er avklart og bygget

Datavarehuset kan endre en måned som allerede er fakturert. Forsystem lar deg da:

1. Hente måneden på nytt og sammenligne den med det som faktisk er fakturert.
2. Se avvikene per kunde: **Lagt til**, **Endret** eller **Fjernet** for bruken, med differanse med fortegn (fra 100 til 120 er +20, og fra 100 til 80 er -20), og **Endret fakturareferanse**, **Endret bestillingsnummer**, **Endret kundenummer** eller **Endret navn** når CRM har andre verdier enn kunden ble fakturert med. En slik endring vises selv om differansen er 0.
3. Velge hvilke kunder som skal med, og begrunne valget. En kunde tas med med alle produktene sine.
4. Velge metode for korrigeringskjøringen (V2, deretter V3 og så videre):
   - **Krediter og fakturer på nytt**, som Økonomi foretrekker: hver faktura kunden har fått for måneden og som ikke allerede er kreditert, får sin egen kreditnota med verdiene den ble fakturert med, og kunden får én ny faktura med riktige tall og referanser. Kreditnotaene og den nye fakturaen ligger i samme kjøring. Slik rettes også endret fakturareferanse, bestillingsnummer og kundenummer, også når beløpet er det samme.
   - **Differanse**: én faktura per kunde med bare tillegget eller fradraget. Den kan ikke rette referanser eller kundenummer.
5. Skrive inn fakturanummeret fra Unit4 som hver kreditnota krediterer. Det er ønsket, men ikke påkrevd.

Den opprinnelige kjøringen og alle kildedata blir stående uendret. Kunder du ikke velger, blir ikke borte. Etter eksport trykker du [Sammenlign på nytt](knapp:), og de står der igjen, uten at du henter data på nytt. En kunde som ikke skal korrigeres, kan avvises med en begrunnelse. Hver fakturalinje peker tilbake til endringen den korrigerer, eller til linjen den krediterer, og valg, begrunnelse, bruker og tidspunkt står i [Hendelseslogg](../slik-gjor-du/hvem-endret-hva.md).

Slik gjør du det: [Lag en korrigeringskjøring](../slik-gjor-du/lag-korrigeringskjoring.md).

## Hva som ikke er tilgjengelig i produksjon

> [!IMPORTANT]
> En korrigeringskjøring kan ikke eksporteres i produksjon. Eksporter-knappen er erstattet av en melding om at korrigeringen ikke kan eksporteres før det er avklart hvordan en kreditnota skrives i LG04-filen, og det er testet med regnskap.

Økonomi har bestemt hvordan korrigeringer skal gjøres (OQ-29), og det er bygget. Det som gjenstår, er om DFØ godtar en kreditnota som en vanlig faktura med negative beløp, eller om den må ha en egen transaksjonstype (OQ-6). Det avklares ved at regnskap tester filene fra testmiljøet hos DFØ. Fakturanummeret som krediteres, skrives i feltet text1 på første linje i ordren, ikke på de andre linjene (bekreftet av FEL 2026-12-08). Om det skal stå noe foran nummeret, er ikke avklart, så det skrives slik du la det inn.

Det betyr i praksis:

- Du kan velge kunder og metode, lage korrigeringen, skrive inn fakturanumrene, kontrollere og godkjenne den.
- Du kan ikke sende den til regnskap som LG04-fil fra produksjon før OQ-6 er avgjort og testet. I testmiljøet er eksporten slått på, slik at regnskap kan teste filene hos DFØ.
- Når eksporten slås på, blir en korrigering med kreditering til **to LG04-filer**: én med kreditnotaene og én med de nye fakturaene (bestemt av Økonomi og Regnskap 2026-12-03). Hver fil avstemmes for seg, og begge sendes til regnskap.
- Er en korrigering nødvendig før det, må Økonomi avgjøre hvordan den håndteres utenfor forsystem.

## Gode å vite

- Bare en komplett eksport fra datavarehuset kan være grunnlag. Forsystems eget CSV-format kan ikke brukes, fordi en rad som mangler, skal tolkes som fjernet.
- Korrigeringen bruker prisene fra den opprinnelige kjøringen.
- Den nye fakturaen får kundenummer, fakturareferanse og bestillingsnummer fra den nye eksporten, slik CRM har dem nå. Kreditnotaen får verdiene fakturaen ble sendt med. Er kundenummeret endret, krediteres altså det gamle kundenummeret og det nye faktureres.
- Er en kunde helt borte fra den nye eksporten, får den bare kreditnota (eller et fradrag med **Differanse**).
- Er en kunde fakturert flere ganger for måneden, for eksempel i V1 og en korrigering, får hver faktura sin egen kreditnota, så hver kreditnota gjelder ett fakturanummer.
- Terskelverdien gjelder ikke korrigeringer.
- En avvist kunde faktureres ikke på nytt. Avvisningen kan angres så lenge sammenligningen er åpen.
- Før eksport er det enklere: [forkast](../slik-gjor-du/forkast-og-generer-pa-nytt.md) kjøringen og generer på nytt.
- «Testverktøy: nullstill periode» finnes bare i testmiljøet og er ikke en måte å korrigere på i produksjon.
