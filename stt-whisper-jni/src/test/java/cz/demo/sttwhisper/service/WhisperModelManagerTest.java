package cz.demo.sttwhisper.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WhisperModelManagerTest {

    @TempDir
    Path tempDir;

    @Test
    void normalizesModelFileName() {
        assertEquals("ggml-small.bin", WhisperModelManager.toModelFileName("small"));
        assertEquals("ggml-large-v3-turbo-q5_0.bin", WhisperModelManager.toModelFileName("large-v3-turbo-q5_0"));
        assertEquals("ggml-tiny.bin", WhisperModelManager.toModelFileName("ggml-tiny.bin"));
    }

    @Test
    void downloadsMissingModelWhenAbsentAndReusesExisting() throws Exception {
        AtomicReference<String> downloadedUrl = new AtomicReference<>();
        WhisperModelManager manager = new WhisperModelManager() {
            @Override
            protected void downloadFile(String url, Path destination, PrintStream progressOut) throws IOException {
                downloadedUrl.set(url);
                Files.write(destination, new byte[1_200_000]);
            }
        };

        ByteArrayOutputStream log = new ByteArrayOutputStream();
        Path resolved = manager.ensureModel(tempDir, "tiny", new PrintStream(log, true, StandardCharsets.UTF_8));

        assertEquals(tempDir.resolve("ggml-tiny.bin"), resolved);
        assertTrue(Files.isRegularFile(resolved));
        assertEquals("https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-tiny.bin", downloadedUrl.get());

        // Second call should reuse existing file without downloading again
        downloadedUrl.set(null);
        Path second = manager.ensureModel(tempDir, "tiny", new PrintStream(log, true, StandardCharsets.UTF_8));
        assertEquals(resolved, second);
        assertEquals(null, downloadedUrl.get());
    }

    @Test
    void listsDownloadedAndMissingModels() throws Exception {
        Files.write(tempDir.resolve("ggml-small.bin"), new byte[1_200_000]);
        WhisperModelManager manager = new WhisperModelManager();

        List<WhisperModelManager.ModelInfo> models = manager.listModels(tempDir);
        assertTrue(models.stream().anyMatch(m -> m.name().equals("small") && m.downloaded()));
        assertTrue(models.stream().anyMatch(m -> m.name().equals("tiny") && !m.downloaded()));
        assertFalse(models.isEmpty());
    }
}
