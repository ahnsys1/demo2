package cz.demo.sttwhisper.cli;

import java.nio.file.Path;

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
        Integer threads,
        Boolean useGpu,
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
        Integer threads = null;
        Boolean useGpu = null;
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
                case "--threads" -> {
                    int n = Integer.parseInt(requireValue(args, ++i, arg));
                    if (n <= 0) {
                        throw new IllegalArgumentException("Hodnota pro --threads musí být kladné číslo.");
                    }
                    threads = n;
                }
                case "--gpu" -> useGpu = true;
                case "-j", "--json" -> jsonOutput = true;
                case "-t", "--timestamps" -> timestamps = true;
                case "-o", "--output" -> outputFile = Path.of(requireValue(args, ++i, arg));
                default -> throw new IllegalArgumentException("Neznámý parametr: " + arg);
            }
        }

        int modeCount = (file != null ? 1 : 0) + (recordSeconds != null ? 1 : 0) + (live ? 1 : 0);
        if (!help && !listMics && !listModels && modeCount == 0) {
            throw new IllegalArgumentException("Zadejte --live, --file <cesta> nebo --record <sekundy>.");
        }
        if (modeCount > 1) {
            throw new IllegalArgumentException("Parametry --live, --file a --record nelze kombinovat.");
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
                threads,
                useGpu,
                jsonOutput,
                timestamps,
                outputFile,
                help
        );
    }

    private static String requireValue(String[] args, int index, String flag) {
        if (index >= args.length || args[index].startsWith("-")) {
            throw new IllegalArgumentException("Chybí hodnota pro parametr: " + flag);
        }
        return args[index];
    }

    public static String usageText() {
        return """
                STT Whisper-JNI (Spring Boot CLI + whisper.cpp)

                Použití:
                  ./run.sh --live [volby]
                  ./run.sh --file <audio.wav> [volby]
                  ./run.sh --record <sekundy> [volby]

                Volby:
                      --live                  Online nahrávání z mikrofonu s okamžitým přepisem na stdout
                      --list-mics             Vypíše dostupné mikrofony a jejich indexy
                      --mic <index>           Vybere konkrétní mikrofon podle indexu
                  -f, --file <cesta>          Cesta k WAV audio souboru
                  -r, --record <sekundy>      Nahraje zvuk z mikrofonu po zadaný počet sekund
                  -l, --language <kód>        Jazyk (výchozí: cs; použijte 'auto' pro autodetekci)
                  -m, --model <název|cesta>   GGML model (tiny, base, small, medium, large-v3-turbo-q5_0...)
                      --model-dir <cesta>     Adresář pro modely (výchozí: ./models)
                      --list-models           Vypíše dostupné GGML modely a stav stažení
                      --threads <počet>       Počet CPU vláken pro whisper.cpp
                      --gpu                   Povolí GPU akceleraci (výchozí: CPU)
                  -t, --timestamps            Vypíše segmenty s časovými značkami
                  -j, --json                  Výstup ve formátu JSON
                  -o, --output <cesta>        Uloží přepis do souboru
                  -h, --help                  Zobrazí tuto nápovědu
                """;
    }
}
