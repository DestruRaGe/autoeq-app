# -*- coding: utf-8 -*-
"""Spaja profesorov KDI obrazac (1:1, sa hederima/futerima) + telo rada.

Postupak:
   node build_thesis_v2.js --telo      -> telo_rada.docx  (Садржај + поглавља)
   .venv/bin/python spoji.py           -> "Stefan Škrivan - Diplomski rad.docx"
"""
import os, re, zipfile
from docx import Document
from docxcompose.composer import Composer

BASE = "Stefan Škrivan - KDI.docx"      # profesorov obrazac, popunjen
BODY = "telo_rada.docx"                 # samo Садржај + поглавља
OUT  = "Stefan Škrivan - Diplomski rad.docx"

# BEZ add_section(): prazna sekcija bi zauzela celu stranu.
# telo_rada.docx vec ima svoju sekciju (sa futerom i numeracijom), pa
# docxcompose sam napravi granicu sekcije na spoju.
master = Document(BASE)

# Obrazac se zavrsava praznim pasusom koji prelazi na sopstvenu (praznu) stranu.
# U profesorovom primeru diplomskog te prazne strane nema — Садржај krece odmah
# posle zadatka. Zato prazne pasuse na kraju obrasca uklanjamo; vidljivi sadrzaj
# obrasca ostaje nepromenjen.
from docx.oxml.ns import qn
_body = master.element.body
_obrisano = 0
for _ch in list(_body)[::-1]:
    if _ch.tag == qn("w:sectPr"):
        continue
    if _ch.tag == qn("w:p") and "".join(_ch.itertext()).strip() == "":
        _body.remove(_ch); _obrisano += 1; continue
    break
print(f"  praznih pasusa na kraju obrasca uklonjeno: {_obrisano}")

Composer(master).append(Document(BODY))
master.save(OUT)

# ---- zatvori sekciju obrasca pre Садржај ----
# Bez ovoga poslednja strana obrasca („Примерак за…“) i telo rada dele istu
# sekciju: Садржај krene na strani zadatka i ta strana dobije numeraciju.
# Ubacujemo pasus sa ORIGINALNIM sectPr obrasca (tip nextPage), pa telo ostaje
# u zavrsnoj sekciji koja ima svoj futer sa brojem strane.
def zatvori_sekciju(xml, base_path):
    """Prelom sekcije ide u POSTOJECI poslednji pasus obrasca, ne u novi.

    Zaseban pasus sa <w:sectPr> ne staje na punu poslednju stranu obrasca pa
    prelazi na svoju — i dobijemo praznu stranu. U OOXML svojstva sekcije
    pripadaju pPr poslednjeg pasusa te sekcije.
    """
    orig = zipfile.ZipFile(base_path).read("word/document.xml").decode("utf8")
    last = re.findall(r"<w:sectPr[^>]*>.*?</w:sectPr>", orig, re.S)
    if not last:
        return xml, "sectPr obrasca nije nadjen"
    sect = last[-1]
    # rId-ovi iz obrasca ne znace isto u spojenom paketu -> brisemo reference;
    # sekcija tada nasledi hedere/futere prethodne (profesorove) sekcije
    sect = re.sub(r"<w:(?:header|footer)Reference[^>]*/>", "", sect)
    if "<w:type " not in sect:
        sect = sect.replace("<w:pgSz", '<w:type w:val="nextPage"/><w:pgSz', 1)

    i = xml.find("\u0421\u0410\u0414\u0420\u0416\u0410\u0408")
    if i < 0:
        return xml, "SADRZAJ nije nadjen"
    zad = None
    for m in re.finditer(r"<w:p(?:\s[^>]*)?>(?:(?!</w:p>).)*?</w:p>", xml[:i], re.S):
        zad = m
    if zad is None:
        return xml, "poslednji pasus pre SADRZAJ nije nadjen"
    blk = zad.group(0)
    if "<w:sectPr" in blk:
        return xml, "poslednji pasus vec nosi sectPr"
    if "<w:pPr>" in blk:
        nov = blk.replace("</w:pPr>", sect + "</w:pPr>", 1)
    else:
        j = blk.find(">") + 1
        nov = blk[:j] + "<w:pPr>" + sect + "</w:pPr>" + blk[j:]
    txt = "".join(re.findall(r"<w:t[^>]*>(.*?)</w:t>", blk, re.S)).strip()[:28]
    return xml[:zad.start()] + nov + xml[zad.end():], "prelom sekcije ubacen u pasus %r" % txt

# ---- ukloni praznu stranu pre Садржај ----
# add_section() ostavi prazan pasus, a pasus sa <w:sectPr> je obavezan (nosi
# svojstva sekcije) — njega smanjimo na 1 pt da ne prelije na novu страну.
def sredi_prazno(xml):
    i = xml.find("САДРЖАЈ")
    if i < 0:
        return xml, "САДРЖАЈ nije nađen"
    start = max(0, i - 4000)
    seg = xml[start:i]
    pats = [m for m in __import__("re").finditer(
        r"<w:p(?:\s[^>]*)?>(?:(?!</w:p>).)*?</w:p>", seg, __import__("re").S)]
    obrisano = 0
    for m in reversed(pats):
        blk = m.group(0)
        ima_teksta = "<w:t" in blk
        ima_sect   = "<w:sectPr" in blk
        if ima_teksta:
            continue
        if ima_sect:
            # zadrzi, ali postavi visinu pasusa na 1 pt
            if "<w:rPr><w:sz w:val=\"2\"/>" not in blk:
                nov = blk.replace("<w:sectPr", '<w:rPr><w:sz w:val="2"/><w:szCs w:val="2"/></w:rPr><w:sectPr', 1)
                xml = xml[:start + m.start()] + nov + xml[start + m.end():]
        else:
            xml = xml[:start + m.start()] + xml[start + m.end():]
            obrisano += 1
    return xml, f"obrisano praznih pasusa: {obrisano}"

# ---- tekuce zaglavlje „Дипломски рад" na stranama tela ----
# docxcompose odbaci headerReference iz tela, pa zaglavlje dodajemo u paket:
# nov header deo + relacija + content-type + referenca u zavrsnoj sekciji.
HDR_ID   = "rIdTeloHdr"
HDR_NAME = "header9.xml"
HDR_XML = (
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n'
    '<w:hdr xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">'
    '<w:p><w:pPr><w:jc w:val="left"/></w:pPr><w:r><w:rPr>'
    '<w:rFonts w:ascii="Times New Roman" w:hAnsi="Times New Roman"/><w:sz w:val="20"/>'
    '</w:rPr><w:t>Дипломски рад</w:t></w:r></w:p></w:hdr>'
)

def dodaj_zaglavlje(xml):
    secs = re.findall(r"<w:sectPr[^>]*>.*?</w:sectPr>", xml, re.S)
    if not secs:
        return xml, "sectPr nije nadjen"
    last = secs[-1]
    if "headerReference" in last:
        return xml, "zavrsna sekcija vec ima zaglavlje"
    j = last.find(">") + 1
    nov = last[:j] + f'<w:headerReference w:type="default" r:id="{HDR_ID}"/>' + last[j:]
    return xml.replace(last, nov, 1), "zaglavlje dodato u zavrsnu sekciju"

# Word treba da osvezi Садржај (TOC polje) pri otvaranju
tmp = "_out.docx"
zin = zipfile.ZipFile(OUT); zout = zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED)
for it in zin.infolist():
    d = zin.read(it.filename)
    if it.filename == "word/settings.xml":
        s = d.decode("utf8")
        if "w:updateFields" not in s:
            d = s.replace("</w:settings>", '<w:updateFields w:val="true"/></w:settings>').encode("utf8")
    elif it.filename == "word/styles.xml":
        # Obrazac donosi Heading1/2/3 sa automatskim numerisanjem (numPr).
        # Nasi naslovi vec imaju rucne brojeve („1. Увод“), pa bi ispalo
        # „2. 1. Увод“. Obrazac te stilove ne koristi, pa je bezbedno skloniti.
        st = d.decode("utf8"); sk = 0
        def _bez_num(m):
            global sk
            blok = m.group(0)
            if "<w:numPr>" in blok:
                sk += 1
                blok = re.sub(r"<w:numPr>.*?</w:numPr>", "", blok, flags=re.S)
            return blok
        st = re.sub(r'<w:style [^>]*w:styleId="Heading\d".*?</w:style>', _bez_num, st, flags=re.S)
        print(f"  automatsko numerisanje sklonjeno sa {sk} heading stilova")
        d = st.encode("utf8")
    elif it.filename == "word/document.xml":
        s = d.decode("utf8")
        s, info = sredi_prazno(s)
        print("  " + info)
        s, info2 = zatvori_sekciju(s, BASE)
        print("  " + info2)
        s, info3 = dodaj_zaglavlje(s)
        print("  " + info3)
        d = s.encode("utf8")
    elif it.filename == "word/_rels/document.xml.rels":
        r = d.decode("utf8")
        if HDR_ID not in r:
            r = r.replace("</Relationships>",
                f'<Relationship Id="{HDR_ID}" Type="http://schemas.openxmlformats.org'
                f'/officeDocument/2006/relationships/header" Target="{HDR_NAME}"/></Relationships>')
        d = r.encode("utf8")
    elif it.filename == "[Content_Types].xml":
        c = d.decode("utf8")
        if HDR_NAME not in c:
            c = c.replace("</Types>",
                f'<Override PartName="/word/{HDR_NAME}" ContentType="application/vnd'
                '.openxmlformats-officedocument.wordprocessingml.header+xml"/></Types>')
        d = c.encode("utf8")
    zout.writestr(it, d)
zout.writestr("word/" + HDR_NAME, HDR_XML.encode("utf8"))
zout.close(); zin.close(); os.replace(tmp, OUT)
print(f"OK: {OUT} ({os.path.getsize(OUT)} bytes)")
