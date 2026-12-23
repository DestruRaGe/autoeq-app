# -*- coding: utf-8 -*-
"""priprema.md  →  "Stefan Škrivan - Priprema za odbranu.docx"

Mali Markdown → Word pretvarač (python-docx). Podržano: naslovi (# … ####), pasusi, liste (- i 1.),
tabele (| … |), blok koda (```), citat (> …), P:/O: pitanja i odgovori, **bold**, *italic*, `kod`.
Pokretanje:  ../../.venv/bin/python build_priprema.py
"""
import os
import re

from docx import Document
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH, WD_BREAK
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Cm, Pt, RGBColor

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, "priprema.md")
OUT = os.path.join(HERE, "Stefan Škrivan - Priprema za odbranu.docx")

FONT = "Calibri"
MONO = "Consolas"
TEAL = RGBColor(0x0A, 0x8F, 0x85)
INK = RGBColor(0x1F, 0x29, 0x37)
GRAY = RGBColor(0x6B, 0x72, 0x80)
Q_COLOR = RGBColor(0x0F, 0x4C, 0x81)


# ---------- pomoćne ----------
def shade(el, hex_fill):
    """Pozadinska boja pasusa ili ćelije (w:shd)."""
    pr = el._p.get_or_add_pPr() if hasattr(el, "_p") else el._tc.get_or_add_tcPr()
    shd = OxmlElement("w:shd")
    shd.set(qn("w:val"), "clear")
    shd.set(qn("w:color"), "auto")
    shd.set(qn("w:fill"), hex_fill)
    pr.append(shd)


def left_border(par, hex_color="0A8F85", size=18):
    pPr = par._p.get_or_add_pPr()
    bdr = OxmlElement("w:pBdr")
    left = OxmlElement("w:left")
    left.set(qn("w:val"), "single")
    left.set(qn("w:sz"), str(size))
    left.set(qn("w:space"), "8")
    left.set(qn("w:color"), hex_color)
    bdr.append(left)
    pPr.append(bdr)


def field(run, instr):
    """Word polje (PAGE, NUMPAGES) unutar run-a."""
    for tag, extra in (("begin", None), (None, instr), ("end", None)):
        if tag:
            f = OxmlElement("w:fldChar")
            f.set(qn("w:fldCharType"), tag)
            run._r.append(f)
        else:
            t = OxmlElement("w:instrText")
            t.set(qn("xml:space"), "preserve")
            t.text = extra
            run._r.append(t)


INLINE = re.compile(r"(\*\*[^*]+\*\*|\*[^*]+\*|`[^`]+`)")


def add_inline(par, text, size=None, color=None, bold=False, italic=False):
    """Upiši tekst u pasus uz **bold**, *italic* i `kod`."""
    for tok in INLINE.split(text):
        if not tok:
            continue
        b, i, mono = bold, italic, False
        if tok.startswith("**") and tok.endswith("**"):
            tok, b = tok[2:-2], True
        elif tok.startswith("*") and tok.endswith("*"):
            tok, i = tok[1:-1], True
        elif tok.startswith("`") and tok.endswith("`"):
            tok, mono = tok[1:-1], True
        run = par.add_run(tok)
        run.bold, run.italic = b, i
        run.font.name = MONO if mono else FONT
        run._element.rPr.rFonts.set(qn("w:eastAsia"), MONO if mono else FONT)
        if size:
            run.font.size = Pt(size - (0.5 if mono else 0))
        if color is not None:
            run.font.color.rgb = color
        if mono:
            shade_run(run)
    return par


def shade_run(run):
    rPr = run._element.get_or_add_rPr()
    shd = OxmlElement("w:shd")
    shd.set(qn("w:val"), "clear")
    shd.set(qn("w:color"), "auto")
    shd.set(qn("w:fill"), "EEF2F6")
    rPr.append(shd)


def para(doc, text="", size=11, color=INK, before=0, after=6, line=1.15, style=None, align=None, keep_next=False, italic=False, bold=False):
    p = doc.add_paragraph(style=style) if style else doc.add_paragraph()
    pf = p.paragraph_format
    pf.space_before, pf.space_after, pf.line_spacing = Pt(before), Pt(after), line
    pf.keep_with_next = keep_next
    if align:
        p.alignment = align
    if text:
        add_inline(p, text, size=size, color=color, italic=italic, bold=bold)
    return p


def heading(doc, text, level):
    sizes = {1: 22, 2: 16, 3: 13, 4: 12}
    colors = {1: INK, 2: TEAL, 3: INK, 4: INK}
    before = {1: 0, 2: 22, 3: 14, 4: 10}
    p = para(doc, before=before[level], after=6 if level > 1 else 4, keep_next=True)
    add_inline(p, text, size=sizes[level], color=colors[level], bold=True)
    if level == 2:
        pPr = p._p.get_or_add_pPr()
        bdr = OxmlElement("w:pBdr")
        bottom = OxmlElement("w:bottom")
        bottom.set(qn("w:val"), "single"); bottom.set(qn("w:sz"), "6")
        bottom.set(qn("w:space"), "2"); bottom.set(qn("w:color"), "D5DBE3")
        bdr.append(bottom); pPr.append(bdr)
    return p


def table(doc, rows):
    cols = len(rows[0])
    t = doc.add_table(rows=len(rows), cols=cols)
    t.style = "Table Grid"
    t.alignment = WD_TABLE_ALIGNMENT.CENTER
    # širine: prva kolona uža
    total = 17.0
    if cols == 3:
        widths = [4.6, 6.8, 5.6]
    elif cols == 2:
        widths = [5.5, 11.5]
    else:
        widths = [total / cols] * cols
    for r, row in enumerate(rows):
        for c, cell_text in enumerate(row):
            cell = t.cell(r, c)
            cell.width = Cm(widths[c])
            p = cell.paragraphs[0]
            p.paragraph_format.space_after = Pt(2)
            p.paragraph_format.line_spacing = 1.05
            add_inline(p, cell_text, size=9.5, color=INK, bold=(r == 0))
            if r == 0:
                shade(cell, "E8EEF3")
            elif c == 0:
                shade(cell, "F7F9FB")
    # obojene ivice svetlo sive
    tblPr = t._tbl.tblPr
    borders = OxmlElement("w:tblBorders")
    for side in ("top", "left", "bottom", "right", "insideH", "insideV"):
        el = OxmlElement(f"w:{side}")
        el.set(qn("w:val"), "single"); el.set(qn("w:sz"), "4")
        el.set(qn("w:space"), "0"); el.set(qn("w:color"), "D5DBE3")
        borders.append(el)
    tblPr.append(borders)
    doc.add_paragraph().paragraph_format.space_after = Pt(4)


def code_block(doc, lines):
    for i, ln in enumerate(lines):
        p = doc.add_paragraph()
        pf = p.paragraph_format
        pf.space_before, pf.space_after, pf.line_spacing = Pt(0), Pt(0 if i < len(lines) - 1 else 8), 1.0
        pf.left_indent = Cm(0.4)
        shade(p, "EEF2F6")
        run = p.add_run(ln if ln else " ")
        run.font.name, run.font.size, run.font.color.rgb = MONO, Pt(9), INK
        run._element.rPr.rFonts.set(qn("w:eastAsia"), MONO)


def quote(doc, text):
    p = para(doc, before=4, after=8, line=1.15)
    p.paragraph_format.left_indent = Cm(0.3)
    left_border(p)
    shade(p, "EAF7F5")
    add_inline(p, text, size=10.5, color=INK, italic=True)


# ---------- glavni prolaz ----------
def build():
    doc = Document()
    st = doc.styles["Normal"]
    st.font.name, st.font.size = FONT, Pt(11)
    st.element.rPr.rFonts.set(qn("w:eastAsia"), FONT)
    sec = doc.sections[0]
    sec.page_width, sec.page_height = Cm(21.0), Cm(29.7)
    sec.left_margin = sec.right_margin = Cm(2.0)
    sec.top_margin, sec.bottom_margin = Cm(2.0), Cm(1.8)

    # podnožje: naziv · strana X od Y
    fp = sec.footer.paragraphs[0]
    fp.alignment = WD_ALIGN_PARAGRAPH.CENTER
    r = fp.add_run("Priprema za odbranu  ·  strana "); r.font.size, r.font.color.rgb = Pt(9), GRAY
    r = fp.add_run(); r.font.size, r.font.color.rgb = Pt(9), GRAY; field(r, "PAGE")
    r = fp.add_run(" od "); r.font.size, r.font.color.rgb = Pt(9), GRAY
    r = fp.add_run(); r.font.size, r.font.color.rgb = Pt(9), GRAY; field(r, "NUMPAGES")

    lines = open(SRC, encoding="utf8").read().splitlines()
    i, n = 0, len(lines)
    buf = []  # pasus u izradi

    def flush():
        nonlocal buf
        if buf:
            text = " ".join(s.strip() for s in buf)
            if text.startswith("P: "):
                p = para(doc, before=10, after=2, keep_next=True)
                add_inline(p, text[3:], size=11, color=Q_COLOR, bold=True)
            elif text.startswith("O: "):
                p = para(doc, after=6)
                p.paragraph_format.left_indent = Cm(0.5)
                add_inline(p, text[3:], size=10.5, color=INK)
            else:
                para(doc, text, size=11)
            buf = []

    first_h1 = True
    while i < n:
        ln = lines[i]
        s = ln.strip()
        if s.startswith("```"):
            flush()
            block = []
            i += 1
            while i < n and not lines[i].strip().startswith("```"):
                block.append(lines[i]); i += 1
            code_block(doc, block); i += 1; continue
        if s.startswith("|"):
            flush()
            rows = []
            while i < n and lines[i].strip().startswith("|"):
                cells = [c.strip() for c in lines[i].strip().strip("|").split("|")]
                if not all(re.fullmatch(r":?-{2,}:?", c) for c in cells):
                    rows.append(cells)
                i += 1
            table(doc, rows); continue
        m = re.match(r"^(#{1,4})\s+(.*)", s)
        if m:
            flush()
            level = len(m.group(1))
            if level == 1 and first_h1:
                heading(doc, m.group(2), 1)
                first_h1 = False
            else:
                heading(doc, m.group(2), level)
            i += 1; continue
        if s.startswith("> "):
            flush(); quote(doc, s[2:]); i += 1; continue
        m = re.match(r"^(\s*)[-•]\s+(.*)", ln)
        if m:
            flush()
            p = para(doc, style="List Bullet", after=3)
            if len(m.group(1)) >= 2:
                p.paragraph_format.left_indent = Cm(1.4)
            add_inline(p, m.group(2), size=10.5, color=INK)
            i += 1; continue
        m = re.match(r"^\s*(\d+)\.\s+(.*)", ln)
        if m:
            flush()
            p = para(doc, after=3)
            p.paragraph_format.left_indent = Cm(0.9)
            p.paragraph_format.first_line_indent = Cm(-0.6)
            run = p.add_run(m.group(1) + ".  "); run.bold = True; run.font.color.rgb = TEAL; run.font.size = Pt(10.5)
            add_inline(p, m.group(2), size=10.5, color=INK)
            i += 1; continue
        if not s:
            flush(); i += 1; continue
        if re.match(r"^[PO]: ", s):   # pitanje / odgovor su uvek zasebni pasusi
            flush()
        buf.append(ln); i += 1
    flush()

    # podnaslov na prvoj strani (drugi pasus) sivo; prvi pasus posle naslova je opis
    body = doc.paragraphs
    if len(body) > 1:
        for run in body[1].runs:
            run.font.color.rgb, run.font.size = GRAY, Pt(10)
    doc.save(OUT)
    words = sum(len(l.split()) for l in lines)
    print(f"✓ {os.path.basename(OUT)} — ~{words} reči")


if __name__ == "__main__":
    build()
