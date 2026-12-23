# -*- coding: utf-8 -*-
"""Dopuna profesorovog KDI obrasca (Stefan Škrivan - KDI.docx) — podaci o odbrani.

Menja se samo document.xml, sve ostalo u obrascu (zaglavlja, podnožja, stilovi) ostaje 1:1.
Pre izmene pravi se kopija u kdi_backup/.  Pokretanje:  ../.venv/bin/python popuni_kdi.py
"""
import os, re, shutil, sys, zipfile
from datetime import datetime

HERE = os.path.dirname(os.path.abspath(__file__))
KDI = os.path.join(HERE, "Stefan Škrivan - KDI.docx")

# ---- podaci o odbrani (mejl mentora, 17.09.2026) ----
DATUM_ODBRANE = "24.09.2026."
CLAN_SR, CLAN_EN = "Проф. др Срђан Вукмировић", "Professor Srđan Vukmirović"
STARI_CLAN_SR, STARI_CLAN_EN = "Доц. др Владимир Бугарски", "Assistant Professor Vladimir Bugarski"

# ---- visina reda "Извод / Abstract": obrazac ima minimum ~3,9 cm, zbog čega se u LibreOffice-u
# poslednji red tabele (Члан, ментор) prelama na sledeću stranu; tekst izvoda stane u ~3,0 cm ----
VISINE = {"2212": "1700", "2323": "2000"}

# ---- preciznije formulacije u izvodu (srednja greška, ne greška uopšte) ----
IZMENE_TEKSTA = [
    ("(грешка мања од 0.3 dB)", "(средња грешка мања од 0.3 dB)"),
    ("(error below 0.3 dB)", "(mean error below 0.3 dB)"),
]


def run(text, lang="sr-Cyrl-RS"):
    lang_xml = f'<w:lang w:val="{lang}"/>' if lang else ""
    return f'<w:r><w:rPr><w:sz w:val="18"/>{lang_xml}</w:rPr><w:t xml:space="preserve">{text}</w:t></w:r>'


def upisi_u_prazan_pasus(xml, para_id, text, lang):
    m = re.search(rf'<w:p [^>]*w14:paraId="{para_id}"[^>]*>(.*?)</w:p>', xml, flags=re.S)
    assert m, para_id
    telo = m.group(1)
    assert "<w:t" not in telo, f"pasus {para_id} nije prazan: {telo[:80]}"
    novo = m.group(0)[: -len("</w:p>")] + run(text, lang) + "</w:p>"
    return xml[: m.start()] + novo + xml[m.end():]


def main():
    os.makedirs(os.path.join(HERE, "kdi_backup"), exist_ok=True)
    bak = os.path.join(HERE, "kdi_backup", f"KDI_{datetime.now():%Y-%m-%d_%H%M}.docx")
    shutil.copy2(KDI, bak)

    zin = zipfile.ZipFile(KDI)
    delovi = {n: zin.read(n) for n in zin.namelist()}
    zin.close()
    xml = delovi["word/document.xml"].decode("utf-8")

    # svaka izmena se primenjuje samo ako još nije primenjena (skripta se sme pokrenuti više puta)
    for staro, novo in [(STARI_CLAN_SR, CLAN_SR), (STARI_CLAN_EN, CLAN_EN)] + IZMENE_TEKSTA:
        if staro in xml:
            xml = xml.replace(staro, novo)
        else:
            assert novo in xml, f"nema ni starog ni novog teksta: {staro[:40]}"

    for para_id, lang in [("791431F1", "sr-Cyrl-RS"), ("79143256", "en-GB")]:  # Датум одбране / Defended on
        if not re.search(rf'w14:paraId="{para_id}"[^>]*>(?:(?!</w:p>).)*<w:t', xml, flags=re.S):
            xml = upisi_u_prazan_pasus(xml, para_id, DATUM_ODBRANE, lang)

    for staro, novo in VISINE.items():
        xml = xml.replace(f'<w:trHeight w:val="{staro}"/>', f'<w:trHeight w:val="{novo}"/>')

    delovi["word/document.xml"] = xml.encode("utf-8")
    with zipfile.ZipFile(KDI, "w", zipfile.ZIP_DEFLATED) as zout:
        for n, b in delovi.items():
            zout.writestr(n, b)
    print(f"✓ KDI dopunjen: odbrana {DATUM_ODBRANE}, član {CLAN_SR}; kopija starog: {os.path.relpath(bak, HERE)}")


if __name__ == "__main__":
    main()
