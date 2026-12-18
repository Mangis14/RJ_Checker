# Funkcie — referenčná dokumentácia

Čo appka robí, ako sa rozhoduje a kde sú hranice. Pre inštaláciu a build pozri
[README](../README.md).

Pri každej funkcii je uvedené aj **kde v kóde žije**, aby sa dala zmena nájsť bez
hľadania.

---

## Obsah

1. [Základ: čo appka vôbec vie o obsadenosti](#1-základ-čo-appka-vôbec-vie-o-obsadenosti)
2. [Vyhľadanie spoja](#2-vyhľadanie-spoja)
3. [Pohodlie spoja na prvý pohľad](#3-pohodlie-spoja-na-prvý-pohľad)
4. [Triedy a typy sedadiel](#4-triedy-a-typy-sedadiel)
5. [Výber vlastného miesta](#5-výber-vlastného-miesta)
6. [Analýza susedstva](#6-analýza-susedstva)
7. [Odporúčanie pokojnejšieho miesta](#7-odporúčanie-pokojnejšieho-miesta)
8. [Stav spoja: meškanie, výluky a nástupištia](#8-stav-spoja-meškanie-výluky-a-nástupištia)
9. [Sledovanie miesta na pozadí](#9-sledovanie-miesta-na-pozadí)
10. [Sledovanie celej triedy a ceny](#10-sledovanie-celej-triedy-a-ceny)
11. [Notifikácie a ich diagnostika](#11-notifikácie-a-ich-diagnostika)
12. [Plánovanie kontrol, dáta a batéria](#12-plánovanie-kontrol-dáta-a-batéria)
13. [Známe hranice](#13-známe-hranice)

---

## 1. Základ: čo appka vôbec vie o obsadenosti

Celá appka stojí na jednej vlastnosti dát, ktorú treba pochopiť, inak sa všetko
ostatné číta zle.

**Obsadenosť platí pre ÚSEK, nie pre okamih.** Odpoveď na otázku „ktoré miesta sú
voľné" sa pýta pre konkrétny úsek `A → B`. Miesto voľné pre úsek
`východzia → cieľ` je voľné **po celú cestu** — kratší úsek ho už obsadiť nemôže.

Z toho plynú dva dôsledky, ktoré sa opakujú v celej appke:

- „Pokoj" sa počíta zo stavu na **začiatku** cesty. Ak je miesto voľné z východzej
  stanice, nikto si k tebe cestou neprisadne.
- Prechod zastávkami odpovedá na **opačnú** otázku: kde sa *obsadené* miesto
  uvoľní, teda kde ten človek vystupuje.

Miesta appka nikdy nerezervuje ani nekupuje — iba číta to, čo web zobrazuje
verejne.

**O spolucestujúcich neexistujú žiadne údaje.** RegioJet zverejňuje výhradne
obsadenosť miest. „Info o spolucestujúcich" v tejto appke znamená: ktoré miesta
okolo teba sú obsadené a kde ten človek nastupuje alebo vystupuje. Žiadne mená,
žiadne osobné údaje — a appka ich ani nehľadá.

Kód: [`Journey`](../core/src/main/kotlin/io/github/mangis14/rjchecker/core/Journey.kt)

---

## 2. Vyhľadanie spoja

Zadáš odkiaľ, kam a dátum; appka nájde **priame vlakové spoje** v ten deň.

- Stanice sa načítajú z API a filtrujú sa na vlakové v ČR a SR.
- Default je Praha hl.n. → Košice žst., dá sa prepnúť aj otočiť smer.
- Dátum sa vyberá z vodorovného zoznamu 28 dní dopredu.
- Pri každom spoji je **cena od** (`priceFrom` z vyhľadávania) a badge
  „akcia", keď platí akciová cena.

**Prehľad dní.** Pod každým dňom v dátumovom páse je najnižšia cena toho dňa
(prípadne `–`, keď priamy vlak nejde). Otázka „ktorý deň sa mi oplatí
cestovať" sa tak dá zodpovedať bez klikania. Načítava sa lenivo na pozadí —
jeden deň je jedno malé vyhľadávanie a výsledky pribúdajú po jednom, takže
obrazovku nič nezdržuje. Pri zmene trasy sa prehľad načíta odznova.

**Prestupové spoje appka nepodporuje** — berie len `transfersCount == 0`.
Topológia miest naprieč viacerými úsekmi by bola samostatná práca a na trase,
pre ktorú appka vznikla, prestup netreba.

Kód: `RjClient.directTrains`, `RjClient.stations`, `DayOverview`,
`SeatViewModel.loadDayOverview`

---

## 3. Pohodlie spoja na prvý pohľad

V zozname spojov je pri každom vlaku zhrnutie, **koľko pokoja ponúka** — ešte pred
výberom vozňa:

```
21:45 – 06:12                              283 voľných
[2× prázdne kupé]  [12× prázdna dvojica]
najpokojnejšie: vozeň 3, miesto 21 – celý oddiel voľný
```

Kľúčové je, že to zoznam **nespomalí**. Keďže obsadenosť platí pre úsek (viď
kapitolu 1), na zhrnutie stačí **jedno volanie na spoj**. Zoznam sa zobrazí hneď
a údaje dobiehajú po jednom na pozadí.

Kód: `Journey.comfortSummary`, `SeatViewModel.loadComfort`

---

## 4. Triedy a typy sedadiel

Ku každej triede sa zobrazí počet voľných miest, cena a rozpad na typy:

```
[Relax]      12 voľných · od 19,90 €  (4× samostatné, 8× dvojica)
[Low cost]   Vypredané                          [Strážiť]
```

**Ceny idú z detailu spoja** (`priceClasses`), ktorý sa aj tak sťahuje kvôli
`sectionId` — žiadne volanie navyše. Pri akciovej cene je pri triede badge
„akcia". Pole `bookable` sa nezobrazuje, ale rozhoduje o notifikáciách (viď
kapitolu 10).

**Klepnutie na tag triedy otvorí jej popis** z `/consts/seatClasses` — čo
trieda obsahuje, ako vyzerá vozeň. Konštanty sa nemenia, načítajú sa raz pri
štarte.

### Triedy

Kľúče z API sú technické (`C0`, `C1`, `C2`), takže sa prekladajú a zobrazujú ako
farebné tagy. Farby sú volené tak, aby dávali zmysel samy o sebe — čím vyšší
komfort, tým teplejšia a sýtejšia farba:

| trieda | farba | prečo |
|---|---|---|
| Low cost | neutrálna sivá | nič navyše |
| Standard | pokojná modrá | základ |
| Relax | zelená | oddych |
| Business | zlatá | premium |
| Lôžko / ležadlo | tlmená nočná modrofialová | noc, pokoj |

Neznámy kľúč dostane neutrálny štýl a pôvodný názov — radšej surový kľúč než
nesprávny tag.

**Vypredané triedy sú v zozname tiež**, s označením „Vypredané". Práve tie má
zmysel strážiť; triedu, kde je voľno, si človek jednoducho kúpi.

Kód: [`ClassStyle.kt`](../app/src/main/kotlin/io/github/mangis14/rjchecker/ClassStyle.kt),
`Journey.availabilityByClass`, `RouteDetailParser.prices`, `RjClient.seatClassInfo`

### Typy sedadiel

| typ | čo znamená |
|---|---|
| samostatné | nikto vedľa (napr. strana „1" vo vozni Relax 2+1) |
| dvojica | dve miesta vedľa seba |
| štvorica so stolíkom | štyri miesta otočené k sebe |
| kupé | oddiel pre 5 a viac |

Typ sa odvodzuje **z topológie vozňa, nie z API**. Príznak „miesto pri stolíku"
posiela RegioJet len pri vozni Astra (24 miest) a aj tam len ako upozornenie na
chýbajúcu obrazovku — ako všeobecný marker stolíka sa použiť nedá.

Kód: `CoachLayout.seatKind`

---

## 5. Výber vlastného miesta

Hore je **zloženie vlaku** — vozne vedľa seba, každý s farebným prúžkom triedy a
počtom voľných miest. Pod ním **mapa vybraného vozňa**: miesta rozložené tak, ako
sú vo vozni, s uličkou a medzerou medzi kupé či stolíkmi. Zelené = voľné, sivé =
obsadené, žlto orámované = najpokojnejšie miesto vlaku. Bodka v rohu označuje
tiché (modrá) a detské (oranžová) kupé.

Mapa ide zo súradníc v SVG layoute (rovnaké ako topológia v kapitole 6) a
prevádza ju na mriežku `CoachMap`. Testy nad všetkými odchytenými layoutmi
strážia, že sa žiadne dve miesta neprekryjú a žiadne miesto z API sa nestratí;
miesto, ktoré do mriežky nesadne, sa ukáže pod mapou. Keď sa layout prečítať
nedá vôbec, appka ukáže miesta zoradené podľa čísla.

Pri otvorení sa vyberie vozeň s najpokojnejším miestom (inak ten s najviac
voľnými), takže netreba klikať naslepo.

Karta vozňa ukazuje triedy (klepnutím ich popis), **štandard vozňa** (názov z
`/consts/vehicleStandards`) a **občerstvenie na miesto** (`cateringEnabled`).

**Obsadené miesto sa dá vybrať tiež.** Ak už máš lístok, tvoje vlastné miesto je
z pohľadu API obsadené — sedíš na ňom ty. Po klepnutí sa appka spýta, či je to
tvoje zakúpené miesto, a potom pokračuje na analýzu.

Načítanie je **dvojfázové**:

| fáza | volania | na čo stačí |
|---|---|---|
| rýchla | 1 | zloženie vlaku, mapa a kto sedí okolo |
| plná | ~30 | od ktorej stanice sa ktoré miesto uvoľní |

Kód: [`CoachMap.kt`](../core/src/main/kotlin/io/github/mangis14/rjchecker/core/CoachMap.kt),
[`SeatMap.kt`](../app/src/main/kotlin/io/github/mangis14/rjchecker/ui/SeatMap.kt),
`SeatViewModel.selectTrain`, `SeatViewModel.selectSeat`

---

## 6. Analýza susedstva

Pre vybrané miesto appka povie, kto je okolo a od ktorej stanice sa ktoré miesto
uvoľní:

```
Vozeň 6 · miesto 32 · oddiel 31, 32, 33, 34, 35, 36
miesto 31 (vedľa)   uvoľní sa v Spišská Nová Ves (05:00)
miesto 35 (oproti)  obsadené po celej trase
```

### Ako sa určí, kto je „vedľa" a kto „oproti"

API neposiela o miestach **žiadne súradnice** — `Seat` má len `index`,
`seatClass`, `seatConstraint` a `seatNotes`. Topológia sa preto odvodzuje z SVG
layoutu vozňa:

1. **Oddiely (kupé) primárne z číslovania miest.** RegioJet čísluje kupé po
   desiatkach (1–6, 11–16, 21–26 …) a diery v číslach padnú presne tam, kde kupé
   končí. Je to spoľahlivejšie než geometria.
2. **Vedľa / oproti zo súradníc.** Dlhšia os = dĺžka vozňa; miesta sa zhluknú do
   radov a stĺpcov, ulička je výrazne najväčšia medzera medzi stĺpcami.
3. V kupé sa „vedľa" počíta v rámci oddielu — kupé uličku vnútri nemá, chodbička
   vedie vedľa neho.
4. Miesta otočené k sebe sú **ďalej** od seba než dve lavice za sebou
   (face-to-face potrebuje priestor na nohy pre dvoch, back-to-back len dve
   operadlá). Orientácia sa teda nehádá, vyplýva z toho.

**Keď sa layout prečítať nedá, appka to prizná** a ukáže viac kandidátov namiesto
jedného nesprávneho miesta (`Confidence.UNCERTAIN`).

Kód: [`SeatGeometry.kt`](../core/src/main/kotlin/io/github/mangis14/rjchecker/core/SeatGeometry.kt),
`Journey.analyseSeat`

---

## 7. Odporúčanie pokojnejšieho miesta

Zoznam miest, kde budeš mať najviac pokoja. Z odporúčania sa dá **rovno skočiť**
na dané miesto.

Skóre stavia len na tom, čo je overiteľné:

| zložka | váha |
|---|---|
| podiel voľných miest v oddiele | +4,0 |
| celý oddiel voľný po celú cestu | +1,5 a +0,4 za každé miesto v ňom |
| oddiel sa aspoň vyprázdni po ceste | +1,0 |
| tiché kupé | +2,5 |
| detské kupé | −3,0 |

Tiché a detské kupé sa rozpoznajú z poľa `seatConstraint`, ktoré posiela API.

Dve pravidlá proti nezmyselnému výpisu:

- **Každý oddiel je v zozname len raz.** Osem takmer rovnakých miest z jedného
  kupé vyzerá ako výber, ale žiadny nie je.
- **Najviac dva návrhy na vozeň**, aby bol výber pestrý.

Kód: `Journey.recommend`

---

## 8. Stav spoja: meškanie, výluky a nástupištia

Detail spoja (`/routes/{id}/simple`) nesie okrem cien aj prevádzkový stav.
Appka ho ukazuje na dvoch miestach:

- **V zozname spojov** — riadok `⚠ mešká 15 min · výluka / mimoriadnosť na
  trase`, keď sa niečo deje. Ide z toho istého volania ako zhrnutie pohodlia.
- **Pri analýze miesta** — karta „Stav spoja" s meškaním, nástupišťom pri
  odchode aj v cieli a plnými textami výluk. Zobrazí sa len keď má čo povedať;
  v deň cesty je to najcennejšia časť obrazovky.

Meškanie je textové pole priamo z API (`delay`), appka ho neinterpretuje.
Nástupištia (`departurePlatform`, `arrivalPlatform`) API vypĺňa typicky až
blízko odjazdu.

Kód: [`RouteDetailParser.kt`](../core/src/main/kotlin/io/github/mangis14/rjchecker/core/RouteDetailParser.kt),
`Journey.status`

---

## 9. Sledovanie miesta na pozadí

Sleduje konkrétne miesto a hlási zmeny na susedných miestach.

- Sledovať sa dá **viac spojov naraz** — cesta tam aj späť, alebo dva kandidátske
  vlaky. Každý má vlastný snapshot, takže sa zmeny hlásia nezávisle.
- Sledovania na **rovnakom vlaku a úseku** sa načítajú raz a vyhodnotia sa nad
  tými istými dátami.
- Na prvej obrazovke je zoznam sledovaných a pri každom **stav poslednej
  kontroly**: „Kontrolované pred 4 min · okolo teba voľné 2 z 5", alebo chyba
  („Bez pripojenia k internetu – skúsim znova"). Hneď vidno, či sledovanie beží.
- Sledovanie sa dá zrušiť v appke aj **tlačidlom priamo v notifikácii**.
- Sledovanie sa **10 h po odchode samo zruší**.

Čo a kedy ohlásiť rozhoduje `WatchEvaluator` v module `core` — čistá logika bez
Androidu, otestovaná nad reálnou odpoveďou API. Worker len stiahne dáta a
zobrazí, čo z neho vypadne.

Kód: [`WatchEvaluator.kt`](../core/src/main/kotlin/io/github/mangis14/rjchecker/core/WatchEvaluator.kt),
[`WatchChecker.kt`](../app/src/main/kotlin/io/github/mangis14/rjchecker/watch/WatchChecker.kt)

---

## 10. Sledovanie celej triedy a ceny

Namiesto konkrétneho miesta sa dá strážiť **celá trieda v spoji** — „daj vedieť,
keď sa uvoľní hocijaký Relax". Zapína sa zvončekom pri triede v zozname spojov;
vypredané triedy sú tam zhrnuté do čipov so zvončekom.

Sleduje sa **celý vlak**, nie jeden vozeň, takže snapshot drží dvojice
vozeň-miesto.

**Uvoľnené miesto sa hlási, keď je miest málo** (do 10 voľných v minulom kole) —
pri vypredanej alebo takmer plnej triede je každé miesto správa. Pri triede so
150 voľnými miestami by ďalšie voľné miesto bolo len spamom, preto sa vtedy
hlási už len cena a výluky.

**Pohodlie sa označuje, nefiltruje.** Či je voľné aj miesto vedľa, sa v texte
uvedie, ale upozornenie sa kvôli tomu nezadrží.

**Klepnutie na sledovanú triedu otvorí jej prehľad**: voľné miesta po vozňoch
(zelené = aj vedľa voľné), cena, stav spoja a tlačidlo stráženia. Z každého
miesta sa dá skočiť na plnú analýzu susedov.

**Nerezervovateľná trieda sa nehlási.** Keď API pošle `bookable: false`, miesta
sa do snapshotu nezapíšu, takže sa ohlásia, až sa trieda znovu otvorí.

**Sledovanie ceny je súčasť sledovania triedy** — tá istá kontrola stráži:

- **pokles ceny** — „Relax zlacnel: z 24,90 € na 19,90 €"
- **akciovú cenu** (`actionPrice`)

### Názvy lôžkových tried

API má pre lôžka duplicitné názvy (`TRAIN_COUCHETTE_BUSINESS` aj `…_BUSINESS_4`
sú „Lôžko – vlastné kupé"). Appka ich odvodzuje z kľúča: číslo = počet lôžok v
kupé, `WOMEN` = len pre ženy — napr. „Lôžko · 3 lôžka · ženy", „Vlastné kupé ·
4 lôžka". Bez toho by v zozname boli dve rovnako nazvané triedy s inou
obsadenosťou.

Kód: `Journey.freeSeatsInClass`, `WatchEvaluator`, `SeatClassNames`

---

## 11. Notifikácie a ich diagnostika

### Čo chodí

1. **Potvrdenie hneď po zapnutí sledovania** — „Sledujem Relax · 21:45 Praha →
   Košice. Teraz: 3 voľných · od 24,90 €." Prvá kontrola sa spustí okamžite, takže
   o pár sekúnd vidíš, že notifikácie fungujú — nie až pri prvej zmene o pár dní.
2. Potom **len skutočné zmeny** voči poslednému stavu, v poradí dôležitosti:
   celý uvoľnený oddiel → zmena vedľa teba → ostatné miesta vo vozni (len keď je
   ich málo).
3. **Nová výluka** na trase, **pokles ceny** a **akciová cena**.

Meškanie sa pridáva ako kontext do textu („Vlak mešká 12 min."), samo
notifikáciu nespúšťa.

Každá notifikácia uvádza **čísla miest**, má tlačidlo **Prestať sledovať** a
klepnutie otvorí appku priamo na danom mieste alebo triede.

### Kanály

| kanál | dôležitosť | čo |
|---|---|---|
| Uvoľnené miesta a výluky | **vysoká** — vyskočí navrchu so zvukom | miesta, výluky |
| Ceny a potvrdenia | bežná | cena, potvrdenie zapnutia |
| Kontrola na pozadí | minimálna | len Android 8–11 počas kontroly |

Pôvodný kanál mal bežnú dôležitosť, takže upozornenie len ticho pribudlo v lište.
Dôležitosť kanála sa po vytvorení nedá zmeniť, preto majú kanály nové ID a starý
sa pri štarte zmaže.

### Diagnostika

Zvonček na úvodnej obrazovke otvorí **kontrolný zoznam** — každý dôvod, prečo by
notifikácia nemusela prísť, s tlačidlom, ktoré ho priamo opraví:

- povolené notifikácie (Android 13+ sa pýta pri prvom zapnutí sledovania),
- vyskakovacie upozornenia (používateľ mohol kanálu znížiť dôležitosť),
- **beh na pozadí bez obmedzení** — systémový dialóg výnimky zo šetriča batérie,
- presné budíky.

Na telefónoch Xiaomi, Huawei/Honor, Samsung, OnePlus, Oppo, Realme a Vivo, ktoré
aplikácie na pozadí zabíjajú nad rámec Androidu, appka ukáže konkrétny návod.
Ďalej tu je **skúšobná notifikácia**, **kontrola teraz** a čas poslednej kontroly
na pozadí. Keď niečo nie je v poriadku a niečo sleduješ, úvodná obrazovka ukáže
varovanie s tlačidlom Opraviť.

Kód: [`Notifier.kt`](../app/src/main/kotlin/io/github/mangis14/rjchecker/Notifier.kt),
[`SystemHealth.kt`](../app/src/main/kotlin/io/github/mangis14/rjchecker/SystemHealth.kt)

---

## 12. Plánovanie kontrol, dáta a batéria

Kontrolu spúšťajú **dva nezávislé mechanizmy**, lebo ani jeden sám nestačí:

- **Budík** (`AlarmManager`, presný a „allow while idle") je hlavný. Prežije
  uspatie telefónu (Doze) a zazvoní presne vtedy, keď je spoj na rade. Po každej
  kontrole sa nastaví ďalší; po reštarte telefónu a update appky sa obnoví.
- **WorkManager** s periódou 15 minút je záloha — keby budík systém zrušil.

Predtým bežal len WorkManager, ktorý Android v úspornom režime odkladá aj o
hodiny — to bol hlavný dôvod, prečo notifikácie neprichádzali.

O tom, či kontrolovať, rozhoduje **čas od poslednej úspešnej kontroly** (nie
počet prebudení — pri dvoch spúšťačoch by sa rozbil):

| situácia | interval |
|---|---|
| viac ako deň pred odchodom | 30 min |
| viac ako deň pred odchodom, 22:00–07:00 | tiché hodiny — budík sa posunie na ráno |
| deň pred odchodom | 15 min, aj v noci |
| počas cesty | 10 min |
| po neúspešnej kontrole (bez siete) | najskôr o 5 min |
| 10 h po odchode | sledovanie sa zruší |

Jedna kontrola stiahne **~135 kB** (`freeSeats` 130 kB + `routeDetail` 5 kB);
server neposiela gzip. SVG layouty vozňov sa ukladajú na disk.

| | za hodinu |
|---|---|
| plánovanie dopredu | ~270 kB |
| deň pred odchodom | ~540 kB |
| počas cesty | ~810 kB |
| po ceste | 0 |

Batéria je zanedbateľná — pár sekúnd sieťovej aktivity na kontrolu.

Kód: [`WatchSchedule.kt`](../core/src/main/kotlin/io/github/mangis14/rjchecker/core/WatchSchedule.kt),
[`WatchScheduler.kt`](../app/src/main/kotlin/io/github/mangis14/rjchecker/watch/WatchScheduler.kt)

---

## 13. Známe hranice

Veci, ktoré appka **nevie** alebo vie nespoľahlivo. Sú tu zámerne, aby sa
nevydávali za funkčné.

### Vozeň Relax `Bm3xx (54)`

Jeho SVG sa nedá prečítať spoľahlivo: je o verziu staršie než číslovanie z API
(má miesto 26, API má 35) a stĺpce sa nezhluknú čisto, takže sa nenájde ulička.
Vozeň je v skutočnosti **2+1** (dvojice a samostatné miesta), nie 2+2.

Appka v takom prípade **prizná neistotu** a ukáže viac kandidátov namiesto jedného
nesprávneho miesta. Typ sedadla sa neuvedie.

### Prestupové spoje

Podporované sú len priame vlaky.

### Prihlásenie RegioJet účtom

Nie je a nebude — ich login je chránený podpisom tela požiadavky (HMAC SHA3-512
s kľúčom z ich bundle) a reCAPTCHA. Obísť to znamená prelomiť opatrenia proti
cudzím klientom. Sankcionovaná cesta je požiadať o affiliate prístup na
`partners@regiojet.cz` (kontakt z oficiálnej stránky affiliate API; integrácia
podľa nej trvá 3–4 týždne a beží cez QA prostredie a spoločný Slack).

### Pretrasované spoje

Pri výluke má základný cestovný poriadok správnu množinu zastávok, ale nesprávne
časy. Reálny čas sa dá overiť len pre úseky, ktoré RegioJet predáva; ostatné sú
označené `~`. Zastávky, z ktorých sa nedá nastúpiť, sa **nezahadzujú** — vlak tam
zastavuje a obsadenosť pre ne platí, takže práve tam je vidno, kde niekto
vystupuje.

### Push bez servera

Notifikácie sú **lokálne**: telefón si stav kontroluje sám. Skutočný push zo
servera (FCM) by potreboval server, ktorý 24/7 sleduje RegioJet za teba. Budík +
výnimka zo šetriča batérie dávajú prakticky rovnakú spoľahlivosť bez servera.
Ak telefón vypneš alebo appku vynútene zastavíš, kontrola nebeží, kým ju znova
neotvoríš.

### Tiché hodiny počas dňa cesty

Deň pred odjazdom a počas cesty notifikácie chodia aj v noci — zámerne (viď
kapitolu 12). Vypnúť sa to nedá.

### Meškanie sa nehlási samostatne

Zmena meškania notifikáciu nespúšťa, meškanie je len kontext v iných správach
a v karte „Stav spoja". Hlásiť každú zmenu by pri kontrole každých 10 minút bol spam;
prahová logika („hlás od 15 minút") by zas vyžadovala parsovať textové pole,
ktorého formát API negarantuje.

### Varovanie Play Protect

Pri inštalácii sa ukáže „Play Protect hasn't seen an app from this developer
before". Je to normálne pre každú sideloadovanú aplikáciu a odstránilo by to len
vydanie cez Google Play.
