package cz.demo.sttwhisper.service;

import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

@Service
public class WhisperModelManager {

    private static final String WHISPER_BASE_URL =
            "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/";

    private static final long MIN_VALID_MODEL_BYTES = 1_000_000L;

    public static final List<String> KNOWN_MODELS = List.of(
            "tiny",
            "tiny-q5_1",
            "base",
            "base-q5_1",
            "small",
            "small-q5_1",
            "medium",
            "medium-q5_0",
            "large-v2-q8_0",
            "large-v3",
            "large-v3-q5_0",
            "large-v3-turbo",
            "large-v3-turbo-q5_0",
            "large-v3-turbo-q8_0"
    );

    public record ModelInfo(String name, String fileName, boolean downloaded, Path path) {
    }

    public List<ModelInfo> listModels(Path modelsDir) {
        List<ModelInfo> result = new ArrayList<>();
        for (String name : KNOWN_MODELS) {
            String fileName = toModelFileName(name);
            Path path = modelsDir.resolve(fileName);
            boolean downloaded = isValidModelFile(path);
            result.add(new ModelInfo(name, fileName, downloaded, path));
        }
        return result;
    }

    public Path ensureModel(Path modelsDir, String modelNameOrPath, PrintStream progressOut)
            throws IOException, InterruptedException {
        Path directPath = Path.of(modelNameOrPath);
        if (isValidModelFile(directPath)) {
            return directPath;
        }

        String fileName = toModelFileName(modelNameOrPath);
        Path targetFile;
        if (modelNameOrPath.contains("/") || modelNameOrPath.contains("\\")) {
            targetFile = directPath;
            fileName = targetFile.getFileName().toString();
            if (!fileName.startsWith("ggml-")) {
                fileName = "ggml-" + fileName;
            }
            if (!fileName.endsWith(".bin")) {
                fileName = fileName + ".bin";
            }
        } else {
            targetFile = modelsDir.resolve(fileName);
        }

        if (isValidModelFile(targetFile)) {
            return targetFile;
        }

        Path parent = targetFile.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        Path tmpFile = targetFile.resolveSibling(targetFile.getFileName() + ".part");
        String url = WHISPER_BASE_URL + fileName;

        progressOut.println("[STT] Model '" + fileName + "' chybí, stahuji z webu...");
        progressOut.println("[STT] URL: " + url);
        downloadFile(url, tmpFile, progressOut);
        Files.move(tmpFile, targetFile, StandardCopyOption.REPLACE_EXISTING);
        progressOut.println("[STT] Model připraven: " + targetFile.toAbsolutePath());
        return targetFile;
    }

    static String toModelFileName(String modelName) {
        String trimmed = modelName.trim();
        String fileName = trimmed.startsWith("ggml-") ? trimmed : "ggml-" + trimmed;
        if (!fileName.endsWith(".bin")) {
            fileName = fileName + ".bin";
        }
        return fileName;
    }

    private boolean isValidModelFile(Path path) {
        try {
            return Files.isRegularFile(path) && Files.size(path) > MIN_VALID_MODEL_BYTES;
        } catch (IOException e) {
            return false;
        }
    }

    protected void downloadFile(String url, Path destination, PrintStream progressOut)
            throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();

        HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) {
            throw new IOException("Nepodařilo se stáhnout model (HTTP " + response.statusCode() + "): " + url);
        }

        long totalBytes = response.headers().firstValueAsLong("Content-Length").orElse(-1L);
        try (InputStream in = response.body(); OutputStream out = Files.newOutputStream(destination)) {
            byte[] buffer = new byte[64 * 1024];
            long downloaded = 0;
            int lastPercent = -1;
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
                downloaded += read;
                if (totalBytes > 0) {
                    int percent = (int) ((downloaded * 100L) / totalBytes);
                    if (percent != lastPercent && percent % 10 == 0) {
                        progressOut.printf("[STT] Staženo: %d %%%n", percent);
                        lastPercent = percent;
                    }
                }
            }
        }
    }
}
