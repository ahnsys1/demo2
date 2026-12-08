package cz.demo.sttapp.cli;

import com.fasterxml.jackson.databind.ObjectMapper;
import cz.demo.sttapp.model.TranscriptSegment;
import cz.demo.sttapp.model.TranscriptionResult;
import cz.demo.sttapp.service.AudioRecorderService;
import cz.demo.sttapp.service.FasterWhisperService;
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
    void printsHelpAndReturnsZero() {
        SttCliRunner runner = new SttCliRunner(
                mock(FasterWhisperService.class),
                mock(AudioRecorderService.class),
                new ObjectMapper()
        );
        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();

        int code = runner.execute(
                new String[]{"--help"},
                new PrintStream(outBuf, true, StandardCharsets.UTF_8),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );

        assertEquals(0, code);
        assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("faster-whisper"));
    }

    @Test
    void transcribesFileWithTimestampsAndWritesOutputFile() throws Exception {
        FasterWhisperService whisperService = mock(FasterWhisperService.class);
        when(whisperService.transcribe(any(), isNull(), isNull(), isNull(), isNull(), isNull()))
                .thenReturn(new TranscriptionResult(
                        "Dobrý den",
                        "cs",
                        0.98,
                        1.2,
                        List.of(new TranscriptSegment(0.0, 1.2, "Dobrý den")),
                        null
                ));

        SttCliRunner runner = new SttCliRunner(
                whisperService,
                mock(AudioRecorderService.class),
                new ObjectMapper()
        );

        Path outputFile = tempDir.resolve("transcript.txt");
        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();

        int code = runner.execute(
                new String[]{"--file", "sample.wav", "--timestamps", "--output", outputFile.toString()},
                new PrintStream(outBuf, true, StandardCharsets.UTF_8),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );

        assertEquals(0, code);
        String stdout = outBuf.toString(StandardCharsets.UTF_8);
        assertTrue(stdout.contains("[  0.00s ->   1.20s] Dobrý den"));
        assertTrue(Files.readString(outputFile, StandardCharsets.UTF_8).contains("Dobrý den"));
    }

    @Test
    void returnsExitCodeTwoOnInvalidArguments() {
        SttCliRunner runner = new SttCliRunner(
                mock(FasterWhisperService.class),
                mock(AudioRecorderService.class),
                new ObjectMapper()
        );
        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();

        int code = runner.execute(
                new String[]{},
                new PrintStream(outBuf, true, StandardCharsets.UTF_8),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );

        assertEquals(2, code);
    }

    @Test
    void listsMicrophones() {
        AudioRecorderService recorder = mock(AudioRecorderService.class);
        when(recorder.listMicrophones()).thenReturn(List.of(
                new AudioRecorderService.MicrophoneInfo(0, "Built-in Mic", "ALSA")
        ));

        SttCliRunner runner = new SttCliRunner(
                mock(FasterWhisperService.class),
                recorder,
                new ObjectMapper()
        );
        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();

        int code = runner.execute(
                new String[]{"--list-mics"},
                new PrintStream(outBuf, true, StandardCharsets.UTF_8),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );

        assertEquals(0, code);
        assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("[0] Built-in Mic"));
    }

    @Test
    void runsLiveModeAndAppendsTranscriptions() throws Exception {
        FasterWhisperService whisperService = mock(FasterWhisperService.class);
        FasterWhisperService.LiveTranscriptionSession session = mock(FasterWhisperService.LiveTranscriptionSession.class);
        when(whisperService.startStreamSession(isNull(), isNull(), isNull(), isNull(), isNull())).thenReturn(session);
        when(session.transcribeNext(any())).thenReturn(new TranscriptionResult(
                "Živý přepis funguje",
                "cs",
                0.97,
                0.9,
                List.of(new TranscriptSegment(0.0, 0.9, "Živý přepis funguje")),
                null
        ));

        AudioRecorderService recorder = mock(AudioRecorderService.class);
        Path interimWav = Files.createTempFile(tempDir, "interim-", ".wav");
        Path finalWav = Files.createTempFile(tempDir, "utt-", ".wav");
        doAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            java.util.function.Consumer<AudioRecorderService.LiveChunk> callback = invocation.getArgument(2);
            callback.accept(new AudioRecorderService.LiveChunk(interimWav, false));
            Thread.sleep(50);
            callback.accept(new AudioRecorderService.LiveChunk(finalWav, true));
            return null;
        }).when(recorder).recordLive(isNull(), any(), any());

        SttCliRunner runner = new SttCliRunner(whisperService, recorder, new ObjectMapper());
        Path outputFile = tempDir.resolve("live.txt");
        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();

        int code = runner.execute(
                new String[]{"--live", "--output", outputFile.toString()},
                new PrintStream(outBuf, true, StandardCharsets.UTF_8),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );

        assertEquals(0, code);
        assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("Živý přepis funguje"));
        assertTrue(Files.readString(outputFile, StandardCharsets.UTF_8).contains("Živý přepis funguje"));
    }

    @Test
    void listsModelsWithDownloadStatus() throws Exception {
        FasterWhisperService whisperService = mock(FasterWhisperService.class);
        when(whisperService.listModels(isNull())).thenReturn(List.of(
                new FasterWhisperService.ModelInfo("small", true),
                new FasterWhisperService.ModelInfo("large-v3-turbo", false)
        ));

        SttCliRunner runner = new SttCliRunner(
                whisperService,
                mock(AudioRecorderService.class),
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
        assertTrue(out.contains("large-v3-turbo") && out.contains("[ke stažení]"));
    }
}
