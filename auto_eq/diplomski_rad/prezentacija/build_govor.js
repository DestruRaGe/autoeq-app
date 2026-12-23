// Word dokument sa govorom za odbranu — tekst dolazi iz govor.js (isti kao beleške u slajdovima).
// Pokretanje: node build_govor.js  →  "Stefan Škrivan - Govor za odbranu.docx"
const fs = require("fs");
const path = require("path");
const {
  Document, Packer, Paragraph, TextRun, AlignmentType, Footer, PageNumber, TabStopType, LineRuleType,
} = require("docx");
const GOVOR = require("./govor.js");

const OUT = path.join(__dirname, "Stefan Škrivan - Govor za odbranu.docx");
const FONT = "Calibri";
const TEAL = "1FA79A", GRAY = "6B7280", INK = "1F2937", LIGHT = "9CA3AF";
const RECI_U_MIN = 145; // umeren tempo izlaganja

const reci = (t) => t.split(/\s+/).filter(Boolean).length;
const sekunde = (t) => Math.max(10, Math.round((reci(t) / RECI_U_MIN) * 60 / 5) * 5);
const fmt = (sec) => (sec >= 60 ? `${Math.floor(sec / 60)} min ${String(sec % 60).padStart(2, "0")} s` : `${sec} s`);

const ukupnoReci = GOVOR.reduce((n, g) => n + reci(g.tekst), 0);
const ukupnoSek = GOVOR.reduce((n, g) => n + (g.tekst.trim() ? sekunde(g.tekst) : 0), 0);

const P = (children, o = {}) => new Paragraph({
  children, alignment: o.align || AlignmentType.LEFT, keepNext: o.keepNext, keepLines: o.keepLines,
  spacing: { before: o.before ?? 0, after: o.after ?? 160, line: o.line ?? 340, lineRule: LineRuleType.AUTO },
  tabStops: o.tabs, pageBreakBefore: o.pageBreak,
});
const R = (text, o = {}) => new TextRun({ text, font: FONT, size: o.size || 25, bold: o.bold, italics: o.italics, color: o.color || INK, characterSpacing: o.spacing });

const deca = [];

// ---------- zaglavlje dokumenta ----------
deca.push(P([R("GOVOR ZA ODBRANU DIPLOMSKOG RADA", { size: 20, bold: true, color: TEAL, spacing: 40 })], { after: 120 }));
deca.push(P([R("Automatska korekcija frekvencijskog odziva audio sistema primenom digitalne obrade signala", { size: 34, bold: true })], { after: 80, line: 300 }));
deca.push(P([R("Stefan Škrivan, RA 116/2022  ·  Mentor: prof. dr Filip Kulić  ·  FTN Novi Sad, 2026.", { size: 22, color: GRAY })], { after: 240 }));
deca.push(P([
  R(`${GOVOR.length} slajdova   ·   ~${ukupnoReci} reči   ·   ≈ ${fmt(ukupnoSek)} pri umerenom tempu (${RECI_U_MIN} reči/min)`, { size: 22, bold: true }),
], { after: 120 }));
[
  "Tekst prati slajdove jedan-na-jedan: kad pređeš na sledeći slajd, pređi na sledeći odeljak. Isti tekst je i u beleškama prezentacije (Presenter View).",
  "Vremena uz naslove su orijentaciona — ukupno oko 12–13 minuta, što ostavlja rezervu do 15. Ako kasniš, skrati slajdove 6 i 8 — najduži su.",
  "Sivi tekst u uglastim zagradama su uputstva (šta pokazati na slajdu) — ne čita se naglas.",
].forEach((t) => deca.push(P([R("•  ", { color: TEAL, bold: true }), R(t, { size: 22, color: GRAY })], { after: 60, line: 300 })));
deca.push(P([R("")], { after: 200 }));

// ---------- govor po slajdovima ----------
GOVOR.forEach((g, i) => {
  const tekst = g.tekst.trim();
  const sek = tekst ? sekunde(tekst) : 0;
  const naslov = [
    R(`SLAJD ${i + 1}`, { size: 20, bold: true, color: TEAL, spacing: 30 }),
    R(`   ${g.naslov}`, { size: 28, bold: true }),
  ];
  if (sek) naslov.push(new TextRun({ text: `\t≈ ${fmt(sek)}`, font: FONT, size: 20, color: LIGHT }));
  deca.push(P(naslov, { before: i ? 360 : 120, after: 100, keepNext: true, tabs: [{ type: TabStopType.RIGHT, position: 9600 }] }));
  if (g.cue) deca.push(P([R(`[${g.cue}]`, { size: 22, italics: true, color: GRAY })], { after: 120, keepNext: !!tekst, line: 300 }));
  tekst.split(/\n\s*\n/).forEach((pas, j, arr) => {
    deca.push(P([R(pas.replace(/\s*\n\s*/g, " "))], { after: j === arr.length - 1 ? 120 : 140, keepLines: true }));
  });
});

const doc = new Document({
  creator: "Stefan Škrivan",
  title: "Govor za odbranu diplomskog rada",
  styles: { default: { document: { run: { font: FONT, size: 25, color: INK } } } },
  sections: [{
    properties: { page: { size: { width: 11906, height: 16838 }, margin: { top: 1250, right: 1300, bottom: 1250, left: 1300 } } },
    footers: {
      default: new Footer({ children: [new Paragraph({
        alignment: AlignmentType.CENTER,
        children: [
          new TextRun({ text: "Govor za odbranu  ·  strana ", font: FONT, size: 18, color: LIGHT }),
          new TextRun({ children: [PageNumber.CURRENT], font: FONT, size: 18, color: LIGHT }),
          new TextRun({ text: " od ", font: FONT, size: 18, color: LIGHT }),
          new TextRun({ children: [PageNumber.TOTAL_PAGES], font: FONT, size: 18, color: LIGHT }),
        ],
      })] }),
    },
    children: deca,
  }],
});

Packer.toBuffer(doc).then((buf) => {
  fs.writeFileSync(OUT, buf);
  console.log(`✓ ${path.basename(OUT)} — ~${ukupnoReci} reči, ≈ ${fmt(ukupnoSek)}`);
});
