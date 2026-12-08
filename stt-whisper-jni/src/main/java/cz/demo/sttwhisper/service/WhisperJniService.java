package cz.demo.sttwhisper.service;

import cz.demo.sttwhisper.config.SttProperties;
import cz.demo.sttwhisper.model.TranscriptSegment;
import cz.demo.sttwhisper.model.TranscriptionResult;
import io.github.givimad.whisperjni.WhisperContext;
import io.github.givimad.whisperjni.WhisperContextParams;
import io.github.givimad.whisperjni.WhisperFullParams;
import io.github.givimad.whisperjni.WhisperJNI;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class WhisperJniService {

    private static final AtomicBoolean LIBRARY_LOADED = new AtomicBoolean(false);

    private final SttProperties properties;
    private final WhisperModelManager modelManager;

    public WhisperJniService(SttProperties properties, WhisperModelManager modelManager) {
        this.properties = properties;
        this.modelManager = modelManager;
    }

    public WhisperSession openSession(
            String modelOverride,
            String modelDirOverride,
            String languageOverride,
            Integer threadsOverride,
            Boolean useGpuOverride,
            PrintStream progressOut
    ) throws IOException, InterruptedException {
        ensureLibraryLoaded();

        String modelName = modelOverride != null ? modelOverride : properties.getModel();
        Path modelsDir = Path.of(modelDirOverride != null ? modelDirOverride : properties.getModelDir());
        String language = languageOverride != null ? languageOverride : properties.getLanguage();
        int threads = resolveThreads(threadsOverride);
        boolean useGpu = useGpuOverride != null ? useGpuOverride : properties.isUseGpu();

        Path modelPath = modelManager.ensureModel(modelsDir, modelName, progressOut);
        WhisperJNI whisper = new WhisperJNI();
        WhisperContextParams ctxParams = new WhisperContextParams();
        ctxParams.useGPU = useGpu;
        WhisperContext ctx = whisper.init(modelPath, ctxParams);

        return new WhisperSession(whisper, ctx, language, threads);
    }

    private void ensureLibraryLoaded() throws IOException {
        if (LIBRARY_LOADED.compareAndSet(false, true)) {
            try {
                // Suppress native whisper.cpp info logs so stdout remains clean
                WhisperJNI.loadLibrary(msg -> {
                });
            } catch (IOException | RuntimeException e) {
                LIBRARY_LOADED.set(false);
                throw e;
            }
        }
    }

    private int resolveThreads(Integer threadsOverride) {
        int configured = threadsOverride != null ? threadsOverride : properties.getThreads();
        if (configured > 0) {
            return configured;
        }
        return Math.max(2, Math.min(8, Runtime.getRuntime().availableProcessors()));
    }

    static boolean isNoiseToken(String text) {
        String t = text.trim();
        return t.isEmpty()
                || t.equalsIgnoreCase("[BLANK_AUDIO]")
                || t.equalsIgnoreCase("(ticho)")
                || t.equalsIgnoreCase("[ticho]")
                || (t.startsWith("[") && t.endsWith("]"))
                || (t.startsWith("(") && t.endsWith(")"));
    }

    public static class WhisperSession implements AutoCloseable {
        private final WhisperJNI whisper;
        private final WhisperContext ctx;
        private final String language;
        private final int threads;

        WhisperSession(WhisperJNI whisper, WhisperContext ctx, String language, int threads) {
            this.whisper = whisper;
            this.ctx = ctx;
            this.language = language;
            this.threads = threads;
        }

        public synchronized TranscriptionResult transcribe(float[] samples) {
            double duration = Math.round((samples.length / (double) AudioCaptureService.SAMPLE_RATE) * 100.0) / 100.0;
            if (samples.length < (int) (AudioCaptureService.SAMPLE_RATE * 0.25f)) {
                return new TranscriptionResult("", language, duration, List.of());
            }

            WhisperFullParams params = new WhisperFullParams();
            params.language = "auto".equalsIgnoreCase(language) ? null : language;
            params.translate = false;
            params.printProgress = false;
            params.printTimestamps = false;
            params.printRealtime = false;
            params.noContext = true;
            params.nThreads = threads;

            int rc = whisper.full(ctx, params, samples, samples.length);
            if (rc != 0) {
                throw new IllegalStateException("whisper.cpp full() selhal s kódem: " + rc);
            }

            int count = whisper.fullNSegments(ctx);
            List<TranscriptSegment> segments = new ArrayList<>();
            StringBuilder fullText = new StringBuilder();

            for (int i = 0; i < count; i++) {
                String segText = whisper.fullGetSegmentText(ctx, i);
                if (segText == null) {
                    continue;
                }
                String trimmed = segText.trim();
                if (trimmed.isEmpty() || isNoiseToken(trimmed)) {
                    continue;
                }
                double startSec = whisper.fullGetSegmentTimestamp0(ctx, i) / 100.0;
                double endSec = whisper.fullGetSegmentTimestamp1(ctx, i) / 100.0;
                segments.add(new TranscriptSegment(startSec, endSec, trimmed));
                if (!fullText.isEmpty()) {
                    fullText.append(' ');
                }
                fullText.append(trimmed);
            }

            return new TranscriptionResult(fullText.toString(), language, duration, segments);
        }

        @Override
        public void close() {
            ctx.close();
        }
    }
}
