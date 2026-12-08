# stt-whisper-jni (Spring Boot CLI + whisper.cpp / whisper-jni)

Čistě Java CLI aplikace ve **Spring Boot 3.5 (Java 21)** pro offline převod řeči na text (**Speech-to-Text**) přímo přes nativní knihovnu **`whisper.cpp` (`whisper-jni`)** a Java Sound API (`javax.sound.sampled`) – **bez Pythonu**.

## Hlavní vlastnosti
- **Online nahrávání z mikrofonu (`--live`)** s průběžným okamžitým výpisem přepisu na `stdout`.
- **Automatické stažení chybějících GGML modelů** z Hugging Face (`ggerganov/whisper.cpp`).
- **Změna modelu z příkazové řádky** (`--model`, `--model-dir`, `--list-models`).
- **Přepis WAV souborů (`--file`)** i časově omezené nahrávání (`--record <sekundy>`).
- Výstup jako čistý text, časové značky (`--timestamps`), JSON (`--json`) a volitelné ukládání do souboru (`--output`).

## Build a testy

```bash
cd /home/jan/Desktop/demo-projects/stt-whisper-jni
mvn test package
```

## Použití

```bash
# Nápověda
./run.sh --help

# Výpis dostupných mikrofonů
./run.sh --list-mics

# Výpis GGML modelů a stavu stažení
./run.sh --list-models

# Online přepis z mikrofonu na stdout (výchozí: čeština, model small)
./run.sh --live

# Online přepis s konkrétním mikrofonem a rychlým/přesným modelem
./run.sh --live --mic 2 --model large-v3-turbo-q5_0

# Znovupoužití už stažených modelů z /home/jan/Desktop/STT/models
./run.sh --live --model-dir /home/jan/Desktop/STT/models --model small

# Přepis WAV souboru s časovými značkami
./run.sh --file audio/nahravka.wav --timestamps --output output/prepis.txt
```

## Spuštění v Dockeru

```bash
docker compose build
docker compose run --rm stt-whisper-jni --file /audio/nahravka.wav --timestamps
```















# FINAL RESPONSE
Vytvořil jsem novou čistě Java **Spring Boot 3.5 CLI** aplikaci s nativním enginem **`whisper.cpp` (`whisper-jni 1.7.1`)** do adresáře `stt-whisper-jni/` (bez potřeby Pythonu).

### Struktura projektu
- `pom.xml` – Maven projekt (Java 21, Spring Boot 3.5.7, `io.github.givimad:whisper-jni:1.7.1`, Jackson, JUnit 5)
- `application.yml` – CLI konfigurace (`web-application-type: none`, potlačené logy pro čistý `stdout`, výchozí `language: cs`, `model: small`, `model-dir: models`)
- `SttWhisperJniApplication.java` & `SttProperties.java` – vstupní bod a typovaná konfigurace `stt.*`
- `WhisperJniService.java` – in-process volání `whisper.cpp` přes `WhisperJNI`, znovupoužitelný `WhisperContext` (model se načte jen jednou) a filtrování šumových tokenů
- `WhisperModelManager.java` – správa GGML modelů, `--list-models` a automatické stažení chybějícího modelu z Hugging Face (`ggerganov/whisper.cpp`) s průběhem na `stderr`
- `AudioCaptureService.java` – Java Sound API záznam z mikrofonu (16 kHz mono PCM → `float[]` přímo v paměti bez dočasných WAV souborů), VAD segmentace s průběžným náhledem (~1 s) i finálním segmentem a čtení WAV souborů
- `CliArguments.java` & `SttCliRunner.java` – CLI rozhraní s okamžitým výpisem přepisu na `stdout`
- `run.sh`, `Dockerfile`, `docker-compose.yml`, `README.md`

### Spuštění

```bash
cd /home/jan/Desktop/demo-projects/stt-whisper-jni

# Výpis dostupných mikrofonů
./run.sh --list-mics

# Výpis modelů (můžeš ukázat i na už stažené modely v /home/jan/Desktop/STT/models)
./run.sh --list-models --model-dir /home/jan/Desktop/STT/models

# Live přepis z mikrofonu na stdout (chybějící model se stáhne automaticky)
./run.sh --live

# Live přepis s už staženým modelem z /home/jan/Desktop/STT/models
./run.sh --live --model-dir /home/jan/Desktop/STT/models --model large-v3-turbo-q5_0

# Přepis WAV souboru s časovými značkami
./run.sh --file audio/nahravka.wav --timestamps
```

### Ověření
- `mvn -f /home/jan/Desktop/demo-projects/stt-whisper-jni/pom.xml test package` – **10/10 unit testů prošlo** (`CliArgumentsTest.java`, `WhisperModelManagerTest.java`, `AudioCaptureServiceTest.java`, `SttCliRunnerTest.java`).
- Smoke test nativní knihovny `whisper-jni` přímo ze Spring Boot JARu s modelem `ggml-tiny.bin` a testovacím WAV souborem proběhl s `exit code 0` a vrátil validní JSON výstup.
- `./run.sh --help` a `./run.sh --list-models --model-dir /home/jan/Desktop/STT/models` ověřeny.