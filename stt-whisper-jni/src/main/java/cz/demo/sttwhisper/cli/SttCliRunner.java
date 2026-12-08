package cz.demo.sttwhisper.cli;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import cz.demo.sttwhisper.config.SttProperties;
import cz.demo.sttwhisper.model.TranscriptSegment;
import cz.demo.sttwhisper.model.TranscriptionResult;
import cz.demo.sttwhisper.service.AudioCaptureService;
import cz.demo.sttwhisper.service.WhisperJniService;
import cz.demo.sttwhisper.service.WhisperModelManager;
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

    private final SttProperties properties;
    private final WhisperModelManager modelManager;
    private final WhisperJniService whisperService;
    private final AudioCaptureService audioCaptureService;
    private final ObjectMapper objectMapper;
    private int exitCode = 0;

    public SttCliRunner(
            SttProperties properties,
            WhisperModelManager modelManager,
            WhisperJniService whisperService,
            AudioCaptureService audioCaptureService,
            ObjectMapper objectMapper
    ) {
        this.properties = properties;
        this.modelManager = modelManager;
        this.whisperService = whisperService;
        this.audioCaptureService = audioCaptureService;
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
            return printModels(parsed, out);
        }

        if (parsed.live()) {
            return runLive(parsed, out, err);
        }

        return runOneShot(parsed, out, err);
    }

    private int printMicrophones(PrintStream out) {
        List<AudioCaptureService.MicrophoneInfo> mics = audioCaptureService.listMicrophones();
        if (mics.isEmpty()) {
            out.println("Nebyly nalezeny žádné dostupné mikrofony (16kHz mono PCM).");
            return 0;
        }
        out.println("Dostupné mikrofony:");
        for (AudioCaptureService.MicrophoneInfo mic : mics) {
            out.printf("  [%d] %s (%s)%n", mic.index(), mic.name(), mic.description());
        }
        return 0;
    }

    private int printModels(CliArguments parsed, PrintStream out) {
        Path modelsDir = Path.of(parsed.modelDir() != null ? parsed.modelDir() : properties.getModelDir());
        List<WhisperModelManager.ModelInfo> models = modelManager.listModels(modelsDir);
        out.println("Dostupné GGML modely (adresář: " + modelsDir.toAbsolutePath() + "):");
        for (WhisperModelManager.ModelInfo m : models) {
            out.printf("  %-22s [%s]%n", m.name(), m.downloaded() ? "stažený" : "ke stažení");
        }
        return 0;
    }

    private int runOneShot(CliArguments parsed, PrintStream out, PrintStream err) {
        try (WhisperJniService.WhisperSession session = whisperService.openSession(
                parsed.model(),
                parsed.modelDir(),
                parsed.language(),
                parsed.threads(),
                parsed.useGpu(),
                err
        )) {
            float[] samples;
            if (parsed.recordSeconds() != null) {
                err.printf("Nahrávám z mikrofonu (%d s)...%n", parsed.recordSeconds());
                samples = audioCaptureService.recordFixedDuration(parsed.recordSeconds(), parsed.micIndex());
                err.println("Nahrávání dokončeno, spouštím přepis...");
            } else {
                samples = audioCaptureService.readWavAsFloatSamples(parsed.file());
            }

            TranscriptionResult result = session.transcribe(samples);
            String formatted = formatResult(result, parsed);
            out.println(formatted);
            out.flush();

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
        }
    }

    private int runLive(CliArguments parsed, PrintStream out, PrintStream err) {
        err.println("Načítám model whisper.cpp (whisper-jni)...");
        AtomicBoolean keepRunning = new AtomicBoolean(true);
        BlockingQueue<AudioCaptureService.LiveAudioChunk> chunkQueue = new LinkedBlockingQueue<>();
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

        try (WhisperJniService.WhisperSession session = whisperService.openSession(
                parsed.model(),
                parsed.modelDir(),
                parsed.language(),
                parsed.threads(),
                parsed.useGpu(),
                err
        )) {
            err.println("Model připraven. Mluvte do mikrofonu (ukončení: Ctrl+C)...");

            Thread worker = new Thread(() -> {
                while (keepRunning.get() || !chunkQueue.isEmpty()) {
                    try {
                        AudioCaptureService.LiveAudioChunk chunk = chunkQueue.poll(150, TimeUnit.MILLISECONDS);
                        if (chunk == null) {
                            continue;
                        }
                        if (!chunk.isFinal() && !chunkQueue.isEmpty()) {
                            continue;
                        }

                        TranscriptionResult result = session.transcribe(chunk.samples());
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
                    }
                }
            }, "stt-transcriber");
            worker.start();

            audioCaptureService.recordLive(parsed.micIndex(), keepRunning::get, chunkQueue::offer);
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
