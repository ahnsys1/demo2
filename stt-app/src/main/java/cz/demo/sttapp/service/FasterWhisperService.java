package cz.demo.sttapp.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import cz.demo.sttapp.config.SttProperties;
import cz.demo.sttapp.model.TranscriptionResult;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Service
public class FasterWhisperService {

    public record ModelInfo(String name, boolean downloaded) {
    }

    private final SttProperties properties;
    private final ObjectMapper objectMapper;

    public FasterWhisperService(SttProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public List<ModelInfo> listModels(String modelDirOverride) throws IOException, InterruptedException {
        List<String> cmd = new ArrayList<>();
        cmd.add(properties.getPythonExecutable());
        cmd.add(properties.getScriptPath());
        cmd.add("--list-models");
        String modelDir = modelDirOverride != null ? modelDirOverride : properties.getModelDir();
        if (modelDir != null && !modelDir.isBlank()) {
            cmd.add("--model-dir");
            cmd.add(modelDir);
        }

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        Process process = pb.start();
        byte[] stdoutBytes = process.getInputStream().readAllBytes();
        boolean finished = process.waitFor(properties.getTimeoutSeconds(), TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
            throw new IllegalStateException("Dotaz na seznam modelů vypršel.");
        }
        String stdout = new String(stdoutBytes, StandardCharsets.UTF_8).trim();
        if (process.exitValue() != 0 || stdout.isEmpty()) {
            throw new IllegalStateException("Nepodařilo se načíst seznam modelů (exit=" + process.exitValue() + ").");
        }
        return objectMapper.readValue(stdout, new TypeReference<>() {});
    }

    public TranscriptionResult transcribe(
            Path audioFile,
            String languageOverride,
            String modelOverride,
            String deviceOverride,
            String computeTypeOverride
    ) throws IOException, InterruptedException {
        return transcribe(audioFile, languageOverride, modelOverride, null, deviceOverride, computeTypeOverride);
    }

    public TranscriptionResult transcribe(
            Path audioFile,
            String languageOverride,
            String modelOverride,
            String modelDirOverride,
            String deviceOverride,
            String computeTypeOverride
    ) throws IOException, InterruptedException {
        if (!Files.isRegularFile(audioFile)) {
            throw new IllegalArgumentException("Audio soubor neexistuje: " + audioFile);
        }

        List<String> command = buildCommand(
                audioFile,
                languageOverride,
                modelOverride,
                modelDirOverride,
                deviceOverride,
                computeTypeOverride
        );

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        Process process = pb.start();

        byte[] stdoutBytes = process.getInputStream().readAllBytes();

        boolean finished = process.waitFor(properties.getTimeoutSeconds(), TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
            throw new IllegalStateException("Přepis přes faster-whisper vypršel po " + properties.getTimeoutSeconds() + " s.");
        }

        String stdout = new String(stdoutBytes, StandardCharsets.UTF_8).trim();

        if (stdout.isEmpty()) {
            throw new IllegalStateException(
                    "faster-whisper nevrátil žádný výstup (exit=" + process.exitValue() + ").");
        }

        TranscriptionResult result = parseOutput(stdout);
        if (result.hasError()) {
            throw new IllegalStateException("Chyba faster-whisper: " + result.error());
        }
        if (process.exitValue() != 0) {
            throw new IllegalStateException("faster-whisper skončil s kódem " + process.exitValue() + ".");
        }
        return result;
    }

    public LiveTranscriptionSession startStreamSession(
            String languageOverride,
            String modelOverride,
            String deviceOverride,
            String computeTypeOverride
    ) throws IOException {
        return startStreamSession(languageOverride, modelOverride, null, deviceOverride, computeTypeOverride);
    }

    public LiveTranscriptionSession startStreamSession(
            String languageOverride,
            String modelOverride,
            String modelDirOverride,
            String deviceOverride,
            String computeTypeOverride
    ) throws IOException {
        List<String> command = buildStreamCommand(
                languageOverride, modelOverride, modelDirOverride, deviceOverride, computeTypeOverride);
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        Process process = pb.start();

        BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));

        String readyLine = reader.readLine();
        if (readyLine == null) {
            process.destroyForcibly();
            throw new IllegalStateException("Nepodařilo se spustit streamovací worker faster-whisper.");
        }

        JsonNode readyNode = objectMapper.readTree(readyLine);
        if (readyNode.hasNonNull("error")) {
            process.destroyForcibly();
            throw new IllegalStateException("Chyba faster-whisper: " + readyNode.get("error").asText());
        }

        return new LiveTranscriptionSession(process, reader, writer, objectMapper);
    }

    List<String> buildStreamCommand(
            String languageOverride,
            String modelOverride,
            String modelDirOverride,
            String deviceOverride,
            String computeTypeOverride
    ) {
        String language = languageOverride != null ? languageOverride : properties.getLanguage();
        String model = modelOverride != null ? modelOverride : properties.getModel();
        String modelDir = modelDirOverride != null ? modelDirOverride : properties.getModelDir();
        String device = deviceOverride != null ? deviceOverride : properties.getDevice();
        String computeType = computeTypeOverride != null ? computeTypeOverride : properties.getComputeType();

        List<String> cmd = new ArrayList<>();
        cmd.add(properties.getPythonExecutable());
        cmd.add(properties.getScriptPath());
        cmd.add("--stream");
        cmd.add("--model");
        cmd.add(model);
        if (modelDir != null && !modelDir.isBlank()) {
            cmd.add("--model-dir");
            cmd.add(modelDir);
        }
        cmd.add("--language");
        cmd.add(language);
        cmd.add("--device");
        cmd.add(device);
        cmd.add("--compute-type");
        cmd.add(computeType);
        cmd.add("--beam-size");
        cmd.add(String.valueOf(properties.getBeamSize()));
        if (properties.isVadFilter()) {
            cmd.add("--vad-filter");
        }
        return cmd;
    }

    public static class LiveTranscriptionSession implements AutoCloseable {
        private final Process process;
        private final BufferedReader reader;
        private final BufferedWriter writer;
        private final ObjectMapper objectMapper;

        LiveTranscriptionSession(
                Process process,
                BufferedReader reader,
                BufferedWriter writer,
                ObjectMapper objectMapper
        ) {
            this.process = process;
            this.reader = reader;
            this.writer = writer;
            this.objectMapper = objectMapper;
        }

        public synchronized TranscriptionResult transcribeNext(Path audioFile) throws IOException {
            writer.write(audioFile.toAbsolutePath().toString());
            writer.newLine();
            writer.flush();

            String line = reader.readLine();
            if (line == null) {
                throw new IllegalStateException("Streamovací worker faster-whisper neočekávaně skončil.");
            }
            TranscriptionResult result = objectMapper.readValue(line, TranscriptionResult.class);
            if (result.hasError()) {
                throw new IllegalStateException("Chyba faster-whisper: " + result.error());
            }
            return result;
        }

        @Override
        public void close() {
            try {
                writer.write("QUIT");
                writer.newLine();
                writer.flush();
            } catch (IOException ignored) {
            }
            try {
                if (!process.waitFor(3, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                process.destroyForcibly();
            }
        }
    }

    List<String> buildCommand(
            Path audioFile,
            String languageOverride,
            String modelOverride,
            String deviceOverride,
            String computeTypeOverride
    ) {
        return buildCommand(audioFile, languageOverride, modelOverride, null, deviceOverride, computeTypeOverride);
    }

    List<String> buildCommand(
            Path audioFile,
            String languageOverride,
            String modelOverride,
            String modelDirOverride,
            String deviceOverride,
            String computeTypeOverride
    ) {
        String language = languageOverride != null ? languageOverride : properties.getLanguage();
        String model = modelOverride != null ? modelOverride : properties.getModel();
        String modelDir = modelDirOverride != null ? modelDirOverride : properties.getModelDir();
        String device = deviceOverride != null ? deviceOverride : properties.getDevice();
        String computeType = computeTypeOverride != null ? computeTypeOverride : properties.getComputeType();

        List<String> cmd = new ArrayList<>();
        cmd.add(properties.getPythonExecutable());
        cmd.add(properties.getScriptPath());
        cmd.add("--file");
        cmd.add(audioFile.toAbsolutePath().toString());
        cmd.add("--model");
        cmd.add(model);
        if (modelDir != null && !modelDir.isBlank()) {
            cmd.add("--model-dir");
            cmd.add(modelDir);
        }
        cmd.add("--language");
        cmd.add(language);
        cmd.add("--device");
        cmd.add(device);
        cmd.add("--compute-type");
        cmd.add(computeType);
        cmd.add("--beam-size");
        cmd.add(String.valueOf(properties.getBeamSize()));
        if (properties.isVadFilter()) {
            cmd.add("--vad-filter");
        }
        return cmd;
    }

    TranscriptionResult parseOutput(String jsonLine) throws IOException {
        // Take the last non-empty line in case libraries emit warnings before JSON
        String[] lines = jsonLine.split("\\R");
        String target = lines[lines.length - 1].trim();
        return objectMapper.readValue(target, TranscriptionResult.class);
    }
}
