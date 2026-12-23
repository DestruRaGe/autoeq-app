"""Priprema grafike za prezentaciju (pozadine + zaobljeni screenshotovi sa sjajem).

Pokretanje:  ../../.venv/bin/python napravi_slike.py
Izlaz:       gen/*.png  +  gen/dims.json (dimenzije koje čita build_prezentacija.js)
"""
import json
import os

from PIL import Image, ImageDraw, ImageFilter

OVDE = os.path.dirname(os.path.abspath(__file__))
SLIKE = os.path.join(OVDE, "..", "slike")
GEN = os.path.join(OVDE, "gen")
os.makedirs(GEN, exist_ok=True)

TEAL = (48, 213, 200)
W, H = 1920, 1080


def pozadina(ime, glow_xy, glow_r, glow_alpha, boja=TEAL):
    """Crna pozadina sa mekim radijalnim sjajem (Apple-style dubina)."""
    bg = Image.new("RGB", (W, H), (0, 0, 0))
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(glow)
    x, y = glow_xy
    d.ellipse((x - glow_r, y - glow_r, x + glow_r, y + glow_r), fill=(*boja, glow_alpha))
    glow = glow.filter(ImageFilter.GaussianBlur(glow_r * 0.55))
    bg.paste(glow, (0, 0), glow)
    # vrlo blag vinjeta-gradijent odozgo da crna ne bude "mrtva"
    grad = Image.new("L", (1, H))
    for i in range(H):
        grad.putpixel((0, i), int(18 * (1 - i / H)))
    grad = grad.resize((W, H))
    bg.paste(Image.new("RGB", (W, H), (22, 24, 34)), (0, 0), grad)
    bg.save(os.path.join(GEN, ime), optimize=True)


def zaobljena(src, dst, radius_pct=1.6, border=3, glow=True, glow_alpha=70, pad=90):
    """Screenshot sa zaobljenim uglovima, tankim svetlim okvirom i mekim sjajem iza."""
    im = Image.open(os.path.join(SLIKE, src) if not os.path.isabs(src) else src).convert("RGBA")
    w, h = im.size
    r = int(max(w, h) * radius_pct / 100)

    mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, w - 1, h - 1), radius=r, fill=255)
    im.putalpha(mask)

    out = Image.new("RGBA", (w + 2 * pad, h + 2 * pad), (0, 0, 0, 0))
    if glow:
        g = Image.new("RGBA", out.size, (0, 0, 0, 0))
        ImageDraw.Draw(g).rounded_rectangle(
            (pad - 6, pad + 10, pad + w + 6, pad + h + 26), radius=r + 8, fill=(*TEAL, glow_alpha)
        )
        g = g.filter(ImageFilter.GaussianBlur(pad * 0.45))
        out = Image.alpha_composite(out, g)
    out.alpha_composite(im, (pad, pad))
    if border:
        ImageDraw.Draw(out).rounded_rectangle(
            (pad, pad, pad + w - 1, pad + h - 1), radius=r, outline=(255, 255, 255, 46), width=border
        )
    out.save(os.path.join(GEN, dst), optimize=True)
    return out.size


def svetla_pozadina(ime):
    """Bela pozadina sa dva jedva vidljiva pastelna sjaja (svetla / 'product page' tema)."""
    bg = Image.new("RGB", (W, H), (255, 255, 255))
    for (x, y, r, boja, a) in [(-150, 1200, 1200, (48, 213, 200), 60), (2000, -200, 1000, (42, 125, 225), 38)]:
        g = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        ImageDraw.Draw(g).ellipse((x - r, y - r, x + r, y + r), fill=(*boja, a))
        g = g.filter(ImageFilter.GaussianBlur(r * 0.5))
        bg.paste(g, (0, 0), g)
    bg.save(os.path.join(GEN, ime), optimize=True)


def zaobljena_senka(src, dst, radius_pct=1.6, pad=120):
    """Za svetlu temu: zaobljeni screenshot sa mekom senkom ispod (kao 'uređaj' na beloj podlozi)."""
    im = Image.open(os.path.join(SLIKE, src) if not os.path.isabs(src) else src).convert("RGBA")
    w, h = im.size
    r = int(max(w, h) * radius_pct / 100)
    mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, w - 1, h - 1), radius=r, fill=255)
    im.putalpha(mask)

    out = Image.new("RGBA", (w + 2 * pad, h + 2 * pad), (0, 0, 0, 0))
    senka = Image.new("RGBA", out.size, (0, 0, 0, 0))
    ImageDraw.Draw(senka).rounded_rectangle((pad + 4, pad + 34, pad + w - 4, pad + h + 30), radius=r + 6, fill=(20, 24, 40, 70))
    senka = senka.filter(ImageFilter.GaussianBlur(pad * 0.42))
    out = Image.alpha_composite(out, senka)
    out.alpha_composite(im, (pad, pad))
    ImageDraw.Draw(out).rounded_rectangle((pad, pad, pad + w - 1, pad + h - 1), radius=r, outline=(0, 0, 0, 34), width=2)
    out.save(os.path.join(GEN, dst), optimize=True)
    return out.size


dims = {}
pozadina("bg.png", (1700, -150), 900, 34)
pozadina("bg_hero.png", (-100, 1150), 1150, 70)
svetla_pozadina("lbg_hero.png")

IZVORI = {
    "merenje": ("01_kartica_merenje.png", 1.6),
    "grafik": ("03_grafik_korekcija.png", 1.3),
    "izvoz": ("04_kartica_izvoz_peace.png", 1.6),
    "peace": ("05_peace_primenjen.png", 1.3),
    "odziv": (os.path.join(OVDE, "odziv_monitor_crop.png"), 1.0),
}
for ime, (src, rad) in IZVORI.items():
    extra = {"glow_alpha": 55, "pad": 70} if ime == "odziv" else {}
    dims[f"r_{ime}.png"] = zaobljena(src, f"r_{ime}.png", radius_pct=rad, **extra)      # tamna tema: sjaj
    dims[f"l_{ime}.png"] = zaobljena_senka(src, f"l_{ime}.png", radius_pct=rad)          # svetla tema: senka

with open(os.path.join(GEN, "dims.json"), "w") as f:
    json.dump(dims, f, indent=1)
print("✓ gen/:", ", ".join(sorted(os.listdir(GEN))))
