# Val

Lokalni predvajalnik za Android 8.0 in novejše (API 26–36, cilj 36). Vmesnik je slovenski. Aplikacija deluje brez računa, oglasov, analitike in storitev Google Play. Za spletno iskanje besedil uporablja dovoljenje `INTERNET`. Predvajanje glasbe in prikaz shranjenih besedil delujeta tudi brez povezave.

## Odpiranje in gradnja

1. V Android Studiu izberi **File → Open** in mapo z datoteko `settings.gradle.kts`.
2. V SDK Managerju namesti **Android SDK Platform 36**, **Build-Tools 36.0.0** in **Platform-Tools**. V nastavitvah Gradla nastavi **Gradle JDK 21**. Prevajanje cilja JVM 17. Za ta projekt je bil uporabljen JBR 21. Priloženi Gradle 8.13 se z JDK 25 v tem okolju ni zagnal.
3. Počakaj na Gradle Sync. Za prvi prenos orodij in odvisnosti potrebuješ internet na računalniku. Telefon ga za predvajanje ne potrebuje.
4. Izberi **Build → Build APK(s)** ali v PowerShellu v korenu projekta zaženi naslednje ukaze. Za ukazno vrstico naj `JAVA_HOME` kaže na JDK 21 in `ANDROID_HOME` na Android SDK. Android Studio lahko pot do SDK-ja zapiše tudi v lokalni `local.properties`.

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

Na macOS ali Linuxu uporabi `sh gradlew testDebugUnitTest assembleDebug`. Gradnja uporablja Android Gradle Plugin 8.13.0, Kotlin 2.2.20, Compose Material 3 1.4.0 in AndroidX Media3 1.8.0.

## Namestitev

- APK je po uspešni gradnji v **app/build/outputs/apk/debug/app-debug.apk**. Gre za razvojno izdajo, podpisano z lokalnim ključem debug.
- Kopiraj APK prek USB na telefon, ga odpri z upraviteljem datotek, po potrebi dovoli namestitev iz tega vira in izberi **Namesti**. Po namestitvi lahko dovoljenje za ta vir spet izklopiš.
- Druga možnost je povezava USB z omogočenim razhroščevanjem. Potrdi računalnik na telefonu in zaženi `adb devices`, nato `adb install -r app/build/outputs/apk/debug/app-debug.apk`. V Android Studiu lahko tudi izbereš telefon in klikneš **Run**.
- Ob posodobitvah uporabi isti podpisni ključ. Odstranitev aplikacije izbriše njeno knjižnico, sezname in nastavitve. Glasbene datoteke ostanejo na napravi.

## Prva uporaba

1. **Dovoli dostop do glasbe** vključi sistemsko knjižnico MediaStore. Pri Androidu 13 in novejšem aplikacija zahteva samo `READ_MEDIA_AUDIO`, prej `READ_EXTERNAL_STORAGE`. Za uporabo lahko izbereš tudi samo posamezne mape brez dovoljenja za sistemsko knjižnico.
2. **Za CUE, naslovnice in besedila izberi še mapo z glasbo.** V nastavitvah izberi **Dodaj mapo**, poišči nadrejeno mapo albumov v telefonu ali na kartici SD in potrdi sistemsko izbiro. Vključene so podmape. Android praviloma ne razkrije spremljevalnih datotek samo z dovoljenjem za glasbo. Če sistem ne dovoli izbire korena nosilca, izberi podmapo. Aplikacija ne zahteva popolnega dostopa do naprave.
3. Ob hladnem zagonu se naloži shranjena knjižnica in začne pregled v ozadju. S krožno puščico ga lahko ponoviš po spremembah, ponovnem priklopu kartice ali vrnitvi dovoljenja. V nastavitvah so opozorila pregleda in filter najmanjšega trajanja v sekundah. Vrednost 0 izklopi filter. Posnetki neznanega trajanja ostanejo vidni.
4. Išči po naslovu, izvajalcu ali albumu. Odpri album in izberi **Predvajaj vse** ali meni ob gumbu za dodajanje vsebine na seznam ali v vrsto. Dotik posamezne skladbe začne predvajanje na njenem mestu v prikazanem izboru. Za zaporedno predvajanje albuma izklopi mešanje.
5. Dotik spodnje vrstice odpre predvajalnik s časovnico, ponavljanjem, mešanjem, besedilom in časovnikom. V zavihkih **Seznami** in **Vrsta** uporabi meni ob skladbi za premikanje ali odstranitev. Svinčnik in koš na odprtem seznamu ga preimenujeta ali izbrišeta.
6. Predvajalnik obnavlja vrsto, skladbo, relativni položaj in načine brez samodejnega začetka po hladnem zagonu. Predvajanje, ki že teče v ozadju, se ob vrnitvi nadaljuje. Položaj se shranjuje ob dogodkih in približno vsakih pet sekund. Po nenadnem koncu procesa je lahko nekoliko starejši. Pri mešanju se shrani način, naključni vrstni red pa se lahko na novo izračuna. Časovnik velja za trenutno storitev.

## Predvajalnik

Za **Besedilo** podrsaj po naslovnici v levo, za **Pesem** pa po besedilu v desno. Lahko se tudi dotakneš zavihka. Kljukica označuje lokalno ali shranjeno besedilo. Z ikono obešalnika izbereš ozadje glede na barve naslovnice ali eno od treh stalnih ozadij.

Ko odpreš **Besedilo** za skladbo brez shranjene izbire, Val pošlje naslov in izvajalca v [LRCLIB](https://lrclib.net/docs) prek HTTPS. To velja tudi pri prehodu na naslednjo skladbo, če ostaneš na tem zavihku. Iskalni niz lahko spremeniš in se dotakneš lupe. Med možnostmi je tudi lokalno besedilo, če obstaja. Dotakni se različice za daljši predogled in potrdi z **Izberi**. Val si shrani besedilo v zasebno mapo aplikacije, ločeno za vsako skladbo CUE. Novo iskanje za shranjeno skladbo sprožiš z **Zamenjaj**. Če izbiro prekličeš, se prejšnja različica ohrani.

Srček doda skladbo na seznam **Priljubljene** ali jo odstrani z njega. Če seznam preimenuješ, naslednji dotik srčka ustvari novega. Sosednji gumbi odprejo izbiro seznama, izenačevalnik, časovnik in čakalno vrsto. Gumba ob časovnici premakneta predvajanje za deset sekund znotraj skladbe.

Izenačevalnik uporablja zvočno sejo predvajalnika Val in si zapomni nastavitve po frekvencah. Razpoložljivost in število pasov sta odvisna od naprave. Če zvočna seja še ni pripravljena, najprej zaženi predvajanje.

## Formati in lokalne datoteke

- Predvajanje uporablja [Media3 ExoPlayer](https://developer.android.com/media/media3/exoplayer/supported-formats). Osnovna formata sta MP3 in FLAC. Podprti so tudi običajni zvočni posnetki WAV PCM, M4A z AAC, AAC ADTS, Ogg Vorbis in Opus, kadar sta vsebnik in kodek na napravi podprta. Datoteka z znano končnico še ni jamstvo za uspešno dekodiranje ali iskanje. Posebne bitne globine, poškodovane datoteke, DRM, neiskalni ponudniki ter nekateri zapisi VBR lahko omejijo predvajanje ali natančnost položaja.
- Prednost ima vdelana naslovnica. Val išče tudi JPG, JPEG, PNG in WebP ob posnetku ter v podmapah Covers, Cover, Artwork, Scans, Images in Art. Prepozna imena, kot so cover, folder, front, album, albumart, naslov albuma in »01 - Front.jpg«. Če slike niso vdelane, v nastavitvah dodaj mapo z glasbo skupaj s podmapami in počakaj na konec pregleda.
- Za `Pesem.flac` sta podprta `Pesem.lrc` in `Pesem.txt`. LRC razume oznake `[mm:ss.xx]`, milisekunde, več oznak na vrstico in `[offset:...]`. Pri CUE ima prednost besedilo `02 - Naslov.lrc` ali `Naslov.lrc` s časi glede na skladbo. Pri besedilu celotne datoteke se uporablja čas albuma. Besedila brez časov so prikazana brez označevanja.
- Sistemska zbirka lahko vsebuje tudi govorne in druge zvočne posnetke. Podvojeni vnosi se združujejo po normalizirani poti in nosilcu. Ponudniki, ki poti skrivajo, ter kopije na različnih mestih lahko ustvarijo dodatne vnose. Albumi so združeni po imenu in izvajalcu albuma. Pri slabih oznakah se lahko zbirke različnih izvajalcev razdelijo.
- Če posnetek izgine, predvajalnik sporoči napako. Izberi naslednjo skladbo ali obnovi dostop in ponovi pregled. Shranjeni seznami ob nedostopni kartici obdržijo vnose. Po preimenovanju datoteke ali spremembi naslova URI bo morda treba star vnos zamenjati ali znova sestaviti vrsto.
- [Storitev MediaSessionService](https://developer.android.com/media/media3/session/background-playback) skrbi za predvajanje v ozadju in sistemske kontrole. Nabor gumbov v obvestilu in na zaklenjenem zaslonu določa sistem. Če telefon, denimo Huawei, prekine storitev, preveri upravljanje zagona in omejitve baterije za Val. Delovanja na Huawei P60 Pro nismo preverili.

## CUE

Če se album prikaže kot en dolg posnetek, na zaslonu albuma izberi **Izberi mapo za CUE** ali v nastavitvah **Dodaj mapo**. Preveri, ali sta na telefonu tako datoteka CUE kot zvočna datoteka, ki jo navaja ukaz FILE. Po pregledu se lahko ime albuma spremeni glede na TITLE. Če v glavi lista manjka PERFORMER, Val uporabi skupnega izvajalca, kadar je naveden pri vseh skladbah.

Primer za eno datoteko v isti mapi. Imena in časi so izmišljeni testni podatki.

```text
PERFORMER "Izvajalec"
TITLE "Album"
FILE "Dolgi posnetek.flac" WAVE
  TRACK 01 AUDIO
    TITLE "Prva"
    INDEX 01 00:00:00
  TRACK 02 AUDIO
    TITLE "Druga"
    INDEX 01 03:12:37
```

- Začetek je `INDEX 01` v minutah, sekundah in sličicah (75 na sekundo), zaokrožen na milisekundo. Konec je naslednji začetek v isti datoteki ali njen naravni konec. Vsak del dobi svoj [izsek Media3](https://developer.android.com/media/media3/exoplayer/media-items) in svoj identifikator. Premik, ponavljanje in nadaljevanje uporabljajo čas znotraj izseka.
- Več ukazov FILE lahko določa različne posnetke, vsak z lastno časovnico. Podprti so TRACK AUDIO, TITLE, PERFORMER, REM DISCNUMBER in INDEX 01. INDEX 00 ne ustvari dodatne skladbe. Premor pred naslednjim INDEX 01 ostane na koncu prejšnjega izseka. PREGAP in POSTGAP ne vstavljata tišine. Skriti uvod pred prvim INDEX 01 ni na seznamu. Mešani podatkovni CD-ji in vdelani listi CUE niso podprti.
- Podprti so UTF-8 z oznako BOM ali brez, UTF-16 in rezervno Windows-1250. Drugih starih kodnih strani ni mogoče zanesljivo prepoznati. Besedilne datoteke so omejene na 2 MiB. Pri napačnih znakih shrani kot UTF-8.
- Uporabi narekovaje pri presledkih. Podprte so relativne poti, podmape, pike, obe smeri poševnic in šumniki. Pri zastareli absolutni poti se išče tudi ime datoteke ob CUE ali enolično ime v knjižnici. Pri dvoumnosti popravi FILE. Samodejnega zamenjevanja končnic WAV in FLAC ni.
- Neveljaven list, manjkajoč posnetek ali nenaraščajoči časi izločijo celoten list in sprožijo opozorilo. Veljaven CUE nadomesti izvorne posnetke v knjižnici. Pri več listih za isti vir ima prednost prvi veljavni po poti. Če trajanje ni poznano, pregleda začetkov prek konca datoteke ni mogoče opraviti vnaprej. Med izseki lahko nastane kratka vrzel, vzorčno natančno brezšivno predvajanje ni zagotovljeno.

## Razvoj in preizkusi

- `Tracks.kt` vsebuje čase, podatkovni model, CUE in LRC. `Scanner.kt` združuje MediaStore in Storage Access Framework. `ValApp.kt` uporablja zasebne atomsko zapisane datoteke JSON in SharedPreferences. `MusicService.kt` upravlja Media3. Ostale datoteke Kotlin vsebujejo uporabniški vmesnik.
- `gradlew.bat testDebugUnitTest` izvede teste CUE, kodiranj, časov, vrstnega reda in LRC brez telefona. Poročilo je v `app/build/reports/tests/testDebugUnitTest/index.html`.
- `gradlew.bat connectedDebugAndroidTest` na povezanem emulatorju ali testni napravi preveri Media3 z začasnim nemim posnetkom WAV, ki ga po testu odstrani. Test pokriva pripravo v premoru, relativni položaj, prejšnjo in naslednjo skladbo, preskok po časovnici, ponovitev ter samodejni prehod. Pri uporabi testne naprave upoštevaj, da lahko Gradle po testu odstrani testirano aplikacijo.

### Preverjeno pri izdelavi

Gradnja debug, preverjanje podpisa APK in sedem enotskih testov so uspeli. Android Lint je sporočil 0 napak in 19 opozoril. Na emulatorju Android 15 (API 35) je uspel tudi instrumentacijski test Media3. Prvi poskusi na močno obremenjenih emulatorjih so se prekinili pri zagonu procesa. Na emulatorju API 36 testa nismo dokončali.

V vmesniku na API 35 smo s testnimi datotekami brez zvočnega signala preverili izbiro mape, razdelitev FLAC s CUE, vrstni red albuma, predvajanje MP3, označevanje vrstice LRC, sistemski premor v ozadju ter obnovitev skladbe pri 0:41 z mešanjem in ponavljanjem brez samodejnega zagona. Seznam z obema skladbama se je ohranil tudi po posodobitvi APK. S tem nismo preverili kakovosti zvoka, fizične SD-kartice, slušalk, odziva ob klicu ali delovanja na konkretnem telefonu.

### Ročno preverjanje na telefonu

| Korak | Pričakovan rezultat |
| --- | --- |
| Izberi mapo z enim daljšim FLAC in veljavnim CUE. | Album prikaže posamezne skladbe brez dodatnega dolgega posnetka. |
| Izberi drugo skladbo, premakni drsnik in vklopi ponavljanje ene skladbe. | Čas teče od začetka izseka, ponovitev se vrne na začetek druge skladbe. |
| Začasno ustavi, počakaj nekaj sekund, zapri in odpri aplikacijo. | Vrsta, položaj in načina so ohranjeni. Predvajanje čaka na dotik. |
| Dodaj album na seznam, premakni eno skladbo in znova zaženi telefon. | Seznam ohrani nov vrstni red. |
| Zakleni zaslon, preklopi skladbo, nato odklopi slušalke. | Sistemske kontrole upravljajo predvajanje. Ob običajnem preklopu na zvočnik se glasba ustavi. |
| Odvzemi dovoljenje ali varno odklopi SD in ponovi pregled. | Aplikacija ostane odzivna. Po obnovi dostopa in pregledu so skladbe znova na voljo. |
