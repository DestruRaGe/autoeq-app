# Auto Speaker EQ — Android

Android verzija aplikacije iz diplomskog rada *„Automatska korekcija frekvencijskog odziva audio
sistema primenom digitalne obrade signala"* (Stefan Škrivan, FTN Novi Sad, 2026).

Telefon pusti test-signal kroz zvučnik (sopstveni, Bluetooth, kabl…), snimi ga mikrofonom, izračuna
korekciju i primeni je **na ceo zvuk telefona** — ili je izveze za Wavelet / Equalizer APO (Peace) / eqMac.

## Šta aplikacija radi

| Korak | Ekran | Opis |
|---|---|---|
| 1 | **Merenje** | provera nivoa (ružičasti šum, zona −24…−6 dBFS), svip ili ružičasti šum 5–15 s, 1–3 ponavljanja; mikrofon bez automatske obrade (UNPROCESSED), USB merni mikrofon po izboru; kašnjenje (Bluetooth) se meri i kompenzuje |
| 2 | **Korekcija** | ciljna kriva (ravna / room / *drugi izmereni zvučnik*), tip zvučnika i upotrebljiv opseg, pojačanje 0/3/6 dB, 31/10 opsega; grafik se menja uživo |
| 3 | **Primena** | sistemski ekvilajzer (`DynamicsProcessing`, 127 opsega, kao Wavelet), radi i kad je aplikacija zatvorena, pauzira se sam kad zvuk ode na drugi izlaz; **provera** ponovnim merenjem sa uključenim EQ; izvoz (deljenje / kopiranje / fajl) |
| — | **Biblioteka** | sačuvana merenja, primena jednim dodirom, preimenovanje, brisanje |

Dodatno: pločica u brzim podešavanjima, obaveštenje sa dugmetom „Isključi", vraćanje EQ posle restarta,
srpski (latinica i ćirilica) i engleski jezik.

## Struktura

```
dsp/   čist Kotlin — port desktop dsp.py + eq_export.py (FFT, Velč, svip, korekcija, izvoz)
       src/test: poređenje sa Python verzijom (tools/make_fixtures.py) i test tačnosti iz rada
app/   Android (Jetpack Compose, Material 3)
       audio/  istovremena reprodukcija i snimanje, provera nivoa, merenje
       eq/     sistemski ekvilajzer, foreground servis, pločica, boot receiver
       data/   modeli, biblioteka (JSON fajlovi), podešavanja
       ui/     ekrani, grafik odziva, tema
tools/make_fixtures.py   referentni rezultati iz desktop aplikacije
```

## Build

Potrebni su JDK 17 i Android SDK 35 (`local.properties` → `sdk.dir`).

```bash
./gradlew :dsp:test              # 16 testova: isti rezultati kao Python verzija, verifikacija 0,209 dB
./gradlew :app:assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleRelease   # potpisano ključem iz keystore/ (čuvaj ga — bez njega nema ažuriranja)
adb install -r app/build/outputs/apk/release/app-release.apk
```

Python referenca (ako se menja desktop DSP): `../auto_eq/.venv/bin/python tools/make_fixtures.py`.
