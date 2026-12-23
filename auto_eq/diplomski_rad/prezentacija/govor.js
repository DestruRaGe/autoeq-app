// Govor za odbranu — jedini izvor teksta koji se čita uz prezentaciju.
// Koriste ga: build_prezentacija.js (beleške u svakom slajdu) i build_govor.js (Word dokument).
// Redosled = redosled slajdova. `cue` su uputstva govorniku (ne čitaju se naglas).

module.exports = [
  {
    naslov: "Naslovna",
    tekst: `
Poštovani profesore, poštovani članovi komisije, dobar dan. Zovem se Stefan Škrivan i danas ću vam predstaviti svoj diplomski rad pod nazivom „Automatska korekcija frekvencijskog odziva audio sistema primenom digitalne obrade signala“, koji sam radio pod mentorstvom profesora Filipa Kulića.

U narednih desetak minuta ispričaću vam kako je nastala ideja, koji problem rad rešava, kako aplikacija radi, šta sam izmerio, koja su ograničenja i šta planiram dalje.
`,
  },
  {
    naslov: "Ideja",
    cue: "Kad kažeš „grafik ispred vas“, pokaži na krivu.",
    tekst: `
Ideja je nastala iz ličnog iskustva. Ista pesma zvuči potpuno drugačije na drugim zvučnim sistemima. Razlog je jednostavan: nijedan realan audio sistem nema ravan frekvencijski odziv. Prostorija u kojoj slušamo ima svoje rezonance, a pojedini opsezi zbog toga budu prenaglašeni. Sve to čujemo kao „obojen“ zvuk.

Na grafiku ispred vas je stvarno merenje zvučnika ugrađenog u monitor: ispod 60 herca on praktično ne svira, oko 300 herca ima izražen vrh, a razlika između najtišeg i najglasnijeg opsega je skoro 80 decibela.

Klasično rešenje je ekvilajzer, ali podešavanje na sluh je dugotrajno i nepouzdano — uho se brzo navikne i više ne znamo da li je zvuk bolji ili samo drugačiji.

Tu se rodilo pitanje: zašto to ne bi radio računar? Mikrofon danas imamo svi. Ako softver pusti poznat signal, snimi šta se čulo i uporedi ta dva, može sam da izračuna koliko treba spustiti ili podići svaki opseg.
`,
  },
  {
    naslov: "Problem i postojeća rešenja",
    tekst: `
Prvo sam pogledao šta već postoji — i postojeća rešenja pokrivaju samo delove problema.

Equalizer APO sa Peace interfejsom je odličan i besplatan ekvilajzer za Windows, ali ne meri ništa: korisnik mora sam da izmeri odziv i ručno unese desetine parova frekvencija i pojačanje.

AutoEq generiše korekciju automatski, ali isključivo za slušalice, i to iz gotove baze merenja — ne za vaše zvučnike u vašoj prostoriji.

Komercijalni sistemi kao što su Dirac Live ili Audyssey rade ceo posao, ali zahtevaju licencu, mernu opremu i uređaje koji ih podržavaju.

Drugim rečima, ne postoji besplatan alat koji spaja sva tri koraka — merenje, računanje korekcije i izvoz — za proizvoljan zvučnik, običnim mikrofonom, bez stručnog znanja korisnika. Upravo taj prazan prostor ovaj rad popunjava.
`,
  },
  {
    naslov: "Cilj rada",
    tekst: `
Cilj rada je zato bio jedna desktop aplikacija koja pokriva ceo postupak: merenje, analizu, korekciju i izvoz — bez stručnog znanja i bez dodatne opreme. Dovoljan je bilo koji mikrofon i zvučnici koje želimo da korigujemo.

Rezultat se izvozi u formate koje besplatni ekvilajzeri direktno prihvataju: Equalizer APO i Peace na Windowsu, eqMac na macOS-u i Wavelet na Androidu.

Pored praktičnog, rad ima i akademski cilj: da se primene koncepti digitalne obrade signala sa studija, iz predmeta Primena DSP u upravljanju. Aplikacija je napisana u Pythonu, koji smo i na predmetu koristili za primenu filtara.
`,
  },
  {
    naslov: "Kako radi — četiri koraka",
    tekst: `
Iz ugla korisnika, ceo postupak ima četiri koraka.

Prvi je provera nivoa: aplikacija pušta ružičasti šum, a traka na ekranu pokazuje da li je snimak pretih, dobar ili preglasan.

Drugi je merenje: svip od pet do petnaest sekundi, po želji dva ili tri ponavljanja koja se usrednjavaju.

Treći je korekcija: korisnik izabere ciljnu krivu, tip zvučnika i granice, i jednim klikom dobije grafik sa izmerenim odzivom, ciljem i korekcijom.

Četvrti je izvoz — kao fajl ili direktno u clipboard.

Celo merenje traje između deset i trideset sekundi, korekcija se računa trenutno, i korisnik ništa ne podešava na sluh.
`,
  },
  {
    naslov: "Merenje odziva",
    cue: "Desno je kartica za merenje — pokaži traku nivoa i grafik na dnu.",
    tekst: `
Pogledajmo malo detaljnije samo merenje — desno je kartica za merenje iz aplikacije.

Ključna stvar je da se reprodukcija i snimanje rade istovremeno, kroz istu zvučnu karticu. Time su stimulus i snimak vremenski poravnati, pa ne moramo da tražimo gde signal počinje.

Pre merenja korisnik proveri nivo. Zona „dobro“ je između minus 24 i minus 6 decibela ispod pune skale — to štiti i od prebuđenja i od pretihog snimka koji bi potonuo u šum.

Kao test-signal podrazumevano koristim eksponencijalni sinusni svip — ton koji klizi od 20 herca do 20 kiloherca. Prednost mu je što u svakom trenutku svira samo jedna frekvencija, pa se šum prostorije — saobraćaj, ventilator računara, klima — može odbaciti u obradi. Alternativa je ružičasti šum, koji je jednostavniji, ali osetljiviji na buku; to ću pokazati brojkama kod rezultata.

Više ponavljanja se usrednjava. Aplikacija sama pronađe podržanu frekvenciju odabiranja mikrofona, a detektuje i tišinu: ako je mikrofon isključen ili pogrešno izabran, prijavi grešku umesto besmislenog rezultata.
`,
  },
  {
    naslov: "Analiza i korekcija",
    cue: "Pokaži redom: koralna (izmereno), tirkizna (cilj), žuta (korekcija).",
    tekst: `
Kada imamo snimak, iz njega se dobija odziv sistema. Taj odziv se svodi na 31 standardni ISO opseg trećine oktave — jer je to rezolucija koju ekvilajzer stvarno može da podesi; finije od toga nema smisla.

Na grafiku, koralna linija je izmereni odziv — isti zvučnik monitora od malopre. Tirkizna linija je ciljna kriva: ovde blago opadajuća, takozvana „room“ kriva, za koju istraživanja preferencija slušalaca pokazuju da većini prija više nego savršeno ravna. Korisnik može izabrati i ravnu.

Korekcija je u osnovi razlika cilja i izmerenog, opseg po opseg — to je žuta linija. Ali ako bismo je primenili ovako sirovu, dobili bismo loš rezultat: pretih sistem, zujanje malih zvučnika i pojačavanje onoga što zvučnik ionako ne može da reprodukuje. Zato posle toga slede tri „zaštite“, koje su se u praksi pokazale jednako važnim kao samo merenje.
`,
  },
  {
    naslov: "Tri zaštite",
    cue: "Kod druge zaštite pokaži grafik Preamp-a desno.",
    tekst: `
Prva zaštita je izglađivanje. Ono uklanja uske vrhove koji su artefakt merenja, a ne stvarna osobina zvučnika.

Druga su asimetrične granice. Rezovi su dozvoljeni do minus 12 decibela, ali pojačanja — nula, tri ili šest decibela. Razlog: svako pojačanje mora da se plati jednako velikim negativnim Preamp-om, da ne bi došlo do zasićenja — što više pojačavamo, ceo sistem je tiši. Grafik desno pokazuje stvarno merenje zvučnika monitora. Crvena traka je stanje pre ove zaštite — u prvoj verziji je pojačanje bilo dozvoljeno koliko i rez, dvanaest decibela: korekcija je tražila plus 12 na krajevima opsega, pa je Preamp pao na minus 12 i po. Zato aplikacija sada nudi samo 0, 3 ili 6 decibela — to su tri tirkizne trake. Sa opcijom „samo rezovi“ Preamp je nula, glasnoća je puna, a izraženi vrhovi odziva su i dalje uklonjeni. Problem se, dakle, rešava spuštanjem vrhova, a ne podizanjem rupa.

Treća zaštita je upotrebljiv opseg zvučnika. Ispod donje granice — na primer 200 herca za zvučnik monitora — nema pojačanja, nego progresivni rez. Energiju koju membrana ne može da pretvori u zvuk ona pretvara u zujanje i distorziju. Tip zvučnika postavlja početne granice, a korisnik ih po potrebi menja.
`,
  },
  {
    naslov: "Izvoz — tri platforme",
    tekst: `
Poslednji korak je izvoz, i tu su podržana tri formata za tri platforme.

Za Windows — parametarski format Equalizer APO-a, koji Peace direktno učitava: jedna linija za Preamp i po jedan filtar za svaki opseg.

Za macOS — eqMac. On nema parametarski uvoz, pa aplikacija interpolira korekciju na njegovih deset opsega i prikaže listu vrednosti za ručni unos na klizače. Ista izmerena korekcija tako ostaje primenljiva i na Macu.

Za Android — Wavelet i njegov GraphicEQ format: 127 tačaka na tačno definisanoj mreži; ako mreža nije tačna, Wavelet odbija fajl. Pošto taj format nema Preamp liniju, kriva se pomera tako da joj vrh bude na nuli, čime je zasićenje isključeno.

Na kartici za izvoz korisnik vidi pregled fajla pre snimanja i može ga sačuvati ili kopirati u clipboard.
`,
  },
  {
    naslov: "Rezultati — tačnost merenja",
    cue: "Velike brojke levo, pa grafik desno: tirkiz = svip, koral = šum.",
    tekst: `
Pređimo na rezultate. Kako proveriti tačnost ako ne znamo pravi odziv zvučnika? Test-signal sam propustio kroz digitalni filtar sa poznatim, analitički izračunljivim odzivom — umesto kroz zvučnik — i izmereno uporedio sa teorijskim po svim ISO opsezima.

Svip je dao srednju grešku od 0,21 decibela, sa najvećom od 0,66. Ružičasti šum je u tihim uslovima imao grešku ispod 0,01 decibela. Oba rezultata su daleko ispod praga čujnosti, koji je oko jednog decibela.

Zatim sam dodavao šum rastuće snage, simulirajući bučnu prostoriju. Dok je tiho, obe metode su jednako tačne. Kako šum raste, greška ružičastog šuma raste brzo. Svip, s druge strane, ostaje ispod jednog decibela čak i gde je šum po snazi dvesta puta jači od signala.

Zato je svip podrazumevani test-signal u aplikaciji — što je posebno važno za tihe zvučnike koje ne smemo glasno terati.
`,
  },
  {
    naslov: "Rezultati — provereno u praksi",
    tekst: `
Aplikaciju sam proverio i na dva stvarna sistema.

Prvi je mali zvučnik ugrađen u monitor, bez vufera — primer koji ste već videli. Bez zaštite — korekcija je tražila plus 12 decibela na krajevima opsega, Preamp je pao na minus 12 i po, a membrana je zujala. Sa opcijom „samo rezovi“ i donjom granicom na 200 herca dobio sam punu glasnoću, zujanje je nestalo, a izraženi vrhovi su uklonjeni.

Drugi je soundbar u dnevnoj sobi. Tu sam napravio kontrolne snimke mikrofonom pre i posle uključivanja ekvilajzera. Nivo je pao za nekoliko decibela u opsegu od 500 herca do jednog kiloherca i oko 8 do 10 kiloherca — tačno tamo gde je korekcija zadala rezove — dok je bas ispod 125 herca ostao nepromenjen. Dakle, korekcija deluje tačno tamo gde treba. I, što je najvažnije, razlika se jasno čuje.
`,
  },
  {
    naslov: "Ograničenja",
    tekst: `
Svestan sam i ograničenja sistema.

Prvo, obojenost mikrofona: mikrofon ulazi u svako merenje i bez kalibracionog fajla se ne može odvojiti od odziva zvučnika. Odbrana su opcija „samo rezovi“ i režim referentnog profila, u kome se oba sistema mere istim mikrofonom, pa se on u oduzimanju potire.

Drugo, normalizacija na srednju vrednost: kod zvučnika bez basa nedostajući opsezi obaraju prosek i podižu ostatak krive iznad cilja. Odbrana je donja granica upotrebljivog opsega.

Treće, merimo na jednoj poziciji mikrofona, a odziv u prostoriji zavisi od mesta slušanja.
`,
  },
  {
    naslov: "Šta sledi",
    tekst: `
Dalji razvoj prirodno sledi iz tih ograničenja: podrška za kalibracione fajlove mikrofona; normalizacija samo preko upotrebljivog opsega zvučnika; merenje sa više pozicija i prostorno usrednjavanje. Automatska verifikacija ponovnim merenjem, uz prethodnu proveru da signal zaista prolazi kroz ekvilajzer; dodatne ciljne krive. I na kraju verzija za telefon — mikrofon je uvek pri ruci, pa bi se merenje i primena radili na istom uređaju.
`,
  },
  {
    naslov: "Hvala na pažnji",
    cue: "Ako komisija želi, aplikaciju možeš pokazati uživo — merenje traje desetak sekundi.",
    tekst: `
Hvala vam na pažnji. Spreman sam za pitanja.
`,
  },
];
