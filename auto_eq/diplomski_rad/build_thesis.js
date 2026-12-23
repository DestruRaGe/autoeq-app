const fs = require("fs");
const {
  Document, Packer, Paragraph, TextRun, HeadingLevel, AlignmentType,
  Table, TableRow, TableCell, WidthType, ShadingType,
  PageBreak, TableOfContents, LevelFormat,
  Header, Footer, PageNumber, BorderStyle,
} = require("docx");

// ---------- helpers ----------

const FONT = "Calibri";

function p(text, opts = {}) {
  return new Paragraph({
    spacing: { after: 160, line: 300 },
    alignment: opts.align || AlignmentType.JUSTIFIED,
    children: [new TextRun({ text, font: FONT, size: 22, italics: opts.italics, bold: opts.bold })],
  });
}

function h1(text) {
  return new Paragraph({
    heading: HeadingLevel.HEADING_1,
    spacing: { before: 480, after: 240 },
    children: [new TextRun({ text, font: FONT })],
  });
}

function h2(text) {
  return new Paragraph({
    heading: HeadingLevel.HEADING_2,
    spacing: { before: 320, after: 160 },
    children: [new TextRun({ text, font: FONT })],
  });
}

function h3(text) {
  return new Paragraph({
    heading: HeadingLevel.HEADING_3,
    spacing: { before: 240, after: 120 },
    children: [new TextRun({ text, font: FONT })],
  });
}

function formula(text) {
  return new Paragraph({
    spacing: { before: 80, after: 160 },
    alignment: AlignmentType.CENTER,
    children: [new TextRun({ text, font: "Cambria Math", size: 22, italics: true })],
  });
}

function bullet(text) {
  return new Paragraph({
    numbering: { reference: "bullet-list", level: 0 },
    spacing: { after: 100 },
    children: [new TextRun({ text, font: FONT, size: 22 })],
  });
}

function numbered(text) {
  return new Paragraph({
    numbering: { reference: "num-list", level: 0 },
    spacing: { after: 100 },
    children: [new TextRun({ text, font: FONT, size: 22 })],
  });
}

function refItem(tag, text) {
  return new Paragraph({
    spacing: { after: 160, line: 276 },
    alignment: AlignmentType.JUSTIFIED,
    children: [
      new TextRun({ text: `[${tag}] `, font: FONT, size: 22, bold: true }),
      new TextRun({ text, font: FONT, size: 22 }),
    ],
  });
}

function cell(text, opts = {}) {
  return new TableCell({
    width: { size: opts.width || 2000, type: WidthType.DXA },
    shading: opts.header ? { type: ShadingType.CLEAR, fill: "1F2937" } : undefined,
    margins: { top: 80, bottom: 80, left: 100, right: 100 },
    children: [
      new Paragraph({
        alignment: opts.align || AlignmentType.LEFT,
        children: [
          new TextRun({
            text,
            font: FONT,
            size: 20,
            bold: !!opts.header,
            color: opts.header ? "FFFFFF" : undefined,
          }),
        ],
      }),
    ],
  });
}

function row(cells, widths, header = false) {
  return new TableRow({
    children: cells.map((t, i) => cell(t, { width: widths[i], header, align: header ? AlignmentType.CENTER : undefined })),
  });
}

function table(headerCells, rows, widths) {
  return new Table({
    width: { size: widths.reduce((a, b) => a + b, 0), type: WidthType.DXA },
    columnWidths: widths,
    rows: [row(headerCells, widths, true), ...rows.map((r) => row(r, widths))],
  });
}

function caption(text) {
  return new Paragraph({
    spacing: { before: 80, after: 240 },
    alignment: AlignmentType.CENTER,
    children: [new TextRun({ text, font: FONT, size: 18, italics: true })],
  });
}

function pageBreak() {
  return new Paragraph({ children: [new PageBreak()] });
}

function codeLine(text) {
  return new Paragraph({
    spacing: { after: 20 },
    shading: { type: ShadingType.CLEAR, fill: "1F2937" },
    children: [new TextRun({ text: text.length ? text : " ", font: "Consolas", size: 17, color: "D1FAE5" })],
  });
}

function codeBlock(lines) {
  return lines.map(codeLine);
}

function abbrevRow(abbr, expansion) {
  return new Paragraph({
    spacing: { after: 100 },
    alignment: AlignmentType.JUSTIFIED,
    children: [
      new TextRun({ text: `${abbr} `, font: FONT, size: 22, bold: true }),
      new TextRun({ text: `– ${expansion}`, font: FONT, size: 22 }),
    ],
  });
}

// Placeholder okvir za sliku (screenshot) + potpis ispod, po uzoru na
// "Slika X.Y.Z — opis" konvenciju iz FTN primera.
function figurePlaceholder(label, description) {
  return [
    new Paragraph({
      spacing: { before: 240, after: 0 },
      alignment: AlignmentType.CENTER,
      border: {
        top: { style: BorderStyle.DASHED, size: 6, color: "9CA3AF" },
        bottom: { style: BorderStyle.DASHED, size: 6, color: "9CA3AF" },
        left: { style: BorderStyle.DASHED, size: 6, color: "9CA3AF" },
        right: { style: BorderStyle.DASHED, size: 6, color: "9CA3AF" },
      },
      children: [new TextRun({
        text: `[ Ovde ubaciti sliku: ${description} ]`,
        font: FONT, size: 20, italics: true, color: "6B7280",
      })],
    }),
    caption(`${label} ${description}`),
  ];
}

// Napomena o obrascu na dnu zvaničnih listova (KDI, Zadatak)
function obrazacNote(text) {
  return new Paragraph({
    spacing: { before: 300 },
    alignment: AlignmentType.LEFT,
    children: [new TextRun({ text, font: FONT, size: 16, italics: true, color: "6B7280" })],
  });
}

// ---------- content ----------

const children = [];

// helper for a plain centered line on the cover / official pages
function coverLine(text, opts = {}) {
  return new Paragraph({
    spacing: { before: opts.before || 60, after: opts.after || 60 },
    alignment: opts.align || AlignmentType.CENTER,
    children: [new TextRun({ text, font: FONT, size: opts.size || 24, bold: opts.bold, italics: opts.italics })],
  });
}

// two-column key/value row for KDI-style tables (no header shading)
function kviRow(label, value, widths) {
  return new TableRow({
    children: [
      new TableCell({
        width: { size: widths[0], type: WidthType.DXA },
        shading: { type: ShadingType.CLEAR, fill: "F3F4F6" },
        margins: { top: 60, bottom: 60, left: 100, right: 100 },
        children: [new Paragraph({ children: [new TextRun({ text: label, font: FONT, size: 18, bold: true })] })],
      }),
      new TableCell({
        width: { size: widths[1], type: WidthType.DXA },
        margins: { top: 60, bottom: 60, left: 100, right: 100 },
        children: [new Paragraph({ children: [new TextRun({ text: value, font: FONT, size: 18 })] })],
      }),
    ],
  });
}

function kviTable(rows) {
  const widths = [2600, 6900];
  return new Table({
    width: { size: widths[0] + widths[1], type: WidthType.DXA },
    columnWidths: widths,
    rows: rows.map(([l, v]) => kviRow(l, v, widths)),
  });
}

// ============ NASLOVNA STRANA ============
// Napomena: FTN Novi Sad zvanično traži ovaj sadržaj; proveriti da li je za
// vaš fakultet potrebna ćirilica na naslovnoj strani i KDI listovima.
children.push(
  coverLine("UNIVERZITET U NOVOM SADU", { before: 400, size: 24 }),
  coverLine("FAKULTET TEHNIČKIH NAUKA U NOVOM SADU", { size: 24 }),
  coverLine("[Naziv departmana / katedre — popuniti prema smeru]", { size: 22, after: 1400 }),
  coverLine("[Ime i prezime studenta]", { size: 26, bold: true, before: 400, after: 1000 }),
  coverLine("AUTOMATSKA KOREKCIJA FREKVENCIJSKOG ODZIVA AUDIO SISTEMA", { size: 28, bold: true }),
  coverLine("PRIMENOM DIGITALNE OBRADE SIGNALA", { size: 28, bold: true, after: 600 }),
  coverLine("DIPLOMSKI RAD", { size: 30, bold: true, before: 500, after: 200 }),
  coverLine("- [Osnovne akademske studije / Master akademske studije — popuniti] -", { size: 22, italics: true, after: 1400 }),
  coverLine("Novi Sad, [2026].", { size: 22, before: 1600 }),
  pageBreak()
);

// ============ KDI — SRPSKI ============
children.push(
  coverLine("UNIVERZITET U NOVOM SADU  FAKULTET TEHNIČKIH NAUKA", { align: AlignmentType.LEFT, size: 18, bold: true, before: 0 }),
  coverLine("21000 NOVI SAD, Trg Dositeja Obradovića 6", { align: AlignmentType.LEFT, size: 18 }),
  coverLine("KLJUČNA DOKUMENTACIJSKA INFORMACIJA", { align: AlignmentType.CENTER, size: 20, bold: true, before: 200, after: 240 })
);
children.push(kviTable([
  ["Redni broj, RBR:", ""],
  ["Identifikacioni broj, IBR:", ""],
  ["Tip dokumentacije, TD:", "Monografska dokumentacija"],
  ["Tip zapisa, TZ:", "Tekstualni štampani materijal"],
  ["Vrsta rada, VR:", "Diplomski rad"],
  ["Autor, AU:", "[Ime i prezime]"],
  ["Mentor, MN:", "[Titula i ime mentora]"],
  ["Naslov rada, NR:", "Automatska korekcija frekvencijskog odziva audio sistema primenom digitalne obrade signala"],
  ["Jezik publikacije, JP:", "Srpski"],
  ["Jezik izvoda, JI:", "Srpski / Engleski"],
  ["Zemlja publikovanja, ZP:", "Republika Srbija"],
  ["Uže geografsko područje, UGP:", "Vojvodina"],
  ["Godina, GO:", "2026."],
  ["Izdavač, IZ:", "Autorski reprint"],
  ["Mesto i adresa, MA:", "Novi Sad, Trg Dositeja Obradovića 6"],
  ["Fizički opis rada, FO:\n(poglavlja/strana/citata/tabela/slika/grafika/priloga)", "13 / [popuniti] / 9 / 3 / 0 / 0 / 2"],
  ["Naučna oblast, NO:", "Elektrotehničko i računarsko inženjerstvo"],
  ["Naučna disciplina, ND:", "[popuniti prema smeru — npr. Obrada signala / Telekomunikacije / Primenjene računarske nauke]"],
  ["Predmetna odrednica / Ključne reči, PO:", "Digitalna obrada signala, frekvencijski odziv, korekcija zvuka, parametrijski ekvilajzer, Furijeova transformacija"],
  ["UDK:", "[popuniti]"],
  ["Čuva se, ČU:", "U biblioteci Fakulteta tehničkih nauka, Novi Sad"],
  ["Važna napomena, VN:", "—"],
  ["Izvod, IZ:", "U radu je opisano projektovanje i implementacija softverske aplikacije za automatsku korekciju frekvencijskog odziva audio sistema primenom Velčove metode procene spektralne gustine snage, interpolacije na ISO 1/3-oktavne pojaseve i generisanja parametrijskih IIR filtara u formatu Equalizer APO / Peace. Rešenje je realizovano u desktop (Python) i web (JavaScript) obliku, čija je numerička ekvivalentnost verifikovana."],
  ["Datum prihvatanja teme, DP:", ""],
  ["Datum odbrane, DO:", ""],
  ["Članovi komisije, KO:", "Predsednik: [popuniti]\nČlan: [popuniti]\nČlan, mentor: [popuniti]"],
]));
children.push(obrazacNote("Obrazac Q2.NA.04-05 - Izdanje 1"));
children.push(pageBreak());

// ============ KDI — ENGLESKI ============
children.push(
  coverLine("UNIVERSITY OF NOVI SAD  FACULTY OF TECHNICAL SCIENCES", { align: AlignmentType.LEFT, size: 18, bold: true, before: 0 }),
  coverLine("21000 NOVI SAD, Trg Dositeja Obradovića 6", { align: AlignmentType.LEFT, size: 18 }),
  coverLine("KEY WORDS DOCUMENTATION", { align: AlignmentType.CENTER, size: 20, bold: true, before: 200, after: 240 })
);
children.push(kviTable([
  ["Accession number, ANO:", ""],
  ["Identification number, INO:", ""],
  ["Document type, DT:", "Monographic publication"],
  ["Type of record, TR:", "Textual printed material"],
  ["Contents code, CC:", "Bachelor / Master Thesis"],
  ["Author, AU:", "[Full name]"],
  ["Mentor, MN:", "[Mentor title and name]"],
  ["Title, TI:", "Automatic Speaker Frequency Response Correction Using Digital Signal Processing"],
  ["Language of text, LT:", "Serbian"],
  ["Language of abstract, LA:", "Serbian / English"],
  ["Country of publication, CP:", "Republic of Serbia"],
  ["Locality of publication, LP:", "Vojvodina"],
  ["Publication year, PY:", "2026."],
  ["Publisher, PB:", "Author's reprint"],
  ["Publication place, PP:", "Novi Sad, Dositeja Obradovica sq. 6"],
  ["Physical description, PD:\n(chapters/pages/ref./tables/pictures/graphs/appendixes)", "13 / [fill in] / 9 / 3 / 0 / 0 / 2"],
  ["Scientific field, SF:", "Electrical and computer engineering"],
  ["Scientific discipline, SD:", "[fill in — e.g. Signal processing / Telecommunications]"],
  ["Subject/Key words, S/KW:", "Digital signal processing, frequency response, audio correction, parametric equalizer, Fourier transform"],
  ["UC:", "[fill in]"],
  ["Holding data, HD:", "The Library of Faculty of Technical Sciences, Novi Sad, Serbia"],
  ["Note, N:", "—"],
  ["Abstract, AB:", "This thesis describes the design and implementation of a software application for automatic correction of the frequency response of an audio system, using Welch's power spectral density estimation, log-frequency interpolation onto ISO 1/3-octave bands, and generation of parametric IIR filters in the Equalizer APO / Peace format. The solution is implemented both as a desktop application (Python) and a web application (JavaScript), whose numerical equivalence has been verified."],
  ["Accepted by the Scientific Board on, ASB:", ""],
  ["Defended on, DE:", ""],
  ["Defended Board, DB:", "President: [fill in]\nMember: [fill in]\nMember, Mentor: [fill in]"],
]));
children.push(obrazacNote("Obrazac Q2.NA.04-05 - Izdanje 1"));
children.push(pageBreak());

// ============ ZADATAK ZA IZRADU DIPLOMSKOG RADA ============
children.push(
  coverLine("UNIVERZITET U NOVOM SADU  FAKULTET TEHNIČKIH NAUKA", { align: AlignmentType.LEFT, size: 18, bold: true, before: 0 }),
  coverLine("21000 NOVI SAD, Trg Dositeja Obradovića 6", { align: AlignmentType.LEFT, size: 18, after: 240 }),
  coverLine("ZADATAK ZA IZRADU DIPLOMSKOG RADA", { size: 22, bold: true, after: 40 }),
  coverLine("Datum: [popuniti]      List/Listova: [popuniti]", { size: 18, after: 240 })
);
children.push(p("Vrsta studija: [Osnovne akademske studije / Master akademske studije]"));
children.push(p("Studijski program: [popuniti — naziv smera/programa]"));
children.push(p("Rukovodilac studijskog programa: [popuniti]"));
children.push(p("Student: [ime i prezime]      Broj indeksa: [popuniti]"));
children.push(p("Oblast: Elektrotehničko i računarsko inženjerstvo"));
children.push(p("Mentor: [popuniti]"));
children.push(p("NA OSNOVU PODNETE PRIJAVE, PRILOŽENE DOKUMENTACIJE I ODREDBI STATUTA FAKULTETA IZDAJE SE ZADATAK ZA DIPLOMSKI RAD, SA SLEDEĆIM ELEMENTIMA:"));
children.push(h3("NASLOV DIPLOMSKOG RADA:"));
children.push(p("AUTOMATSKA KOREKCIJA FREKVENCIJSKOG ODZIVA AUDIO SISTEMA PRIMENOM DIGITALNE OBRADE SIGNALA", { bold: true }));
children.push(h3("TEKST ZADATKA:"));
children.push(bullet("Proučiti teorijske osnove digitalne obrade signala relevantne za analizu i korekciju frekvencijskog odziva audio sistema (odabiranje, Furijeova analiza, prozorske funkcije, digitalni filtri)."));
children.push(bullet("Projektovati DSP lanac obrade koji na osnovu mikrofonskih snimaka referentnog i ciljnog audio sistema računa korekcionu krivu primenom Velčove metode procene spektralne gustine snage i logaritamske interpolacije na ISO frekvencijske pojaseve."));
children.push(bullet("Implementirati softversko rešenje u obliku desktop aplikacije i web aplikacije, sa mogućnošću snimanja i učitavanja audio zapisa proizvoljnim mikrofonom."));
children.push(bullet("Implementirati izvoz izračunate korekcije u standardni format parametrijskog ekvilajzera (Equalizer APO / Peace)."));
children.push(bullet("Izvršiti testiranje i unakrsnu verifikaciju ispravnosti implementiranog DSP algoritma."));
children.push(p("Rukovodilac studijskog programa: ____________________      Mentor rada: ____________________"));
children.push(obrazacNote("Primerak za: - Studenta;  - Mentora"));
children.push(obrazacNote("Obrazac Q2.NA.15-04 - Izdanje 1"));
children.push(pageBreak());

// ABSTRACT
children.push(
  h1("Apstrakt"),
  p("Ovaj rad opisuje projektovanje i implementaciju softverske aplikacije za automatsku korekciju frekvencijskog odziva audio sistema (zvučnika, slušalica ili kombinacije uređaj–prostorija) primenom metoda digitalne obrade signala (DSP). Aplikacija meri frekvencijski odziv referentnog sistema (čiji zvuk korisnik smatra poželjnim) i ciljnog sistema (koji treba korigovati) pomoću standardnog mikrofona, procenjuje spektralnu gustinu snage oba signala Velčovom metodom sa Hanovim prozorom, interpolira rezultat na standardizovane ISO 1/3-oktavne frekvencijske opsege, računa korekcionu krivu kao razliku nivoa u decibelima, izglađuje je Gausovim filtrom i izvozi kao skup parametrijskih (peaking) IIR filtara u formatu koji prihvataju besplatni alati Equalizer APO i Peace. Rešenje je implementirano u dva nezavisna oblika — desktop aplikacija u Python-u (Tkinter, NumPy, SciPy, sounddevice) i samostalna web aplikacija u JavaScript-u koja ne zahteva instalaciju niti server — čiji su DSP lanci obrade nezavisno implementirani i međusobno numerički verifikovani. Rad povezuje svaki korak implementacije sa odgovarajućim teorijskim konceptom iz oblasti diskretnih signala i sistema (odabiranje, Furijeova analiza, prozorske funkcije, digitalni filtri) i sa relevantnom akademskom i inženjerskom literaturom (Velčova metoda procene spektra, Kuli–Takijev FFT algoritam, Bristow-Johnsonov priručnik za projektovanje biquad filtara, ISO 266 standard, Harmanova ciljna kriva)."),
  p("Ključne reči: digitalna obrada signala, frekvencijski odziv, korekcija zvuka, parametrijski ekvilajzer, Velčova metoda, Furijeova transformacija, Equalizer APO"),
  pageBreak()
);

// TOC
children.push(
  h1("Sadržaj"),
  new TableOfContents("Sadržaj", { hyperlink: true, headingStyleRange: "1-3" })
);

// Sve do ovog mesta (naslovna, KDI x2, Zadatak, Apstrakt, Sadržaj) ide u
// prvu sekciju BEZ zaglavlja i numeracije strana; glavni tekst rada ide u
// drugu sekciju sa zaglavljem i numeracijom od 1 — kao u FTN primeru.
const frontMatter = children.splice(0, children.length);

// ============ 1. UVOD ============
children.push(h1("1. Uvod"));

children.push(h2("1.1 Motivacija i problem"));
children.push(p("Subjektivan utisak slušanja zvučničkog sistema ili slušalica u velikoj meri zavisi od akustike prostorije, pozicioniranja zvučnika i sopstvenih karakteristika pretvarača (drajvera). Frekvencijski odziv realnog audio sistema retko je ravan (“flat”) u čujnom opsegu 20 Hz–20 kHz, što dovodi do kolorisanja zvuka: pojedini frekvencijski opsezi se ističu usled rezonanci, dok su drugi prigušeni usled interferencije, ograničenja pretvarača ili akustike prostorije."));
children.push(p("Profesionalni sistemi za korekciju prostorije (Dirac Live, Audyssey MultEQ, Anthem Room Correction) rešavaju ovaj problem merenjem impulsnog odziva sistema mikrofonom i računanjem inverznog digitalnog filtra. Ovi sistemi su po pravilu komercijalni, zatvorenog izvornog koda, i zahtevaju specijalizovanu opremu ili licenciran softver. Sa druge strane, besplatan i otvoren softver Equalizer APO, uz grafički interfejs Peace, omogućava primenu parametrijske korekcije na Windows sistemu, ali ne sadrži alat za merenje i automatsko računanje potrebnih parametara filtara — korisnik mora sam da izmeri odziv (npr. u REW-u) i ručno unese desetine parova (frekvencija, pojačanje, Q faktor)."));
children.push(p("Ovaj rad polazi od pretpostavke da se prihvatljivo dobra korekcija može dobiti i bez specijalizovane merne opreme — koristeći isključivo mikrofon koji je korisnik već ima (ugrađeni mikrofon računara, USB audio interfejs ili mikrofon mobilnog telefona) — pod uslovom da je DSP lanac obrade dovoljno robustan na šum merenja, razlike u hardveru i varijabilnost snimljenog signala."));

children.push(h2("1.2 Cilj i zadaci rada"));
children.push(p("Cilj rada je projektovanje i implementacija softverskog alata koji, na osnovu dva mikrofonska snimka (referentnog i ciljnog sistema), automatski izračunava korekcionu krivu i izvozi je u format spreman za neposrednu upotrebu u Equalizer APO / Peace. Da bi se ovaj cilj ostvario, definisani su sledeći zadaci:"));
children.push(numbered("Definisati i implementirati DSP lanac obrade signala: akvizicija zvuka → procena spektralne gustine snage Velčovom metodom → interpolacija na standardizovane (ISO) frekvencijske opsege → računanje korekcije → izglađivanje → generisanje parametara filtara."));
children.push(numbered("Realizovati aplikaciju u dva nezavisna oblika — desktop aplikaciju u Python-u i web aplikaciju u JavaScript-u — kako bi rešenje bilo dostupno bez obzira na operativni sistem."));
children.push(numbered("Numerički verifikovati da obe implementacije, iako nezavisno napisane u različitim jezicima, daju identičan (ili zanemarljivo različit) rezultat nad istim ulaznim signalom."));
children.push(numbered("Obezbediti robustan rad sa proizvoljnim mikrofonom: različitim frekvencijama odabiranja, brojem kanala i formatima WAV zapisa (uključujući snimke sa mobilnih telefona)."));
children.push(numbered("Povezati svaki korak implementacije sa odgovarajućim teorijskim konceptom digitalne obrade signala i relevantnom literaturom."));

children.push(h2("1.3 Struktura rada"));
children.push(p("Poglavlje 2 sumira teorijske osnove digitalne obrade signala neophodne za razumevanje implementacije — od diskretnih signala i sistema, preko odabiranja i Furijeove analize, do prozorskih funkcija, Velčove metode i digitalnih filtara. Poglavlje 3 daje akustičku i psihoakustičku pozadinu problema korekcije zvuka. Poglavlje 4 pregleda srodna postojeća rešenja. Poglavlje 5 opisuje projektovanje aplikacije — arhitekturu, tok rada i detaljan DSP lanac obrade. Poglavlje 6 opisuje implementaciju po modulima. Poglavlje 7 opisuje testiranje i verifikaciju. Poglavlje 8 prikazuje rezultate i diskutuje ograničenja i moguća unapređenja. Poglavlje 9 sadrži zaključak."));

children.push(pageBreak());

// ============ 2. TEORIJSKE OSNOVE ============
children.push(h1("2. Teorijske osnove digitalne obrade signala"));
children.push(p("Ovo poglavlje sumira koncepte digitalne obrade signala na kojima se zasniva implementacija, uz direktno pozivanje na deo koda aplikacije u kojem je svaki koncept primenjen. Izlaganje prati redosled predavanja iz predmeta “Primena DSP u upravljanju”, koja su korišćena kao osnovni teorijski izvor za ovaj rad."));

children.push(h2("2.1 Signali i diskretni sistemi"));
children.push(p("Signal je funkcija jedne ili više nezavisno promenljivih koja nosi informaciju o stanju ili ponašanju nekog fizičkog sistema; u opštem slučaju nezavisna promenljiva ne mora biti vreme, ali je u audio primenama upravo vreme prirodna nezavisna promenljiva. Signali se dele na kontinualne x(t) i diskretne x(n), pri čemu se diskretan signal najčešće dobija odabiranjem (sampling) kontinualnog signala u ekvidistantnim vremenskim trenucima."));
children.push(p("Elementarni diskretni signali — jedinični odskočni u(n), jedinični impulsni δ(n), realni i kompleksni eksponencijalni x(n)=Ca^n i diskretni sinusoidalni signal — čine osnovu za analizu složenijih signala, jer se svaki diskretan niz može predstaviti kao suma pomerenih i skaliranih jediničnih impulsa: x(n) = Σ x(k)δ(n−k). Ovo svojstvo je ključno za izvođenje operacije konvolucije."));
children.push(p("Linearni vremenski invarijantni (LVI) sistem u potpunosti je opisan svojim impulsnim odzivom h(n) = Φ{δ(n)}. Odziv sistema na proizvoljan ulaz x(n) dobija se konvolucijom: y(n) = x(n) * h(n) = Σₖ x(k) h(n−k). U z-domenu, konvolucija prelazi u množenje Y(z) = X(z)H(z), gde je H(z) = Y(z)/X(z) funkcija prenosa sistema. Za sistem opisan diferencnom jednačinom y(n) = Σ aₖ x(n−k) − Σ bₖ y(n−k), funkcija prenosa ima oblik H(z) = Q(z⁻¹)/P(z⁻¹); ukoliko imenilac P(z⁻¹) svodi na konstantu (nema povratne sprege), sistem je nerekurzivan i naziva se FIR (Finite Impulse Response), a u suprotnom je rekurzivan, IIR (Infinite Impulse Response) sistem. Ova podela je direktno relevantna za Poglavlje 2.5, jer parametrijski filtri koje aplikacija generiše spadaju u IIR klasu."));
children.push(p("Frekvencijski odziv LVI sistema dobija se smenom z = e^{jΩ} u funkciji prenosa: H(jΩ) = H(z)|_{z=e^{jΩ}}. Amplitudska karakteristika M(Ω) = |H(jΩ)| i fazna karakteristika φ(Ω) = arg{H(jΩ)} opisuju kako sistem menja amplitudu i fazu ulaznog prostoperiodičnog signala na svakoj frekvenciji. Pojačanje sistema u decibelima definiše se kao g(Ω) = 20·log₁₀[M(Ω)] [dB]. Ova formula za pojačanje u dB je direktno onaj matematički oblik koji aplikacija koristi pri računanju korekcione krive (Poglavlje 5.4) — razlika dva nivoa u dB, izražena preko 10·log₁₀ odnosa spektralnih gustina snage, matematički je ekvivalentna izrazu 20·log₁₀ odnosa amplituda, budući da je spektralna gustina snage proporcionalna kvadratu amplitude spektra."));

children.push(h2("2.2 Odabiranje signala i Nikvist–Šenonova teorema"));
children.push(p("Diskretizacija kontinualnog signala u vremenu opisuje se izrazom x_S(k) = x(t)|_{t=kT₀}, gde je T₀ perioda odabiranja. Furijeova transformacija odabranog signala periodična je sa periodom ω₀ = 2π/T₀, što znači da se spektar originalnog kontinualnog signala ponavlja (preslikava) oko svakog umnoška frekvencije odabiranja. Ukoliko frekvencija odabiranja nije bar dvostruko veća od najviše frekvencije u spektru signala (Nikvist–Šenonov uslov f₀ > 2f_max), dolazi do preklapanja spektara — aliasinga — koje se ne može otkloniti naknadnom obradom."));
children.push(p("U kontekstu ove aplikacije, odabiranje se ne implementira eksplicitno: mikrofonski signal već stiže kroz analogno-digitalni konvertor zvučne kartice ili mobilnog telefona, koji sadrži hardverski anti-aliasing filtar i radi na fiksnoj, unapred određenoj frekvenciji odabiranja (najčešće 44 100 Hz ili 48 000 Hz). Modul audio_capture.py stoga ne implementira sopstveni filtar protiv preklapanja spektra, već se oslanja na to da je ono već obezbeđeno u hardveru uređaja za snimanje. Funkcije list_input_devices() i _probe_settings() rešavaju drugi, praktični problem — heterogenost dostupnih uređaja: svaki mikrofon prijavljuje sopstvenu podrazumevanu frekvenciju odabiranja i broj kanala, pa aplikacija sistematično isprobava kombinacije (podrazumevana frekvencija uređaja, zatim niz uobičajenih vrednosti 44100/48000/96000/32000/22050/16000/8000 Hz, sa mono pre stereo) sve dok ne pronađe konfiguraciju koju operativni sistem prihvata."));

children.push(h2("2.3 Furijeova analiza signala"));
children.push(h3("2.3.1 Furijeova transformacija diskretnih signala (DTFT)"));
children.push(p("Za diskretan niz x(n), Furijeova transformacija (DTFT) definisana je izrazom X(jΩ) = Σₙ x(n) e^{−jΩn}, gde je Ω = ωT₀ diskretna kružna učestanost. Za razliku od transformacije kontinualnog signala, X(jΩ) je periodična funkcija sa periodom 2π — direktna posledica činjenice da su diskretni sinusoidalni signali učestanosti Ω i Ω+2kπ identični."));
children.push(h3("2.3.2 Diskretna Furijeova transformacija (DFT) i FFT"));
children.push(p("Kako digitalni računari ne mogu raditi sa kontinualnim funkcijama, DTFT se u praksi mora odabrati (diskretizovati) i po frekvenciji, u N ekvidistantnih tačaka Ω_k = k·2π/N: X(k) = Σ_{n=0}^{N-1} x(n) e^{−j2πkn/N}, k=0,…,N−1 — Diskretna Furijeova transformacija (DFT). Direktno izračunavanje DFT-a zahteva O(N²) kompleksnih množenja. Kuli–Takijev algoritam (Cooley, Tukey, 1965) [C1] rekurzivno razlaže DFT dužine N na manje DFT-ove, svodeći složenost na O(N log N); ovaj algoritam, poznat kao brza Furijeova transformacija (FFT), predstavlja osnovu praktično svake savremene implementacije spektralne analize, uključujući scipy.fft (koji interno koristi scipy.signal.welch) u desktop verziji ove aplikacije i sopstvenu implementaciju radix-2 FFT algoritma napisanu u JavaScript-u za web verziju (fft() u web/index.html)."));

children.push(h2("2.4 Prozorske funkcije i Velčova metoda procene spektralne gustine snage"));
children.push(p("Realni signali (npr. mikrofonski snimak muzike ili šuma) su praktično beskonačnog trajanja i nestacionarni, pa se DFT mora primeniti nad ograničenim segmentom (prozorom) konačne dužine N. Ograničavanje signala na konačan interval matematički odgovara množenju sa pravougaonom prozorskom funkcijom w(n), što je u frekvencijskom domenu konvolucija pravog spektra signala sa spektrom prozora W(jΩ) = sin(ΩN/2)/sin(Ω/2). Bočni lukovi ove funkcije uzrokuju tzv. curenje spektra (spectral leakage) — pojavu lažnih komponenti u proceni spektra koje ne postoje u originalnom signalu."));
children.push(p("Curenje spektra se smanjuje upotrebom prozorskih funkcija sa nižim bočnim lukovima od pravougaone, po cenu širenja glavnog luka (gubitka frekvencijske rezolucije). Tabela 2.1 upoređuje standardne prozorske funkcije."));

children.push(table(
  ["Prozorska funkcija", "Širina glavnog luka", "Slabljenje 1. bočnog luka [dB]", "Opadanje lukova [dB/okt]"],
  [
    ["Pravougaona", "4π/N", "13.2", "6"],
    ["Trougaona", "8π/N", "26.6", "12"],
    ["Hanova", "8π/N", "31.2", "18"],
    ["Hemingova", "8π/N", "42.4", "6"],
    ["Blekmanova", "12π/N", "58", "18"],
  ],
  [2600, 2200, 2900, 2600]
));
children.push(caption("Tabela 2.1 — Poređenje standardnih prozorskih funkcija (prema materijalima predmeta “Primena DSP u upravljanju”)."));

children.push(p("Aplikacija koristi Hanovu (Hann) prozorsku funkciju, definisanu izrazom w_H(n) = sin²(nπ/N) = ½(1−cos(2nπ/N)), n=0,…,N−1 — dobar kompromis između širine glavnog luka i slabljenja bočnih lukova za analizu audio signala. Ovo je tačan oblik prozora koji poziv scipy.signal.welch(window='hann') koristi u dsp.compute_psd(), a njegov ekvivalent (funkcija hann() u okviru welchPsd()) nezavisno je implementiran i u JavaScript verziji."));
children.push(p("Za procenu spektralne gustine snage (Power Spectral Density, PSD) nestacionarnog signala korišćena je Velčova metoda (Welch, 1967) [W1]. Metoda deli signal na (po pravilu preklapajuće) segmente dužine N, svaki segment prozorira Hanovim prozorom, računa periodogram (kvadrat modula FFT-a, normalizovan energijom prozora) i usrednjava periodograme svih segmenata. Usrednjavanje smanjuje varijansu procene spektra po cenu smanjenja frekvencijske rezolucije — povoljan kompromis za analizu šumovitih, nestacionarnih audio signala kakvi se dobijaju mikrofonskim merenjem u realnoj prostoriji. U desktop implementaciji ovo se ostvaruje pozivom scipy.signal.welch(samples, fs=sample_rate, window='hann', nperseg=4096) (funkcija compute_psd() u dsp.py), dok web implementacija (funkcija welchPsd()) nezavisno realizuje isti postupak: segmentaciju sa 50% preklapanjem, prozoriranje, FFT po segmentu, jednostrano skaliranje spektra i usrednjavanje periodograma. Rezultujuća PSD kriva izražava se u decibelskoj skali kao L(f) = 10·log₁₀(PSD(f))."));

children.push(h2("2.5 Digitalni filtri: FIR i IIR"));
children.push(p("Kao što je uvedeno u 2.1, digitalni filtar je LVI sistem opisan funkcijom prenosa H(z) = Q(z⁻¹)/P(z⁻¹). FIR filtri (P(z⁻¹)=1) projektuju se direktnom aproksimacijom idealnog filtra (npr. metodom prozora ili frekvencijskog odabiranja) i njihova osnovna prednost je mogućnost postizanja tačno linearne fazne karakteristike, po cenu znatno višeg reda filtra u odnosu na IIR filtar uporedive amplitudske selektivnosti."));
children.push(p("Parametrijski (peaking, PK) filtar korišćen u ovom radu jeste IIR sistem drugog reda (tzv. biquad): H(z) = (b₀ + b₁z⁻¹ + b₂z⁻²)/(1 + a₁z⁻¹ + a₂z⁻²). Ovaj oblik funkcije prenosa odgovara opštem obliku sekcije drugog reda korišćenom pri korekciji fazne karakteristike IIR filtara (izraz oblika (a₂ₖ + a₁ₖz⁻¹ + z⁻²)/(1 + a₁ₖz⁻¹ + a₂ₖz⁻²)) — u praksi se svaki IIR filtar višeg reda po pravilu realizuje kao kaskada ovakvih sekcija drugog reda radi numeričke stabilnosti."));
children.push(p("Standardne formule za koeficijente PK filtra, koje interno primenjuje Equalizer APO pri izvršavanju filtra opisanog ovom aplikacijom, potiču iz opšte prihvaćenog “Audio EQ Cookbook” priručnika Roberta Bristow-Johnsona [B1]:"));
children.push(formula("ω₀ = 2πf₀/f_s,   α = sin(ω₀)/(2Q),   A = 10^(gain_dB/40)"));
children.push(formula("b₀ = 1+αA,  b₁ = −2cos(ω₀),  b₂ = 1−αA,  a₀ = 1+α/A,  a₁ = −2cos(ω₀),  a₂ = 1−α/A"));
children.push(p("gde se koeficijenti bᵢ i aᵢ potom normalizuju deljenjem sa a₀. Ova aplikacija ne implementira izvršavanje (filtriranje u realnom vremenu) PK filtra — to čini Equalizer APO tokom reprodukcije zvuka — već isključivo određuje tri parametra svakog filtra: centralnu frekvenciju f₀, pojačanje u dB i faktor dobrote (kvaliteta) Q, na osnovu izmerene korekcione krive (Poglavlje 5.4). Equalizer APO pri tome, kako bi te parametre preveo u koeficijente digitalnog filtra koji se primenjuju nad odbircima signala, interno primenjuje bilinearnu transformaciju (poznatu iz opšte teorije IIR filtara), koja analogni oblik PK filtra preslikava u z-domen bez preklapanja spektra. Ovakva podela odgovornosti — projektovanje filtra van realnog vremena (offline, u ovoj aplikaciji), a njegovo izvršavanje unutar audio steka operativnog sistema (real-time, u Equalizer APO) — uobičajena je arhitektura i u profesionalnim room-correction alatima."));
children.push(p("Faktor Q određuje širinu (propusni opseg) filtra oko centralne frekvencije: veći Q daje uži, precizniji filtar. Equalizer APO / Peace konvencija, koju ova aplikacija sledi, koristi Q = 4.32 za filtre raspoređene na 1/3-oktavnim centralnim frekvencijama i Q = 1.41 za filtre na punooktavnim frekvencijama (funkcije Q_31_BAND i Q_10_BAND u eq_export.py). Ove vrednosti biraju se tako da susedni filtri glatko preklapaju svoje −3 dB tačke, izbegavajući i praznine (nedovoljna korekcija između dva pojasa) i preklapanje sa vidljivim talasanjem (ripple) u kombinovanoj amplitudskoj karakteristici cele kaskade filtara."));

children.push(h2("2.6 Logaritamska frekvencijska interpolacija i izglađivanje"));
children.push(p("Ljudski sluh percipira visinu tona približno logaritamski (u oktavama), a ne linearno u herchima — psihoakustička motivacija detaljnije je obrazložena u Poglavlju 3.3. Iz tog razloga, funkcija interpolate_to_bands() u dsp.py interpoliše PSD krivu (dobijenu na linearno raspoređenim frekvencijskim binovima Velčove metode) na standardizovane centralne frekvencije, pri čemu se sama interpolacija (np.interp) izvodi u prostoru log₁₀(f), a ne u linearnom prostoru f — time se osigurava da je interpolaciona greška raspoređena ravnomerno po percepciono jednakim koracima, umesto da bude koncentrisana u niskofrekvencijskom području (gde bi linearna interpolacija bila najgrublja u odnosu na gustinu ISO opsega)."));
children.push(p("Nakon računanja korekcije (Poglavlje 5.4), rezultujuća kriva po ISO opsezima izglađuje se Gausovim filtrom (scipy.ndimage.gaussian_filter1d, σ=0.8 pojasa, funkcija smooth_curve()). Ovo izglađivanje matematički predstavlja konvoluciju niza korekcionih pojačanja sa Gausovim jezgrom — analogno konvoluciji y(n) = x(n) * h(n) iz Poglavlja 2.1, ali primenjeno duž frekvencijske, a ne vremenske ose. Cilj je uklanjanje lokalnih artefakata merenja (npr. uske sobske rezonance koje bi zahtevale nerazumno oštre, visoko-Q korekcije) uz očuvanje šireg trenda korekcione krive."));

children.push(pageBreak());

// ============ 3. AKUSTIKA ============
children.push(h1("3. Akustička i psihoakustička pozadina"));

children.push(h2("3.1 Frekvencijski odziv audio sistema"));
children.push(p("Frekvencijski odziv H(f) opisuje kako sistem — zvučnik, slušalice, prostorija ili njihova kombinacija — menja amplitudu (i fazu) ulaznog signala u zavisnosti od frekvencije. U praksi se meri pobuđivanjem sistema poznatim signalom (širokopojasni šum, muzika ili specijalizovan test-signal) i snimanjem odziva mikrofonom na poziciji slušaoca. Odstupanje od ravnog (flat) odziva — rezonance, provale (dips), opadanje na krajevima opsega — čujno se manifestuje kao kolorisanje zvuka: naglašen ili nedovoljan bas, oštrina ili prigušenost visokih tonova, obojenost glasa."));

children.push(h2("3.2 ISO 266 standard i 1/3-oktavni pojasevi"));
children.push(p("Standard ISO 266 [I1] definiše preferirane (standardizovane) centralne frekvencije za akustička merenja, zasnovane na geometrijskoj progresiji sa količnikom 2^(1/3) (za 1/3-oktavne pojaseve) odnosno 2 (za pune oktave), usidrenoj na referentnoj frekvenciji od 1000 Hz. Aplikacija koristi standardnih 31 ISO 1/3-oktavni pojas u opsegu 20 Hz–20 kHz, kao i njihov podskup od 10 punooktavnih pojaseva (konstante ISO_31_BANDS i ISO_10_BANDS u dsp.py), prikazanih u Tabeli 3.1."));

children.push(table(
  ["Rezolucija", "Broj pojaseva", "Centralne frekvencije [Hz]"],
  [
    ["1/3-oktava (ISO 266)", "31", "20, 25, 31.5, 40, 50, 63, 80, 100, 125, 160, 200, 250, 315, 400, 500, 630, 800, 1000, 1250, 1600, 2000, 2500, 3150, 4000, 5000, 6300, 8000, 10000, 12500, 16000, 20000"],
    ["1 oktava", "10", "31.5, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000"],
  ],
  [2600, 1800, 4300]
));
children.push(caption("Tabela 3.1 — ISO 1/3-oktavni i punooktavni pojasevi korišćeni u aplikaciji."));

children.push(h2("3.3 Psihoakustika: kritični pojasevi i percepcija visine tona"));
children.push(p("Fletcher (1940) je formalizovao pojam kritičnog pojasa — opsega frekvencija unutar kog uho ne razlikuje pojedinačne spektralne komponente, već ih integriše u jedinstven slušni utisak. Kritični pojasevi su relativno uski na niskim frekvencijama (reda 100 Hz oko 500 Hz) i znatno se šire na visokim frekvencijama (preko 1000 Hz iznad 8 kHz), što odgovara približno logaritamskoj raspodeli po frekvenciji. Fletcher–Munsonove krive jednake glasnosti dodatno pokazuju da je osetljivost uha izrazito frekvencijski zavisna, sa maksimalnom osetljivošću u opsegu 3–4 kHz."));
children.push(p("Ove psihoakustičke činjenice direktno opravdavaju izbor logaritamske, a ne linearne frekvencijske rezolucije pri analizi i korekciji zvuka (Poglavlje 2.6): u niskim frekvencijama neophodna je finija apsolutna rezolucija (uzak razmak ISO pojaseva), dok je u visokim frekvencijama dovoljna znatno grublja rezolucija — što upravo odgovara geometrijskoj (a ne aritmetičkoj) progresiji ISO 266 centralnih frekvencija."));

children.push(h2("3.4 Ciljne krive i sistemi za korekciju prostorije"));
children.push(p("Opsežna istraživanja slušnih preferencija, koja je u periodu 2003–2019. sproveo Sean Olive sa saradnicima u kompaniji Harman [H1], pokazala su da većina slušalaca (oko 64% ispitanika) preferira blago opadajuću (tilted) ciljnu krivu frekvencijskog odziva, poznatu kao Harmanova ciljna kriva, umesto savršeno ravne karakteristike. Ovakva istraživački izvedena ciljna kriva predstavlja alternativu pristupu koji koristi ova aplikacija: umesto fiksne, unapred definisane ciljne krive, aplikacija dozvoljava korisniku da sam definiše proizvoljan referentni sistem (bilo koji zvučnik, slušalice ili snimak čiji tonski balans smatra poželjnim) kao cilj korekcije. Ovaj pristup je fleksibilniji i ne zahteva pristup naučno validiranoj bazi preferencija, ali je istovremeno manje psihoakustički utemeljen od strogo izvedene ciljne krive poput Harmanove — razlika je dalje razmotrena u Poglavlju 8.2."));
children.push(p("U pogledu metode merenja, ova aplikacija koristi analizu proizvoljnog audio signala (šum, muzika) Velčovom metodom, dok profesionalni alati za merenje impulsnog odziva (uključujući REW i komercijalne room-correction sisteme) po pravilu koriste eksponencijalni sinusni sweep (Farina, 2000) [F1] — signal čija se frekvencija eksponencijalno menja tokom vremena, nakon čega se snimljeni odziv dekonvoluiše sa poznatim test-signalom radi dobijanja impulsnog odziva. Farina metoda daje bolji odnos signal/šum i omogućava razdvajanje linearnog odziva od harmonijskih izobličenja, ali zahteva reprodukciju posebnog test-signala kroz oba sistema koja se porede. Izbor Velčove metode u ovom radu vođen je jednostavnošću upotrebe — korisnik može analizirati proizvoljan zvučni materijal (npr. muziku koju sluša) bez potrebe da poseduje ili reprodukuje poseban test-signal — po cenu nešto lošijeg odnosa signal/šum u odnosu na dekonvoluciju sweep signala."));

children.push(pageBreak());

// ============ 4. PREGLED SRODNIH RESENJA ============
children.push(h1("4. Pregled srodnih rešenja"));

children.push(h2("4.1 AutoEq"));
children.push(p("AutoEq [A1] je otvoren alat koji je razvio Jaakko Pasanen, namenjen automatskom generisanju parametrijskih EQ podešavanja za slušalice. Alat upoređuje izmereni frekvencijski odziv slušalica (iz baze od preko 700 modela, prikupljene od nezavisnih recenzenata poput oratory1990, Crinacle, Innerfidelity i Rtings) sa fiksnom ciljnom (najčešće Harmanovom) krivom i optimizacijom određuje parametre parametrijskog ekvilajzera. Za razliku od ovog rada, AutoEq: (a) cilja isključivo slušalice, ne i zvučnike u prostoriji; (b) koristi unapred fiksiranu naučno izvedenu ciljnu krivu umesto korisnički definisane reference; (c) zahteva pristup gotovoj bazi merenja ili sopstveno merenje u kontrolisanim uslovima (coupler), a ne dozvoljava merenje proizvoljnim mikrofonom u realnom slušnom okruženju korisnika."));

children.push(h2("4.2 Komercijalni sistemi za korekciju prostorije"));
children.push(p("Sistemi poput Dirac Live, Audyssey MultEQ i Anthem Room Correction (ARC) mere impulsni odziv sistema (najčešće sweep metodom) sa više mikrofonskih pozicija u prostoriji, kombinuju merenja radi dobijanja prostorno-usrednjenog odziva i računaju inverzan filtar — po pravilu mešavinu FIR i IIR sekcija — koji uključuje i kompenzaciju kašnjenja (time alignment) između više zvučničkih kanala. Ovi sistemi su zatvorenog izvornog koda i zahtevaju licenciran softver, a često i namensku mernu opremu (kalibrisan mikrofon)."));

children.push(h2("4.3 Equalizer APO i Peace"));
children.push(p("Equalizer APO [E1] je besplatan, otvorenog koda parametrijski i grafički ekvilajzer za Windows, implementiran kao Audio Processing Object (APO) u sistemskom audio steku (dostupan od Windows Vista). Konfiguriše se tekstualnim fajlom sa komandama Preamp i Filter, gde svaki Filter red definiše tip filtra (PK — peaking, LS/HS — low/high shelf, i drugi), centralnu frekvenciju, pojačanje i Q faktor. Peace je grafički interfejs (GUI) za Equalizer APO koji olakšava vizuelno podešavanje istih parametara. Ni Equalizer APO ni Peace ne sadrže ugrađen alat za merenje frekvencijskog odziva niti za automatsko računanje parametara korekcije na osnovu merenja — korisnik mora sam izmeriti odziv u nekom drugom alatu (npr. Room EQ Wizard) i ručno preneti/podesiti do 31 filtar. Upravo ovaj format — Equalizer APO / Peace tekstualni fajl (Preamp: X dB / Filter N: ON PK Fc f Hz Gain g dB Q q) — aplikacija razvijena u ovom radu koristi kao svoj izlazni format, čime korisnik dobija gotovo, neposredno primenljivo rešenje bez ručnog unosa parametara."));

children.push(table(
  ["Rešenje", "Ulazni signal", "Ciljna kriva", "Format izlaza", "Licenca"],
  [
    ["AutoEq", "Baza merenja / coupler", "Fiksna (Harman i dr.)", "Više formata (PK filtri, GraphicEQ)", "Otvoren kod (MIT)"],
    ["Dirac Live / Audyssey / ARC", "Sweep, više pozicija mikrofona", "Fiksna/proizvodna", "Interni (zatvoren)", "Komercijalna"],
    ["Equalizer APO / Peace", "— (samo primena filtara)", "— (ručno podešavanje)", "Equalizer APO tekstualni fajl", "Otvoren kod (GPL)"],
    ["Ova aplikacija", "Proizvoljan mikrofon, proizvoljan zvuk", "Korisnički definisana (referentni sistem)", "Equalizer APO / Peace tekstualni fajl", "—"],
  ],
  [2100, 2400, 2000, 2400, 1700]
));
children.push(caption("Tabela 4.1 — Poređenje srodnih rešenja."));

children.push(pageBreak());

// ============ 5. PROJEKTOVANJE ============
children.push(h1("5. Projektovanje aplikacije"));

children.push(h2("5.1 Funkcionalni zahtevi"));
children.push(bullet("Snimanje ili učitavanje audio zapisa referentnog i ciljnog sistema."));
children.push(bullet("Rad sa proizvoljnim mikrofonom (izbor uređaja, automatsko prilagođavanje sample rate/broj kanala)."));
children.push(bullet("Podrška za WAV zapise proizvoljnog porekla, uključujući snimke sa mobilnog telefona."));
children.push(bullet("Čuvanje referentnog profila radi ponovne upotrebe bez ponovnog snimanja."));
children.push(bullet("Podesivo ograničenje maksimalnog pojačanja (6/9/12 dB) i broja frekvencijskih pojaseva (10/31)."));
children.push(bullet("Vizuelni prikaz referentne, ciljne i korekcione krive na zajedničkom grafiku."));
children.push(bullet("Izvoz korekcije u Equalizer APO / Peace format, sa mogućnošću kopiranja u privremenu memoriju."));
children.push(bullet("Dostupnost bez instalacije (web verzija) i kao samostalna desktop aplikacija za Windows."));

children.push(h2("5.2 Arhitektura sistema"));
children.push(p("Aplikacija je realizovana u dva nezavisna oblika sa zajedničkim konceptualnim DSP lancem obrade:"));
children.push(bullet("Desktop verzija (Python 3.10+): sloj podataka i obrade (audio_capture.py, dsp.py, eq_export.py) odvojen je od korisničkog interfejsa (paket gui/ sa tkinter komponentama), prema principu razdvajanja odgovornosti — modul obrade ne zna ništa o postojanju grafičkog interfejsa i može se nezavisno testirati."));
children.push(bullet("Web verzija (web/index.html): samostalan HTML/CSS/JavaScript fajl bez spoljnih zavisnosti, koji radi u potpunosti u pregledaču, bez servera (osim za posluživanje statičkog fajla). DSP lanac obrade nezavisno je reimplementiran u čistom JavaScript-u — sopstveni radix-2 FFT algoritam, Velčova metoda, logaritamska interpolacija i Gausovo izglađivanje — matematički ekvivalentan Python implementaciji."));
children.push(p("Postojanje dve nezavisne implementacije istog algoritma nije redudantnost, već svrsishodan izbor: omogućava upotrebu bez instalacije (macOS, Linux, mobilni uređaji preko pregledača) i istovremeno služi kao osnova za unakrsnu verifikaciju ispravnosti DSP pipeline-a (Poglavlje 7.2), jer je malo verovatno da bi dve nezavisno napisane implementacije sadržale identičnu grešku."));

children.push(h2("5.3 Tok rada kroz aplikaciju"));
children.push(numbered("Korisnik snima ili učita zapis referentnog sistema (zvuk koji mu se dopada) i čuva ga kao referentni profil (JSON fajl sa nazivom, frekvencijom odabiranja i PSD krivom po ISO pojasevima)."));
children.push(numbered("Korisnik snima ili učita zapis ciljnog sistema (sistem koji želi da koriguje) i učitava sačuvani referentni profil."));
children.push(numbered("Korisnik bira maksimalno dozvoljeno pojačanje i broj frekvencijskih pojaseva, nakon čega aplikacija računa korekcionu krivu i prikazuje sve tri krive (referentnu, ciljnu, korekcionu) na zajedničkom grafiku."));
children.push(numbered("Korisnik unosi naziv preseta (i opciono naziv uređaja), pregleda generisan tekstualni fajl i izvozi ga (preuzimanje fajla ili kopiranje u privremenu memoriju) radi neposrednog učitavanja u Equalizer APO / Peace."));

children.push(h2("5.4 DSP lanac obrade"));
children.push(p("Centralni deo aplikacije je lanac obrade signala koji od dva sirova audio zapisa proizvodi skup parametara filtara. Koraci su sledeći:"));
children.push(numbered("Učitavanje audio zapisa (WAV fajl ili mikrofonski snimak) i uklanjanje jednosmerne (DC) komponente oduzimanjem srednje vrednosti niza."));
children.push(numbered("Procena spektralne gustine snage Velčovom metodom sa Hanovim prozorom (nperseg = 4096 odbiraka, 50% preklapanje segmenata), zasebno za referentni i ciljni signal (Poglavlje 2.4)."));
children.push(numbered("Konverzija procenjene PSD krive u decibelsku skalu: L(f) = 10·log₁₀(PSD(f))."));
children.push(numbered("Interpolacija L(f) na ISO 1/3-oktavne (ili punooktavne) centralne frekvencije, u prostoru log₁₀(f) (Poglavlje 2.6)."));
children.push(numbered("Računanje korekcije po svakom frekvencijskom pojasu k: ΔL(fₖ) = L_ref(fₖ) − L_sys(fₖ), što je, kao što je pokazano u Poglavlju 2.1, matematički ekvivalentno izrazu 20·log₁₀(|H_ref(fₖ)|/|H_sys(fₖ)|) — dakle upravo definiciji pojačanja potrebnog da se amplitudski odziv ciljnog sistema izjednači sa referentnim na toj frekvenciji."));
children.push(numbered("Ograničavanje (clip) korekcione krive na ±maxBoost dB (korisnički podesivo: 6, 9 ili 12 dB), radi sprečavanja preteranog pojačanja pojedinih pojaseva i posledičnog zasićenja (clipping) izlaznog audio signala nakon primene filtara."));
children.push(numbered("Gausovo izglađivanje korekcione krive (σ = 0.8 pojasa), radi uklanjanja lokalnih artefakata merenja (Poglavlje 2.6)."));
children.push(numbered("Ponovno ograničavanje na ±maxBoost dB nakon izglađivanja, budući da izglađivanje može lokalno neznatno pomeriti vrednost izvan prvobitno postavljene granice."));
children.push(p("Ovim se za svaki ISO frekvencijski pojas dobija konačna vrednost pojačanja u dB, koja direktno postaje Gain parametar odgovarajućeg PK filtra pri izvozu."));

children.push(h2("5.5 Format izlaznog fajla"));
children.push(p("Generisani tekstualni fajl prati sledeći format, prema konvenciji Equalizer APO / Peace:"));
children.push(formula("Preamp: <vrednost> dB"));
children.push(formula("Filter <N>: ON PK Fc <frekvencija> Hz Gain <pojačanje> dB Q <Q>"));
children.push(p("Vrednost Preamp parametra računa se kao Preamp = −(max pozitivno pojačanje) − 0.5 dB rezerve (headroom): svaki PK filtar sa pozitivnim pojačanjem lokalno podiže nivo signala iznad 0 dBFS na svojoj centralnoj frekvenciji, pa je neophodno globalno umanjiti (atenuisati) ceo signal pre primene filtara kako ni jedan filtar, posle sabiranja sa ostalima, ne bi izazvao zasićenje izlaznog signala. Dodatna rezerva od 0.5 dB predviđena je za slučajeve gde se pojačanja susednih filtara lokalno saberu iznad pojedinačnog maksimuma. Filtri čije je apsolutno pojačanje manje od 0.1 dB izostavljaju se iz izlaza — ovo racionalizuje broj generisanih filtara (a time i procesorsko opterećenje pri reprodukciji) bez čujnog gubitka tačnosti korekcije."));

children.push(pageBreak());

// ============ 6. IMPLEMENTACIJA ============
children.push(h1("6. Implementacija"));

children.push(h2("6.1 Struktura projekta"));
children.push(p("Desktop aplikacija organizovana je u sledeće module: main.py (ulazna tačka), audio_capture.py (akvizicija zvuka), dsp.py (obrada signala), eq_export.py (generisanje izlaznog fajla) i paket gui/ sa komponentama korisničkog interfejsa (app.py, tab_reference.py, tab_target.py, tab_export.py, recorder_widget.py, plot_helpers.py). Web verzija je smeštena u samostalnom fajlu web/index.html."));

children.push(h2("6.2 Modul akvizicije zvuka — audio_capture.py"));
children.push(p("Funkcija load_wav() podržava učitavanje 8-, 16-, 24- i 32-bitnih PCM, kao i 32/64-bitnih float WAV zapisa (telefoni i profesionalni snimači često koriste 24-bitni ili float format, koji stariji ili pojednostavljeni parseri ne podržavaju ispravno); stereo i višekanalni zapisi se svode na mono usrednjavanjem kanala, a jednosmerna (DC) komponenta se uklanja. Funkcije list_input_devices() i _probe_settings() rešavaju problem heterogenosti hardvera: nabrajaju sve dostupne ulazne uređaje i za odabrani uređaj sistematično pronalaze kombinaciju frekvencije odabiranja i broja kanala koju operativni sistem prihvata (Poglavlje 2.2). Funkcija record_audio() izvodi neblokirajuće snimanje uz periodičan callback za prikaz odbrojavanja i naknadnu proveru da snimljeni signal nije tišina (vršna amplituda manja od 1e-5), čime se korisnik odmah obaveštava o eventualno pogrešno podešenom ili nepovezanom mikrofonu."));

children.push(h2("6.3 DSP modul — dsp.py"));
children.push(p("Funkcija compute_psd() je tanak omotač oko scipy.signal.welch, sa uklanjanjem nultog (DC) frekvencijskog bina i NaN-bezbednom konverzijom u decibelsku skalu. Funkcija interpolate_to_bands() sprovodi logaritamsku interpolaciju opisanu u Poglavlju 2.6. Funkcija smooth_curve() poziva scipy.ndimage.gaussian_filter1d. Funkcije compute_correction() i build_correction_curve() orkestriraju ceo lanac obrade opisan u Poglavlju 5.4, uključujući ograničavanje i izglađivanje korekcione krive."));

children.push(h2("6.4 Modul izvoza — eq_export.py"));
children.push(p("Funkcija compute_preamp() računa vrednost Preamp parametra prema formuli iz Poglavlja 5.5. Funkcija format_peace_eq() generiše kompletan tekstualni sadržaj fajla (zaglavlje sa nazivom preseta i uređaja, Preamp red, listu Filter redova), a export_to_file() zapisuje generisani sadržaj na disk."));

children.push(h2("6.5 Grafički korisnički interfejs"));
children.push(p("Desktop interfejs realizovan je u tkinter biblioteci, sa tamnom temom (prilagođeni ttk stilovi) i tri kartice — Reference System, Target System i Export — koje prate tok rada opisan u Poglavlju 5.3. Grafici frekvencijskog odziva prikazuju se pomoću matplotlib biblioteke u tamnom stilu (plt.style.use('dark_background')), sa logaritamskom x-osom u opsegu 20–20000 Hz. Komponenta RecorderFrame deljena je između obe kartice snimanja i sadrži padajuću listu (combobox) za izbor mikrofonskog uređaja, čime se izbegava dupliranje koda za snimanje."));
children.push(...figurePlaceholder("Slika 6.5.1 —", "Glavni prozor desktop aplikacije, kartica Reference System sa prikazom frekvencijskog odziva"));
children.push(...figurePlaceholder("Slika 6.5.2 —", "Kartica Target System sa referentnom, ciljnom i korekcionom krivom na zajedničkom grafiku"));
children.push(...figurePlaceholder("Slika 6.5.3 —", "Kartica Export sa pregledom generisanog Equalizer APO / Peace fajla"));

children.push(h2("6.6 Web implementacija"));
children.push(p("Web verzija omogućava upotrebu aplikacije bez instalacije, na bilo kom operativnom sistemu koji podržava savremen internet pregledač, uključujući mobilne uređaje. Ključni deo implementacije je sopstvena, nezavisno napisana realizacija radix-2 FFT algoritma i Velčove metode procene spektra u JavaScript-u, matematički identična Python implementaciji (Poglavlje 7.2 opisuje njihovu unakrsnu verifikaciju). Snimanje mikrofona koristi Web Audio API (getUserMedia) sa eksplicitno isključenim opcijama echoCancellation, noiseSuppression i autoGainControl — ove opcije, uobičajeno uključene radi poboljšanja kvaliteta govora u komunikacionim aplikacijama, aktivno izobličavaju frekvencijski odziv i moraju biti isključene da bi merenje bilo verodostojno. Ograničenje web platforme je da Web Audio API dozvoljava pristup mikrofonu samo u bezbednom kontekstu (HTTPS ili localhost), zbog čega se aplikacija mora posluživati kroz lokalni HTTP server umesto direktnog otvaranja fajla u pregledaču."));
children.push(...figurePlaceholder("Slika 6.6.1 —", "Web verzija aplikacije u pregledaču, kartica Target System sa izračunatom korekcionom krivom"));

children.push(pageBreak());

// ============ 7. TESTIRANJE ============
children.push(h1("7. Testiranje i verifikacija"));

children.push(h2("7.1 Jedinični testovi DSP lanca obrade"));
children.push(p("Testiran je format izlaznog fajla — ispravnost izračunatog Preamp parametra, korišćenje Q = 4.32 za 31 pojas i Q = 1.41 za 10 pojaseva, i izostavljanje filtara sa pojačanjem manjim od praga od 0.1 dB. Testirano je učitavanje WAV zapisa različitih bit-dubina (16-bitni stereo, 24-bitni mono, 32-bitni float), uz proveru da izmerena vršna amplituda odgovara očekivanoj vrednosti nakon normalizacije. Ceo DSP pipeline testiran je na sintetičkom signalu: beli šum je korišćen kao referentni sistem, a njegova IIR-filtrirana (naglašeno basovska) verzija kao ciljni sistem, sa očekivanjem da izračunata korekciona kriva treba da poništi primenjeni filtar (izraženo atenuisanje u niskim frekvencijama, blago pojačanje u visokim)."));

children.push(h2("7.2 Unakrsna verifikacija Python i JavaScript implementacije"));
children.push(p("Pošto su DSP algoritmi nezavisno implementirani u Python-u (uz oslanjanje na scipy) i u čistom JavaScript-u (sopstveni FFT), rezultati oba pipeline-a upoređeni su nad identičnim sintetičkim test signalom (beli šum kao referenca, rekurzivno filtrirana verzija istog šuma kao ciljni sistem, generisani istim algoritmom pseudo-slučajnih brojeva u oba jezika radi ponovljivosti). Oba pipeline-a proizvela su numerički bliske rezultate — identičnu vrednost izračunatog Preamp parametra i istu raspodelu pojačanja po frekvencijskim pojasevima (najizraženija atenuacija u niskofrekvencijskom području, gde je primenjeni test-filtar najviše naglasio bas), čime je potvrđeno da su dve nezavisne implementacije matematički ekvivalentne."));

children.push(h2("7.3 End-to-end verifikacija kroz korisnički interfejs"));
children.push(p("Web verzija je dodatno testirana end-to-end kroz simulaciju celog toka rada u pregledaču: ubacivanje sintetičkih signala u stanje aplikacije, aktiviranje dugmeta za računanje korekcije, prelazak na karticu za izvoz i provera da generisan tekstualni sadržaj sadrži očekivan broj Filter redova i ispravan Preamp red. Dodatno je provereno da se grafik korekcione krive ispravno ponovo iscrtava nakon promene veličine prozora (resize), i da konzola pregledača ne prijavljuje greške tokom celog toka rada."));

children.push(pageBreak());

// ============ 8. REZULTATI ============
children.push(h1("8. Rezultati i diskusija"));

children.push(h2("8.1 Primer korekcije"));
children.push(p("Na sintetičkom primeru gde je ciljni sistem imao izraženo naglašen bas u odnosu na referentni (belošumovni) signal, izračunata korekciona kriva pokazala je očekivano ponašanje: izraženu atenuaciju u niskofrekvencijskom području (reda 8–10 dB na najnižim ISO pojasevima) koja postepeno opada ka srednjim frekvencijama, uz blago pozitivno pojačanje u visokofrekvencijskom području gde je ciljni sistem imao relativno manje energije od referentnog. Izračunati Preamp iznosio je između −4 dB i −5.5 dB u različitim test scenarijima, u skladu sa očekivanjem da najveće pojedinačno pojačanje po pojasu retko prelazi 5 dB kod umereno različitih sistema."));
children.push(...figurePlaceholder("Slika 8.1.1 —", "Referentna, ciljna i izračunata korekciona kriva na sintetičkom test primeru"));
children.push(...figurePlaceholder("Slika 8.1.2 —", "Generisani Equalizer APO / Peace fajl učitan u Peace interfejsu"));

children.push(h2("8.2 Ograničenja rešenja"));
children.push(bullet("Merenje se izvodi na jednoj mikrofonskoj poziciji, bez prostornog usrednjavanja preko više pozicija u prostoriji, za razliku od komercijalnih room-correction sistema (Poglavlje 4.2)."));
children.push(bullet("Aplikacija ne kompenzuje kašnjenje (time alignment) između više zvučničkih kanala, niti radi sa faznom karakteristikom — korekcija se zasniva isključivo na amplitudskoj (magnitude) informaciji."));
children.push(bullet("Kvalitet i sopstveni frekvencijski odziv korišćenog mikrofona (posebno kod jeftinih ugrađenih mikrofona laptopa ili telefona) direktno se “upisuje” u merenje — aplikacija ne poseduje mehanizam kalibracije mikrofona."));
children.push(bullet("IIR PK filtri ograničenog broja (do 31) i umerenog Q faktora ne mogu idealno rekonstruisati proizvoljno oštre, uske promene u frekvencijskom odzivu (npr. veoma uske sobske rezonance visokog Q faktora)."));
children.push(bullet("Za razliku od naučno izvedenih ciljnih krivih poput Harmanove (Poglavlje 3.4), korisnički definisana referenca ne garantuje psihoakustički optimalan rezultat — kvalitet korekcije zavisi od kvaliteta i reprezentativnosti referentnog snimka koji korisnik odabere."));

children.push(h2("8.3 Moguća unapređenja"));
children.push(bullet("Merenje sa više mikrofonskih pozicija i prostorno usrednjavanje rezultata, po ugledu na komercijalne room-correction sisteme."));
children.push(bullet("Ugrađena biblioteka kalibracionih fajlova za popularne mikrofone, radi kompenzacije njihovog sopstvenog frekvencijskog odziva pre analize."));
children.push(bullet("Ponuda ugrađenih, naučno izvedenih ciljnih krivih (npr. Harmanova) kao alternative korisnički definisanoj referenci."));
children.push(bullet("Uvođenje eksponencijalnog sine-sweep merenja (Farina metoda) kao alternative ili dopune Velčovoj proceni, radi boljeg odnosa signal/šum i mogućnosti merenja harmonijskih izobličenja."));
children.push(bullet("Automatska optimizacija broja i Q faktora filtara (umesto fiksnog rasporeda na ISO pojasevima), po uzoru na pristup korišćen u AutoEq alatu."));

children.push(pageBreak());

// ============ 9. ZAKLJUCAK ============
children.push(h1("9. Zaključak"));
children.push(p("U ovom radu projektovana je i implementirana softverska aplikacija za automatsku korekciju frekvencijskog odziva audio sistema, koja korisniku omogućava da uz pomoć proizvoljnog mikrofona izmeri referentni i ciljni sistem, automatski izračuna korekcionu krivu i izveze je u format spreman za neposrednu upotrebu u besplatnim alatima Equalizer APO i Peace. Implementacija je zasnovana na standardnim metodama digitalne obrade signala — Velčovoj proceni spektralne gustine snage sa Hanovim prozorom, logaritamskoj interpolaciji na ISO 1/3-oktavne frekvencijske pojaseve, Gausovom izglađivanju i generisanju parametara IIR parametrijskih (peaking) filtara prema standardnim biquad formulama."));
children.push(p("Svaki korak implementacije eksplicitno je povezan sa odgovarajućim teorijskim konceptom iz oblasti diskretnih signala i sistema — odabiranjem i Nikvist–Šenonovom teoremom, Furijeovom analizom i Diskretnom Furijeovom transformacijom, prozorskim funkcijama i digitalnim filtrima — čime je pokazano da se predavanjima obrađeno gradivo direktno primenjuje u realnom, praktičnom softverskom rešenju. Rešenje je realizovano u dva nezavisna, funkcionalno ekvivalentna oblika — desktop aplikaciji u Python-u i samostalnoj web aplikaciji u JavaScript-u — čija je numerička ekvivalentnost potvrđena unakrsnim testiranjem, čime je potvrđena ispravnost i prenosivost primenjenog DSP algoritma nezavisno od platforme na kojoj se izvršava."));
children.push(p("Ograničenja predstavljena u Poglavlju 8.2 — merenje na jednoj poziciji, izostanak kalibracije mikrofona i fazne kompenzacije, korisnički (a ne naučno) definisana ciljna kriva — ukazuju na jasne pravce daljeg razvoja, koji ne zahtevaju izmenu osnovne arhitekture rešenja, već njeno proširenje dodatnim DSP koracima nadograđenim na postojeći, verifikovani lanac obrade."));

children.push(pageBreak());

// ============ LITERATURA ============
children.push(h1("10. Literatura"));

children.push(refItem("W1", "Welch, P. D. (1967). The Use of Fast Fourier Transform for the Estimation of Power Spectra: A Method Based on Time Averaging over Short, Modified Periodograms. IEEE Transactions on Audio and Electroacoustics, 15(2), 70–73."));
children.push(refItem("C1", "Cooley, J. W., Tukey, J. W. (1965). An Algorithm for the Machine Calculation of Complex Fourier Series. Mathematics of Computation, 19(90), 297–301."));
children.push(refItem("B1", "Bristow-Johnson, R. Cookbook formulae for audio EQ biquad filter coefficients. W3C Audio EQ Cookbook. https://www.w3.org/TR/audio-eq-cookbook/"));
children.push(refItem("I1", "ISO 266:1997. Acoustics — Preferred frequencies. International Organization for Standardization."));
children.push(refItem("H1", "Olive, S. et al. (2013–2019). The Relationship between Perception and Measurement of Headphone Sound Quality. Harman International / Audio Engineering Society."));
children.push(refItem("F1", "Farina, A. (2000). Simultaneous Measurement of Impulse Response and Distortion with a Swept-Sine Technique. AES 108th Convention Preprint."));
children.push(refItem("A1", "Pasanen, J. AutoEq — Automatic headphone equalization from frequency responses. https://github.com/jaakkopasanen/AutoEq"));
children.push(refItem("E1", "Equalizer APO / Peace Equalizer, tehnička dokumentacija. https://equalizerapo.com/, https://peaceequalizer.com/"));
children.push(refItem("D1", "Materijali predmeta “Primena DSP u upravljanju” (interna predavanja): Signali; Elementarni diskretni signali; Diskretni sistemi; Furijeovi redovi; Furijeova transformacija; Furijeova transformacija diskretnih signala; Diskretna Furijeova transformacija; FIR Digitalni filteri; IIR Digitalni filteri; Analogni filteri."));

children.push(pageBreak());

// ============ 11. BIOGRAFIJA ============
children.push(h1("11. Biografija"));
children.push(p("[Ime i prezime] je rođen/a [datum] godine u [mesto]. Završio/la je [naziv srednje škole] u [mesto]. Školske [____/____] godine upisao/la se na Fakultet tehničkih nauka u Novom Sadu, odsek Elektrotehničko i računarsko inženjerstvo, smer [popuniti], usmerenje [popuniti]. Položio/la je sve ispite predviđene planom i programom osnovnih akademskih studija."));
children.push(pageBreak());

// ============ 12. SPISAK KORIŠĆENIH SKRAĆENICA ============
children.push(h1("12. Spisak korišćenih skraćenica"));
children.push(abbrevRow("DSP", "Digital Signal Processing (digitalna obrada signala)"));
children.push(abbrevRow("LVI", "Linearni vremenski invarijantan (sistem)"));
children.push(abbrevRow("FT", "Furijeova transformacija (Fourier Transform)"));
children.push(abbrevRow("DTFT", "Furijeova transformacija diskretnih signala (Discrete-Time Fourier Transform)"));
children.push(abbrevRow("DFT", "Diskretna Furijeova transformacija (Discrete Fourier Transform)"));
children.push(abbrevRow("FFT", "Brza Furijeova transformacija (Fast Fourier Transform)"));
children.push(abbrevRow("PSD", "Spektralna gustina snage (Power Spectral Density)"));
children.push(abbrevRow("FIR", "Konačan impulsni odziv (Finite Impulse Response)"));
children.push(abbrevRow("IIR", "Beskonačan impulsni odziv (Infinite Impulse Response)"));
children.push(abbrevRow("PK", "Parametrijski (peaking) tip digitalnog filtra"));
children.push(abbrevRow("ISO", "International Organization for Standardization"));
children.push(abbrevRow("PCM", "Pulse Code Modulation"));
children.push(abbrevRow("APO", "Audio Processing Object"));
children.push(abbrevRow("GUI", "Grafički korisnički interfejs (Graphical User Interface)"));
children.push(abbrevRow("API", "Application Programming Interface"));
children.push(abbrevRow("JSON", "JavaScript Object Notation"));
children.push(abbrevRow("WAV", "Waveform Audio File Format"));
children.push(abbrevRow("dB", "decibel"));
children.push(abbrevRow("dBFS", "decibel Full Scale"));
children.push(abbrevRow("Hz", "herc"));
children.push(pageBreak());

// ============ 13. PRILOG ============
children.push(h1("13. Prilog"));
children.push(p("U ovom poglavlju dat je izvod iz izvornog koda ključnih funkcija DSP lanca obrade i modula za izvoz, radi ilustracije implementacije koncepata opisanih u Poglavljima 5 i 6."));

children.push(h2("13.1 DSP lanac obrade — dsp.py"));
children.push(...codeBlock([
  "def compute_psd(samples, sample_rate, nperseg=4096):",
  "    freqs, psd = welch(samples, fs=sample_rate, window='hann', nperseg=nperseg)",
  "    psd = np.where(psd <= 0, np.finfo(float).tiny, psd)",
  "    psd_db = 10.0 * np.log10(psd)",
  "    mask = freqs > 0",
  "    return freqs[mask], psd_db[mask]",
  "",
  "def interpolate_to_bands(freqs, psd_db, bands):",
  "    log_freqs = np.log10(freqs)",
  "    log_bands = np.log10(bands)",
  "    return np.interp(log_bands, log_freqs, psd_db)",
  "",
  "def compute_correction(ref_db, sys_db, max_boost_db=12.0):",
  "    correction = ref_db - sys_db",
  "    correction = np.nan_to_num(correction, nan=0.0)",
  "    return np.clip(correction, -max_boost_db, max_boost_db)",
]));
children.push(caption("Isečak koda 13.1.1 — Procena PSD-a, logaritamska interpolacija i računanje korekcije (dsp.py)."));

children.push(h2("13.2 Modul izvoza — eq_export.py"));
children.push(...codeBlock([
  "def compute_preamp(gains_db):",
  "    max_positive = float(np.max(gains_db)) if np.any(gains_db > 0) else 0.0",
  "    if max_positive <= 0.0:",
  "        return 0.0",
  "    return -(max_positive + HEADROOM_DB)",
  "",
  "def format_peace_eq(bands, gains_db, preset_name, device_name, min_gain_db=0.1):",
  "    q_value = Q_31_BAND if len(bands) == 31 else Q_10_BAND",
  "    preamp = compute_preamp(gains_db[np.abs(gains_db) >= min_gain_db])",
  "    lines = [f'Preamp: {preamp:.1f} dB', '']",
  "    for i, (freq, gain) in enumerate(zip(bands, gains_db), start=1):",
  "        if abs(gain) < min_gain_db:",
  "            continue",
  "        lines.append(",
  "            f'Filter {i}: ON PK Fc {round(freq)} Hz '",
  "            f'Gain {gain:.2f} dB Q {q_value}'",
  "        )",
  "    return '\\n'.join(lines)",
]));
children.push(caption("Isečak koda 13.2.1 — Računanje Preamp parametra i generisanje Equalizer APO / Peace formata (eq_export.py)."));

// ---------- build document ----------

const doc = new Document({
  styles: {
    default: {
      document: { run: { font: FONT, size: 22 } },
      heading1: { run: { font: FONT, size: 30, bold: true, color: "111827" }, paragraph: { spacing: { before: 480, after: 240 } } },
      heading2: { run: { font: FONT, size: 26, bold: true, color: "1F2937" }, paragraph: { spacing: { before: 320, after: 160 } } },
      heading3: { run: { font: FONT, size: 24, bold: true, color: "374151" }, paragraph: { spacing: { before: 240, after: 120 } } },
    },
  },
  numbering: {
    config: [
      { reference: "bullet-list", levels: [{ level: 0, format: LevelFormat.BULLET, text: "•", alignment: AlignmentType.LEFT, style: { paragraph: { indent: { left: 720, hanging: 360 } } } }] },
      { reference: "num-list", levels: [{ level: 0, format: LevelFormat.DECIMAL, text: "%1.", alignment: AlignmentType.LEFT, style: { paragraph: { indent: { left: 720, hanging: 360 } } } }] },
    ],
  },
  sections: [
    // Sekcija 1: naslovna strana, KDI (SR/EN), Zadatak, Apstrakt, Sadržaj —
    // bez zaglavlja i bez numeracije strana (kao u FTN primeru).
    {
      properties: {
        page: {
          size: { width: 11906, height: 16838 }, // A4
          margin: { top: 1417, bottom: 1417, left: 1701, right: 1417 }, // ~2.5/2.5/3/2.5 cm
        },
      },
      children: frontMatter,
    },
    // Sekcija 2: glavni tekst rada — zaglavlje sa naslovom rada i brojem
    // strane, numeracija počinje od 1 (kao "| 1. UVOD 1" u primeru).
    {
      properties: {
        page: {
          size: { width: 11906, height: 16838 },
          margin: { top: 1417, bottom: 1417, left: 1701, right: 1417 },
          pageNumbers: { start: 1 },
        },
      },
      headers: {
        default: new Header({
          children: [
            new Paragraph({
              tabStops: [{ type: "right", position: 8788 }],
              border: { bottom: { style: BorderStyle.SINGLE, size: 4, color: "6B7280" } },
              spacing: { after: 120 },
              children: [
                new TextRun({
                  text: "AUTOMATSKA KOREKCIJA FREKVENCIJSKOG ODZIVA AUDIO SISTEMA",
                  font: FONT, size: 16, color: "6B7280",
                }),
                new TextRun({ text: "\t", font: FONT, size: 16 }),
                new TextRun({ children: [PageNumber.CURRENT], font: FONT, size: 16, color: "6B7280" }),
              ],
            }),
          ],
        }),
      },
      footers: {
        default: new Footer({
          children: [
            new Paragraph({
              alignment: AlignmentType.CENTER,
              children: [
                new TextRun({ children: [PageNumber.CURRENT], font: FONT, size: 18, color: "6B7280" }),
              ],
            }),
          ],
        }),
      },
      children,
    },
  ],
});

Packer.toBuffer(doc).then((buf) => {
  fs.writeFileSync(__dirname + "/Diplomski_rad_AutoEQ.docx", buf);
  console.log("OK: Diplomski_rad_AutoEQ.docx written, " + buf.length + " bytes");
});
