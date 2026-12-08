# stt-app (Spring Boot CLI + faster-whisper)

Ukázková CLI aplikace v **Java 21 / Spring Boot 3.5** pro offline převod řeči na text (**Speech-to-Text**) pomocí enginu **`faster-whisper`** s výchozím jazykem **čeština (`cs`)**.

## Požadavky pro lokální spuštění

- Java 21+
- Maven 3.9+
- Python 3.10+
- `ffmpeg` (pro dekódování formátů jako mp3/m4a/ogg)

### Instalace Python závislostí

```bash
cd /home/jan/Desktop/demo-projects/stt-app
python3 -m venv .venv
.venv/bin/pip install -r requirements.txt
```

### Build a testy

```bash
mvn test
mvn package
```

## Použití (CLI)

Pomocí skriptu `./run.sh` (automaticky použije `.venv/bin/python`, pokud existuje):

```bash
# Nápověda
./run.sh --help

# Online nahrávání z mikrofonu s rychlým průběžným přepisem (ukončení Ctrl+C)
./run.sh --live

# Výpis dostupných mikrofonů a výběr konkrétního mikrofonu
./run.sh --list-mics
./run.sh --live --mic 0 --output output/live_prepis.txt

# Přepis audio souboru v češtině (výchozí model: small)
./run.sh --file audio/nahravka.wav

# Přepis s časovými značkami a uložením do souboru
./run.sh --file audio/nahravka.mp3 --timestamps --output output/prepis.txt

# Výstup jako JSON + jiný model (např. large-v3-turbo)
./run.sh --file audio/nahravka.wav --model large-v3-turbo --json

# Nahrání 5 sekund z mikrofonu a okamžitý přepis
./run.sh --record 5
```

### Konfigurace přes proměnné prostředí

| Proměnná | Výchozí hodnota | Popis |
|---|---|---|
| `STT_PYTHON` | `python3` | Cesta k Python binárce s `faster-whisper` |
| `STT_SCRIPT_PATH` | `scripts/transcribe.py` | Cesta k worker skriptu |
| `STT_MODEL` | `small` | Whisper model (`tiny`, `base`, `small`, `medium`, `large-v3-turbo`) |
| `STT_LANGUAGE` | `cs` | Jazyk (`cs`, `en`, `auto`…) |
| `STT_DEVICE` | `cpu` | `cpu`, `cuda`, `auto` |
| `STT_COMPUTE_TYPE` | `int8` | `int8`, `float16`, `float32` |
| `STT_VAD_FILTER` | `true` | Silero VAD filtr ticha |

## Spuštění v Dockeru

```bash
# Build image
docker compose build

# Přepis souboru z ./audio/nahravka.wav
docker compose run --rm stt-app --file /audio/nahravka.wav --timestamps
```

Stažené modely se ukládají do Docker volume `whisper-cache`.
