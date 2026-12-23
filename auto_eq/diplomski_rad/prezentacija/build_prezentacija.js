// Prezentacija za odbranu diplomskog rada — "keynote" stil: crna pozadina, velika tipografija,
// jedna ideja po slajdu, bez bullet-a, zaobljeni screenshotovi sa sjajem. Generiše se iz ovog fajla.
//
// Pokretanje:  ../../.venv/bin/python napravi_slike.py   (jednom — pozadine i zaobljene slike u gen/)
//              node build_prezentacija.js                → ćirilica (kao i rad)
//              node build_prezentacija.js --latinica     → ista prezentacija na latinici
// Tekst govora je u govor.js (beleške u slajdovima + Word dokument preko build_govor.js).
const pptxgen = require("pptxgenjs");
const path = require("path");
const fs = require("fs");

const LAT = process.argv.includes("--latinica");
// --svetla: druga verzija iste prezentacije — bela "product page" tema (Apple stil): gradijent u naslovu,
// screenshotovi sa senkom, pločice bez okvira, uža tipografija. Sadržaj je identičan tamnoj verziji.
const SVETLO = process.argv.includes("--svetla");
// --arial: probna verzija sa Arial-om (metrički ≈ Helvetica) za proveru rasporeda u LibreOffice-u,
// koji ne vidi sistemske fontove macOS-a; upisuje se u gen/ da ne pregazi pravu prezentaciju.
const PROBA = process.argv.includes("--arial");
const OVDE = __dirname;
const GEN = path.join(OVDE, "gen");
const IME = `Stefan Škrivan - Prezentacija${SVETLO ? " (svetla)" : ""}${LAT ? " (latinica)" : ""}.pptx`;
const OUT = PROBA ? path.join(GEN, `proba_arial${SVETLO ? "_svetla" : ""}.pptx`) : path.join(OVDE, IME);
const DIM = JSON.parse(fs.readFileSync(path.join(GEN, "dims.json"), "utf8"));

// ---------- transliteracija ćirilica → latinica ----------
const MAPA = {
  А:"A",Б:"B",В:"V",Г:"G",Д:"D",Ђ:"Đ",Е:"E",Ж:"Ž",З:"Z",И:"I",Ј:"J",К:"K",Л:"L",Љ:"Lj",М:"M",Н:"N",Њ:"Nj",
  О:"O",П:"P",Р:"R",С:"S",Т:"T",Ћ:"Ć",У:"U",Ф:"F",Х:"H",Ц:"C",Ч:"Č",Џ:"Dž",Ш:"Š",
  а:"a",б:"b",в:"v",г:"g",д:"d",ђ:"đ",е:"e",ж:"ž",з:"z",и:"i",ј:"j",к:"k",л:"l",љ:"lj",м:"m",н:"n",њ:"nj",
  о:"o",п:"p",р:"r",с:"s",т:"t",ћ:"ć",у:"u",ф:"f",х:"h",ц:"c",ч:"č",џ:"dž",ш:"š",
};
function L(s) {
  if (!LAT || typeof s !== "string") return s;
  let out = "";
  for (let i = 0; i < s.length; i++) {
    const c = s[i];
    let r = MAPA[c];
    if (r === undefined) { out += c; continue; }
    if (r.length === 2 && c === c.toUpperCase()) {
      const n = s[i + 1];
      if (n && MAPA[n] !== undefined && n === n.toUpperCase()) r = r.toUpperCase();
    }
    out += r;
  }
  return out;
}

// ---------- vizuelni sistem (dve teme, isti raspored) ----------
const TAMNA = {
  txt: "FFFFFF", sub: "C7C7CC", muted: "8E8E93", dim: "48484A",
  tile: "141418", tileLine: "26262B", tileHi: "0F1F1E", tileHiLine: "30D5C8", tileHiLineW: 1.25,
  teal: "30D5C8", coral: "FF6B6B", yellow: "FFD166", green: "34C759",
  chartBg: "000000", grid: "2C2C2E", axis: "3A3A3C", tblHead: "1F1F24", tblLine: "26262B",
  grad: "30D5C8",                 // tamna tema nema gradijent — akcenat je tirkiz
  bg: "bg.png", bgHero: "bg_hero.png", img: "r_", tracking: 0,
};
const SVETLA = {
  txt: "1D1D1F", sub: "424245", muted: "6E6E73", dim: "AEAEB2",
  tile: "F5F5F7", tileLine: "F5F5F7", tileHi: "EAF7F5", tileHiLine: "EAF7F5", tileHiLineW: 0,
  teal: "0A8F85", coral: "E8573F", yellow: "E5A800", green: "1D9E4B",
  chartBg: "FFFFFF", grid: "E5E5EA", axis: "C7C7CC", tblHead: "E8E8ED", tblLine: "FFFFFF",
  grad: "ABCDEF",                 // marker: posle snimanja zamenjuje se pravim gradijentom (vidi gradijent())
  bg: null, bgHero: "lbg_hero.png", img: "l_", tracking: -1.2,
};
const C = SVETLO ? SVETLA : TAMNA;
const GRADIJENT = ["12B5A5", "2A7DE1", "7A4BE0"]; // tirkiz → plava → ljubičasta (Apple-like)
const FONT = PROBA ? "Arial" : "Helvetica Neue"; // na Windows-u PowerPoint sam zameni Arial-om
const FONT_LIGHT = PROBA ? "Arial" : (SVETLO ? "Helvetica Neue Light" : "Helvetica Neue");
const MONO = PROBA ? "Courier New" : "Menlo";
const SW = 13.333, SH = 7.5, M = 0.75; // širina, visina, margina
const IMG = (ime) => C.img + ime + ".png";

const pres = new pptxgen();
pres.layout = "LAYOUT_WIDE";
pres.author = "Stefan Škrivan";
pres.title = L("Аутоматска корекција фреквенцијског одзива аудио система применом дигиталне обраде сигнала");

const GOVOR = require("./govor.js"); // tekst koji se čita — isti ide u beleške slajdova i u Word dokument
let br = 0;

function novi(hero = false) {
  const s = pres.addSlide();
  const bg = hero ? C.bgHero : C.bg;
  s.background = bg ? { path: path.join(GEN, bg) } : { color: "FFFFFF" };
  const g = GOVOR[br++];
  if (!g) throw new Error(`govor.js nema stavku za slajd ${br}`);
  const beleska = [g.cue ? `[${g.cue}]` : "", g.tekst.trim()].filter(Boolean).join("\n\n");
  if (beleska) s.addNotes(beleska);
  s.addText(String(br), { x: SW - 1.1, y: SH - 0.5, w: 0.6, h: 0.3, fontFace: FONT, fontSize: 10, color: C.dim, align: "right", margin: 0 });
  return s;
}
function T(s, text, o) { s.addText(L(text), { fontFace: FONT, margin: 0, valign: "top", ...o }); }
function labela(s, text, y = 0.72) {
  T(s, text.toUpperCase(), { x: M, y, w: 8, h: 0.3, fontSize: 12, bold: true, color: C.teal, charSpacing: 3 });
}
function naslov(s, text, o = {}) {
  T(s, text, { x: M, y: o.y || 1.02, w: o.w || SW - 2 * M, h: o.h || 0.9, fontSize: o.size || 38, bold: true, color: C.txt, valign: "top", lineSpacingMultiple: 1.0, charSpacing: C.tracking });
}
// stavka bez bullet-a: naslov (belo) + opis (sivo)
function stavka(s, x, y, w, lead, text, o = {}) {
  s.addText([
    { text: L(lead), options: { bold: true, color: C.txt, fontSize: o.leadSize || 19, breakLine: true, paraSpaceAfter: 3 } },
    { text: L(text), options: { color: C.sub, fontSize: o.textSize || 14.5 } },
  ], { x, y, w, h: o.h || 1.1, fontFace: FONT, margin: 0, valign: "top", lineSpacingMultiple: 1.08 });
}
function plocica(s, x, y, w, h, o = {}) {
  s.addShape(pres.shapes.ROUNDED_RECTANGLE, {
    x, y, w, h, rectRadius: 0.12,
    fill: { color: o.fill || C.tile }, line: { color: o.line || C.tileLine, width: o.lineW || 0.75 },
  });
  let tx = x + 0.28, ty = y + 0.22, tw = w - 0.56;
  if (o.broj !== undefined) {
    T(s, String(o.broj), { x: tx, y: ty - 0.1, w: 0.8, h: 0.7, fontSize: o.brojSize || 36, bold: true, color: C.teal });
    if (o.brojGore) ty += 0.72; else tx += 0.7, tw -= 0.7;
  }
  const runs = [];
  if (o.lead) runs.push({ text: L(o.lead), options: { bold: true, color: C.txt, fontSize: o.leadSize || 18, breakLine: !!(o.text || o.mono), paraSpaceAfter: 4 } });
  if (o.text) runs.push({ text: L(o.text), options: { color: C.sub, fontSize: o.textSize || 14, breakLine: !!o.mono, paraSpaceAfter: o.mono ? 6 : 0 } });
  if (o.mono) runs.push({ text: o.mono, options: { fontFace: MONO, color: C.teal, fontSize: o.monoSize || 11 } });
  if (runs.length) s.addText(runs, { x: tx, y: ty, w: tw, h: h - (ty - y) - 0.15, fontFace: FONT, margin: 0, valign: o.valign || "top", lineSpacingMultiple: 1.08 });
  if (o.tagovi) {
    // mali obojeni "tagovi" u jednom redu u dnu pločice: [{t, boja}]
    const runs = [];
    o.tagovi.forEach(({ t, boja }, i) => {
      if (i) runs.push({ text: "    ", options: { color: C.dim } });
      runs.push({ text: L(t), options: { color: boja, bold: true } });
    });
    s.addText(runs, { x: x + 0.28, y: y + h - 0.55, w: w - 0.56, h: 0.35, fontFace: FONT, fontSize: 12, margin: 0, valign: "middle" });
  }
}
function slika(s, ime, x, y, maxW, maxH, o = {}) {
  const [pw, ph] = DIM[ime];
  let w = maxW, h = (maxW * ph) / pw;
  if (h > maxH) { h = maxH; w = (maxH * pw) / ph; }
  const dx = o.left ? x : o.right ? x + maxW - w : x + (maxW - w) / 2;
  const dy = o.top ? y : y + (maxH - h) / 2;
  s.addImage({ path: path.join(GEN, ime), x: dx, y: dy, w, h });
  return { x: dx, y: dy, w, h };
}
const TAMNI_GRAF = {
  chartArea: { fill: { color: C.chartBg }, roundedCorners: false },
  plotArea: { fill: { color: C.chartBg } },
  catAxisLabelFontFace: FONT, catAxisLabelColor: C.sub, catAxisLabelFontSize: 12,
  valAxisLabelFontFace: FONT, valAxisLabelColor: C.muted, valAxisLabelFontSize: 11,
  valGridLine: { color: C.grid, size: 0.5 }, catGridLine: { style: "none" },
  valAxisLineShow: false, catAxisLineColor: C.axis,
  dataLabelFontFace: FONT, dataLabelColor: C.txt, dataLabelFontSize: 11,
  legendFontFace: FONT, legendColor: C.sub, legendFontSize: 12,
  titleFontFace: FONT, titleColor: C.sub, titleFontSize: 13,
  catAxisTitleFontFace: FONT, catAxisTitleColor: C.muted, catAxisTitleFontSize: 11,
  valAxisTitleFontFace: FONT, valAxisTitleColor: C.muted, valAxisTitleFontSize: 11,
};
function celija(t, o = {}) {
  return { text: L(t), options: { fontFace: FONT, fontSize: o.size || 12, color: o.color || C.sub, bold: !!o.bold, fill: { color: o.fill || C.tile }, align: o.align || "left", valign: "middle" } };
}

// =====================================================================
// 1. NASLOVNA
// =====================================================================
{
  const s = novi(true);
  labela(s, "Дипломски рад · Факултет техничких наука · Нови Сад", 0.8);
  T(s, "Аутоматска корекција\nфреквенцијског одзива\nаудио система", { x: M, y: 1.45, w: 11.6, h: 2.6, fontSize: 44, bold: true, color: C.txt, lineSpacingMultiple: 1.0, charSpacing: C.tracking });
  T(s, "применом дигиталне обраде сигнала", { x: M, y: 4.2, w: 11.6, h: 0.7, fontSize: 30, bold: true, color: C.grad, charSpacing: C.tracking });
  T(s, "Стефан Шкриван", { x: M, y: 5.6, w: 6, h: 0.5, fontSize: 22, bold: true, color: C.txt });
  T(s, "РА 116/2022  ·  Ментор: проф. др Филип Кулић", { x: M, y: 6.1, w: 8, h: 0.4, fontSize: 16, color: C.muted });
  T(s, "2026.", { x: SW - M - 3, y: 6.1, w: 3, h: 0.4, fontSize: 16, color: C.muted, align: "right" });
}

// =====================================================================
// 2. IDEJA
// =====================================================================
{
  const s = novi();
  labela(s, "Идеја");
  naslov(s, "Иста песма звучи другачије\nна сваком звучном систему.", { size: 40, h: 1.8 });
  T(s, "Просторија у којој слушамо има своје резонанце, па поједини опсези буду пренаглашени — чујемо „обојен“ звук. Ухо се на то навикне, рачунар не мора: пустимо познат сигнал, снимимо шта се чује и пустимо софтвер да израчуна корекцију.", {
    x: M, y: 2.95, w: 11.6, h: 1.0, fontSize: 18, color: C.sub, lineSpacingMultiple: 1.15, fontFace: FONT_LIGHT });
  // u svetloj temi slika ima providnu marginu za senku, pa okvir sme malo preko margina strane
  const izv = SVETLO ? 0.45 : 0;
  const im = slika(s, IMG("odziv"), M - izv, 4.0, SW - 2 * M + 2 * izv, 2.6, { top: true });
  T(s, "Стварно мерење уграђеног звучника монитора, 20 Hz – 20 kHz: скоро 80 dB разлике између најтишег и најгласнијег опсега.", {
    x: M, y: im.y + im.h + 0.02, w: SW - 2 * M, h: 0.35, fontSize: 12.5, color: C.muted, align: "center" });
}

// =====================================================================
// 3. PROBLEM
// =====================================================================
{
  const s = novi();
  labela(s, "Постојећа решења");
  naslov(s, "Свако решава само део проблема.");
  const W = 3.8, H = 2.45, Y = 2.35;
  const t = (i, lead, text, tagovi) => plocica(s, M + i * (W + 0.2), Y, W, H, { lead, text, tagovi, leadSize: 19, textSize: 14 });
  t(0, "Equalizer APO + Peace", "Примењује корекцију на Windows-у, али не мери ништа — десетине параметара уносе се ручно.",
    [{ t: "✕  не мери", boja: C.coral }, { t: "✓  бесплатно", boja: C.green }]);
  t(1, "AutoEq", "Аутоматска корекција, али само за слушалице — из готове базе мерења, не за ваш систем у вашој соби.",
    [{ t: "✕  само слушалице", boja: C.coral }, { t: "✓  бесплатно", boja: C.green }]);
  t(2, "Dirac Live · Audyssey", "Мере и коригују цео систем, али уз лиценцу, мерни микрофон и подржане уређаје.",
    [{ t: "✕  лиценца · опрема", boja: C.coral }, { t: "✓  цео поступак", boja: C.green }]);
  plocica(s, M, 5.1, SW - 2 * M, 1.35, { fill: C.tileHi, line: C.tileHiLine, lineW: C.tileHiLineW });
  s.addText([
    { text: L("Недостаје: "), options: { bold: true, color: C.teal } },
    { text: L("бесплатан алат који мери, рачуна и извози корекцију — за било који звучник, обичним микрофоном, без стручног знања."), options: { color: C.txt } },
  ], { x: M + 0.35, y: 5.1, w: SW - 2 * M - 0.7, h: 1.35, fontFace: FONT, fontSize: 20, margin: 0, valign: "middle", lineSpacingMultiple: 1.1 });
}

// =====================================================================
// 4. CILJ
// =====================================================================
{
  const s = novi();
  labela(s, "Циљ рада");
  naslov(s, "Једна апликација. Цео поступак.\nОбичан микрофон.", { size: 40, h: 1.8 });
  T(s, "Мерење, анализа, корекција и извоз — без стручног знања и без додатне опреме. Корекција се извози за бесплатне еквилајзере на три платформе:", {
    x: M, y: 2.95, w: 11.6, h: 0.9, fontSize: 18, color: C.sub, lineSpacingMultiple: 1.15, fontFace: FONT_LIGHT });
  const W = 3.8, Y = 3.95, H = 1.5;
  [["Windows", "Equalizer APO · Peace"], ["macOS", "eqMac"], ["Android", "Wavelet"]].forEach(([p, a], i) => {
    plocica(s, M + i * (W + 0.2), Y, W, H, {});
    T(s, p, { x: M + i * (W + 0.2) + 0.3, y: Y + 0.3, w: W - 0.6, h: 0.55, fontSize: 26, bold: true, color: C.txt });
    T(s, a, { x: M + i * (W + 0.2) + 0.3, y: Y + 0.9, w: W - 0.6, h: 0.4, fontSize: 16, color: C.teal });
  });
  s.addText([
    { text: L("Академски циљ: "), options: { bold: true, color: C.sub } },
    { text: L("примена концепата из предмета „Примена DSP у управљању“ на стварном инжењерском проблему — апликација је реализована у програмском језику Python."), options: { color: C.muted } },
  ], { x: M, y: 5.85, w: 11.6, h: 0.9, fontFace: FONT, fontSize: 15, margin: 0, valign: "top", lineSpacingMultiple: 1.15 });
}

// =====================================================================
// 5. KAKO RADI — ČETIRI KORAKA
// =====================================================================
{
  const s = novi();
  labela(s, "Како ради");
  naslov(s, "Четири корака.");
  const W = 2.83, H = 3.1, Y = 2.3, G = 0.2;
  [
    ["Провера нивоа", "Ружичасти шум у петљи; трака нивоа показује претихо / добро / прегласно."],
    ["Мерење", "Свип (или шум) 5–15 s, 1–3 понављања која се усредњавају; микрофон снима истовремено."],
    ["Корекција", "Циљна крива, тип звучника и границе → график: измерени одзив, циљ и корекција."],
    ["Извоз", "Peace, eqMac или Wavelet — фајл или директно у clipboard, уз преглед садржаја."],
  ].forEach(([lead, text], i) => plocica(s, M + i * (W + G), Y, W, H, { broj: i + 1, brojGore: true, brojSize: 40, lead, text, leadSize: 20, textSize: 14.5 }));
  T(s, "Мерење траје 10–30 секунди. Корекција се рачуна тренутно. Ништа се не подешава „на слух“.", {
    x: M, y: 5.75, w: SW - 2 * M, h: 0.6, fontSize: 19, color: C.sub, align: "center", valign: "middle", fontFace: FONT_LIGHT });
}

// =====================================================================
// 6. MERENJE
// =====================================================================
{
  const s = novi();
  labela(s, "Корак 1–2");
  naslov(s, "Мерење одзива");
  const im = slika(s, IMG("merenje"), 6.55, 1.75, 6.15, 5.35, { top: true, right: true });
  const X = M, W = 5.4;
  const o = { leadSize: 18, textSize: 13.5 };
  stavka(s, X, 1.95, W, "Истовремено", "Репродукција и снимање кроз исту звучну картицу — стимулус и снимак су временски поравнати, без тражења почетка сигнала.", { h: 1.1, ...o });
  stavka(s, X, 3.1, W, "Провера нивоа", "Зона „добро“ од −24 до −6 dBFS — ни пребуђење, ни снимак утопљен у шум.", { h: 0.95, ...o });
  stavka(s, X, 4.1, W, "Свип уместо шума", "Тон који клизи од 20 Hz до 20 kHz — у сваком тренутку једна фреквенција, па се шум просторије одбацује у обради.", { h: 1.1, ...o });
  stavka(s, X, 5.3, W, "Робусност", "1–3 понављања се усредњавају; аутоматски избор фреквенције одабирања; детекција тишине ако је микрофон искључен или погрешан.", { h: 1.2, ...o });
}

// =====================================================================
// 7. ANALIZA I KOREKCIJA
// =====================================================================
{
  const s = novi();
  labela(s, "Корак 3");
  naslov(s, "Од измереног одзива до корекције");
  const im = slika(s, IMG("grafik"), 4.55, 1.85, 8.05, 4.55, { top: true, right: true });
  const X = M, W = 3.55;
  stavka(s, X, 2.0, W, "31 ISO опсег", "Резолуција коју еквилајзер стварно може да подеси — трећина октаве, 20 Hz – 20 kHz.", { h: 1.3 });
  stavka(s, X, 3.4, W, "Циљна крива", "Равна или благо опадајућа „room“ крива — већини слушалаца пријатнија од савршено равне.", { h: 1.3 });
  stavka(s, X, 4.8, W, "Корекција", "Разлика циљне криве и измереног одзива, опсег по опсегу — а затим три заштите.", { h: 1.3 });
  let lx = im.x + 0.25;
  [[C.coral, "измерени одзив"], [C.teal, "циљна крива (room)"], [C.yellow, "корекција"]].forEach(([b, t]) => {
    s.addShape(pres.shapes.OVAL, { x: lx, y: im.y + im.h - 0.05, w: 0.16, h: 0.16, fill: { color: b }, line: { color: b, width: 0 } });
    T(s, t, { x: lx + 0.25, y: im.y + im.h - 0.14, w: 2.2, h: 0.35, fontSize: 12.5, color: C.sub, valign: "middle" });
    lx += 2.3;
  });
  T(s, "Пример: уграђени звучник монитора — врх од +20 dB око 300 Hz, пад на 1,3 kHz; осенчено испод 200 Hz је ван опсега звучника (без појачања, само прогресиван рез).", {
    x: im.x + 0.25, y: im.y + im.h + 0.3, w: im.w - 0.5, h: 0.5, fontSize: 12, color: C.muted });
}

// =====================================================================
// 8. TRI ZAŠTITE
// =====================================================================
{
  const s = novi();
  labela(s, "Зашто није само разлика кривих");
  naslov(s, "Три заштите.");
  const X = M, W = 5.95, H = 1.25;
  plocica(s, X, 2.25, W, H, { broj: 1, lead: "Изглађивање", text: "Уклања уске врхове који су артефакт мерења, а не стварна особина звучника.", brojSize: 30 });
  plocica(s, X, 3.65, W, H + 0.15, { broj: 2, lead: "Асиметричне границе", text: "Резови до −12 dB, појачања само 0 / 3 / 6 dB. Свако појачање тражи једнако велики негативан Preamp → цео систем тиши.", brojSize: 30 });
  plocica(s, X, 5.2, W, H + 0.15, { broj: 3, lead: "Употребљив опсег звучника", text: "Испод доње границе (нпр. 200 Hz за монитор) нема појачања, већ прогресиван рез — енергија коју мембрана не претвара у звук даје само зујање.", brojSize: 30 });
  // Prva traka je stanje PRE zaštite (prva verzija: pojačanje dozvoljeno koliko i rez, ±12 dB) —
  // aplikacija nudi samo 0 / 3 / 6 dB, pa se ta traka crta drugom bojom (dve serije koje se preklapaju).
  const kat = [L("без заштите (±12 dB)"), L("опција +6 dB"), L("опција +3 dB"), L("опција 0 dB")];
  s.addChart(pres.charts.BAR, [
    { name: L("пре заштите (прва верзија)"), labels: kat, values: [-12.5, null, null, null] },
    { name: L("опције у апликацији"), labels: kat, values: [null, -6.5, -3.5, 0] },
  ], {
    ...TAMNI_GRAF, x: 7.0, y: 2.2, w: 5.6, h: 3.55, barDir: "col", barGrouping: "clustered", barGapWidthPct: 55, barOverlapPct: 100,
    chartColors: [C.coral, C.teal], showLegend: true, legendPos: "b",
    showValue: true, dataLabelFormatCode: "0.0", dataLabelPosition: "outEnd",
    valAxisMinVal: -14, valAxisMaxVal: 0, valAxisMajorUnit: 2, catAxisLabelPos: "low",
    showTitle: true, title: L("Preamp [dB] за исто мерење звучника монитора"),
    showCatAxisTitle: true, catAxisTitle: L("дозвољено највеће појачање"),
  });
  T(s, "Без заштите је појачање било дозвољено колико и рез (±12 dB) → Preamp −12,5 dB, цео систем тиши. Апликација зато нуди само 0 / 3 / 6 dB; „само резови“ даје 12,5 dB гласнији систем, а врхови су и даље уклоњени.", {
    x: 7.0, y: 5.8, w: 5.6, h: 0.85, fontSize: 11.5, color: C.muted, lineSpacingMultiple: 1.08 });
}

// =====================================================================
// 9. IZVOZ
// =====================================================================
{
  const s = novi();
  labela(s, "Корак 4");
  naslov(s, "Три платформе. Један поступак.");
  const X = M, W = 6.1, H = 1.35;
  plocica(s, X, 2.15, W, H + 0.1, { lead: "Windows  ·  Equalizer APO / Peace", text: "Параметарски формат: Preamp линија + један филтар по опсегу. Peace га учитава директно.", mono: "Preamp: -3.5 dB\nFilter 1: ON PK Fc 200 Hz Gain -3.2 dB Q 4.32", leadSize: 17, textSize: 13, monoSize: 10.5 });
  plocica(s, X, 3.75, W, H - 0.15, { lead: "macOS  ·  eqMac", text: "Нема параметарски увоз: корекција се интерполира на 10 опсега (32 Hz – 16 kHz) и приказује као листа за ручни унос.", leadSize: 17, textSize: 13 });
  plocica(s, X, 5.1, W, H + 0.1, { lead: "Android  ·  Wavelet", text: "GraphicEQ: 127 тачака на фиксној мрежи; крива померена да јој врх буде на 0 dB (формат нема Preamp).", mono: "GraphicEQ: 20 -10.1; 21 -8.4; ... 19871 -0.5", leadSize: 17, textSize: 13, monoSize: 10.5 });
  slika(s, IMG("izvoz"), 7.25, 1.9, 5.45, 4.9, { top: true, right: true });
}

// =====================================================================
// 10. REZULTATI — TAČNOST
// =====================================================================
{
  const s = novi();
  labela(s, "Резултати");
  naslov(s, "Тачност мерења");
  const X = M, W = 4.6;
  T(s, "0,21 dB", { x: X, y: 2.05, w: W, h: 0.95, fontSize: 56, bold: true, color: C.grad, charSpacing: C.tracking });
  T(s, "средња грешка свип мерења на систему са познатим, аналитички израчунљивим одзивом (највећа 0,66 dB)", { x: X, y: 3.0, w: W, h: 0.8, fontSize: 14, color: C.sub, lineSpacingMultiple: 1.1 });
  T(s, "< 0,01 dB", { x: X, y: 3.95, w: W, h: 0.95, fontSize: 56, bold: true, color: C.grad, charSpacing: C.tracking });
  T(s, "грешка мерења ружичастим шумом у тихим условима — обе методе практично тачне", { x: X, y: 4.9, w: W, h: 0.7, fontSize: 14, color: C.sub, lineSpacingMultiple: 1.1 });
  T(s, "≈ 1 dB", { x: X, y: 5.7, w: 1.9, h: 0.6, fontSize: 30, bold: true, color: C.txt });
  T(s, "праг чујности разлике у нивоу — обе методе далеко испод њега", { x: X + 1.95, y: 5.72, w: W - 1.95, h: 0.6, fontSize: 13, color: C.sub, lineSpacingMultiple: 1.1 });
  s.addChart(pres.charts.BAR, [
    { name: L("Свип"), labels: ["+17,5", "+6,8", "−2,3", "−12,3", "−23,2"], values: [0.20, 0.20, 0.24, 0.40, 0.96] },
    { name: L("Ружичасти шум"), labels: ["+17,5", "+6,8", "−2,3", "−12,3", "−23,2"], values: [0.02, 0.15, 0.55, 2.12, 2.58] },
  ], {
    ...TAMNI_GRAF, x: 5.8, y: 1.95, w: 6.8, h: 4.15, barDir: "col", barGrouping: "clustered", barGapWidthPct: 70, chartColors: [C.teal, C.coral],
    showLegend: true, legendPos: "b", showValue: true, dataLabelFormatCode: "0.00", dataLabelFontSize: 10,
    valAxisMinVal: 0, valAxisMaxVal: 3, valAxisMajorUnit: 0.5,
    showCatAxisTitle: true, catAxisTitle: L("однос сигнал/шум у снимку [dB]   (бучније →)"),
    showValAxisTitle: true, valAxisTitle: L("средња грешка [dB]"),
    showTitle: true, title: L("Грешка мерења при растућем шуму просторије"),
  });
  T(s, "Свип задржава грешку испод 1 dB и при SNR од −23 dB (шум 200× веће снаге од сигнала) — зато је подразумевани тест-сигнал, посебно за тихе звучнике.", {
    x: 5.8, y: 6.15, w: 6.8, h: 0.6, fontSize: 12.5, color: C.muted });
}

// =====================================================================
// 11. REZULTATI — PROVERENO U PRAKSI
// =====================================================================
{
  const s = novi();
  labela(s, "Резултати");
  naslov(s, "Проверено у пракси.");
  const W = (SW - 2 * M - 0.25) / 2, Y = 2.15, H = 3.6;
  // kartica jednog sistema: naziv + opis, pa redovi sa ✓/✕ oznakom (bez naziva proizvođača — nisu bitni za poentu)
  const sistem = (x, naziv, opis, redovi, korak) => {
    plocica(s, x, Y, W, H, {});
    T(s, naziv, { x: x + 0.3, y: Y + 0.28, w: W - 0.6, h: 0.45, fontSize: 22, bold: true, color: C.txt, charSpacing: C.tracking });
    T(s, opis, { x: x + 0.3, y: Y + 0.74, w: W - 0.6, h: 0.55, fontSize: 13, color: C.muted, lineSpacingMultiple: 1.1 });
    redovi.forEach(([ok, lead, text], i) => {
      const y = Y + 1.4 + i * korak;
      T(s, ok ? "✓" : "✕", { x: x + 0.3, y: y + 0.01, w: 0.35, h: 0.4, fontSize: 17, bold: true, color: ok ? C.green : C.coral });
      s.addText([
        { text: L(lead), options: { bold: true, color: C.txt, fontSize: 14.5, breakLine: true, paraSpaceAfter: 2 } },
        { text: L(text), options: { color: C.sub, fontSize: 13 } },
      ], { x: x + 0.7, y, w: W - 1.0, h: korak - 0.05, fontFace: FONT, margin: 0, valign: "top", lineSpacingMultiple: 1.08 });
    });
  };
  sistem(M, "Мали звучник", "уграђен у монитор рачунара, без вуфера", [
    [false, "Без заштите (појачање ±12 dB, прва верзија)", "корекција тражи +12 dB на крајевима опсега → Preamp −12,5 dB, мембрана зуји."],
    [true, "„Само резови“ + доња граница 200 Hz", "Preamp 0 dB: пуна гласноћа, без зујања, изражени врхови одзива уклоњени."],
  ], 1.05);
  sistem(M + W + 0.25, "Звучник у просторији", "soundbar у дневној соби — снимак микрофоном пре и после укључивања еквилајзера", [
    [true, "500 Hz – 1 kHz", "задат рез → ниво нижи за неколико dB"],
    [true, "8 – 10 kHz", "задат рез → ниво нижи за неколико dB"],
    [true, "испод 125 Hz", "без корекције → ниво непромењен"],
  ], 0.7);
  T(s, "Корекција делује тачно тамо где треба — и разлика се јасно чује.", {
    x: M, y: Y + H + 0.3, w: SW - 2 * M, h: 0.5, fontSize: 20, color: C.txt, align: "center", valign: "middle" });
}

// =====================================================================
// 12. OGRANIČENJA
// =====================================================================
{
  const s = novi();
  labela(s, "Ограничења");
  naslov(s, "Шта систем (још) не решава");
  const W = (SW - 2 * M - 0.5) / 3, H = 3.0, G = 0.25;
  [
    ["Обојеност микрофона", "Улази у свако мерење и без калибрационог фајла не одваја се од одзива звучника. Одбрана: „само резови“ и режим референтног профила, у ком се оба система мере истим микрофоном, па се он потире."],
    ["Нормализација на средњу вредност", "Код звучника без баса недостајући опсези обарају просек и подижу остатак криве изнад циља. Одбрана: доња граница употребљивог опсега."],
    ["Једна позиција микрофона", "Одзив у просторији зависи од места слушања, па једно мерење не описује целу зону слушања."],
  ].forEach(([lead, text], i) => plocica(s, M + i * (W + G), 2.2, W, H, { lead, text, leadSize: 19, textSize: 14 }));
  T(s, "Сва три ограничења имају јасан правац решења — о њима на следећем слајду.", {
    x: M, y: 5.5, w: SW - 2 * M, h: 0.5, fontSize: 16, color: C.sub, align: "center", valign: "middle", fontFace: FONT_LIGHT });
}

// 13. DALJI RAZVOJ
// =====================================================================
{
  const s = novi();
  labela(s, "Даљи развој");
  naslov(s, "Шта следи");
  const items = [
    ["Калибрациони фајлови микрофона", "уклањање обојености микрофона из мерења"],
    ["Нормализација преко употребљивог опсега", "исправља систематску грешку код малих звучника без баса"],
    ["Више позиција микрофона", "просторно усредњавање више мерења"],
    ["Аутоматска верификација", "поновно мерење кроз еквилајзер, уз проверу да сигнал заиста пролази кроз њега"],
    ["Додатне циљне криве", "подесив нагиб и учитавање циљне криве из фајла"],
    ["Верзија за телефон", "микрофон је увек при руци — мерење и примена на истом уређају"],
  ];
  items.forEach(([lead, text], i) => {
    const x = M + (i % 2) * 6.15, y = 2.3 + Math.floor(i / 2) * 1.55;
    T(s, String(i + 1), { x, y: y - 0.08, w: 0.7, h: 0.7, fontSize: 34, bold: true, color: C.teal });
    stavka(s, x + 0.8, y, 5.1, lead, text, { h: 1.4, leadSize: 21, textSize: 15.5 });
  });
}

// =====================================================================
// 14. HVALA
// =====================================================================
{
  const s = novi(true);
  T(s, "Хвала на пажњи.", { x: M, y: 2.35, w: 11.6, h: 1.2, fontSize: 60, bold: true, color: C.txt, charSpacing: C.tracking });
  T(s, "Питања?", { x: M, y: 3.6, w: 11.6, h: 0.8, fontSize: 34, bold: true, color: C.grad, charSpacing: C.tracking });
  T(s, "Стефан Шкриван  ·  РА 116/2022", { x: M, y: 5.6, w: 9, h: 0.45, fontSize: 18, bold: true, color: C.txt });
  T(s, "Аутоматска корекција фреквенцијског одзива аудио система применом дигиталне обраде сигнала\nМентор: проф. др Филип Кулић  ·  ФТН Нови Сад, 2026.", { x: M, y: 6.05, w: 11.6, h: 0.8, fontSize: 14, color: C.muted, lineSpacingMultiple: 1.25 });
}

// Svetla tema: pptxgenjs ne zna za gradijent na tekstu, pa se posle snimanja u XML-u slajdova
// marker-boja C.grad zameni pravim OOXML gradijentom (PowerPoint i Keynote ga prikazuju kao gradijent teksta).
async function gradijent(file) {
  const JSZip = require("jszip");
  const zip = await JSZip.loadAsync(fs.readFileSync(file));
  const stops = GRADIJENT.map((c, i) => `<a:gs pos="${Math.round((i / (GRADIJENT.length - 1)) * 100000)}"><a:srgbClr val="${c}"/></a:gs>`).join("");
  const grad = `<a:gradFill rotWithShape="1"><a:gsLst>${stops}</a:gsLst><a:lin ang="0" scaled="0"/></a:gradFill>`;
  const marker = new RegExp(`<a:solidFill><a:srgbClr val="${C.grad}"/></a:solidFill>`, "g");
  let n = 0;
  for (const name of Object.keys(zip.files).filter((f) => /^ppt\/slides\/slide\d+\.xml$/.test(f))) {
    const xml = await zip.file(name).async("string");
    const novo = xml.replace(marker, () => (n++, grad));
    if (novo !== xml) zip.file(name, novo);
  }
  fs.writeFileSync(file, await zip.generateAsync({ type: "nodebuffer", compression: "DEFLATE" }));
  return n;
}

// Animacije (svetla tema): pptxgenjs ih ne podržava, pa se u XML svakog slajda upisuju
//  1) prelaz "fade" 0,7 s između slajdova (Keynote "Dissolve" osećaj) i
//  2) tiho pojavljivanje sadržaja: nadnaslov + naslov odmah, ostali elementi redom sa 90 ms
//     razmaka, svaki "fade + blago izdizanje" 0,5 s. Sve kreće samo, bez dodatnih klikova —
//     jedan klik = sledeći slajd, kao i bez animacija.
const ANIMACIJE = SVETLO && !process.argv.includes("--bez-animacija");
async function animiraj(file) {
  const JSZip = require("jszip");
  const zip = await JSZip.loadAsync(fs.readFileSync(file));
  const prelaz = `<mc:AlternateContent xmlns:mc="http://schemas.openxmlformats.org/markup-compatibility/2006"><mc:Choice xmlns:p14="http://schemas.microsoft.com/office/powerpoint/2010/main" Requires="p14"><p:transition spd="slow" p14:dur="700"><p:fade/></p:transition></mc:Choice><mc:Fallback><p:transition spd="slow"><p:fade/></p:transition></mc:Fallback></mc:AlternateContent>`;
  const TRAJANJE = 500, KORAK = 90, PRVI = 200, MAX_GRUPA = 8;
  let ukupno = 0;
  const slajdovi = Object.keys(zip.files).filter((f) => /^ppt\/slides\/slide\d+\.xml$/.test(f));
  for (const name of slajdovi) {
    const xml = await zip.file(name).async("string");
    // oblici u redosledu crtanja (spTree); prvi je uvek broj slajda (dodaje ga novi()) — on se ne animira
    const oblici = [];
    const re = /<p:(sp|pic|graphicFrame|cxnSp)>[\s\S]*?<\/p:\1>/g;
    let m;
    while ((m = re.exec(xml))) {
      const el = m[0];
      const id = +(/<p:cNvPr id="(\d+)"/.exec(el) || [])[1];
      const off = /<a:off x="(-?\d+)" y="(-?\d+)"\/><a:ext cx="(\d+)" cy="(\d+)"/.exec(el);
      if (!id || !off) continue;
      oblici.push({ id, tip: m[1], x: +off[1], y: +off[2], w: +off[3], h: +off[4],
        tekst: /<a:t>[^<]+<\/a:t>/.test(el), grafikon: /<c:chart /.test(el) });
    }
    const zaAnim = oblici.slice(1);
    if (zaAnim.length < 2) continue;
    // grupe: nadnaslov + naslov zajedno; zatim svaka pločica (pravougaonik) sa tekstom u sebi kao jedna celina
    const grupe = [[zaAnim[0], zaAnim[1]]];
    const sadrzi = (a, b) => b.x >= a.x - 1 && b.y >= a.y - 1 && b.x + b.w <= a.x + a.w + 1 && b.y + b.h <= a.y + a.h + 1;
    for (const o of zaAnim.slice(2)) {
      const g = grupe.slice(1).find((gr) => sadrzi(gr[0], o));
      if (g) g.push(o); else grupe.push([o]);
    }
    // XML vremenske linije
    let id = 1;
    const nid = () => id++;
    const korenId = nid(), seqId = nid(), klikId = nid(), unutraId = nid();
    let efekti = "";
    grupe.forEach((g, gi) => {
      const delay = gi === 0 ? 0 : PRVI + Math.min(gi - 1, MAX_GRUPA - 1) * KORAK;
      g.forEach((o, oi) => {
        const tip = gi === 0 && oi === 0 ? "afterEffect" : "withEffect";
        const c = nid(), s = nid(), f = nid(), r = nid();
        const cilj = `<p:tgtEl><p:spTgt spid="${o.id}"/></p:tgtEl>`;
        efekti +=
          `<p:par><p:cTn id="${c}" presetID="10" presetClass="entr" presetSubtype="0" fill="hold" grpId="0" nodeType="${tip}">` +
          `<p:stCondLst><p:cond delay="${delay}"/></p:stCondLst><p:childTnLst>` +
          `<p:set><p:cBhvr><p:cTn id="${s}" dur="1" fill="hold"><p:stCondLst><p:cond delay="0"/></p:stCondLst></p:cTn>${cilj}` +
          `<p:attrNameLst><p:attrName>style.visibility</p:attrName></p:attrNameLst></p:cBhvr><p:to><p:strVal val="visible"/></p:to></p:set>` +
          `<p:animEffect transition="in" filter="fade"><p:cBhvr><p:cTn id="${f}" dur="${TRAJANJE}"/>${cilj}</p:cBhvr></p:animEffect>` +
          `<p:anim calcmode="lin" valueType="num"><p:cBhvr additive="base"><p:cTn id="${r}" dur="${TRAJANJE}" fill="hold" decel="100000"/>${cilj}` +
          `<p:attrNameLst><p:attrName>ppt_y</p:attrName></p:attrNameLst></p:cBhvr><p:tavLst>` +
          `<p:tav tm="0"><p:val><p:strVal val="#ppt_y+0.02"/></p:val></p:tav><p:tav tm="100000"><p:val><p:strVal val="#ppt_y"/></p:val></p:tav></p:tavLst></p:anim>` +
          `</p:childTnLst></p:cTn></p:par>`;
        ukupno++;
      });
    });
    const bld = zaAnim.map((o) => o.grafikon ? `<p:bldGraphic spid="${o.id}" grpId="0"><p:bldAsOne/></p:bldGraphic>` : o.tekst ? `<p:bldP spid="${o.id}" grpId="0"/>` : "").join("");
    const timing =
      `<p:timing><p:tnLst><p:par><p:cTn id="${korenId}" dur="indefinite" restart="never" nodeType="tmRoot"><p:childTnLst>` +
      `<p:seq concurrent="1" nextAc="seek"><p:cTn id="${seqId}" dur="indefinite" nodeType="mainSeq"><p:childTnLst>` +
      `<p:par><p:cTn id="${klikId}" fill="hold"><p:stCondLst><p:cond delay="indefinite"/><p:cond evt="onBegin" delay="0"><p:tn val="${seqId}"/></p:cond></p:stCondLst><p:childTnLst>` +
      `<p:par><p:cTn id="${unutraId}" fill="hold"><p:stCondLst><p:cond delay="0"/></p:stCondLst><p:childTnLst>${efekti}</p:childTnLst></p:cTn></p:par>` +
      `</p:childTnLst></p:cTn></p:par></p:childTnLst></p:cTn>` +
      `<p:prevCondLst><p:cond evt="onPrev" delay="0"><p:tgtEl><p:sldTgt/></p:tgtEl></p:cond></p:prevCondLst>` +
      `<p:nextCondLst><p:cond evt="onNext" delay="0"><p:tgtEl><p:sldTgt/></p:tgtEl></p:cond></p:nextCondLst>` +
      `</p:seq></p:childTnLst></p:cTn></p:par></p:tnLst><p:bldLst>${bld}</p:bldLst></p:timing>`;
    if (!xml.includes("</p:clrMapOvr></p:sld>")) throw new Error(`neočekivan kraj slajda: ${name}`);
    zip.file(name, xml.replace("</p:clrMapOvr></p:sld>", `</p:clrMapOvr>${prelaz}${timing}</p:sld>`));
  }
  fs.writeFileSync(file, await zip.generateAsync({ type: "nodebuffer", compression: "DEFLATE" }));
  return { slajdova: slajdovi.length, efekata: ukupno };
}

pres.writeFile({ fileName: OUT }).then(async (f) => {
  if (GOVOR.length !== pres.slides.length) throw new Error(`govor.js ima ${GOVOR.length} stavki, a slajdova je ${pres.slides.length}`);
  const g = SVETLO ? await gradijent(f) : 0;
  const a = ANIMACIJE ? await animiraj(f) : null;
  const reci = GOVOR.reduce((n, g) => n + g.tekst.split(/\s+/).filter(Boolean).length, 0);
  console.log(`✓ ${PROBA ? f : path.basename(f)} — ${pres.slides.length} slajdova, ~${reci} reči govora u beleškama${SVETLO ? `, ${g} gradijentna teksta` : ""}${a ? `, animacije: ${a.efekata} efekata + fade prelazi` : ""}${LAT ? " (latinica)" : ""}`);
});
