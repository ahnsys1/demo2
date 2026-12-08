package cz.demo.sttwhisper.cli;

import com.fasterxml.jackson.databind.ObjectMapper;
import cz.demo.sttwhisper.config.SttProperties;
import cz.demo.sttwhisper.model.TranscriptSegment;
import cz.demo.sttwhisper.model.TranscriptionResult;
import cz.demo.sttwhisper.service.AudioCaptureService;
import cz.demo.sttwhisper.service.WhisperJniService;
import cz.demo.sttwhisper.service.WhisperModelManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SttCliRunnerTest {

    @TempDir
    Path tempDir;

    @Test
    void printsHelpAndModels() {
        WhisperModelManager modelManager = mock(WhisperModelManager.class);
        when(modelManager.listModels(any())).thenReturn(List.of(
                new WhisperModelManager.ModelInfo("small", "ggml-small.bin", true, Path.of("models/ggml-small.bin")),
                new WhisperModelManager.ModelInfo("base", "ggml-base.bin", false, Path.of("models/ggml-base.bin"))
        ));

        SttCliRunner runner = new SttCliRunner(
                new SttProperties(),
                modelManager,
                mock(WhisperJniService.class),
                mock(AudioCaptureService.class),
                new ObjectMapper()
        );

        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();

        int code = runner.execute(
                new String[]{"--list-models"},
                new PrintStream(outBuf, true, StandardCharsets.UTF_8),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );

        assertEquals(0, code);
        String out = outBuf.toString(StandardCharsets.UTF_8);
        assertTrue(out.contains("small") && out.contains("[stažený]"));
        assertTrue(out.contains("base") && out.contains("[ke stažení]"));
    }

    @Test
    void transcribesLiveChunksToStdoutAndFile() throws Exception {
        WhisperJniService whisperService = mock(WhisperJniService.class);
        WhisperJniService.WhisperSession session = mock(WhisperJniService.WhisperSession.class);
        when(whisperService.openSession(isNull(), isNull(), isNull(), isNull(), isNull(), any()))
                .thenReturn(session);
        when(session.transcribe(any())).thenReturn(new TranscriptionResult(
                "Ahoj ze Spring Bootu",
                "cs",
                1.0,
                List.of(new TranscriptSegment(0.0, 1.0, "Ahoj ze Spring Bootu"))
        ));

        AudioCaptureService audioService = mock(AudioCaptureService.class);
        doAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            java.util.function.Consumer<AudioCaptureService.LiveAudioChunk> cb = invocation.getArgument(2);
            cb.accept(new AudioCaptureService.LiveAudioChunk(new float[8000], false));
            Thread.sleep(50);
            cb.accept(new AudioCaptureService.LiveAudioChunk(new float[16000], true));
            return null;
        }).when(audioService).recordLive(isNull(), any(), any());

        SttCliRunner runner = new SttCliRunner(
                new SttProperties(),
                mock(WhisperModelManager.class),
                whisperService,
                audioService,
                new ObjectMapper()
        );

        Path outputFile = tempDir.resolve("live.txt");
        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();

        int code = runner.execute(
                new String[]{"--live", "--output", outputFile.toString()},
                new PrintStream(outBuf, true, StandardCharsets.UTF_8),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );

        assertEquals(0, code);
        assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("Ahoj ze Spring Bootu"));
        assertTrue(Files.readString(outputFile, StandardCharsets.UTF_8).contains("Ahoj ze Spring Bootu"));
    }
}
