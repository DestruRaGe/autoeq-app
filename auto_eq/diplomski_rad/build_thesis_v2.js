// Diplomski rad — obrazac prof. Kulića (KDI.docx), po uzoru na rad A. Knežević:
// ćirilica, 6 poglavlja, reference [1]..[13] redom citiranja, A4, margine 20 mm,
// font 11 pt, običan prored. Sadržaj prati finalnu verziju aplikacije:
// sweep/pink merenje, ciljne krive, asimetrična ograničenja, tri izlazna formata.
const fs = require("fs");
const {
  Document, Packer, Paragraph, TextRun, HeadingLevel, AlignmentType,
  Table, TableRow, TableCell, WidthType, ShadingType,
  PageBreak, TableOfContents, LevelFormat,
  Tab, TabStopType, LeaderType,
  Header, Footer, PageNumber, BorderStyle, ImageRun,
  Math: OMath, MathRun, MathFraction, MathSum, MathSuperScript, MathSubScript,
  MathRoundBrackets, MathSquareBrackets,
} = require("docx");

// Slike aplikacije (snimljene sa stvarnog merenja na macOS-u)
const SLIKE = __dirname + "/slike";

const FONT = "Times New Roman";
const SZ = 22; // 11 pt

// ---------- pomoćne funkcije ----------

// Tekst pasusa može da sadrži ^{...} (eksponent) i _{...} (indeks); Unicode indeksi/eksponenti
// (₀…₉, ⁰…⁹, ᵢ, ⁻ …) pretvaraju se u prave Word indekse — Times New Roman ih inače nema kao glifove.
const SUB = { "₀":"0","₁":"1","₂":"2","₃":"3","₄":"4","₅":"5","₆":"6","₇":"7","₈":"8","₉":"9","₊":"+","₋":"−","ᵢ":"i","ₛ":"s","ₘ":"m","ₐ":"a","ₓ":"x" };
const SUP = { "⁰":"0","¹":"1","²":"2","³":"3","⁴":"4","⁵":"5","⁶":"6","⁷":"7","⁸":"8","⁹":"9","⁺":"+","⁻":"−","ⁱ":"i" };
function runs(text, base = {}) {
  const out = [];
  let buf = "", mode = "";
  const flush = () => {
    if (!buf) return;
    out.push(new TextRun({ text: buf, font: FONT, size: SZ, ...base, superScript: mode === "sup" || undefined, subScript: mode === "sub" || undefined }));
    buf = "";
  };
  const set = (m) => { if (m !== mode) { flush(); mode = m; } };
  for (let i = 0; i < text.length; i++) {
    const c = text[i];
    const m = text.slice(i).match(/^([\^_])\{([^}]*)\}/);
    if (m) { set(m[1] === "^" ? "sup" : "sub"); buf += m[2]; i += m[0].length - 1; continue; }
    if (SUB[c]) { set("sub"); buf += SUB[c]; continue; }
    if (SUP[c]) { set("sup"); buf += SUP[c]; continue; }
    set(""); buf += c;
  }
  flush();
  return out;
}

function p(text, opts = {}) {
  return new Paragraph({
    spacing: { after: 120 },
    alignment: opts.align || AlignmentType.JUSTIFIED,
    children: runs(text, { italics: opts.italics, bold: opts.bold }),
  });
}

function h1(text) {
  return new Paragraph({
    heading: HeadingLevel.HEADING_1,
    spacing: { before: 360, after: 200 },
    children: [new TextRun({ text, font: FONT })],
  });
}

function h2(text) {
  return new Paragraph({
    heading: HeadingLevel.HEADING_2,
    spacing: { before: 260, after: 140 },
    children: [new TextRun({ text, font: FONT })],
  });
}

function formula(text) {
  return new Paragraph({
    spacing: { before: 60, after: 140 },
    alignment: AlignmentType.CENTER,
    children: [new TextRun({ text, font: "Cambria Math", size: SZ, italics: true })],
  });
}

function bullet(text) {
  return new Paragraph({
    numbering: { reference: "bullet-list", level: 0 },
    spacing: { after: 80 },
    children: runs(text),
  });
}

// `lista` razdvaja nezavisne numerisane liste — svaka počinje od 1 (inače Word nastavlja brojanje)
function numbered(text, lista = 0) {
  return new Paragraph({
    numbering: { reference: "num-list", level: 0, instance: lista },
    spacing: { after: 80 },
    children: runs(text),
  });
}

function refItem(n, text) {
  return new Paragraph({
    spacing: { after: 120 },
    alignment: AlignmentType.LEFT,
    children: [
      new TextRun({ text: `[${n}] `, font: FONT, size: SZ, bold: true }),
      new TextRun({ text, font: FONT, size: SZ }),
    ],
  });
}

function cell(text, opts = {}) {
  return new TableCell({
    width: { size: opts.width || 2000, type: WidthType.DXA },
    shading: opts.header ? { type: ShadingType.CLEAR, fill: "D9D9D9" } : undefined,
    margins: { top: 60, bottom: 60, left: 100, right: 100 },
    children: [
      new Paragraph({
        alignment: opts.align || AlignmentType.LEFT,
        children: [new TextRun({ text, font: FONT, size: 20, bold: !!opts.header })],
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
    spacing: { before: 60, after: 200 },
    alignment: AlignmentType.CENTER,
    children: [new TextRun({ text, font: FONT, size: 18, italics: true })],
  });
}

function pageBreak() {
  return new Paragraph({ children: [new PageBreak()] });
}

function coverLine(text, opts = {}) {
  return new Paragraph({
    spacing: { before: opts.before || 60, after: opts.after || 60 },
    alignment: opts.align || AlignmentType.CENTER,
    children: [new TextRun({ text, font: FONT, size: opts.size || SZ, bold: opts.bold, italics: opts.italics })],
  });
}

function kviRow(label, value, widths) {
  return new TableRow({
    children: [
      new TableCell({
        width: { size: widths[0], type: WidthType.DXA },
        shading: { type: ShadingType.CLEAR, fill: "F2F2F2" },
        margins: { top: 50, bottom: 50, left: 100, right: 100 },
        children: [new Paragraph({ children: [new TextRun({ text: label, font: FONT, size: 18, bold: true })] })],
      }),
      new TableCell({
        width: { size: widths[1], type: WidthType.DXA },
        margins: { top: 50, bottom: 50, left: 100, right: 100 },
        children: [new Paragraph({ children: [new TextRun({ text: value, font: FONT, size: 18 })] })],
      }),
    ],
  });
}

function kviTable(rows) {
  const widths = [3000, 7100];
  return new Table({
    width: { size: widths[0] + widths[1], type: WidthType.DXA },
    columnWidths: widths,
    rows: rows.map(([l, v]) => kviRow(l, v, widths)),
  });
}

// ---------- праве Word јednačine (OMML) ----------
const mr    = (t) => new MathRun(t);
const msup  = (b, e) => new MathSuperScript({ children: b, superScript: e });
const msub  = (b, x) => new MathSubScript({ children: b, subScript: x });
const mfrac = (n, d) => new MathFraction({ numerator: n, denominator: d });
const msum  = (lo, hi, body) => new MathSum({ children: body, subScript: lo, superScript: hi });

// jedna jednačina u sopstvenom, centriranom redu
function eq(children) {
  return new Paragraph({
    spacing: { before: 140, after: 180 },
    alignment: AlignmentType.CENTER,
    children: [new OMath({ children })],
  });
}

// Red садржаја: текст наслова, тачкице до десне ивице, број стране.
// Статичан је (не Word поље) да се приказује и без освежавања.
function tocRow(text, page, level) {
  // десни таб-стоп са тачкицама на десној ивици текста (A4, маргине 25 mm)
  return new Paragraph({
    spacing: { after: level === 1 ? 60 : 20 },
    indent: { left: level === 2 ? 340 : 0 },
    tabStops: [{ type: TabStopType.RIGHT, position: 9000, leader: LeaderType.DOT }],
    children: [
      new TextRun({ text, font: FONT, size: SZ, bold: level === 1 }),
      new TextRun({
        children: [new Tab(), String(page)],
        font: FONT, size: SZ, bold: level === 1,
      }),
    ],
  });
}

// Ред у СПИСКУ СЛИКА — исти изглед као ред садржаја
function figRow(text, page) {
  return new Paragraph({
    spacing: { after: 40 },
    tabStops: [{ type: TabStopType.RIGHT, position: 9000, leader: LeaderType.DOT }],
    children: [
      new TextRun({ text, font: FONT, size: SZ }),
      new TextRun({ children: [new Tab(), String(page)], font: FONT, size: SZ }),
    ],
  });
}

function codeLine(text) {
  return new Paragraph({
    spacing: { after: 10 },
    shading: { type: ShadingType.CLEAR, fill: "F2F2F2" },
    children: [new TextRun({ text: text.length ? text : " ", font: "Consolas", size: 16 })],
  });
}

function codeBlock(lines) {
  return lines.map(codeLine);
}

// Ubacuje sliku iz slike/ direktorijuma; ako fajl ne postoji, vraca se na
// isprekidani okvir (placeholder), pa skripta radi i bez slika.
function figureImage(file, label, description, maxWidth = 590) {
  const path = `${SLIKE}/${file}`;
  if (!fs.existsSync(path)) return figurePlaceholder(label, description);

  // dimenzije iz PNG zaglavlja (IHDR: sirina/visina na bajtovima 16..24)
  const buf = fs.readFileSync(path);
  const pxW = buf.readUInt32BE(16);
  const pxH = buf.readUInt32BE(20);
  const width = Math.min(maxWidth, pxW);
  const height = Math.round(width * pxH / pxW);

  return [
    new Paragraph({
      spacing: { before: 200, after: 0 },
      alignment: AlignmentType.CENTER,
      children: [new ImageRun({
        type: "png",
        data: buf,
        transformation: { width, height },
      })],
    }),
    caption(`${label} ${description}`),
  ];
}

function figurePlaceholder(label, description) {
  return [
    new Paragraph({
      spacing: { before: 200, after: 0 },
      alignment: AlignmentType.CENTER,
      border: {
        top: { style: BorderStyle.DASHED, size: 6, color: "808080" },
        bottom: { style: BorderStyle.DASHED, size: 6, color: "808080" },
        left: { style: BorderStyle.DASHED, size: 6, color: "808080" },
        right: { style: BorderStyle.DASHED, size: 6, color: "808080" },
      },
      children: [new TextRun({
        text: `[ Овде убацити слику: ${description} ]`,
        font: FONT, size: 18, italics: true, color: "808080",
      })],
    }),
    caption(`${label} ${description}`),
  ];
}

// ---------- sadržaj ----------

// --telo  ->  generise samo Садржај + поглавља; предматерија (насловна, изјава,
// КДИ СР/ЕН, задатак) долази 1:1 из професоровог обрасца и спаја се у Word-у.
const SAMO_TELO = process.argv.includes("--telo");
const OUT = SAMO_TELO ? "telo_rada.docx" : "Stefan Škrivan - Diplomski rad.docx";

const children = [];

// ============ НАСЛОВНА СТРАНА ============
children.push(
  coverLine("УНИВЕРЗИТЕТ У НОВОМ САДУ", { before: 300, size: 26, bold: true }),
  coverLine("ФАКУЛТЕТ ТЕХНИЧКИХ НАУКА У НОВОМ САДУ", { size: 26, bold: true, after: 2000 }),
  coverLine("Стефан Шкриван", { size: 26, before: 600, after: 1200 }),
  coverLine("Аутоматска корекција фреквенцијског одзива аудио система применом дигиталне обраде сигнала", { size: 30, bold: true, after: 800 }),
  coverLine("ДИПЛОМСКИ РАД", { size: 28, bold: true, before: 400, after: 120 }),
  coverLine("- Основне академске студије -", { size: 22, after: 2400 }),
  coverLine("Нови Сад, 2026.", { size: 22, before: 1200 }),
  pageBreak()
);

// ============ ИЗЈАВА О НЕПОСТОЈАЊУ СУКОБА ИНТЕРЕСА ============
children.push(
  coverLine("УНИВЕРЗИТЕТ У НОВОМ САДУ  ФАКУЛТЕТ ТЕХНИЧКИХ НАУКА", { align: AlignmentType.LEFT, size: 18, bold: true, before: 0 }),
  coverLine("21000 НОВИ САД, Трг Доситеја Обрадовића 6", { align: AlignmentType.LEFT, size: 18, after: 400 }),
  coverLine("ИЗЈАВА О НЕПОСТОЈАЊУ СУКОБА ИНТЕРЕСА", { size: 22, bold: true, before: 300, after: 400 })
);
children.push(p("Изјављујем да нисам у сукобу интереса у односу ментор – кандидат и да нисам члан породице (супружник или ванбрачни партнер, родитељ или усвојитељ, дете или усвојеник), повезано лице (крвни сродник ментора/кандидата у правој линији, односно у побочној линији закључно са другим степеном сродства, као ни физичко лице које се према другим основама и околностима може оправдано сматрати интересно повезаним са ментором или кандидатом), односно да нисам зависан/на од ментора/кандидата, да не постоје околности које би могле да утичу на моју непристрасност, нити да стичем било какве користи или погодности за себе или друго лице било позитивним или негативним исходом, као и да немам приватни интерес који утиче, може да утиче или изгледа као да утиче на однос ментор-кандидат."));
children.push(coverLine("У Новом Саду, дана ____________", { align: AlignmentType.LEFT, before: 500 }));
children.push(coverLine("Ментор", { align: AlignmentType.RIGHT, before: 400 }));
children.push(coverLine("Проф. др Филип Кулић", { align: AlignmentType.RIGHT }));
children.push(coverLine("_______________________________", { align: AlignmentType.RIGHT }));
children.push(coverLine("Кандидат", { align: AlignmentType.RIGHT, before: 300 }));
children.push(coverLine("Стефан Шкриван", { align: AlignmentType.RIGHT }));
children.push(coverLine("_______________________________", { align: AlignmentType.RIGHT }));
children.push(pageBreak());

// ============ КДИ — СРПСКИ ============
children.push(
  coverLine("УНИВЕРЗИТЕТ У НОВОМ САДУ  ФАКУЛТЕТ ТЕХНИЧКИХ НАУКА", { align: AlignmentType.LEFT, size: 18, bold: true, before: 0 }),
  coverLine("21000 НОВИ САД, Трг Доситеја Обрадовића 6", { align: AlignmentType.LEFT, size: 18 }),
  coverLine("КЉУЧНА ДОКУМЕНТАЦИЈСКА ИНФОРМАЦИЈА", { size: 20, bold: true, before: 160, after: 200 })
);
children.push(kviTable([
  ["Редни број, РБР:", ""],
  ["Идентификациони број, ИБР:", ""],
  ["Тип документације, ТД:", "Монографска публикација"],
  ["Тип записа, ТЗ:", "Текстуални штампани материјал"],
  ["Врста рада, ВР:", "Завршни рад"],
  ["Аутор, АУ:", "Стефан Шкриван"],
  ["Ментор, МН:", "Проф. др Филип Кулић"],
  ["Наслов рада, НР:", "Аутоматска корекција фреквенцијског одзива аудио система применом дигиталне обраде сигнала"],
  ["Језик публикације, ЈП:", "Српски"],
  ["Језик извода, ЈИ:", "Српски"],
  ["Земља публиковања, ЗП:", "Србија"],
  ["Уже географско подручје, УГП:", "Србија, Војводина"],
  ["Година, ГО:", "2026."],
  ["Издавач, ИЗ:", "Ауторов репринт"],
  ["Место и адреса, МА:", "21000 Нови Сад, Трг Доситеја Обрадовића 6"],
  ["Физички опис рада, ФО:\n(поглавља/страна/цитата/табела/слика/графика/прилога)", "6 / 20 / 13 / 3 / 4 / 0 / 0"],
  ["Научна област, НО:", "Електротехника и рачунарско инжењерство"],
  ["Научна дисциплина, НД:", "Аутоматика и управљање системима"],
  ["Предметна одредница/Кључне речи, ПО:", "Дигитална обрада сигнала, фреквенцијски одзив, корекција звука, синусни свип, параметарски еквилајзер"],
  ["УДК:", ""],
  ["Чува се, ЧУ:", "У библиотеци Факултета техничких наука, Нови Сад"],
  ["Важна напомена, ВН:", ""],
  ["Извод, ИЗ:", "Циљ овог дипломског рада је реализација софтверске апликације која аутоматски мери и коригује фреквенцијски одзив аудио система. Апликација репродукује познат тест-сигнал (експоненцијални синусни свип или ружичасти шум) кроз звучнике и истовремено га снима микрофоном, деконволуцијом односно Велчовом методом процењује одзив система по ISO 1/3-октавним опсезима, рачуна корекцију према изабраној циљној криви и извози је у три формата: параметарски (Equalizer APO / Peace), листу вредности за eqMac и GraphicEQ (Wavelet). Апликација је реализована у програмском језику Python, а тачност мерења потврђена је на систему са познатим одзивом (грешка мања од 0.3 dB)."],
  ["Датум прихватања теме, ДП:", ""],
  ["Датум одбране, ДО:", ""],
  ["Чланови комисије, КО:", "Председник: Проф. др Жељко Кановић\nЧлан: Доц. др Владимир Бугарски\nЧлан, ментор: Проф. др Филип Кулић"],
]));
children.push(pageBreak());

// ============ КДИ — ЕНГЛЕСКИ ============
children.push(
  coverLine("UNIVERSITY OF NOVI SAD  FACULTY OF TECHNICAL SCIENCES", { align: AlignmentType.LEFT, size: 18, bold: true, before: 0 }),
  coverLine("21000 NOVI SAD, Trg Dositeja Obradovića 6", { align: AlignmentType.LEFT, size: 18 }),
  coverLine("KEY WORDS DOCUMENTATION", { size: 20, bold: true, before: 160, after: 200 })
);
children.push(kviTable([
  ["Accession number, ANO:", ""],
  ["Identification number, INO:", ""],
  ["Document type, DT:", "Monographic publication"],
  ["Type of record, TR:", "Textually printed document"],
  ["Contents code, CC:", "Diploma thesis"],
  ["Author, AU:", "Stefan Škrivan"],
  ["Mentor, MN:", "Professor Filip Kulić"],
  ["Title, TI:", "Automatic Correction of Audio System Frequency Response Using Digital Signal Processing"],
  ["Language of text, LT:", "Serbian"],
  ["Language of abstract, LA:", "Serbian"],
  ["Country of publication, CP:", "Serbia"],
  ["Locality of publication, LP:", "Serbia, Vojvodina"],
  ["Publication year, PY:", "2026."],
  ["Publisher, PB:", "Author's reprint"],
  ["Publication place, PP:", "21000 Novi Sad, Trg Dositeja Obradovica 6"],
  ["Physical description, PD:\n(chapters/pages/ref./tables/pictures/graphs/appendixes)", "6 / 20 / 13 / 3 / 4 / 0 / 0"],
  ["Scientific field, SF:", "Electrical and Computer Engineering"],
  ["Scientific discipline, SD:", "Automation and control systems"],
  ["Subject/Key words, S/KW:", "Digital signal processing, frequency response, audio correction, sine sweep, parametric equalizer"],
  ["UC:", ""],
  ["Holding data, HD:", "The Library of Faculty of Technical Sciences, Novi Sad, Serbia"],
  ["Note, N:", ""],
  ["Abstract, AB:", "The aim of this diploma thesis is the implementation of a software application that automatically measures and corrects the frequency response of an audio system. The application plays a known test signal (an exponential sine sweep or pink noise) through the loudspeakers while recording it with a microphone, estimates the system response over ISO 1/3-octave bands via deconvolution or Welch's method, computes a correction toward a selected target curve, and exports it in three formats: parametric (Equalizer APO / Peace), a value list for eqMac, and GraphicEQ (Wavelet). The application is implemented in Python, and the measurement accuracy has been verified on a system with a known response (error below 0.3 dB)."],
  ["Accepted by the Scientific Board on, ASB:", ""],
  ["Defended on, DE:", ""],
  ["Defended Board, DB:", "President: Professor Željko Kanović\nMember: Assistant Professor Vladimir Bugarski\nMember, Mentor: Professor Filip Kulić"],
]));
children.push(pageBreak());

// ============ ЗАДАТАК ЗА ЗАВРШНИ РАД ============
children.push(
  coverLine("УНИВЕРЗИТЕТ У НОВОМ САДУ  ФАКУЛТЕТ ТЕХНИЧКИХ НАУКА", { align: AlignmentType.LEFT, size: 18, bold: true, before: 0 }),
  coverLine("21000 НОВИ САД, Трг Доситеја Обрадовића 6", { align: AlignmentType.LEFT, size: 18, after: 200 }),
  coverLine("ЗАДАТАК ЗА ЗАВРШНИ РАД", { size: 22, bold: true, after: 40 }),
  coverLine("Број: ______      Датум: ______", { size: 18, after: 200 }),
  coverLine("(Податке уноси предметни наставник - ментор)", { size: 16, italics: true, after: 240 })
);
children.push(p("Студијски програм: Рачунарство и аутоматика"));
children.push(p("Студент: Стефан Шкриван      Број индекса: RA116/2022"));
children.push(p("Степен и врста студија: Основне академске студије, VII-1a"));
children.push(p("Област: Аутоматика и управљање системима; Системи аутоматског управљања"));
children.push(p("Ментор: Проф. др Филип Кулић"));
children.push(p("НА ОСНОВУ ПОДНЕТЕ ПРИЈАВЕ, ПРИЛОЖЕНЕ ДОКУМЕНТАЦИЈЕ И ОДРЕДБИ СТАТУТА ФАКУЛТЕТА ИЗДАЈЕ СЕ ЗАДАТАК ЗА ЗАВРШНИ РАД, СА СЛЕДЕЋИМ ЕЛЕМЕНТИМА:", { bold: true }));
children.push(bullet("проблем – тема рада;"));
children.push(bullet("начин решавања проблема и начин практичне провере резултата рада, ако је таква провера неопходна;"));
children.push(coverLine("НАСЛОВ ЗАВРШНОГ РАДА:", { align: AlignmentType.LEFT, bold: true, before: 240 }));
children.push(p("Аутоматска корекција фреквенцијског одзива аудио система применом дигиталне обраде сигнала", { bold: true }));
children.push(coverLine("ТЕКСТ ЗАДАТКА:", { align: AlignmentType.LEFT, bold: true, before: 240 }));
children.push(p("Задатак овог дипломског рада је да се реализује софтверска апликација која аутоматски мери и коригује фреквенцијски одзив аудио система. Апликација треба да репродукује познат тест-сигнал (експоненцијални синусни свип или ружичасти шум) кроз звучнике и да га истовремено снима микрофоном, да процени одзив система по стандардизованим ISO фреквенцијским опсезима, израчуна корекцију према изабраној циљној криви и извезе је у формате које прихватају бесплатни еквилајзери Equalizer APO / Peace (Windows) и Wavelet (Android). Апликацију реализовати у програмском језику Python са графичким корисничким интерфејсом, уз подршку за произвољан микрофон и контролу нивоа снимања. Тачност имплементираног мерног ланца проверити на систему са познатим, унапред задатим одзивом."));
children.push(coverLine("Руководилац студијског програма:                    Ментор рада:", { align: AlignmentType.LEFT, before: 500 }));
children.push(coverLine("Проф. др Иван Каштелан                    Проф. др Филип Кулић", { align: AlignmentType.LEFT, before: 200 }));
children.push(coverLine("Примерак за:  - Студента;  - Ментора", { align: AlignmentType.LEFT, size: 16, italics: true, before: 400 }));
children.push(pageBreak());

// ============ САДРЖАЈ ============
const sadrzaj = [
  h1("САДРЖАЈ"),
  ...(function () {
    const tp = __dirname + "/toc.json";
    if (fs.existsSync(tp)) {
      const j = JSON.parse(fs.readFileSync(tp, "utf8"));
      const items = Array.isArray(j) ? j : j.toc;
      const slike = Array.isArray(j) ? [] : (j.slike || []);
      const red = items.map((it) => tocRow(it.text, it.page, it.level));
      if (slike.length) {
        red.push(pageBreak(), h1("СПИСАК СЛИКА"),
                 ...slike.map((it) => figRow(it.text, it.page)));
      }
      return red;
    }
    // први пролаз: празни редови са истим бројем линија (за мерење страна)
    return [new TableOfContents("Sadržaj", { hyperlink: true, headingStyleRange: "1-2" })];
  })(),
  pageBreak(),
];
children.push(...sadrzaj);

let frontMatter = children.splice(0, children.length);
let telo = null;
if (SAMO_TELO) {
  // једна секција: САДРЖАЈ + поглавља (без насловне/изјаве/КДИ/задатка)
  telo = sadrzaj;
  frontMatter = [];
}

// ============ 1. УВОД ============
children.push(h1("1. Увод"));

children.push(h2("1.1 Мотивација"));
children.push(p("Фреквенцијски одзив реалног аудио система — звучника у просторији, слушалица или уграђених звучника монитора и лаптопа — ретко је раван у чујном опсегу од 20 Hz до 20 kHz. Резонанце просторије и ограничења електроакустичких претварача доводе до тога да се поједини фреквенцијски опсези истичу, а други буду пригушени, што се чујно манифестује као обојеност звука: пренаглашен или недовољан бас, оштрина или пригушеност високих тонова."));
children.push(p("Бесплатан софтвер отвореног кода Equalizer APO [1], уз графички интерфејс Peace [2], омогућава примену параметарске корекције на Windows систему, али не садржи алат за мерење нити за аутоматско рачунање параметара филтара — корисник мора сам да измери одзив и ручно унесе десетине парова вредности (фреквенција, појачање, Q фактор). Постојећа аутоматска решења попут алата AutoEq [3] генеришу корекцију искључиво за слушалице, из готове базе мерења, а не за произвољан систем измерен у корисниковом окружењу. Комерцијални системи за корекцију просторије (Dirac Live, Audyssey) захтевају лиценциран софтвер и мерну опрему."));
children.push(p("Мотивација овог рада је да се цео поступак — мерење, рачунање корекције и извоз — аутоматизује у једној апликацији, уз минималне хардверске захтеве: обичан микрофон (уграђени микрофон рачунара, USB микрофон или слушалице са микрофоном) и звучнике који се коригују."));

children.push(h2("1.2 Преглед система и циљеви рада"));
children.push(p("У оквиру рада реализована је десктоп апликација у програмском језику Python која: (1) репродукује познат тест-сигнал (експоненцијални синусни свип или ружичасти шум) кроз звучнике и истовремено га снима микрофоном, уз претходну визуелну контролу нивоа снимања; (2) из снимка процењује одзив система по стандардизованим ISO фреквенцијским опсезима — деконволуцијом свипа, односно поређењем спектара код шума; (3) рачуна корекцију према изабраној циљној криви (равна или благо опадајућа), уз ограничења која штите звучник и гласноћу репродукције; и (4) извози корекцију у три формата: параметарски (Equalizer APO / Peace, Windows), листу вредности за eqMac (macOS) и GraphicEQ (Wavelet, Android)."));
children.push(p("Циљ рада јесте да се кроз конкретан, функционалан софтверски пројекат прикаже како се теоријски концепти дигиталне обраде сигнала — одабирање, Фуријеова анализа, прозорске функције, процена спектра, конволуција и дигитални филтри — непосредно примењују у реалном инжењерском проблему. Посебна пажња посвећена је практичним проблемима мерења ван лабораторијских услова: шуму просторије, ограничењима малих звучника и необјективности јефтиних микрофона. У наставку рада дате су теоријске основе (поглавље 2), опис реализованог система (поглавље 3), резултати тестирања (поглавље 4), закључак (поглавље 5) и литература (поглавље 6)."));

children.push(pageBreak());

// ============ 2. ТЕОРИЈСКЕ ОСНОВЕ ============
children.push(h1("2. Теоријске основе"));
children.push(p("У овом поглављу сумирани су концепти дигиталне обраде сигнала на којима се заснива имплементација, према материјалима предмета „Примена DSP у управљању“ [4] и стандардној литератури [5]. Уз сваки концепт наведено је место у апликацији на којем је примењен."));

children.push(h2("2.1 Сигнали и дискретни системи"));
children.push(p("Дискретан сигнал x(n) добија се одабирањем континуалног сигнала у еквидистантним временским тренуцима. Сваки дискретан низ може се представити као сума померених и скалираних јединичних импулса, што је основ операције конволуције [4]. Линеаран временски инваријантан (ЛВИ) систем у потпуности је описан импулсним одзивом h(n): одзив на произвољан улаз је конволуција, која у z-домену прелази у множење Y(z) = X(z)·H(z). Систем без повратне спреге је нерекурзиван (FIR), а са повратном спрегом рекурзиван (IIR) [4]."));
children.push(eq([
  mr("x(n) = "), msum([mr("k = −∞")], [mr("∞")], [mr("x(k)·δ(n−k)")]),
]));
children.push(eq([
  mr("y(n) = x(n) ∗ h(n) = "), msum([mr("k = −∞")], [mr("∞")], [mr("x(k)·h(n−k)")]),
]));
children.push(p("Фреквенцијски одзив ЛВИ система добија се сменом z = e^{jΩ} у функцији преноса, а појачање у децибелима дефинише се као g(Ω) = 20·log₁₀|H(e^{jΩ})| [4]. Ово је облик у ком апликација рачуна и приказује све криве: разлика два нивоа изражена преко 10·log₁₀ односа спектралних густина снаге еквивалентна је изразу 20·log₁₀ односа амплитуда, јер је спектрална густина снаге пропорционална квадрату амплитуде спектра (10·log₁₀(|H|²) = 20·log₁₀|H|)."));

children.push(h2("2.2 Одабирање сигнала и Никвист–Шенонова теорема"));
children.push(p("Спектар одабраног сигнала периодичан је са периодом једнаким фреквенцији одабирања, па фреквенција одабирања мора бити бар двоструко већа од највише фреквенције у сигналу (f_{s} > 2·f_{max}); у супротном долази до преклапања спектара (aliasing) које се накнадно не може отклонити [4], [5]. У апликацији се одабирање не имплементира експлицитно — обавља га аналогно-дигитални конвертор звучне картице, који садржи и хардверски anti-aliasing филтар. Апликација, међутим, мора да ради са произвољним микрофоном: модул audio_capture.py зато набраја доступне улазне уређаје и за одабрани уређај аутоматски проналази комбинацију фреквенције одабирања и броја канала коју оперативни систем прихвата."));

children.push(h2("2.3 Дискретна Фуријеова трансформација и FFT"));
children.push(p("Фуријеова трансформација дискретног сигнала (DTFT) континуална је и периодична по фреквенцији, па се за нумеричко израчунавање дискретизује у N тачака, чиме се добија Дискретна Фуријеова трансформација (DFT) [4]. Директно израчунавање захтева O(N²) операција; Кули–Такијев алгоритам брзе Фуријеове трансформације (FFT) [6] своди сложеност на O(N·log N) и основа је сваке практичне спектралне анализе. Апликација FFT користи на два места: посредно, кроз функцију scipy.signal.welch библиотеке SciPy [7] при процени спектра, и непосредно (np.fft) при деконволуцији свипа (потпоглавље 2.5)."));

children.push(eq([
  mr("X(k) = "), msum([mr("n = 0")], [mr("N−1")], [mr("x(n)·"), msup([mr("e")], [mr("−j2πkn/N")])]),
  mr(",      k = 0, …, N−1"),
]));

children.push(h2("2.4 Прозорске функције и Велчова метода"));
children.push(p("DFT се у пракси примењује над сегментом сигнала коначне дужине, што одговара множењу прозорском функцијом и изазива цурење спектра — појаву лажних компоненти услед бочних лукова спектра прозора [4]. Цурење се смањује прозорима са нижим бочним луковима, по цену ширег главног лука (табела 2.1)."));

children.push(table(
  ["Прозорска функција", "Ширина главног лука", "Слабљење 1. бочног лука [dB]", "Опадање лукова [dB/окт]"],
  [
    ["Правоугаона", "4π/N", "13.2", "6"],
    ["Ханова", "8π/N", "31.2", "18"],
    ["Хемингова", "8π/N", "42.4", "6"],
    ["Блекманова", "12π/N", "58", "18"],
  ],
  [2200, 1940, 2560, 2200]
));
children.push(caption("Табела 2.1 — Поређење прозорских функција [4]."));

children.push(p("За процену спектралне густине снаге (PSD) коришћена је Велчова метода [8]: сигнал се дели на сегменте који се преклапају 50%, сваки се множи Хановим прозором, рачуна се периодограм сваког сегмента и периодограми се усредњавају. Усредњавање смањује варијансу процене по цену фреквенцијске резолуције — повољан компромис за шумовите сигнале из реалне просторије. У апликацији: scipy.signal.welch(samples, fs, window='hann', nperseg=4096), уз конверзију у децибеле:"));

children.push(eq([ mr("L(f) = 10·log₁₀(PSD(f))   [dB]") ]));
children.push(eq([
  msub([mr("w")], [mr("Hann")]), mr("(n) = "), mfrac([mr("1")], [mr("2")]),
  mr("·[1 − cos("), mfrac([mr("2πn")], [mr("N−1")]), mr(")],   n = 0, …, N−1"),
]));

children.push(h2("2.5 Мерење одзива: ружичасти шум и експоненцијални свип"));
children.push(p("Одзив система мери се тако што апликација репродукује тест-сигнал познатог спектра и истовремено снима резултат микрофоном. Снимак садржи спектар тест-сигнала обликован одзивом система (звучник + просторија + микрофон), па се одзив добија уклањањем познатог облика тест-сигнала. Реализована су два поступка:"));
children.push(bullet("Ружичасти шум — стационаран сигнал са једнаком енергијом по октави (PSD ∝ 1/f), генерисан обликовањем спектра белог шума. Одзив се добија одузимањем PSD криве стимулуса од PSD криве снимка (обе процењене Велчовом методом): system(f) = recorded(f) − stimulus(f) у dB. Поступак је једноставан и нема потребе за временским поравнањем снимка и стимулуса."));
children.push(bullet("Експоненцијални синусни свип (Фаринина метода [9]) — сигнал чија тренутна фреквенција расте експоненцијално, тако да у сваком тренутку сва енергија лежи на једној фреквенцији. Снимак се деконволуише инверзним филтром (временски обрнут свип са експоненцијалном амплитудском анвелопом која компензује −3 dB/окт нагиб свипа), чиме се добија импулсни одзив система. Прозорирањем око главног пика импулсног одзива одбацују се хармонијска изобличења (која се у деконволуисаном сигналу појављују пре пика) и уклања зависност од непознатог кашњења репродукције и снимања; амплитудски одзив се затим добија Фуријеовом трансформацијом прозорираног сегмента."));
children.push(eq([
  mr("f(t) = f₁·"),
  msup([new MathRoundBrackets({ children: [mfrac([mr("f₂")], [mr("f₁")])] })], [mfrac([mr("t")], [mr("T")])]),
  mr(",   0 ≤ t < T"),
]));
children.push(eq([
  mr("x(t) = sin"),
  new MathSquareBrackets({ children: [
    mfrac([mr("2π·f₁·T")], [mr("ln(f₂/f₁)")]), mr("·"),
    new MathRoundBrackets({ children: [ msup([mr("e")], [mr("(t/T)·ln(f₂/f₁)")]), mr(" − 1") ] }),
  ]}),
]));
children.push(eq([
  msup([mr("s")], [mr("−1")]), mr("(t) = s(T−t)·"),
  msup([mr("e")], [mr("−(t/T)·ln(f₂/f₁)")]),
]));
children.push(eq([
  mr("h(t) = y(t) ∗ "), msup([mr("s")], [mr("−1")]),
  mr("(t)   →   H(f) = |FFT("), msub([mr("h")], [mr("w")]), mr("(t))|"),
]));

children.push(p("Свип је генерисан у ширем опсегу од анализираног (од 10 Hz до непосредно испод Никвистове фреквенције), јер су деконволуција и прелазне појаве (fade-in/out) непоуздане на самим ивицама опсега. Мерење се може поновити више пута, а добијене криве се усредњавају ради смањења шума процене. Поређење два поступка при различитим нивоима шума просторије дато је у потпоглављу 4.2."));

children.push(h2("2.6 Параметарски филтри и Equalizer APO"));
children.push(p("Параметарски (peaking, PK) филтар јесте IIR систем другог реда (biquad) који подиже или спушта ниво у околини централне фреквенције f₀, за задато појачање G [dB] и ширину опсега одређену фактором доброте Q. Стандардне формуле коефицијената дате су у приручнику „Audio EQ Cookbook“ [10]:"));
children.push(eq([
  mr("ω₀ = "), mfrac([mr("2π·f₀")], [mr("fs")]), mr(",      α = "),
  mfrac([mr("sin(ω₀)")], [mr("2·Q")]), mr(",      A = "),
  msup([mr("10")], [mfrac([mr("G")], [mr("40")])]),
]));
children.push(eq([ mr("b₀ = 1 + α·A,    b₁ = −2·cos(ω₀),    b₂ = 1 − α·A") ]));
children.push(eq([ mr("a₀ = 1 + α/A,    a₁ = −2·cos(ω₀),    a₂ = 1 − α/A") ]));
children.push(eq([
  mr("y(n) = "), mfrac([mr("b₀")], [mr("a₀")]), mr("·x(n) + "),
  mfrac([mr("b₁")], [mr("a₀")]), mr("·x(n−1) + "),
  mfrac([mr("b₂")], [mr("a₀")]), mr("·x(n−2)"),
]));
children.push(eq([
  mr("− "), mfrac([mr("a₁")], [mr("a₀")]), mr("·y(n−1) − "),
  mfrac([mr("a₂")], [mr("a₀")]), mr("·y(n−2)"),
]));
children.push(p("Коефицијенти bᵢ и aᵢ нормализују се дељењем са a₀, па филтар има преносну функцију H(z) = (b₀ + b₁z⁻¹ + b₂z⁻²)/(a₀ + a₁z⁻¹ + a₂z⁻²). Апликација не извршава филтрирање у реалном времену — то чини Equalizer APO [1] у аудио стеку оперативног система — већ одређује параметре (f₀, G, Q) сваког филтра. Коришћена је Peace конвенција [2]: Q = 4.32 за 31 филтар на 1/3-октавним фреквенцијама, односно Q = 1.41 за 10 филтара на октавним фреквенцијама, чиме се суседни филтри глатко преклапају у −3 dB тачкама."));
children.push(p("Уз сваки скуп филтара израчунава се и Preamp — глобално утишање које спречава да позитивна појачања доведу сигнал изнад 0 dBFS (дигитално засићење): Preamp = −(максимално позитивно појачање) − 0.5 dB резерве. Из ове формуле следи важан практичан закључак (потпоглавље 4.3): што су дозвољена појачања већа, то је излаз тиши, па се појачања и резови ограничавају асиметрично."));

children.push(h2("2.7 ISO фреквенцијски опсези, интерполација и изглађивање"));
children.push(p("Људски слух перципира висину тона приближно логаритамски, па стандард ISO 266 [11] дефинише централне фреквенције акустичких мерења као геометријску прогресију: 31 трећинско-октавни опсег од 20 Hz до 20 kHz, односно 10 октавних опсега. PSD крива, дефинисана на линеарно распоређеним тачкама, интерполише се на ISO опсеге у log₁₀(f) простору, чиме је грешка интерполације равномерна по перцепционо једнаким корацима. Коначна корекциона крива изглађује се Гаусовим филтром (σ = 0.8 опсега) — конволуцијом низа појачања са Гаусовим језгром дуж фреквенцијске осе — чиме се уклањају уски артефакти мерења (нпр. собне резонанце високог Q фактора које корекција са 31 филтром ионако не може веродостојно исправити)."));

children.push(eq([
  msub([mr("f")], [mr("k")]), mr(" = 1000·"), msup([mr("2")], [mfrac([mr("k")], [mr("3")])]),
  mr(",   k = …, −2, −1, 0, 1, 2, …"),
]));
children.push(eq([
  msub([mr("L")], [mr("target")]), mr("(f) = −T·log₂"),
  new MathRoundBrackets({ children: [mfrac([mr("f")], [mr("f₀")])] }),
  mr("   (room),      "), msub([mr("L")], [mr("target")]), mr("(f) = 0 dB   (flat)"),
]));
children.push(eq([ mr("f₀ = 1000 Hz,    T = 1 dB/окт") ]));
children.push(eq([
  mr("correction(f) = "), msub([mr("L")], [mr("target")]), mr("(f) − "),
  msub([mr("L")], [mr("measured")]), mr("(f)"),
]));
children.push(eq([ mr("Preamp = −max(correction⁺) − 0.5 dB") ]));

children.push(pageBreak());

// ============ 3. ОПИС СИСТЕМА ============
children.push(h1("3. Опис система"));

children.push(h2("3.1 Архитектура апликације"));
children.push(p("Апликација је реализована у програмском језику Python (3.10+), уз библиотеке NumPy и SciPy [7] за нумеричку обраду, sounddevice [12] за репродукцију и снимање звука, matplotlib за графике и tkinter за кориснички интерфејс. Слој обраде одвојен је од интерфејса и може се независно тестирати:"));
children.push(bullet("audio_capture.py — учитавање WAV записа, избор улазног уређаја, истовремена репродукција и снимање (sd.playrec), праћење нивоа улаза у реалном времену;"));
children.push(bullet("dsp.py — генерисање тест-сигнала, процена одзива (Велчова метода / деконволуција свипа), циљне криве, ограничења и изглађивање;"));
children.push(bullet("eq_export.py — генерисање излазних формата корекције;"));
children.push(bullet("пакет gui/ — прозор са картицама, компоненте за мерење и приказ кривих."));

children.push(h2("3.2 Ток рада кроз апликацију"));
children.push(numbered("Корисник провером нивоа (Check Level) подеси гласноћу: апликација репродукује ружичасти шум у петљи и приказује тренутни вршни ниво улаза на траци са зонама (претихо / добро: −24 до −6 dBFS / прегласно), уз текстуално упутство да гласноћу треба повећати или смањити."));
children.push(numbered("Покрене мерење: апликација репродукује изабрани тест-сигнал (свип, подразумевано, или ружичасти шум; трајање 5–15 s; 1–3 понављања чије се криве усредњавају) и истовремено снима микрофоном."));
children.push(numbered("Изабере циљну криву (равна или благо опадајућа „room“ крива), тип звучника и границе корекције, па израчуна корекцију — приказују се измерени одзив, циљна крива и корекција на заједничком графику."));
children.push(numbered("На картици за извоз изабере формат (параметарски за Peace / Equalizer APO, листа за eqMac на macOS-у, или GraphicEQ за Wavelet) и сачува фајл, односно копира садржај у привремену меморију."));
children.push(...figureImage("01_kartica_merenje.png", "Слика 3.1 —", "Картица за мерење: избор тест-сигнала, провера нивоа и измерени одзив"));

children.push(h2("3.3 Мерење одзива"));
children.push(p("Мерење користи истовремену репродукцију и снимање (sounddevice.playrec), чиме су стимулус и снимак временски поравнати у оквиру исте звучне картице. Пре мерења апликација за изабрани микрофон аутоматски проналази подржану фреквенцију одабирања. Након снимања проверава се да сигнал није тишина (заштита од искљученог или погрешно изабраног микрофона). Свако од 1–3 понављања мерења се независно обрађује до криве одзива по ISO опсезима, а криве се затим усредњавају — чиме се шум процене смањује без продужавања појединачног снимка."));
children.push(p("Процена одзива из снимка зависи од тест-сигнала (потпоглавље 2.5): за свип се снимак деконволуише инверзним филтром, импулсни одзив се прозорира око главног пика (5 ms пре, 300 ms после, са Хановим fade-out репом) и трансформише у фреквенцијски домен; за ружичасти шум се од PSD криве снимка одузима PSD крива стимулуса. У оба случаја резултат се своди на нулту средњу вредност — задржава се само облик одзива, не и апсолутни ниво."));

children.push(h2("3.4 Рачунање корекције"));
children.push(p("Корекција се рачуна као разлика циљне криве и измереног одзива, correction(f) = target(f) − system(f), а затим се на њу примењују три врсте ограничења, редом:"));
children.push(numbered("Гаусово изглађивање (σ = 0.8 опсега) уклања уске артефакте мерења.", 1));
children.push(numbered("Асиметрично ограничавање: резови су дозвољени до −12 dB, а појачања посебно и мало (0, 3 или 6 dB; подразумевано 6). Разлог је двострук: свако позитивно појачање захтева једнако велики негативан Preamp (тиши излаз), а појачавање фреквенција које звучник једва репродукује троши снагу појачала на нечујан садржај. Опција „0 dB (само резови)“ даје Preamp од 0 dB — најгласнији излаз — и потпуно елиминише могућност да корекција „пумпа“ проблематичне опсеге.", 1));
children.push(numbered("Границе употребљивог опсега звучника: испод доње границе (подесиве; нпр. 200 Hz за звучник монитора без вуфера) појачања се укидају и додаје се прогресиван рез од 6 dB/октави наниже — енергија коју мембрана не може претворити у звук изазива само механичко зујање и изобличење; изнад горње границе појачања се такође укидају. Изабрани тип звучника (са вуфером / полични / без вуфера / врло мали) поставља почетне вредности граница, које корисник по потреби коригује.", 1));
children.push(...codeBlock([
  "def build_correction_to_target(system_db, target_db,",
  "                               max_boost_db=6.0, max_cut_db=12.0, smooth_sigma=0.8):",
  "    correction = target_db - system_db",
  "    correction = np.nan_to_num(correction, nan=0.0)",
  "    correction = smooth_curve(correction, sigma=smooth_sigma)",
  "    return np.clip(correction, -max_cut_db, max_boost_db)",
]));
children.push(caption("Исечак кода 3.4.1 — Корекција према циљној криви са асиметричним ограничењима (dsp.py)."));
children.push(p("Поред корекције према циљној криви, задржан је и алтернативни режим према референтном профилу: одзив система који се коригује пореди се са раније снимљеним и сачуваним одзивом система чији звук корисник сматра пожељним. Овај режим има и једну посебну особину: пошто се оба снимка праве истим микрофоном, обојеност микрофона се у одузимању потире."));

children.push(h2("3.5 Формати излаза"));
children.push(p("Корекција се извози у три формата. Параметарски формат (Equalizer APO / Peace [1], [2]) садржи Preamp линију и по једну линију за сваки филтар; филтри са појачањем мањим од 0.1 dB се изостављају:"));
children.push(...codeBlock([
  "Preamp: -2.6 dB",
  "Filter 1: ON PK Fc 200 Hz Gain -3.2 dB Q 4.32",
  "Filter 2: ON PK Fc 250 Hz Gain -1.8 dB Q 4.32",
]));
children.push(caption("Исечак 3.5.1 — Параметарски формат (Peace / Equalizer APO)."));
children.push(p("GraphicEQ формат (Wavelet, Android) је једна линија са паровима фреквенција–појачање на фиксној мрежи од 127 тачака (20–19871 Hz) коју дефинише AutoEq [3]; мрежа се генерише као f_{i} = int(20·1.0563^{i}) и мора се тачно поштовати, иначе Wavelet одбија фајл. Пошто овај формат нема Preamp линију, крива се помера тако да јој врх буде на 0 dB (сви резови), чиме је засићење искључено:"));
children.push(...codeBlock([
  "GraphicEQ: 20 -10.1; 21 -8.4; 22 -6.7; 23 -5.1; ... 19871 -0.5",
]));
children.push(caption("Исечак 3.5.2 — GraphicEQ формат (Wavelet)."));
children.push(p("Избор броја опсега (31 или 10) не мења сам GraphicEQ формат — он увек садржи истих 127 тачака — већ одређује број чворова кроз које се крива интерполира. Са 31 опсегом крива задржава трећинско-октавну резолуцију, док се са 10 опсега истих 127 тачака добија развлачењем из свега десет чворова. Уз то, изглађивање σ = 0.8 опсега одговара ширини од 0.27 октаве при 31 опсегу, а 0.8 октаве при 10 опсега, па се крива додатно изглађује. На стварном мерењу вишеканалног звучног система (soundbar) разлика између две варијанте износила је око 1 dB у просеку, а до 4–6 dB у горњем делу опсега, дакле на прагу чујности и изнад њега. За GraphicEQ извоз стога треба користити 31 опсег; варијанта са 10 опсега оправдана је само када циљни еквилајзер физички има десет клизача."));
children.push(p("Пошто су развој и провера апликације рађени на macOS систему, где Equalizer APO не постоји, додата је и трећа опција намењена бесплатном системском еквилајзеру eqMac. eqMac нема параметарски увоз — његов напредни еквилајзер је графички са 10 октавних опсега — па се корекција интерполира на тих 10 опсега (32 Hz – 16 kHz) и приказује као читљива листа вредности за ручни унос на клизаче. Тиме иста измерена корекција остаје применљива и на macOS-у, без промене у мерном ланцу."));
children.push(...figureImage("04_kartica_izvoz_peace.png", "Слика 3.2 —", "Картица за извоз са прегледом генерисаног фајла и избором формата (параметарски / eqMac / GraphicEQ)"));

children.push(h2("3.6 Графички кориснички интерфејс"));
children.push(p("Интерфејс је реализован у tkinter библиотеци са тамном темом. Графици (matplotlib) користе логаритамску фреквенцијску осу 20 Hz – 20 kHz; измерени одзив приказан је коралном, циљна крива тиркизном, а корекција жутом бојом, уз осенчену зону испод доње границе звучника. Мерење и провера нивоа извршавају се у посебним нитима, тако да интерфејс остаје одзиван; стање траке нивоа освежава се ~16 пута у секунди."));
children.push(...figureImage("03_grafik_korekcija.png", "Слика 3.3 —", "Измерени одзив, циљна крива и корекција на заједничком графику"));

children.push(pageBreak());

// ============ 4. РЕЗУЛТАТИ И ТЕСТИРАЊЕ ============
children.push(h1("4. Резултати и тестирање"));

children.push(h2("4.1 Верификација мерења на познатом систему"));
children.push(p("Тачност мерног ланца проверена је на систему са познатим, аналитички израчунљивим одзивом: рекурзивном филтру првог реда y(n) = x(n) + 0.7·y(n−1), који наглашава ниске фреквенције (теоријско појачање на најнижим фреквенцијама 20·log₁₀(1/0.3) ≈ 10.46 dB). Тест-сигнал је пропуштен кроз филтар уместо кроз стварни звучник, па је измерена крива упоређена са теоријском на свим ISO опсезима."));
children.push(p("Свип мерење постигло је средњу апсолутну грешку од 0.21 dB (највећу 0.66 dB), а мерење ружичастим шумом грешку испод 0.01 dB — оба знатно испод чујног прага од приближно 1 dB. Претходно је верификована и сама деконволуција: свип деконволуисан сопственим инверзним филтром даје спектар раван у границама од 1.6 dB у опсегу 50 Hz – 15 kHz."));

children.push(h2("4.2 Понашање у присуству шума просторије"));
children.push(p("Реална мерења се изводе уз позадински шум (саобраћај, вентилација, рачунар). Утицај шума испитан је додавањем синтетичког нискофреквенцијски обојеног шума растуће снаге у снимак из потпоглавља 4.1; однос сигнал/шум (SNR) рачунат је из односа снага корисног сигнала и шума. Резултати су у табели 4.1."));

children.push(table(
  ["SNR [dB]", "Свип — средња грешка [dB]", "Ружичасти шум — средња грешка [dB]"],
  [
    ["+17.5", "0.20", "0.02"],
    ["+6.8", "0.20", "0.15"],
    ["−2.3", "0.24", "0.55"],
    ["−12.3", "0.40", "2.12"],
    ["−23.2", "0.96", "2.58"],
  ],
  [2020, 3300, 3580]
));
children.push(caption("Табела 4.1 — Грешка мерења у зависности од односа сигнал/шум."));

children.push(p("У тихим условима оба поступка су практично једнако тачна. Са порастом шума, грешка мерења шумом расте брзо (шум просторије се не може разликовати од стимулуса исте природе), док свип задржава грешку испод 1 dB чак и при SNR од −23 dB — сва енергија свипа концентрисана је у једној фреквенцији у датом тренутку, а деконволуција и прозорирање импулсног одзива одбацују већину некорелисаног шума. Зато је свип подразумеван тест-сигнал у апликацији, посебно важан код тихих звучника који се не смеју гласно терати."));

children.push(h2("4.3 Утицај ограничења појачања на гласноћу"));
children.push(p("На стварном мерењу звучника уграђеног у монитор рачунара, корекција према равној циљној криви без ограничења појачања захтевала је до +12 dB на крајевима опсега (које такав звучник физички не репродукује), што је по формули из потпоглавља 2.6 форсирало Preamp од −12.5 dB — цео систем осетно тиши. Табела 4.2 приказује како ограничење појачања утиче на Preamp за исто мерење."));

children.push(table(
  ["Највеће дозвољено појачање", "Preamp [dB]", "Разлика у гласноћи"],
  [
    ["+12 dB (без ограничења)", "−12.5", "— (референца)"],
    ["+6 dB", "−6.5", "+6 dB гласније"],
    ["+3 dB", "−3.5", "+9 dB гласније"],
    ["0 dB (само резови)", "0.0", "+12.5 dB гласније"],
  ],
  [3760, 2175, 2965]
));
children.push(caption("Табела 4.2 — Утицај ограничења појачања на Preamp (мерење звучника монитора)."));

children.push(p("Комбинација „само резови“ + границе употребљивог опсега показала се у пракси најбољом за мале звучнике: излаз остаје пуне гласноће, корекција уклања изражене врхове одзива, а прогресиван рез испод доње границе (200–300 Hz за звучник монитора) уклонио је механичко зујање мембране које се јављало када је корекција покушавала да појача бас."));
children.push(...figureImage("05_peace_primenjen.png", "Слика 4.1 —", "Генерисани параметарски фајл учитан у Peace (Equalizer APO): Preamp −3.5 dB и филтри са Q = 4.32 на ISO опсезима"));

children.push(h2("4.4 Ограничења система"));
children.push(bullet("Обојеност микрофона: одзив микрофона улази у свако мерење идентично и не може се одвојити од одзива звучника поновљеним мерењима истим микрофоном — за то би био потребан калибрациони фајл конкретног микрофона. Јефтини микрофони, наглашени у средњем опсегу ради говора, зато нагињу корекцију ка сечењу средњих и појачавању високих тонова. Практична одбрана су режим „само резови“ и горња граница појачања, а потпуно решење режим референтног профила, у ком се микрофон потире (потпоглавље 3.4). Истраживања преференција слушалаца [13] додатно показују да благо опадајућа циљна крива боље одговара већини од савршено равне."));
children.push(bullet("Нормализација на нулту средњу вредност: процењени одзив се своди на нулту средњу вредност преко свих ISO опсега (потпоглавље 3.3), чиме се уклања непознат апсолутни ниво мерног ланца — појачање звучника, растојање микрофона и његова осетљивост. Код звучника који уопште не репродукују најниже опсеге ова нормализација уводи систематску грешку. На контролном мерењу уграђених звучника лаптопа измерени одзив се кретао од −58 dB на 20 Hz до +21 dB у средњем опсегу: дубоки бас, који недостаје, обара средњу вредност и тиме подиже цео остатак криве изнад циљне. Корекција је услед тога достигла доњу границу од −12 dB у 15 од 31 опсега, па више не носи информацију о облику одзива него делује као готово константно утишање. Практична одбрана је подизање доње границе употребљивог опсега (потпоглавље 3.4), чиме се опсези које звучник не репродукује искључују из корекције; систематски исправније било би средњу вредност рачунати само преко употребљивог опсега звучника, што је природан правац даље дораде."));
children.push(bullet("Примена корекције зависи од аудио путање оперативног система: корекција делује само ако еквилајзер стварно обрађује репродуковани сигнал. На Windows систему Equalizer APO се уграђује у аудио стек, па је тај услов аутоматски испуњен; еквилајзери на macOS-у (нпр. eqMac) стварају виртуелни излазни уређај, те се корекција заобилази ако репродукција иде директно на физички уређај. У контролној провери, у којој је систем поново мерен након примене корекције, преостала корекција остала је готово непромењена — RMS 5.35 dB пре и 4.90 dB после, а на опсегу од 8 kHz, где је задат рез од −12 dB, систем је и даље захтевао −10 dB. То указује да еквилајзер није био у мереној путањи сигнала. Да он ипак делује на уобичајену системску репродукцију потврђено је посебном провером: снимци микрофоном, направљени пре и после укључивања еквилајзера, показују смањење нивоа за неколико децибела у опсегу 500 Hz – 1 kHz и око 8–10 kHz, уз готово непромењен ниво испод 125 Hz, што по знаку и распореду одговара примењеној корекцији; разлика је и јасно чујна при слушању. Пошто иста промена изостаје у мерењу које апликација сама покреће, следи да системска репродукција пролази кроз еквилајзер, док репродукција тест-сигнала из апликације иде директно на излазни уређај. Провери су додатно одмогли и коришћење еквилајзера са свега 10 октавних опсега уместо 31 израчунатог (потпоглавље 3.5) и бежична веза са звучником, будући да бежични кодеци ограничавају пренесени опсег, па корекција изнад те границе не може да поврати садржај који није ни пренет. Поуздана провера корекције у радним условима стога захтева да се претходно потврди да мерна репродукција заиста пролази кроз еквилајзер."));
children.push(bullet("Мерење на једној позицији микрофона: одзив у просторији зависи од позиције, па би просторно усредњавање више мерења (какво користе комерцијални системи) дало репрезентативнију корекцију."));
children.push(bullet("Корекција је искључиво амплитудска — фазна карактеристика и кашњења између канала се не обрађују."));
children.push(bullet("Скуп од највише 31 филтра умереног Q фактора не може исправити врло уске собне резонанце."));

children.push(pageBreak());

// ============ 5. ЗАКЉУЧАК ============
children.push(h1("5. Закључак"));
children.push(p("У раду је пројектована и реализована софтверска апликација која у потпуности аутоматизује корекцију фреквенцијског одзива аудио система: од мерења познатим тест-сигналом (експоненцијални синусни свип са деконволуцијом, односно ружичасти шум са поређењем спектара), преко процене одзива по ISO 1/3-октавним опсезима и рачунања корекције према изабраној циљној криви, до извоза у формате које непосредно прихватају бесплатни еквилајзери Equalizer APO / Peace (Windows), eqMac (macOS) и Wavelet (Android)."));
children.push(p("Тачност мерног ланца потврђена је на систему са познатим одзивом (средња грешка 0.21 dB за свип), а поређење тест-сигнала при различитим нивоима шума показало је јасну предност свипа у бучним условима, што оправдава његов избор за подразумевани поступак. Рад је показао и да квалитетна корекција није само питање тачности мерења: асиметрично ограничавање појачања и резова, границе употребљивог опсега звучника и контрола нивоа снимања пре мерења показали су се у пракси једнако важним — без њих корекција знатно смањује гласноћу, изазива механичко зујање малих звучника или уграђује обојеност мерног микрофона у резултат."));
children.push(p("Кроз реализацију су непосредно примењени кључни концепти дигиталне обраде сигнала: одабирање и Никвист–Шенонова теорема, DFT и FFT, прозорске функције и Велчова процена спектра, конволуција и деконволуција, и IIR параметарски филтри. Јасни правци даљег развоја су подршка за калибрационе фајлове микрофона, нормализација измереног одзива само преко употребљивог опсега звучника, просторно усредњавање мерења са више позиција и провера примењене корекције поновним мерењем, уз претходну потврду да репродукција заиста пролази кроз еквилајзер."));

children.push(pageBreak());

// ============ 6. ЛИТЕРАТУРА ============
// Redosled = redosled prvog citiranja:
// [1] EqAPO (1.1), [2] Peace (1.1), [3] AutoEq (1.1), [4] materijali (2),
// [5] Oppenheim (2), [6] Cooley-Tukey (2.3), [7] SciPy (2.3), [8] Welch (2.4),
// [9] Farina (2.5), [10] Bristow-Johnson (2.6), [11] ISO 266 (2.7),
// [12] sounddevice (3.1), [13] Olive (4.4)
children.push(h1("6. Литература"));
children.push(refItem(1, "Equalizer APO — параметарски еквилајзер за Windows, званична документација, доступно на: https://equalizerapo.com/"));
children.push(refItem(2, "Peace Equalizer — графички интерфејс за Equalizer APO, доступно на: https://peaceequalizer.com/"));
children.push(refItem(3, "J. Pasanen, „AutoEq — Automatic headphone equalization from frequency responses“, GitHub репозиторијум: https://github.com/jaakkopasanen/AutoEq"));
children.push(refItem(4, "Материјали предмета „Примена DSP у управљању“, Факултет техничких наука, Нови Сад (интерна предавања): Сигнали; Елементарни дискретни сигнали; Дискретни системи; Фуријеова трансформација дискретних сигнала; Дискретна Фуријеова трансформација; FIR дигитални филтери; IIR дигитални филтери."));
children.push(refItem(5, "A. V. Oppenheim, A. S. Willsky, S. H. Nawab, Signals and Systems, 2nd ed., Pearson, 1996."));
children.push(refItem(6, "J. W. Cooley, J. W. Tukey, „An Algorithm for the Machine Calculation of Complex Fourier Series“, Mathematics of Computation, vol. 19, no. 90, pp. 297–301, 1965."));
children.push(refItem(7, "P. Virtanen et al., „SciPy 1.0: Fundamental Algorithms for Scientific Computing in Python“, Nature Methods, vol. 17, pp. 261–272, 2020. Документација: https://docs.scipy.org/"));
children.push(refItem(8, "P. D. Welch, „The Use of Fast Fourier Transform for the Estimation of Power Spectra: A Method Based on Time Averaging over Short, Modified Periodograms“, IEEE Transactions on Audio and Electroacoustics, vol. 15, no. 2, pp. 70–73, 1967."));
children.push(refItem(9, "A. Farina, „Simultaneous Measurement of Impulse Response and Distortion with a Swept-Sine Technique“, 108th AES Convention, Paris, 2000."));
children.push(refItem(10, "R. Bristow-Johnson, „Cookbook formulae for audio EQ biquad filter coefficients“ (Audio EQ Cookbook), W3C, доступно на: https://www.w3.org/TR/audio-eq-cookbook/"));
children.push(refItem(11, "ISO 266:1997, Acoustics — Preferred frequencies, International Organization for Standardization, 1997."));
children.push(refItem(12, "python-sounddevice — библиотека за снимање и репродукцију звука, документација: https://python-sounddevice.readthedocs.io/"));
children.push(refItem(13, "S. E. Olive, T. Welti, „The Relationship between Perception and Measurement of Headphone Sound Quality“, 133rd AES Convention, San Francisco, 2012."));

// ---------- sklapanje dokumenta ----------

const MARGIN = 1134; // 20 mm

const doc = new Document({
  // Word osvezi polja (Sadrzaj) pri otvaranju — bez ovoga TOC ostaje prazan
  features: { updateFields: true },
  styles: {
    default: {
      document: { run: { font: FONT, size: SZ } },
      heading1: { run: { font: FONT, size: 28, bold: true, color: "000000" }, paragraph: { spacing: { before: 360, after: 200 } } },
      heading2: { run: { font: FONT, size: 24, bold: true, color: "000000" }, paragraph: { spacing: { before: 260, after: 140 } } },
    },
  },
  numbering: {
    config: [
      { reference: "bullet-list", levels: [{ level: 0, format: LevelFormat.BULLET, text: "•", alignment: AlignmentType.LEFT, style: { paragraph: { indent: { left: 640, hanging: 320 } } } }] },
      { reference: "num-list", levels: [{ level: 0, format: LevelFormat.DECIMAL, text: "%1.", alignment: AlignmentType.LEFT, style: { paragraph: { indent: { left: 640, hanging: 320 } } } }] },
    ],
  },
  sections: SAMO_TELO ? [
    {
      properties: {
        page: {
          size: { width: 11906, height: 16838 },
          margin: { top: MARGIN, bottom: MARGIN, left: MARGIN, right: MARGIN },
          pageNumbers: { start: 0 },
        },
        titlePage: true,
      },
      headers: {
        default: new Header({
          children: [
            new Paragraph({
              alignment: AlignmentType.LEFT,
              children: [new TextRun({ text: "Дипломски рад", font: FONT, size: 20 })],
            }),
          ],
        }),
        first: new Header({ children: [new Paragraph("")] }),
      },
      footers: {
        default: new Footer({
          children: [
            new Paragraph({
              alignment: AlignmentType.CENTER,
              children: [new TextRun({ children: [PageNumber.CURRENT], font: FONT, size: 20 })],
            }),
          ],
        }),
        first: new Footer({ children: [new Paragraph("")] }),
      },
      children: [...telo, ...children],
    },
  ] : [
    {
      properties: {
        page: {
          size: { width: 11906, height: 16838 }, // A4
          margin: { top: MARGIN, bottom: MARGIN, left: MARGIN, right: MARGIN },
        },
      },
      children: frontMatter,
    },
    {
      properties: {
        page: {
          size: { width: 11906, height: 16838 },
          margin: { top: MARGIN, bottom: MARGIN, left: MARGIN, right: MARGIN },
          pageNumbers: { start: 1 },
        },
      },
      footers: {
        default: new Footer({
          children: [
            new Paragraph({
              alignment: AlignmentType.CENTER,
              children: [new TextRun({ children: [PageNumber.CURRENT], font: FONT, size: 20 })],
            }),
          ],
        }),
      },
      children,
    },
  ],
});

Packer.toBuffer(doc).then((buf) => {
  fs.writeFileSync(__dirname + "/" + OUT, buf);
  console.log("OK: " + OUT + " written, " + buf.length + " bytes");
});
