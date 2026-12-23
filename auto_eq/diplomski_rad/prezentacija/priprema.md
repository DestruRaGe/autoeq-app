# Priprema za odbranu — pojmovi, princip rada i moguća pitanja

Automatska korekcija frekvencijskog odziva audio sistema primenom digitalne obrade signala · Stefan Škrivan, RA 116/2022 · odbrana: četvrtak 24.09.2026. u 10:30, NTP415 · komisija: prof. dr Željko Kanović (predsednik), prof. dr Srđan Vukmirović (član), prof. dr Filip Kulić (mentor)

Kako koristiti ovaj dokument:

- Deo 1 su brojke i činjenice koje treba znati napamet — pročitaj ih uveče pre odbrane.
- Deo 2 je princip rada: ako u glavi imaš lanac „signal → snimak → odziv → korekcija → izvoz", možeš da odgovoriš na skoro svako pitanje.
- Deo 3 je rečnik — ako neko pita „šta je X", tu je objašnjenje u dve-tri rečenice i šta X znači baš u tvom projektu.
- Delovi 4–6 su rezultati, ograničenja i dalji razvoj — ono što komisija najčešće pita („šta ste dobili", „šta ne radi", „šta biste dodali").
- Deo 7 su moguća pitanja sa kratkim odgovorima. Deo 8 su saveti za samu odbranu.
- Komisija neće gledati kod. Nazivi biblioteka su tu samo da znaš šta si koristio ako pitaju „u čemu je rađeno" — nikad ne ulazi u kod sam od sebe.

## 1. Brzi podsetnik — brojke koje treba znati

| Stavka | Vrednost | Zašto baš to |
|---|---|---|
| Opseg analize | 20 Hz – 20 kHz | čujni opseg; ISO opsezi pokrivaju tačno njega |
| ISO opsezi | 31 (trećina oktave) ili 10 (oktava) | rezolucija koju ekvilajzer stvarno može da podesi |
| Q faktor filtara | 4,32 (31 opseg) · 1,41 (10 opsega) | širina jedne trećine oktave, odnosno jedne oktave — susedni filtri se seku na −3 dB |
| Svip | 10 Hz → 0,98·fs/2; trajanje 5–15 s (podrazumevano 10); 1–3 ponavljanja | ivice svipa van opsega analize; duži svip = više energije po frekvenciji |
| Prozor impulsnog odziva | 5 ms pre pika, 300 ms posle; Hanov rep na poslednjih 25 % | izbacuje izobličenja (pre pika), obuhvata odjek sobe, uklanja nepoznato kašnjenje |
| Velčova metoda | Hanov prozor, segment 4096 odabiraka, 50 % preklapanje | pri 48 kHz segment ≈ 85 ms, rezolucija ≈ 11,7 Hz; usrednjavanje smanjuje varijansu |
| Izglađivanje | Gausovo, σ = 0,8 opsega (≈ 0,27 oktave pri 31 opsegu) | uklanja uske artefakte merenja |
| Granice korekcije | rezovi do −12 dB; pojačanja 0 / 3 / 6 dB (podrazumevano 6) | svako pojačanje košta Preamp, tj. glasnoću |
| Preamp | −(najveće pojačanje) − 0,5 dB; 0 dB ako nema pojačanja | sprečava digitalno zasićenje |
| Ciljna kriva „room" | −1 dB po oktavi, 0 dB oko 1 kHz | blago opadajuća — većini slušalaca prijatnija od ravne |
| Tipovi zvučnika (donja – gornja granica) | sa vuferom 20 Hz – 20 kHz · polični 60 Hz – 20 kHz · bez vufera 200 Hz – 16 kHz · vrlo mali 300 Hz – 16 kHz | ispod donje granice nema pojačanja + rez 6 dB po oktavi |
| Zona nivoa snimanja | dobro: −24 do −6 dBFS (vršno); ispod = pretiho, iznad = preglasno | ni šum, ni zasićenje |
| Amplituda test-signala | 0,5 (= −6 dBFS rezerve) | zaštita od zasićenja na izlazu |
| GraphicEQ (Wavelet) | 127 tačaka, 20 – 19 871 Hz, mreža f_i = int(20 · 1,0563^i) | mora biti tačno ta mreža, inače Wavelet odbija fajl |
| eqMac | 10 klizača: 32, 64, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz; ručni unos | nema parametarski uvoz, uvoz fajla mu ne radi |
| Verifikacija tačnosti | filtar y(n) = x(n) + 0,7·y(n−1); pojačanje basa 20·log10(1/0,3) ≈ 10,46 dB | analitički poznat odziv umesto zvučnika |
| Greška merenja | svip: srednja 0,21 dB, najveća 0,66 dB · ružičasti šum: < 0,01 dB | obe daleko ispod praga čujnosti (≈ 1 dB) |
| Dekonvolucija sama za sebe | ravno u granicama 1,6 dB (50 Hz – 15 kHz) | provera samog postupka |
| Test sa šumom (SNR → greška) | +17,5 / +6,8 / −2,3 / −12,3 / −23,2 dB → svip 0,20 / 0,20 / 0,24 / 0,40 / 0,96 dB; šum 0,02 / 0,15 / 0,55 / 2,12 / 2,58 dB | svip robustan u buci, zato je podrazumevan |
| Preamp test (zvučnik monitora) | bez zaštite (pojačanje ±12 dB, prva verzija) → Preamp −12,5 · opcija +6 → −6,5 · +3 → −3,5 · 0 → 0,0 dB | aplikacija nudi samo 0/3/6; „samo rezovi" daje 12,5 dB glasniji sistem |
| Test na laptopu | odziv od −58 dB (20 Hz) do +21 dB (sredina); korekcija na −12 dB u 15 od 31 opsega | ilustruje problem normalizacije |
| Provera na soundbaru | snimci pre/posle: 500 Hz – 1 kHz i 8 – 10 kHz niže za nekoliko dB, ispod 125 Hz nepromenjeno · ponovno merenje iz aplikacije: RMS korekcije 5,35 → 4,90 dB (ekvilajzer zaobiđen) | |
| 10 vs 31 opsega | ≈ 1 dB prosečne razlike, 4–6 dB u gornjem delu opsega | koristiti 31; 10 samo kad EQ ima 10 klizača |
| Softver | Python 3.10+, ≈ 2 600 linija, 14 datoteka; NumPy, SciPy, sounddevice, matplotlib, tkinter | |
| Osvežavanje trake nivoa | ≈ 16 puta u sekundi (svakih 60 ms) | |

## 2. Kako sistem radi — korak po korak

### 2.1 Ideja u jednoj rečenici

Pustimo kroz zvučnike signal čiji spektar tačno znamo, snimimo mikrofonom šta je stiglo, pa je razlika između puštenog i snimljenog spektra odziv sistema (zvučnik + prostorija + mikrofon); korekcija je ono što treba dodati da bi taj odziv ličio na željenu (ciljnu) krivu.

> Ako te pitaju „šta ste zapravo uradili" — ovo je odgovor. Sve ostalo su detalji kako je svaki korak izveden.

### 2.2 Lanac signala

```
test-signal → DAC → zvučnik → prostorija → mikrofon → ADC → snimak
snimak + poznati test-signal → procena odziva po ISO opsezima (nulta srednja vrednost)
korekcija = ciljna kriva − odziv → izglađivanje → asimetrične granice → granice zvučnika → Preamp
→ izvoz: parametarski (Peace / Equalizer APO) · lista za eqMac · GraphicEQ (Wavelet)
```

Važno: aplikacija ne filtrira zvuk u realnom vremenu — ona meri i računa parametre; sam ekvilajzer (Equalizer APO, eqMac, Wavelet) primenjuje filtre na sistemski zvuk.

### 2.3 Korak 1 — provera nivoa (Check Level)

- Aplikacija otvori istovremeno ulaz i izlaz zvučne kartice (dupleks tok), pušta ružičasti šum u petlji i na svakih 60 ms izmeri vršni i RMS nivo na mikrofonu, u dBFS.
- Traka ima tri zone: ispod −24 dBFS pretiho (snimak bi bio blizu šuma mikrofona), −24 do −6 dBFS dobro, iznad −6 dBFS preglasno (rizik zasićenja ulaza ili izobličenja zvučnika).
- Korisnik okreće sistemsku glasnoću dok ne dođe u zelenu zonu. Zašto: merenje je tačno samo ako je snimak ni zagušen šumom ni zasićen — to je najčešća greška korisnika pa je automatizovana.

### 2.4 Korak 2 — merenje

- Aplikacija za izabrani mikrofon prvo proba frekvencije odabiranja (podrazumevanu uređaja, pa 44,1 / 48 / 96 kHz …) i broj kanala (mono ako može) dok operativni sistem ne prihvati kombinaciju — zato radi sa bilo kojim mikrofonom.
- Test-signal se generiše na toj frekvenciji odabiranja: eksponencijalni sinusni svip (podrazumevano) ili ružičasti šum, trajanja 5–15 s, amplitude 0,5 (−6 dBFS rezerve), sa kratkim fade-in/fade-out da nema „klikova".
- Reprodukcija i snimanje idu istovremeno kroz istu zvučnu karticu (playrec) — stimulus i snimak dele isti takt, pa su vremenski poravnati.
- Posle snimanja: ukloni se jednosmerna komponenta (DC, česta kod jeftinih mikrofona) i proveri da snimak nije tišina (vršna vrednost ispod ≈ −100 dBFS → greška „mikrofon isključen ili pogrešan").
- Svako od 1–3 ponavljanja se obrađuje nezavisno do krive odziva, a krive se usrednje.

### 2.5 Korak 3 — od snimka do odziva

Svip (Farinina metoda):

1. Napravi se inverzni filtar: vremenski obrnut svip pomnožen eksponencijalno opadajućom anvelopom, koja kompenzuje to što svip ima −3 dB po oktavi (provodi jednako vremena u svakoj oktavi, pa mu spektar opada kao ružičasti šum).
2. Snimak se konvoluira sa inverznim filtrom (računski preko FFT: množenje spektara) → dobija se impulsni odziv sistema. Glavni pik je linearni odziv; harmonijska izobličenja se pojavljuju pre pika (osobina eksponencijalnog svipa).
3. Oko pika se iseče prozor: 5 ms pre, 300 ms posle, sa Hanovim gašenjem na kraju. Time se izbacuju izobličenja, obuhvata odjek prostorije i uklanja nepoznato kašnjenje reprodukcije/snimanja — pik je gde je pik, bez obzira na latenciju.
4. FFT prozoriranog segmenta → amplituda u dB (20·log10) → interpolacija na ISO centralne frekvencije u logaritamskom frekvencijskom prostoru → oduzme se srednja vrednost (ostaje samo oblik odziva).

Ružičasti šum:

1. Velčovom metodom se proceni spektralna gustina snage (PSD) i snimka i stimulusa (Hanov prozor, segmenti od 4096 odabiraka, 50 % preklapanje, periodogrami se usrednje).
2. Obe krive se interpolišu na ISO opsege i oduzmu u dB: odziv = snimak − stimulus. Nema potrebe za vremenskim poravnanjem jer je šum stacionaran.
3. Oduzme se srednja vrednost.

Zašto nulta srednja vrednost: apsolutni nivo zavisi od glasnoće, udaljenosti i osetljivosti mikrofona — nepoznat je i nebitan; korekciji treba samo oblik.

### 2.6 Korak 4 — korekcija

1. Ciljna kriva: ravna (0 dB svuda) ili „room" (−1 dB po oktavi oko 1 kHz — bas malo podignut, visoki malo spušteni).
2. Korekcija = cilj − odziv, opseg po opseg.
3. Gausovo izglađivanje (σ = 0,8 opsega): uklanja uske skokove koji su artefakt merenja.
4. Asimetrične granice: rezovi do −12 dB, pojačanja do 0 / 3 / 6 dB. Razlog: Preamp = −(najveće pojačanje) − 0,5 dB, pa svako pojačanje utišava ceo sistem; a pojačavanje onoga što zvučnik ne može da reprodukuje samo troši snagu i izaziva izobličenje. „0 dB — samo rezovi" daje Preamp 0 dB i najglasniji izlaz.
5. Granice upotrebljivog opsega zvučnika: ispod donje granice (npr. 200 Hz za zvučnik monitora) nema pojačanja i dodaje se rez od 6 dB po oktavi naniže (do −12 dB); iznad gornje granice nema pojačanja. Tip zvučnika daje početne granice, korisnik ih može promeniti.
6. Prikaz: izmereni odziv (koralno), ciljna kriva (tirkizno), korekcija (žuto), osenčena zona ispod donje granice.

### 2.7 Korak 5 — izvoz

- Parametarski (Equalizer APO / Peace, Windows): linija „Preamp: −X dB" pa po jedan filtar po opsegu: „Filter n: ON PK Fc f Hz Gain g dB Q q" (PK = peaking). Filtri sa |pojačanje| < 0,1 dB se izostavljaju. Q = 4,32 za 31 opseg, 1,41 za 10.
- eqMac (macOS): eqMac nema parametarski uvoz (Advanced EQ je grafički sa 10 oktavnih klizača, a uvoz fajla mu ne radi), pa se korekcija interpoliše na tih 10 frekvencija i prikaže kao lista vrednosti za ručni unos.
- GraphicEQ (Wavelet, Android): jedna linija „GraphicEQ: f g; f g; …" sa 127 tačaka na fiksnoj AutoEq mreži. Format nema Preamp, pa se cela kriva pomeri tako da joj je vrh na 0 dB (sve postaju rezovi) — bez zasićenja.
- Fajl se može sačuvati ili kopirati u clipboard; pre toga se vidi pregled sadržaja.

### 2.8 Alternativni režim — referentni profil

- Na kartici „Reference System" snimi se (ili učita WAV) zvuk sistema čiji zvuk korisnik smatra dobrim; spektar po ISO opsezima se sačuva kao JSON profil.
- Na ciljnom sistemu se snimi isti materijal i korekcija = referentni spektar − spektar ciljnog sistema.
- Posebnost: pošto su oba snimka istim mikrofonom, obojenost mikrofona se u oduzimanju potire. Slabost: oba snimka moraju biti istog sadržaja (isti šum ili ista muzika), a bez poznatog stimulusa tačnost je manja.

### 2.9 Kako je program organizovan (bez koda)

| Deo | Uloga | Biblioteke |
|---|---|---|
| audio_capture | uređaji, probanje frekvencije odabiranja, istovremena reprodukcija i snimanje, traka nivoa, učitavanje WAV-a | sounddevice (PortAudio), SciPy (wavfile), NumPy |
| dsp | test-signali, dekonvolucija, Velč, ISO opsezi, ciljne krive, izglađivanje, granice | NumPy (FFT), SciPy (signal.welch, ndimage.gaussian_filter1d) |
| eq_export | tri izlazna formata, Preamp, GraphicEQ mreža, eqMac lista | NumPy |
| gui (app, tab_target, tab_reference, tab_export, recorder_widget, plot_helpers, ui_thread, paths) | prozor sa karticama, grafici, niti | tkinter/ttk, matplotlib (ugrađen u tkinter) |

- Merenje i provera nivoa rade u posebnoj niti, pa se prozor ne „zaledi"; rezultati se vraćaju u glavnu nit preko reda (queue) koji glavna nit prazni svakih 50 ms — jer tkinter sme da se dira samo iz glavne niti.
- Sloj obrade ne zavisi od interfejsa, pa se testira bez zvučnika (tako je rađena verifikacija).
- Radi na Windowsu i macOS-u (razvoj i provera na macOS-u).

## 3. Rečnik pojmova

### 3.1 Zvuk i nivoi

**Frekvencija, oktava, trećina oktave.** Frekvencija je broj oscilacija u sekundi (Hz). Oktava je udvostručenje frekvencije (100 → 200 Hz je jedna oktava, isto kao 5 → 10 kHz). Trećina oktave je odnos 2^(1/3) ≈ 1,26. Sluh percipira visinu logaritamski — zato su ose grafika i ISO opsezi logaritamski. U projektu: 31 opseg po trećinu oktave od 20 Hz do 20 kHz.

**Decibel (dB).** Logaritamska mera odnosa: za snage 10·log10(P1/P2), za amplitude 20·log10(A1/A2). +6 dB ≈ dvostruka amplituda, +10 dB ≈ desetostruka snaga i otprilike „dvostruko glasnije". Razlika od 1 dB je oko praga čujnosti. U projektu: sve krive su u dB; PSD se pretvara sa 10·log10, amplituda spektra sa 20·log10 — obe su isto jer je snaga proporcionalna kvadratu amplitude.

**dBFS (decibels relative to full scale).** Nivo digitalnog signala u odnosu na najveću vrednost koju odabirak može da ima. 0 dBFS je maksimum — iznad toga signal se seče (zasićenje); −6 dBFS je polovina amplitude, −20 dBFS desetina. U projektu: traka nivoa pokazuje vršni nivo u dBFS, zona „dobro" je −24 do −6 dBFS; test-signal je na −6 dBFS; tišina se detektuje ispod ≈ −100 dBFS.

**dB SPL.** Nivo zvučnog pritiska u vazduhu, u odnosu na 20 µPa (prag sluha). Za SPL treba kalibrisan mikrofon — aplikacija ga nema i zato meri samo relativni odziv (oblik), ne apsolutnu glasnoću.

**Vršni (peak) i RMS nivo.** Vršni = najveća trenutna vrednost, RMS = efektivna vrednost (koren srednjeg kvadrata), mera snage. Vršni štiti od zasićenja, RMS govori o glasnoći. Traka nivoa prati vršni.

**Zasićenje (clipping).** Kad signal pređe 0 dBFS, odabirci se seku na maksimum — nastaje grubo izobličenje. Pojačanje ekvilajzera može da izbaci signal iznad 0 dBFS; zato postoji Preamp.

**Rezerva (headroom).** Razmak do zasićenja. Test-signal ima 6 dB rezerve; Preamp dodaje 0,5 dB rezerve.

**SNR — odnos signal/šum.** 10·log10(P_signal/P_šum). Pozitivan: signal jači od šuma; negativan: šum jači. −23 dB znači da je šum po snazi oko 200 puta jači od signala. U projektu: test u kom je u snimak dodavan sintetički šum rastuće snage; SNR je računat iz snaga.

**Šum prostorije (pozadinski šum).** Saobraćaj, ventilatori, klima, računar. Stacionaran je i širokopojasan, pa liči na ružičasti šum — zato metoda sa šumom u buci greši, a svip ne.

**Dinamički opseg.** Razlika između najglasnijeg i najtišeg što sistem može da prenese; kod 16-bitnog zvuka ≈ 96 dB.

### 3.2 Sistemi i odzivi

**Frekvencijski (amplitudski) odziv.** Koliko sistem pojača ili priguši svaku frekvenciju; crta se u dB preko logaritamske frekvencijske ose. Idealan zvučnik ima ravan odziv. U projektu: to je ono što se meri i koriguje; fazni odziv se ne obrađuje.

**Bodeov dijagram.** Amplituda u dB i faza u stepenima, obe preko log frekvencije. Izmereni odziv u radu je upravo amplitudski Bodeov dijagram lanca zvučnik–prostorija–mikrofon. (Korisno reći komisiji iz automatike.)

**LTI sistem (linearan, vremenski invarijantan).** Sistem opisan konvolucijom sa impulsnim odzivom; u frekvencijskom domenu množenjem sa prenosnom funkcijom. Zvučnik i prostorija se pri umerenim nivoima ponašaju približno kao LTI — što merenje i pretpostavlja.

**Impulsni odziv h(n).** Odziv sistema na jedinični impuls. Njegova Furijeova transformacija je frekvencijski odziv. U projektu: dobija se dekonvolucijom svipa; 300 ms posle pika je odjek prostorije.

**Konvolucija.** y(n) = Σ x(k)·h(n−k): izlaz je „razmazan" ulaz kroz impulsni odziv. U frekvencijskom domenu je to množenje spektara — zato se računa preko FFT (brže).

**Dekonvolucija.** Obrnut postupak: iz izlaza i poznatog ulaza dobiti impulsni odziv. U projektu: konvolucija snimka sa inverznim filtrom svipa.

**Prenosna funkcija H(z), H(e^jΩ).** Odnos izlaza i ulaza u z-domenu; smenom z = e^(jΩ) dobija se frekvencijski odziv. Pojačanje: g(Ω) = 20·log10|H(e^jΩ)|.

**Rezonanca, sobni modovi.** Prostorija ima stojeće talase na frekvencijama koje zavise od dimenzija (npr. 4 m → 43 Hz); na njima nastaju vrhovi i rupe koji zavise od pozicije. Vrhovi se mogu ublažiti ekvilajzerom, rupe (poništavanja) suštinski ne.

**Obojenost.** Odstupanje odziva od ravnog koje se čuje kao karakter zvuka (mukao, oštar, „nazalan"). Mikrofon ima svoju obojenost koja ulazi u svako merenje.

**Identifikacija sistema.** Određivanje modela sistema iz merenja ulaza i izlaza. Ovaj rad je neparametarska identifikacija u frekvencijskom domenu: svip = širokopojasna pobuda (kao chirp), dekonvolucija = procena impulsnog odziva, Velč = spektralna analiza.

**Latencija (kašnjenje).** Vreme od reprodukcije do snimka (baferi zvučne kartice, put zvuka). Nepoznato i različito po uređaju; rešeno tako što se prozor postavlja oko pika impulsnog odziva.

### 3.3 Digitalna obrada signala

**Odabiranje (sampling), frekvencija odabiranja fs.** Kontinualni signal se meri u jednakim vremenskim razmacima; fs = 44,1 kHz (CD) ili 48 kHz (uobičajeno u računarima). Obavlja ga AD konvertor zvučne kartice, aplikacija samo prihvata koju fs uređaj podržava.

**Nikvist–Šenonova teorema.** Signal se može verno rekonstruisati samo ako je fs > 2·f_max. Nikvistova frekvencija fs/2 je najviša predstavljiva (24 kHz pri 48 kHz). U projektu: svip ide do 0,98·fs/2.

**Aliasing.** Ako u signalu ima komponenti iznad fs/2, one se „preklope" na niže frekvencije i ne mogu se naknadno ukloniti. Sprečava ga anti-aliasing filtar pre AD konvertora — ugrađen u zvučnu karticu.

**Kvantizacija, dubina bita.** Svaki odabirak se zaokruži na jednu od 2^N vrednosti; 16 bita → ≈ 96 dB dinamičkog opsega, 24 bita → ≈ 144 dB. Aplikacija radi sa float vrednostima [−1, 1], WAV učitava 8/16/24/32-bitne.

**DTFT, DFT, FFT.** DTFT je Furijeova transformacija diskretnog signala — kontinualna i periodična po frekvenciji. DFT je njena diskretizacija u N tačaka (računljiva). FFT (Kuli–Taki, 1965) je brz algoritam za DFT: O(N·log N) umesto O(N²). Rezolucija DFT je fs/N. U projektu: FFT u dekonvoluciji i u Velčovoj metodi.

**Curenje spektra (leakage).** DFT nad konačnim segmentom podrazumeva periodično ponavljanje; ako se segment ne završava „glatko", energija curi u susedne frekvencije. Smanjuje se prozorskim funkcijama.

**Prozorske funkcije.** Segment se množi funkcijom koja glatko ide u nulu na krajevima. Pravougaoni prozor: najuži glavni luk, ali bočni lukovi samo −13 dB (jako curenje). Hanov: glavni luk dvostruko širi, bočni −31 dB, opadaju 18 dB/okt — dobar opšti izbor. Hemingov: −42 dB, ali opadaju sporo (6 dB/okt). Blekmanov: −58 dB, najširi glavni luk. U projektu: Hanov u Velčovoj metodi, na fade-in/out svipa i na repu impulsnog odziva.

**Periodogram.** Procena PSD iz jednog segmenta: |DFT|²/N. Sam za sebe ima veliku varijansu (šumovit je) — zato Velč.

**Velčova metoda (1967).** Signal se seče na segmente koji se preklapaju 50 %, svaki se prozorira (Han), izračuna periodogram i usrednje. Usrednjavanje smanjuje varijansu za faktor ≈ broj segmenata, po cenu rezolucije (segment od 4096 → 11,7 Hz pri 48 kHz). Za 10 s snimka to je ≈ 230 segmenata.

**PSD — spektralna gustina snage.** Kako je snaga signala raspoređena po frekvencijama (W/Hz, odnosno dB). Ružičasti šum ima PSD ∝ 1/f.

**Interpolacija u log-frekvencijskom prostoru.** PSD ima tačke na linearno raspoređenim frekvencijama (svakih 11,7 Hz — ispod 100 Hz retko, iznad 10 kHz previše gusto). Vrednost na ISO centru se dobija linearnom interpolacijom po log10(f), tako da je greška ravnomerna po oktavama.

**Gausovo izglađivanje.** Konvolucija niza po opsezima sa Gausovim jezgrom (σ = 0,8 opsega): vrednost svakog opsega postaje težinski prosek suseda. Uklanja skokove u jednom opsegu, ne menja široke oblike.

**Usrednjavanje ponavljanja.** Šum merenja je slučajan, odziv nije: prosek N merenja smanjuje šum procene (varijansa ≈ 1/N).

**Normalizacija na nultu srednju vrednost.** Od krive se oduzme prosek preko svih opsega; ostaje samo oblik. Nedostatak: kod zvučnika bez basa niski opsezi obaraju prosek i „podižu" ostatak (vidi ograničenja).

### 3.4 Test-signali

**Beli šum.** Jednaka snaga po hercu (ravna PSD); po oktavi energija raste (svaka viša oktava ima dvostruko više herca), pa zvuči „svetlo". Osnov za ružičasti.

**Ružičasti šum.** PSD ∝ 1/f: jednaka energija po oktavi, kako sluh percipira — zvuči „uravnoteženo". U projektu se generiše tako što se spektar belog šuma pomnoži sa 1/√f (amplituda) i vrati u vreme (inverzni FFT). Prednost: stacionaran, ne treba poravnanje. Mana: ne razlikuje se od šuma prostorije.

**Eksponencijalni sinusni svip (Farina, 2000).** Ton čija frekvencija raste eksponencijalno od f1 do f2 za vreme T: f(t) = f1·(f2/f1)^(t/T). Provodi jednako vremena u svakoj oktavi (spektar −3 dB/okt). Prednosti: sva energija u jednoj frekvenciji u svakom trenutku (odličan SNR), a posle dekonvolucije harmonijska izobličenja se odvoje od linearnog odziva (pojavljuju se pre glavnog pika). U projektu: podrazumevani signal, 10 Hz → 0,98·fs/2, fade-in 20 ms, fade-out 5 ms.

**Inverzni filtar.** Vremenski obrnut svip sa eksponencijalnom anvelopom e^(−t·ln(f2/f1)/T) koja kompenzuje −3 dB/okt. Svip konvoluiran sopstvenim inverznim filtrom daje (skoro) jedinični impuls — proverio sam: spektar ravan u granicama 1,6 dB od 50 Hz do 15 kHz.

**Prozoriranje impulsnog odziva.** 5 ms pre pika (dozvoli malo „pre-ringinga"), 300 ms posle (obuhvati rane refleksije i deo odjeka), Hanov rep na poslednjih 25 % da odsecanje ne razmaže spektar. Kraći prozor = manje šuma ali gubi bas rezoluciju (300 ms ≈ 3,3 Hz), duži = više šuma.

**Harmonijska izobličenja.** Zvučnik pri glasnoj reprodukciji dodaje umnoške frekvencije (2f, 3f …). Kod eksponencijalnog svipa ti umnošci posle dekonvolucije padaju pre glavnog pika, pa ih prozor odbaci — merenje ostaje linearno.

### 3.5 Ekvilizacija

**ISO 266 (Acoustics — Preferred frequencies).** Standard koji definiše centralne frekvencije za akustička merenja kao geometrijsku progresiju oko 1000 Hz, zaokružene na „lepe" vrednosti: 20, 25, 31,5, 40, 50, 63, 80, 100, 125, 160, 200, 250, 315, 400, 500, 630, 800, 1000, 1250, 1600, 2000, 2500, 3150, 4000, 5000, 6300, 8000, 10000, 12500, 16000, 20000 Hz (trećine oktave) i 31,5 – 16000 Hz po oktavi (10 opsega). Iste frekvencije koriste svi grafički ekvilajzeri i analizatori, pa je korekcija odmah primenljiva.

**Grafički vs parametarski ekvilajzer.** Grafički: fiksne frekvencije i širine, korisnik pomera klizače (eqMac, Wavelet GraphicEQ). Parametarski: za svaki filtar se zadaju frekvencija, pojačanje i Q (Equalizer APO / Peace). Aplikacija generiše parametarski skup na ISO frekvencijama — u praksi ekvivalent grafičkog, ali precizniji.

**Parametarski (peaking, PK) filtar, biquad.** IIR filtar drugog reda koji podiže ili spušta nivo u okolini centralne frekvencije f0, za G dB, širine određene sa Q. Koeficijenti po „Audio EQ Cookbook" (Bristow-Johnson): ω0 = 2πf0/fs, α = sin(ω0)/(2Q), A = 10^(G/40); b0 = 1+αA, b1 = −2cos ω0, b2 = 1−αA, a0 = 1+α/A, a1 = −2cos ω0, a2 = 1−α/A. Stabilan za sve razumne G i Q (polovi unutar jedinične kružnice). Filtre primenjuje ekvilajzer, ne aplikacija.

**IIR i FIR.** FIR: bez povratne sprege, uvek stabilan, može linearnu fazu, ali dugačak (stotine–hiljade koeficijenata za bas). IIR: sa povratnom spregom, kratak i efikasan (biquad = 5 koeficijenata), faza nelinearna, stabilnost treba obezbediti. Ekvilajzeri koriste IIR biquad-e.

**Q faktor.** Q = f0 / širina opsega (između −3 dB tačaka). Za trećinu oktave širina je f0·(2^(1/6) − 2^(−1/6)) ≈ 0,232·f0 → Q ≈ 4,32; za oktavu 0,707·f0 → Q ≈ 1,41. Viši Q = uži filtar. Sa ovim Q susedni filtri se seku na −3 dB i zajedno daju glatku krivu.

**Ciljna kriva.** Oblik koji želimo posle korekcije. Ravna: 0 dB svuda (teorijski ideal). Room: −1 dB po oktavi (bas malo jači, visoki malo tiši) — Olive i Welti (Harman) pokazali su da većina slušalaca to preferira; ravna zvuči tanko i oštro u prostoriji.

**Korekcija.** correction(f) = target(f) − measured(f). Gde sistem „štrči", korekcija je rez; gde mu nedostaje, pojačanje.

**Asimetrične granice.** Rezovi dublji (do −12 dB), pojačanja mala (0/3/6 dB). Razlog u Preamp-u i u fizici zvučnika (vidi 2.6).

**Preamp.** Globalno utišanje pre filtara: −(najveće pojačanje) − 0,5 dB. Bez njega pojačanje od +6 dB na glasnom mestu daje zasićenje. Zato „samo rezovi" = Preamp 0 dB = najglasnije.

**Granice upotrebljivog opsega.** Ispod frekvencije koju membrana može da reprodukuje pojačanje daje samo mehaničko zujanje (membrana udara u granice hoda) i troši snagu; zato nema pojačanja i dodaje se rez 6 dB/okt naniže — rasterećenje zvučnika.

**GraphicEQ format.** „GraphicEQ: 20 −10,1; 21 −8,4; …" — 127 parova na mreži AutoEq projekta (f_i = int(20·1,0563^i)). Wavelet proverava mrežu i odbija fajl ako nije tačna. Nema Preamp → kriva se pomeri da joj je maksimum 0 dB.

**Referentni profil.** JSON sa ISO opsezima i spektrom (psd_db) referentnog sistema. Poredi se sa spektrom ciljnog sistema; mikrofon se potire.

### 3.6 Softver i platforme

**Python.** Izabran zbog naučnih biblioteka (NumPy/SciPy imaju FFT, Velč, interpolaciju, filtriranje) i brzog razvoja; performanse nisu problem jer se obrada radi jednom, ne u realnom vremenu.

**NumPy.** Nizovi i FFT (np.fft.rfft/irfft), interpolacija (np.interp), statistika.

**SciPy.** scipy.signal.welch (Velčova PSD), scipy.ndimage.gaussian_filter1d (izglađivanje), scipy.io.wavfile (WAV).

**sounddevice / PortAudio.** Python omotač oko PortAudio biblioteke: nabrajanje uređaja, provera podržanih podešavanja, playrec (istovremena reprodukcija i snimanje), dupleks tok sa callback funkcijom za traku nivoa. Radi na Windowsu i macOS-u.

**matplotlib.** Grafici, ugrađeni u tkinter prozor; log osa.

**tkinter / ttk.** Standardna Python biblioteka za GUI; ttk stilovi za tamnu temu. Sme da se koristi samo iz glavne niti — zato red (queue) za rezultate iz radnih niti.

**threading, queue, json, wave.** Niti za merenje; red za bezbednu komunikaciju; JSON za profile; WAV učitavanje.

**Equalizer APO.** Besplatan, otvorenog koda; instalira se kao APO (Audio Processing Object) u Windows audio stek — obrađuje sav sistemski zvuk, pa nema zaobilaženja. Čita config.txt sa Preamp i Filter linijama.

**Peace.** Grafički interfejs za Equalizer APO; uvozi parametarski fajl.

**Wavelet.** Android aplikacija za ekvilizaciju slušalica/zvučnika; koristi AutoEq bazu; uvozi GraphicEQ.

**eqMac.** Besplatan ekvilajzer za macOS; pravi virtuelni audio uređaj kroz koji provlači zvuk — aplikacija koja pušta direktno na fizički uređaj ga zaobilazi (otud lekcija iz provere). Advanced = 10 klizača.

**AutoEq (Pasanen).** Projekat sa bazom mernih odziva hiljada slušalica i alatom koji iz njih računa korekciju; definisao je formate koje čitaju Peace i Wavelet. Ne meri — koristi gotova merenja.

**Dirac Live, Audyssey, Sonarworks.** Komercijalni sistemi za korekciju prostorije/monitoringa: mere sa kalibrisanim mikrofonom na više pozicija, koriguju i fazu, ali su vezani za licencu i podržane uređaje.

**REW (Room EQ Wizard).** Besplatan, moćan merni alat koji ume i da generiše filtre za Equalizer APO. Razlika: namenjen je stručnim korisnicima (mnogo podešavanja, ručno dodeljivanje filtara), dok je cilj ovog rada „jedno dugme" i sopstvena implementacija DSP lanca u nastavne svrhe. Ako te pitaju za REW — pošteno priznaj da postoji, i naglasi razliku.

**Bluetooth kodeci (SBC, AAC, aptX).** Komprimuju zvuk i seku najviše frekvencije; korekcija iznad te granice ne može da vrati ono što nije ni preneto.

## 4. Rezultati — kako ih objasniti

### 4.1 Verifikacija na poznatom sistemu

- Problem: pravi odziv zvučnika ne znamo, pa ne možemo da kažemo koliko merenje greši.
- Rešenje: test-signal je propušten kroz digitalni filtar sa analitički poznatim odzivom umesto kroz zvučnik: y(n) = x(n) + 0,7·y(n−1) — rekurzivni (IIR) filtar prvog reda koji naglašava bas. |H| = 1/|1 − 0,7·e^(−jΩ)|: na najnižim frekvencijama 1/0,3 → +10,46 dB, kod Nikvista 1/1,7 → −4,6 dB; ukupno oko 15 dB raspona — dobar test preko celog opsega.
- Rezultat: svip srednja apsolutna greška 0,21 dB (najveća 0,66 dB), ružičasti šum ispod 0,01 dB. Prag čujnosti razlike u nivou je oko 1 dB.
- Zašto je šum tačniji od svipa u tišini: kod šuma se snimak i stimulus obrađuju identičnim postupkom pa se greške postupka potiru; kod svipa prozoriranje impulsnog odziva i konačna dužina dekonvolucije unose malo odstupanje — 0,21 dB.

### 4.2 Ponašanje u šumu

- U snimak iz 4.1 dodavan je sintetički, nisko-frekvencijski obojen šum rastuće snage; SNR računat iz snaga.
- Tabela: u tišini obe metode odlične; sa porastom šuma greška metode sa šumom raste brzo (2,12 dB pri −12 dB, 2,58 dB pri −23 dB), svip ostaje ispod 1 dB i pri −23 dB.
- Objašnjenje: metoda sa šumom poredi snage — šum prostorije se sabira sa stimulusom i ne može se razdvojiti. Kod svipa dekonvolucija sabija svu energiju stimulusa u kratak impuls, dok nekorelisani šum ostaje razmazan po celom zapisu i najvećim delom pada van prozora od 300 ms.
- Zaključak: svip je podrazumevan; posebno bitan za tihe zvučnike koje ne smemo glasno terati.

### 4.3 Ograničenje pojačanja i glasnoća

- Zvučnik monitora bez vufera: bez zaštite (prva verzija aplikacije, pojačanje dozvoljeno koliko i rez, ±12 dB) korekcija traži +12 dB na krajevima (koje zvučnik ne reprodukuje) → Preamp −12,5 dB → sve pretiho, membrana zuji. Sadašnja aplikacija tu opciju više ne nudi — samo 0 / 3 / 6 dB.
- Tabela +12/+6/+3/0 dB → Preamp −12,5/−6,5/−3,5/0,0 dB. „Samo rezovi" + granica 200 Hz: puna glasnoća, bez zujanja, vrhovi uklonjeni — najbolje za male zvučnike.

### 4.4 Provera na soundbaru

- Merenje svipom (3 ponavljanja, pojačanje do 3 dB), korekcija primenjena u eqMac-u (10 opsega).
- Ponovno merenje iz aplikacije nije pokazalo promenu (RMS preostale korekcije 5,35 → 4,90 dB; opseg 8 kHz i dalje traži −10 dB) → ekvilajzer nije bio u putanji test-signala (macOS, virtuelni uređaj).
- Posebna provera snimcima mikrofonom pre/posle uključivanja ekvilajzera: nivo niži za nekoliko dB na 500 Hz – 1 kHz i 8–10 kHz, nepromenjen ispod 125 Hz — po znaku i rasporedu odgovara korekciji; razlika jasno čujna.
- Pouka: automatska provera ima smisla samo kad je potvrđeno da test-signal prolazi kroz ekvilajzer.

### 4.5 10 vs 31 opsega

Na soundbaru razlika ≈ 1 dB u proseku, 4–6 dB u gornjem delu — na pragu čujnosti i iznad. Sa 10 opsega kriva se „razvlači" iz 10 čvorova i izglađivanje postaje 0,8 oktave umesto 0,27. Zaključak: 31 opseg, osim kad ekvilajzer fizički ima 10 klizača.

## 5. Ograničenja i kako bih ih rešio

| Ograničenje | Zašto postoji | Kako bih rešio |
|---|---|---|
| Obojenost mikrofona ulazi u merenje | mikrofon je deo mernog lanca; ponavljanjem istim mikrofonom se ne može odvojiti | kalibracioni fajl mikrofona (proizvođači ga daju kao tabelu f/dB): oduzeti ga od izmerenog odziva. Delimično: „samo rezovi" i gornja granica pojačanja; potpuno: referentni profil (mikrofon se potire) |
| Normalizacija na srednju vrednost | kod zvučnika bez basa nedostajući opsezi obaraju prosek i podižu ostatak krive iznad cilja (laptop: −12 dB u 15 od 31 opsega) | srednju vrednost računati samo preko upotrebljivog opsega zvučnika (između donje i gornje granice) — mala izmena, veliki efekat |
| Jedna pozicija mikrofona | odziv u sobi zavisi od mesta (sobni modovi) | više merenja na različitim pozicijama oko mesta slušanja, usrednjavanje snaga (prostorno usrednjavanje, kao komercijalni sistemi) |
| Samo amplituda | faza zavisi od pozicije i kašnjenja; ekvilajzeri primenjuju samo amplitudske IIR filtre | FIR korekcija sa linearnom ili minimalnom fazom kroz konvolver (Equalizer APO ima Convolver); zahteva pažljivo merenje faze |
| Ekvilajzer mora biti u putanji signala | eqMac je virtuelni uređaj koji se zaobilazi; Bluetooth kodeci seku opseg | provera „loopback": pre verifikacije pustiti kratak test i proveriti da li se korekcija vidi; upozoriti korisnika; žična veza za merenje |
| 31 filtar umerenog Q ne ispravlja uske rezonance | trećina oktave je gruba za sobne modove Q > 10 | dodatni uski filtri sa automatskim Q na detektovanim vrhovima (parametarski EQ to dozvoljava), uz limit dubine |
| Sobne rupe (poništavanja) se ne mogu popuniti | destruktivna interferencija — pojačanje ne pomaže, samo troši snagu | ne pojačavati rupe (algoritam već ograničava pojačanje); rešenje je pozicija zvučnika/slušaoca |
| Pretpostavka linearnosti | pri velikoj glasnoći zvučnik izobličuje | traka nivoa + svip odbacuje harmonike; meriti umereno glasno |
| Metoda sa šumom koristi odnos auto-spektara | šum na izlazu se sabira sa signalom (pristrasna procena) | H1 estimator: unakrsni spektar ulaz–izlaz podeljen auto-spektrom ulaza (scipy.signal.csd) — nekorelisani šum se u proseku potire; uz to koherencija γ²(f) kao mera kvaliteta merenja po frekvenciji |
| Različiti taktovi ulaza i izlaza (npr. USB mikrofon + ugrađena kartica) | dva oscilatora → spor pomak (drift) | za 10 s zanemarljivo; za duže svipove kompenzacija drifta ili isti uređaj za oba smera |

## 6. Šta bi moglo da se doda i kako bih to uradio

1. **Kalibracioni fajl mikrofona.** Učitati tekstualnu tabelu (frekvencija, dB), interpolisati na ISO opsege i oduzeti od izmerenog odziva pre računanja korekcije. Jedno dugme „Load mic calibration". Nekoliko desetina linija.
2. **Normalizacija samo preko upotrebljivog opsega.** Umesto proseka svih 31 opsega, prosek između donje i gornje granice zvučnika. Ispravlja sistematsku grešku kod malih zvučnika.
3. **Više pozicija mikrofona.** Dugme „dodaj poziciju": svaka pozicija = jedno merenje; usrednjavanje u linearnoj snazi (ne u dB) daje reprezentativan odziv za zonu slušanja.
4. **Automatska verifikacija.** Posle primene korekcije ponovo izmeriti i prikazati preostalu grešku (RMS u dB) — uz prethodni test da signal zaista prolazi kroz ekvilajzer (npr. kratak svip sa i bez ekvilajzera, poređenje).
5. **H1 estimator i koherencija.** Zameniti odnos auto-spektara unakrsnim spektrom (robusnost na šum) i prikazati koherenciju — opsezi sa niskom koherencijom se ne koriguju ili se koriguju manje.
6. **Nove ciljne krive.** Harman kriva (za slušalice), podesiv nagib, „kućna" kriva; učitavanje ciljne krive iz fajla.
7. **FIR / konvolucioni izvoz.** Iz željene korekcije napraviti impulsni odziv (minimum-phase FIR) i izvesti WAV za Equalizer APO Convolver — omogućava i faznu korekciju i finiju rezoluciju.
8. **Uski filtri za sobne rezonance.** Automatska detekcija vrhova (širina, visina) i dodavanje parametarskih filtara sa većim Q, uz ograničenje dubine.
9. **Stereo / po kanalu.** Meriti levi i desni zvučnik posebno (svip kroz jedan kanal), generisati odvojene korekcije (Equalizer APO podržava Channel: L / R).
10. **Direktan upis u Equalizer APO config.txt.** Na Windowsu preskočiti ručni uvoz u Peace.
11. **Analizator u realnom vremenu (RTA).** Prikaz spektra mikrofona uživo — pomaže pri postavljanju zvučnika.
12. **Mobilna verzija.** Telefon ima mikrofon i zvučnik na istom uređaju; Android aplikacija (isti DSP lanac) koja rezultat direktno šalje Wavelet-u.
13. **Sačuvani projekti / istorija merenja.** Snimke i krive čuvati sa datumom, poređenje pre/posle.

## 7. Moguća pitanja komisije i odgovori

### 7.1 Opšta i koncept

P: Šta je cilj rada, u jednoj rečenici?
O: Aplikacija koja običnim mikrofonom izmeri frekvencijski odziv audio sistema, izračuna korekciju prema ciljnoj krivoj i izveze je u format koji besplatni ekvilajzeri direktno primenjuju — bez stručnog znanja korisnika i bez dodatne opreme.

P: Koji je konkretan problem koji rešavate?
O: Nijedan realan audio sistem nema ravan odziv (prostorija, mali zvučnici), ekvilajzeri postoje i besplatni su, ali ne mere ništa — korisnik mora sam da izmeri i ručno unese desetine parametara. Automatska rešenja postoje samo za slušalice (AutoEq, iz baze) ili komercijalno (Dirac, Audyssey).

P: Šta je novo ili vaš doprinos?
O: Spajanje celog lanca u jednu aplikaciju za proizvoljan zvučnik i mikrofon; praktične „zaštite" (asimetrične granice, granice zvučnika, kontrola nivoa) koje su se pokazale jednako važnim kao tačnost; verifikacija na sistemu sa poznatim odzivom i poređenje test-signala u šumu.

P: Zašto Python?
O: NumPy i SciPy imaju FFT, Velčovu metodu, interpolaciju i filtriranje; sounddevice radi sa bilo kojom zvučnom karticom na Windowsu i macOS-u; brz razvoj. Performanse nisu problem — obrada traje delić sekunde i radi se jednom, filtriranje u realnom vremenu radi ekvilajzer.

P: Ko je ciljni korisnik?
O: Svako ko ima laptop/računar sa zvučnicima ili soundbar i želi bolji zvuk bez merne opreme; i student koji hoće da vidi DSP koncepte u praksi.

P: Postoji li nešto slično? (REW?)
O: Da — REW je besplatan i moćan, ali namenjen stručnim korisnicima: mnogo podešavanja, ručno dodeljivanje filtara, obično uz kalibrisan mikrofon. Ovde je cilj automatizacija u nekoliko klikova i sopstvena implementacija DSP lanca. Komercijalni sistemi (Dirac, Audyssey) su vezani za licencu i uređaje.

P: Kako je rad povezan sa predmetom Primena DSP u upravljanju?
O: Direktno primenjuje odabiranje i Nikvistovu teoremu, DFT/FFT, prozorske funkcije i curenje, spektralnu procenu (Velč), konvoluciju/dekonvoluciju i impulsni odziv LTI sistema, IIR filtre (biquad). U suštini je to neparametarska identifikacija sistema u frekvencijskom domenu — izmereni odziv je Bodeov amplitudski dijagram lanca.

### 7.2 Merenje

P: Zašto svip, a ne šum?
O: Svip u svakom trenutku ima svu energiju na jednoj frekvenciji, pa dekonvolucija sabija stimulus u kratak impuls, a šum prostorije ostaje razmazan i uglavnom van prozora — greška ostaje ispod 1 dB i pri SNR −23 dB. Metoda sa šumom ne razlikuje šum prostorije od stimulusa: pri −12 dB greši preko 2 dB. Uz to svip odvaja harmonijska izobličenja.

P: Zašto onda uopšte ružičasti šum?
O: Jednostavniji je, stacionaran (ne treba poravnanje), u tihim uslovima tačniji (< 0,01 dB), i pogodan za referentni profil. Ostavljen je kao opcija.

P: Šta je eksponencijalni svip i zašto eksponencijalni, a ne linearni?
O: Frekvencija raste eksponencijalno, pa signal provodi jednako vremena u svakoj oktavi — energija raspoređena kako sluh i ISO opsezi rade (više vremena za bas). Linearni svip bi većinu vremena proveo u visokim frekvencijama. Eksponencijalni ima i osobinu da se harmonici posle dekonvolucije odvoje pre glavnog pika.

P: Kako radi dekonvolucija?
O: Snimak se konvoluira sa inverznim filtrom — vremenski obrnutim svipom sa eksponencijalnom anvelopom koja kompenzuje −3 dB/okt. Konvolucija se računa u frekvencijskom domenu (FFT, množenje, inverzni FFT). Rezultat je impulsni odziv sistema; njegova FFT daje frekvencijski odziv.

P: Kako ste rešili kašnjenje između reprodukcije i snimanja?
O: Reprodukcija i snimanje idu istovremeno kroz istu zvučnu karticu, a preostalo kašnjenje nije važno: prozor se postavlja oko pika impulsnog odziva — gde god pik bio. Kod šuma poravnanje nije potrebno jer se porede snage stacionarnog signala.

P: Zašto prozor od 5 ms pre i 300 ms posle pika?
O: 5 ms pre — dozvoljava blago „zvonjenje" pre pika, a odbacuje izobličenja koja stižu ranije. 300 ms posle — obuhvata rane refleksije i deo odjeka prostorije (koje slušalac čuje), a odbacuje kasniji šum. Duži prozor = više šuma; kraći = gubi rezoluciju basa (300 ms ≈ 3 Hz).

P: Zašto Hanov prozor?
O: Dobar kompromis: bočni lukovi −31 dB i opadaju 18 dB/okt, glavni luk umereno širok. Pravougaoni curi previše (−13 dB), Blekmanov ima preširok glavni luk. Han je standardni izbor za spektralnu procenu.

P: Šta je Velčova metoda i zašto nju, a ne jedan FFT celog snimka?
O: Jedan periodogram ima ogromnu varijansu — šumovit je. Velč seče signal na segmente sa 50 % preklapanja, prozorira ih i usrednjava periodograme: varijansa pada ≈ sa brojem segmenata (oko 230 za 10 s), po cenu rezolucije (11,7 Hz). Za merenje odziva po trećinama oktave rezolucija je i više nego dovoljna.

P: Šta je SNR i kako ste ga računali u testu?
O: Odnos snage korisnog signala i snage šuma u dB: 10·log10(Ps/Pn). U testu je u snimak dodavan sintetički, nisko-frekvencijski obojen šum poznate snage, pa je SNR sračunat iz snaga.

P: Zašto je greška svipa 0,21 dB, a šuma skoro 0 — nije li svip lošiji?
O: U tišini jeste malo lošiji: prozoriranje impulsnog odziva i konačna dužina dekonvolucije unose malo odstupanje; kod šuma se stimulus i snimak obrađuju identično, pa se greške potiru. Ali 0,21 dB je pet puta ispod praga čujnosti, a u realnim uslovima sa šumom svip je daleko bolji.

P: Kako ste proverili tačnost bez poznatog zvučnika?
O: Test-signal je propušten kroz digitalni filtar sa analitički poznatim odzivom (y(n) = x(n) + 0,7·y(n−1), +10,46 dB na basu, −4,6 dB kod Nikvista) i izmerena kriva upoređena sa teorijskom po svim opsezima.

P: Zašto ste izabrali baš taj filtar?
O: Jednostavan, odziv se izračuna analitički, a ima raspon od oko 15 dB preko celog opsega — dovoljno strm da bi greška merenja bila vidljiva.

P: Kako utiče mikrofon na merenje?
O: Njegov odziv ulazi u svako merenje isto kao odziv zvučnika i ne može se odvojiti bez kalibracije. Jeftini mikrofoni naglašavaju sredinu (govor), pa korekcija naginje sečenju sredine. Odbrana: „samo rezovi", mala pojačanja; potpuno rešenje: kalibracioni fajl ili referentni profil gde se mikrofon potire.

P: Šta ako je u sobi bučno?
O: Svip to u velikoj meri toleriše (ispod 1 dB pri −23 dB SNR). Dodatno: više ponavljanja se usrednjava, a korisnik dobija upozorenje o nivou. Kod šuma kao stimulusa buka direktno kvari rezultat.

P: Šta je dBFS i zašto −24 do −6?
O: Nivo u odnosu na maksimum digitalne skale. Ispod −24 dBFS snimak je blizu šuma mikrofona; iznad −6 dBFS je rizik zasićenja ulaza i izobličenja zvučnika. Zona između je bezbedna za oba.

P: Zašto amplituda test-signala 0,5?
O: −6 dB rezerve da ni izlaz ne uđe u zasićenje pri punoj sistemskoj glasnoći.

P: Radi li merenje u stereo?
O: Test-signal ide kroz oba zvučnika (mono), meri se sistem kao celina na poziciji mikrofona. Odvojena korekcija po kanalu je jedan od pravaca daljeg rada.

P: Šta ako mikrofon i zvučna kartica imaju različite taktove?
O: Kod 10-sekundnih svipova pomak takta je zanemarljiv; za duge svipove bi trebalo kompenzovati drift ili koristiti isti uređaj za oba smera.

### 7.3 Korekcija

P: Zašto 31 opseg po trećinu oktave?
O: To je standardna rezolucija ekvilajzera i akustičkih merenja (ISO 266) i približno prati kritične opsege sluha. Finije nema smisla — ekvilajzer to ne može da primeni, a sobne rezonance se ionako ne mogu verno ispraviti.

P: Šta je ISO 266?
O: Standard „Acoustics — Preferred frequencies": definiše centralne frekvencije kao geometrijsku progresiju oko 1 kHz, zaokružene na standardne vrednosti (…, 800, 1000, 1250, 1600, …). Iste frekvencije koriste svi grafički ekvilajzeri, pa je korekcija odmah primenljiva.

P: Šta je Q faktor i zašto 4,32?
O: Q = centralna frekvencija / širina opsega na −3 dB. Za trećinu oktave širina je oko 0,232·f0, pa je Q ≈ 4,32; za oktavu 1,41. Sa tim Q susedni filtri se seku na −3 dB i njihov zbir daje glatku krivu bez „talasanja".

P: Kakav je filtar u pitanju?
O: Parametarski peaking filtar — IIR drugog reda (biquad) po Audio EQ Cookbook formulama, sa parametrima f0, G, Q. Aplikacija računa parametre, ekvilajzer (Equalizer APO) primenjuje filtar u realnom vremenu.

P: Da li su ti filtri stabilni?
O: Da — cookbook formule daju polove unutar jedinične kružnice za realne vrednosti Q i pojačanja; koristi ih ceo audio svet.

P: Zašto ne FIR filtar?
O: Ekvilajzeri koje ciljam primenjuju IIR parametarske/grafičke filtre. FIR bi za bas tražio hiljade koeficijenata i konvolver; ima prednost linearne faze — to je pravac daljeg rada (Equalizer APO ima Convolver).

P: Šta je Preamp i zašto −(max) − 0,5?
O: Pozitivno pojačanje filtra može da izbaci glasan signal iznad 0 dBFS — zasićenje. Preamp globalno utiša za najveće pojačanje plus 0,5 dB rezerve, pa nijedan filtar ne prelazi 0 dBFS. Zato „samo rezovi" ima Preamp 0 dB.

P: Zašto asimetrične granice: −12 dB rez, samo 0/3/6 dB pojačanje?
O: Rez uklanja vrhove i ne košta ništa; pojačanje košta Preamp (glasnoću) i troši snagu na frekvencije koje zvučnik možda ne reprodukuje. Merenje na zvučniku monitora: u prvoj verziji, bez granice (pojačanje ±12 dB kao rez), Preamp −12,5 dB; sa „samo rezovi" 0 dB — 12,5 dB glasnije, a vrhovi i dalje uklonjeni. Zato aplikacija sada nudi samo 0 / 3 / 6 dB.

P: Šta je „room" kriva i zašto −1 dB po oktavi?
O: Blago opadajuća ciljna kriva: bas malo jači, visoki malo tiši. Istraživanja preferencija (Olive, Welti) pokazuju da većina slušalaca to voli više od savršeno ravne, koja u prostoriji zvuči tanko i oštro. −1 dB/okt oko 1 kHz je umeren, uobičajen nagib.

P: Zašto izglađivanje i zašto σ = 0,8?
O: Pojedinačni opseg može da „iskoči" zbog šuma ili uske rezonance koju filtar ionako ne može da isprati. Gausovo jezgro sa σ = 0,8 opsega (≈ 0,27 oktave) uklanja takve skokove, a ne dira široke oblike. Vrednost je izabrana empirijski.

P: Šta radi granica upotrebljivog opsega?
O: Ispod frekvencije koju zvučnik može da reprodukuje pojačanje daje samo zujanje membrane i troši snagu; zato tamo nema pojačanja i dodaje se rez 6 dB po oktavi naniže. Tip zvučnika daje početne granice (npr. 200 Hz za monitor bez vufera).

P: Može li se ekvilajzerom ispraviti sobna rezonanca?
O: Vrh (stojeći talas) delimično da — umerenim rezom. Rupa nastala poništavanjem ne — pojačanje samo troši snagu; rešava se pozicijom zvučnika ili slušaoca. Zato algoritam ograničava pojačanja.

P: Zašto se korekcija ne primenjuje u samoj aplikaciji?
O: Da bi delovala na sav sistemski zvuk (muzika, video, igre) mora da bude u audio steku sistema — to rade Equalizer APO, eqMac i Wavelet. Aplikacija je merni i računski alat; dupliranje ekvilajzera ne bi imalo smisla.

P: Šta je GraphicEQ format i zašto 127 tačaka?
O: Format iz AutoEq projekta koji Wavelet uvozi: parovi frekvencija–pojačanje na fiksnoj geometrijskoj mreži (20·1,0563^i, zaokruženo), 127 tačaka od 20 do 19 871 Hz. Wavelet proverava mrežu i odbija fajl ako nije tačna. Nema Preamp, pa se kriva pomera da joj je vrh na 0 dB.

P: Zašto eqMac ima ručni unos?
O: eqMac nema parametarski uvoz — njegov napredni EQ je grafički sa 10 oktavnih klizača — a uvoz fajla mu ne radi (poznate greške). Korekcija se interpoliše na tih 10 frekvencija i ispiše kao lista; ukucavanje 10 brojeva je jedini pouzdan put.

P: Kolika je razlika 10 i 31 opsega?
O: Na soundbaru oko 1 dB u proseku, 4–6 dB u gornjem delu — sa 10 čvorova kriva se razvlači i izglađivanje postaje tri puta šire. Zato 31; 10 samo kad ekvilajzer fizički ima 10 klizača.

P: Šta je referentni profil?
O: Snimak sistema čiji zvuk korisnik voli, sačuvan kao spektar po opsezima. Ciljni sistem se snimi sa istim materijalom i koriguje ka tom spektru. Prednost: isti mikrofon u oba snimka se potire.

### 7.4 Rezultati i ograničenja

P: Šta ste dobili — koji su glavni rezultati?
O: Tačnost merenja 0,21 dB (svip) na sistemu sa poznatim odzivom; svip zadržava grešku ispod 1 dB i pri SNR −23 dB; „samo rezovi" daje 12,5 dB glasniji sistem nego neograničena korekcija; na soundbaru snimci pre/posle potvrđuju promenu tačno u korigovanim opsezima, razlika jasno čujna.

P: Zašto ponovno merenje iz aplikacije nije pokazalo korekciju?
O: Na macOS-u eqMac je virtuelni izlazni uređaj; test-signal iz aplikacije je išao direktno na fizički uređaj, pa ekvilajzer nije bio u putanji. Sistemska reprodukcija (muzika) ide kroz eqMac — što su potvrdili snimci mikrofonom pre i posle. Pouka: verifikacija zahteva prethodnu proveru putanje signala.

P: Kako ste znali da korekcija zaista radi?
O: Snimci mikrofonom pre i posle: nivo pao u opsezima gde je zadat rez (500 Hz – 1 kHz, 8–10 kHz), nepromenjen ispod 125 Hz gde korekcije nije bilo; i subjektivno, razlika je očigledna.

P: Koja su najveća ograničenja?
O: Obojenost mikrofona (bez kalibracije), normalizacija na srednju vrednost kod zvučnika bez basa, jedna pozicija mikrofona, samo amplituda (ne faza), zavisnost od toga da ekvilajzer bude u putanji, i rezolucija od 31 filtra za uske rezonance.

P: Šta je problem sa normalizacijom?
O: Odziv se svodi na nultu srednju vrednost preko svih opsega. Kod laptopa, koji ispod 100 Hz ne svira (−58 dB na 20 Hz), ti opsezi obore prosek i podignu ostatak krive iznad cilja — korekcija je otišla na −12 dB u 15 od 31 opsega. Rešenje: prosek samo preko upotrebljivog opsega.

P: Zašto niste korigovali fazu?
O: Faza zavisi od pozicije mikrofona i kašnjenja, ciljni ekvilajzeri primenjuju samo amplitudske IIR filtre, a slušna osetljivost na fazu je mnogo manja nego na amplitudu. Fazna korekcija zahteva FIR/konvolver — dalji rad.

P: Šta biste uradili drugačije da počinjete ponovo?
O: Odmah H1 estimator sa koherencijom umesto odnosa auto-spektara, normalizaciju preko upotrebljivog opsega od početka, i proveru putanje signala pre verifikacije.

### 7.5 Dalji razvoj

P: Šta biste dodali?
O: Kalibracione fajlove mikrofona; normalizaciju preko upotrebljivog opsega; više pozicija i prostorno usrednjavanje; automatsku verifikaciju uz proveru putanje; H1 estimator i koherenciju; Harman i podesive ciljne krive; FIR/konvolucioni izvoz sa faznom korekcijom; korekciju po kanalu; mobilnu verziju.

P: Kako biste dodali kalibraciju mikrofona?
O: Učitam tabelu (frekvencija, dB) koju proizvođač daje, interpolišem je na ISO opsege i oduzmem od izmerenog odziva pre korekcije. Jedno dugme i nekoliko desetina linija.

P: Kako biste uradili više pozicija?
O: Svako merenje označim kao poziciju, snage usrednjim linearno (ne u dB) po opsezima i dobijem odziv reprezentativan za zonu slušanja; korekcija se računa iz proseka.

P: Kako biste verifikovali automatski?
O: Posle primene korekcije ponoviti merenje i prikazati preostalu grešku (RMS u dB); pre toga kratkim testom (isti signal sa i bez ekvilajzera) potvrditi da test-signal prolazi kroz ekvilajzer.

P: Da li je moguće na telefonu?
O: Da — telefon ima mikrofon i zvučnik; isti DSP lanac (NumPy nije neophodan, treba FFT) u Android aplikaciji, rezultat direktno u Wavelet. Ograničenje: kvalitet mikrofona telefona i automatsko pojačanje koje treba isključiti.

## 8. Saveti za samu odbranu

- Odgovaraj kratko: prvo zaključak u jednoj rečenici, pa jedno objašnjenje „zato što". Ne nabrajaj sve što znaš.
- Ako ne znaš tačno: „Nisam to ispitivao u radu; očekujem da bi … jer …". Bolje nego nagađanje sa sigurnošću.
- Kad pitaju o ograničenju — priznaj ga odmah i reci kako bi ga rešio (deo 5). To ostavlja najbolji utisak.
- Brojke govori sa jedinicama i kontekstom: „0,21 dB, što je pet puta ispod praga čujnosti od oko 1 dB".
- Za pitanja iz teorije (Nikvist, prozori, konvolucija) veži odgovor za mesto u aplikaciji: „… i zato svip ide do 0,98 Nikvistove frekvencije".
- Ako pitaju za kod ili biblioteke, jedna rečenica: „Python sa NumPy/SciPy za obradu, sounddevice za zvuk, tkinter za interfejs" — i vrati se na princip.
- Demonstracija uživo: merenje traje 10–20 s; ako komisija želi, ponudi je, ali je ne nameći.
- Za pitanja o konkretnim vrednostima (Q, prozor, granice, mreža za Wavelet) koristi tabelu iz dela 1 ovog dokumenta — drži ga odštampanog pored sebe.
