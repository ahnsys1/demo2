package cz.demo.sttapp.cli;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import cz.demo.sttapp.model.TranscriptSegment;
import cz.demo.sttapp.model.TranscriptionResult;
import cz.demo.sttapp.service.AudioRecorderService;
import cz.demo.sttapp.service.FasterWhisperService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class SttCliRunner implements CommandLineRunner, ExitCodeGenerator {

    private final FasterWhisperService fasterWhisperService;
    private final AudioRecorderService audioRecorderService;
    private final ObjectMapper objectMapper;
    private int exitCode = 0;

    public SttCliRunner(
            FasterWhisperService fasterWhisperService,
            AudioRecorderService audioRecorderService,
            ObjectMapper objectMapper
    ) {
        this.fasterWhisperService = fasterWhisperService;
        this.audioRecorderService = audioRecorderService;
        this.objectMapper = objectMapper.copy().enable(SerializationFeature.INDENT_OUTPUT);
    }

    @Override
    public void run(String... args) {
        exitCode = execute(args, System.out, System.err);
    }

    int execute(String[] args, PrintStream out, PrintStream err) {
        CliArguments parsed;
        try {
            parsed = CliArguments.parse(args);
        } catch (IllegalArgumentException e) {
            err.println("Chyba argumentů: " + e.getMessage());
            err.println();
            err.println(CliArguments.usageText());
            return 2;
        }

        if (parsed.help()) {
            out.println(CliArguments.usageText());
            return 0;
        }

        if (parsed.listMics()) {
            return printMicrophones(out);
        }

        if (parsed.listModels()) {
            return printModels(parsed, out, err);
        }

        if (parsed.live()) {
            return runLive(parsed, out, err);
        }

        Path tempRecording = null;
        try {
            Path targetAudio;
            if (parsed.recordSeconds() != null) {
                err.printf("Nahrávám z mikrofonu (%d s)...%n", parsed.recordSeconds());
                tempRecording = audioRecorderService.recordToTempWav(parsed.recordSeconds(), parsed.micIndex());
                targetAudio = tempRecording;
                err.println("Nahrávání dokončeno, spouštím přepis...");
            } else {
                targetAudio = parsed.file();
            }

            TranscriptionResult result = fasterWhisperService.transcribe(
                    targetAudio,
                    parsed.language(),
                    parsed.model(),
                    parsed.modelDir(),
                    parsed.device(),
                    parsed.computeType()
            );

            String formatted = formatResult(result, parsed);
            out.println(formatted);

            if (parsed.outputFile() != null) {
                Path parent = parsed.outputFile().toAbsolutePath().getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.writeString(parsed.outputFile(), formatted + System.lineSeparator(), StandardCharsets.UTF_8);
                err.println("Výstup uložen do: " + parsed.outputFile());
            }
            return 0;
        } catch (Exception e) {
            err.println("Chyba při zpracování: " + e.getMessage());
            return 1;
        } finally {
            if (tempRecording != null) {
                try {
                    Files.deleteIfExists(tempRecording);
                } catch (IOException ignored) {
                }
            }
        }
    }

    private int printMicrophones(PrintStream out) {
        List<AudioRecorderService.MicrophoneInfo> mics = audioRecorderService.listMicrophones();
        if (mics.isEmpty()) {
            out.println("Nebyly nalezeny žádné dostupné mikrofony (16kHz mono PCM).");
            return 0;
        }
        out.println("Dostupné mikrofony:");
        for (AudioRecorderService.MicrophoneInfo mic : mics) {
            out.printf("  [%d] %s (%s)%n", mic.index(), mic.name(), mic.description());
        }
        return 0;
    }

    private int printModels(CliArguments parsed, PrintStream out, PrintStream err) {
        try {
            List<FasterWhisperService.ModelInfo> models = fasterWhisperService.listModels(parsed.modelDir());
            out.println("Dostupné modely faster-whisper:");
            for (FasterWhisperService.ModelInfo m : models) {
                out.printf("  %-18s [%s]%n", m.name(), m.downloaded() ? "stažený" : "ke stažení");
            }
            return 0;
        } catch (Exception e) {
            err.println("Chyba při zjišťování modelů: " + e.getMessage());
            return 1;
        }
    }

    private int runLive(CliArguments parsed, PrintStream out, PrintStream err) {
        err.println("Načítám model faster-whisper pro rychlý online přepis...");
        AtomicBoolean keepRunning = new AtomicBoolean(true);
        BlockingQueue<AudioRecorderService.LiveChunk> chunkQueue = new LinkedBlockingQueue<>();
        boolean interactiveTerminal = System.console() != null;

        Thread shutdownHook = new Thread(() -> keepRunning.set(false), "stt-shutdown");
        Runtime.getRuntime().addShutdownHook(shutdownHook);

        if (parsed.outputFile() != null) {
            try {
                Path parent = parsed.outputFile().toAbsolutePath().getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
            } catch (IOException e) {
                err.println("Nepodařilo se připravit výstupní soubor: " + e.getMessage());
                return 1;
            }
        }

        try (FasterWhisperService.LiveTranscriptionSession session = fasterWhisperService.startStreamSession(
                parsed.language(),
                parsed.model(),
                parsed.modelDir(),
                parsed.device(),
                parsed.computeType()
        )) {
            err.println("Model připraven. Mluvte do mikrofonu (ukončení: Ctrl+C)...");

            Thread worker = new Thread(() -> {
                while (keepRunning.get() || !chunkQueue.isEmpty()) {
                    AudioRecorderService.LiveChunk chunk = null;
                    try {
                        chunk = chunkQueue.poll(150, TimeUnit.MILLISECONDS);
                        if (chunk == null) {
                            continue;
                        }
                        // Drop stale interim snapshots if newer audio is already waiting
                        if (!chunk.isFinal() && !chunkQueue.isEmpty()) {
                            continue;
                        }

                        TranscriptionResult result = session.transcribeNext(chunk.wavFile());
                        if (result.text() != null && !result.text().isBlank()) {
                            if (chunk.isFinal()) {
                                String formatted = formatResult(result, parsed);
                                if (interactiveTerminal && !parsed.jsonOutput()) {
                                    out.print("\r\033[K");
                                }
                                out.println(formatted);
                                out.flush();
                                if (parsed.outputFile() != null) {
                                    Files.writeString(
                                            parsed.outputFile(),
                                            formatted + System.lineSeparator(),
                                            StandardCharsets.UTF_8,
                                            StandardOpenOption.CREATE,
                                            StandardOpenOption.APPEND
                                    );
                                }
                            } else if (!parsed.jsonOutput()) {
                                if (interactiveTerminal) {
                                    out.print("\r\033[K... " + result.text());
                                } else {
                                    out.println("[...] " + result.text());
                                }
                                out.flush();
                            }
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    } catch (Exception e) {
                        err.println("Chyba při průběžném přepisu: " + e.getMessage());
                    } finally {
                        if (chunk != null && chunk.wavFile() != null) {
                            try {
                                Files.deleteIfExists(chunk.wavFile());
                            } catch (IOException ignored) {
                            }
                        }
                    }
                }
            }, "stt-transcriber");
            worker.start();

            audioRecorderService.recordLive(parsed.micIndex(), keepRunning::get, chunkQueue::offer);
            worker.join(10_000);
            return 0;
        } catch (Exception e) {
            err.println("Chyba online režimu: " + e.getMessage());
            return 1;
        } finally {
            keepRunning.set(false);
            try {
                Runtime.getRuntime().removeShutdownHook(shutdownHook);
            } catch (IllegalStateException ignored) {
            }
        }
    }

    private String formatResult(TranscriptionResult result, CliArguments parsed) throws IOException {
        if (parsed.jsonOutput()) {
            return objectMapper.writeValueAsString(result);
        }
        if (parsed.timestamps() && result.segments() != null && !result.segments().isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (TranscriptSegment seg : result.segments()) {
                sb.append(String.format(Locale.ROOT, "[%6.2fs -> %6.2fs] %s%n",
                        seg.start(), seg.end(), seg.text()));
            }
            return sb.toString().trim();
        }
        return result.text() != null ? result.text() : "";
    }

    @Override
    public int getExitCode() {
        return exitCode;
    }
}
