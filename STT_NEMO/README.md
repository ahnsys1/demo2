# STT_NEMO (Český Speech-to-Text přes NVIDIA NeMo)

Python CLI aplikace pro **offline převod české řeči na text (STT)** postavená na **NVIDIA NeMo ASR** (`nemo_toolkit[asr]`).

## Zvolený model pro češtinu
- **Výchozí model:** `nvidia/parakeet-tdt-0.6b-v3` (alias `parakeet`)
  - 600M FastConformer-TDT model s podporou **25 evropských jazyků včetně češtiny** (`cs`).
  - Vytváří text včetně **české diakritiky, interpunkce a velkých písmen** a umí vracet časové značky segmentů.
  - Při prvním spuštění se automaticky stáhne z Hugging Face do lokální cache (`~/.cache/huggingface`).
- **Alternativní model:** `nvidia/canary-1b-v2` (alias `canary`) nebo vlastní lokální `.nemo` soubor.

## Požadavky a instalace

Systémové knihovny (Ubuntu/Debian):
```bash
sudo apt-get install -y ffmpeg libsndfile1 libportaudio2
```

Python prostředí (doporučen Python 3.10–3.12):
```bash
cd /home/jan/Desktop/demo-projects/STT_NEMO
python3 -m venv .venv
.venv/bin/pip install --upgrade pip
.venv/bin/pip install -r requirements.txt
.venv/bin/pip install --no-deps -e .
```

## Použití

```bash
# Nápověda
./run.sh --help

# Výpis podporovaných českých NeMo modelů
./run.sh --list-models

# Výpis dostupných mikrofonů
./run.sh --list-mics

# Online nahrávání z mikrofonu s okamžitým přepisem na stdout (ukončení Ctrl+C)
./run.sh --live

# Online přepis s konkrétním mikrofonem a uložením do souboru
./run.sh --live --mic 0 --output output/prepis.txt

# Přepis audio souboru (WAV/MP3/FLAC/OGG/M4A...) s časovými značkami
./run.sh --file audio/nahravka.wav --timestamps

# Výstup v JSON + přepnutí na model canary
./run.sh --file audio/nahravka.wav --model canary --json

# Nahrání 5 sekund z mikrofonu a následný přepis
./run.sh --record 5
```

## Testy

```bash
PYTHONPATH=src python3 -m unittest discover -s tests -v
```

## Spuštění v Dockeru

```bash
docker compose build
docker compose run --rm stt-nemo --file /audio/nahravka.wav --timestamps
```
