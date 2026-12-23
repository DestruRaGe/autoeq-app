# -*- coding: utf-8 -*-
"""Kompletna izrada rada: telo -> spajanje sa obrascem -> statican Садржај.

Садржај се не може оставити као Word поље (у „View Only“ Word-у остаје празан),
па се бројеви страна мере на renderovanom PDF-у и упишу као текст. Пошто сам
Садржај заузима место, поступак се понавља до стабилног резултата.

Pokretanje:  .venv/bin/python napravi.py
"""
import json, os, re, subprocess, sys, zipfile
import pymupdf

HERE = os.path.dirname(os.path.abspath(__file__))
SOFFICE = "/Applications/LibreOffice.app/Contents/MacOS/soffice"
DOCX = os.path.join(HERE, "Stefan Škrivan - Diplomski rad.docx")
TOCJ = os.path.join(HERE, "toc.json")
PDFD = "/private/tmp/claude-501/-Users-steva-Downloads-autoeq/074d4f56-809a-4c94-b88b-8a8d3ac4b4ce/scratchpad/pdf"

def sh(cmd):
    r = subprocess.run(cmd, cwd=HERE, capture_output=True, text=True)
    if r.returncode: print(r.stdout, r.stderr); sys.exit(1)
    return r.stdout.strip()

def izgradi():
    print("  " + sh(["node", "build_thesis_v2.js", "--telo"]).splitlines()[-1])
    out = sh([sys.executable, "spoji.py"])
    print("  " + out.splitlines()[-1])

def u_pdf():
    os.makedirs(PDFD, exist_ok=True)
    p = os.path.join(PDFD, "rad.pdf")
    if os.path.exists(p): os.remove(p)
    subprocess.run([SOFFICE, "--headless", "--convert-to", "pdf:writer_pdf_Export",
                    "--outdir", PDFD, DOCX], capture_output=True)
    src = os.path.join(PDFD, os.path.basename(DOCX).rsplit(".", 1)[0] + ".pdf")
    if os.path.exists(src): os.replace(src, p)
    return p

def potpisi_slika():
    """Potpisi slika iz dokumenta, u redu pojavljivanja."""
    x = zipfile.ZipFile(DOCX).read("word/document.xml").decode("utf8")
    out = []
    for m in re.finditer(r"<w:p(?:\s[^>]*)?>(?:(?!</w:p>).)*?</w:p>", x, re.S):
        t = "".join(re.findall(r"<w:t[^>]*>(.*?)</w:t>", m.group(0), re.S)).strip()
        if re.match(r"^Слика \d+\.\d+ —", t):
            out.append(t)
    return out


def naslovi():
    """(nivo, tekst) svih Heading1/Heading2 pasusa, u redu pojavljivanja."""
    x = zipfile.ZipFile(DOCX).read("word/document.xml").decode("utf8")
    out = []
    for m in re.finditer(r"<w:p(?:\s[^>]*)?>(?:(?!</w:p>).)*?</w:p>", x, re.S):
        b = m.group(0)
        st = re.search(r'<w:pStyle w:val="(Heading[12])"', b)
        if not st: continue
        t = "".join(re.findall(r"<w:t[^>]*>(.*?)</w:t>", b, re.S)).strip()
        if t and t not in ("САДРЖАЈ", "СПИСАК СЛИКА"): out.append((int(st.group(1)[-1]), t))
    return out

def norm(s):
    return re.sub(r"\s+", " ", s).strip()

def izmeri(pdf, glave, posle=None):
    """Штампани број стране за сваки наслов/потпис.

    posle: текст чија страна се прескаче при тражењу (нпр. „СПИСАК СЛИКА“ —
    иначе се потписи налазе на самом списку, где се понављају).
    """
    d = pymupdf.open(pdf)
    stranice = [norm(d[i].get_text()) for i in range(d.page_count)]
    sad = next((i for i, t in enumerate(stranice) if "САДРЖАЈ" in t), 0)
    offset = sad          # Садржај = штампана страна 1
    poc = sad + 1
    if posle:
        pi = next((i for i, t in enumerate(stranice) if posle in t and i > sad), None)
        if pi is not None:
            poc = pi + 1
    rez, od = [], poc
    for lvl, t in glave:
        nt = norm(t)
        naden = None
        for i in range(od, len(stranice)):
            if nt in stranice[i]: naden = i; break
        if naden is None:
            for i in range(od, len(stranice)):
                if nt[:22] in stranice[i]: naden = i; break
        if naden is None: naden = od
        rez.append({"level": lvl, "text": t, "page": naden - offset + 1})
        od = naden
    return rez, d.page_count, sad + 1

print("── prolaz 1: mesta naslova ──")
if os.path.exists(TOCJ): os.remove(TOCJ)
izgradi()
pdf = u_pdf()
items, n, sad = izmeri(pdf, naslovi())
slike, _, _ = izmeri(pdf, [(0, t) for t in potpisi_slika()], posle="СПИСАК СЛИКА")
for it in slike: it.pop("level", None)
json.dump({"toc": items, "slike": slike}, open(TOCJ, "w", encoding="utf8"),
          ensure_ascii=False, indent=1)
print(f"  naslova: {len(items)} | strana: {n} | Садржај na str. {sad}")

for k in (2, 3, 4):
    print(f"── prolaz {k}: upis i provera ──")
    izgradi()
    pdf = u_pdf()
    novi, n, sad = izmeri(pdf, naslovi())
    nove_slike, _, _ = izmeri(pdf, [(0, t) for t in potpisi_slika()], posle="СПИСАК СЛИКА")
    for it in nove_slike: it.pop("level", None)
    if ([i["page"] for i in novi] == [i["page"] for i in items]
            and [i["page"] for i in nove_slike] == [i["page"] for i in slike]):
        print(f"  brojevi strana stabilni | ukupno strana: {n} | Садржај na str. {sad}")
        break
    items, slike = novi, nove_slike
    json.dump({"toc": items, "slike": slike}, open(TOCJ, "w", encoding="utf8"),
              ensure_ascii=False, indent=1)
    print(f"  ispravljeno, ponavljam (strana: {n})")
print("GOTOVO:", os.path.basename(DOCX))
