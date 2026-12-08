package cz.demo.sttapp.cli;

import java.nio.file.Path;
import java.util.Optional;

public record CliArguments(
        Path file,
        Integer recordSeconds,
        boolean live,
        boolean listMics,
        boolean listModels,
        Integer micIndex,
        String language,
        String model,
        String modelDir,
        String device,
        String computeType,
        boolean jsonOutput,
        boolean timestamps,
        Path outputFile,
        boolean help
) {
    public static CliArguments parse(String[] args) {
        Path file = null;
        Integer recordSeconds = null;
        boolean live = false;
        boolean listMics = false;
        boolean listModels = false;
        Integer micIndex = null;
        String language = null;
        String model = null;
        String modelDir = null;
        String device = null;
        String computeType = null;
        boolean jsonOutput = false;
        boolean timestamps = false;
        Path outputFile = null;
        boolean help = false;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (arg.startsWith("--spring.")) {
                continue;
            }
            switch (arg) {
                case "-h", "--help" -> help = true;
                case "-f", "--file" -> file = Path.of(requireValue(args, ++i, arg));
                case "-r", "--record" -> {
                    int sec = Integer.parseInt(requireValue(args, ++i, arg));
                    if (sec <= 0) {
                        throw new IllegalArgumentException("Hodnota pro --record musí být kladné číslo (sekundy).");
                    }
                    recordSeconds = sec;
                }
                case "--live" -> live = true;
                case "--list-mics" -> listMics = true;
                case "--list-models" -> listModels = true;
                case "--mic" -> {
                    int idx = Integer.parseInt(requireValue(args, ++i, arg));
                    if (idx < 0) {
                        throw new IllegalArgumentException("Index mikrofonu --mic nesmí být záporný.");
                    }
                    micIndex = idx;
                }
                case "-l", "--language" -> language = requireValue(args, ++i, arg);
                case "-m", "--model" -> model = requireValue(args, ++i, arg);
                case "--model-dir" -> modelDir = requireValue(args, ++i, arg);
                case "--device" -> device = requireValue(args, ++i, arg);
                case "--compute-type" -> computeType = requireValue(args, ++i, arg);
                case "-j", "--json" -> jsonOutput = true;
                case "-t", "--timestamps" -> timestamps = true;
                case "-o", "--output" -> outputFile = Path.of(requireValue(args, ++i, arg));
                default -> throw new IllegalArgumentException("Neznámý parametr: " + arg);
            }
        }

        int modeCount = (file != null ? 1 : 0) + (recordSeconds != null ? 1 : 0) + (live ? 1 : 0);
        if (!help && !listMics && !listModels && modeCount == 0) {
            throw new IllegalArgumentException("Zadejte --file <cesta>, --record <sekundy> nebo --live.");
        }
        if (modeCount > 1) {
            throw new IllegalArgumentException("Parametry --file, --record a --live nelze kombinovat.");
        }

        return new CliArguments(
                file,
                recordSeconds,
                live,
                listMics,
                listModels,
                micIndex,
                language,
                model,
                modelDir,
                device,
                computeType,
                jsonOutput,
                timestamps,
                outputFile,
                help
        );
    }

    public Optional<Path> optionalFile() {
        return Optional.ofNullable(file);
    }

    public Optional<Integer> optionalRecordSeconds() {
        return Optional.ofNullable(recordSeconds);
    }

    private static String requireValue(String[] args, int index, String flag) {
        if (index >= args.length || args[index].startsWith("-")) {
            throw new IllegalArgumentException("Chybí hodnota pro parametr: " + flag);
        }
        return args[index];
    }

    public static String usageText() {
        return """
                STT App (Spring Boot CLI + faster-whisper)

                Použití:
                  java -jar target/stt-app-1.0.0.jar --live [volby]
                  java -jar target/stt-app-1.0.0.jar --file <audio_soubor> [volby]
                  java -jar target/stt-app-1.0.0.jar --record <sekundy> [volby]

                Volby:
                      --live                  Online nahrávání z mikrofonu s rychlým průběžným přepisem
                      --list-mics             Vypíše dostupné mikrofony a jejich indexy
                      --mic <index>           Vybere konkrétní mikrofon podle indexu
                  -f, --file <cesta>          Cesta k audio souboru (wav, mp3, m4a, flac, ogg...)
                  -r, --record <sekundy>      Nahraje zvuk z mikrofonu po zadaný počet sekund
                  -l, --language <kód>        Jazyk (výchozí: cs; použijte 'auto' pro autodetekci)
                  -m, --model <název>         Whisper model (tiny, base, small, medium, large-v3-turbo...)
                      --model-dir <cesta>     Adresář/cache pro stažené modely
                      --list-models           Vypíše dostupné modely a zda jsou stažené
                      --device <zařízení>     cpu | cuda | auto (výchozí: cpu)
                      --compute-type <typ>    int8 | float16 | float32 (výchozí: int8)
                  -t, --timestamps            Vypíše segmenty s časovými značkami
                  -j, --json                  Výstup ve formátu JSON
                  -o, --output <cesta>        Uloží výstup do souboru
                  -h, --help                  Zobrazí tuto nápovědu
                """;
    }
}
