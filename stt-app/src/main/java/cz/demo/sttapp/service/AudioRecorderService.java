package cz.demo.sttapp.service;

import org.springframework.stereotype.Service;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.TargetDataLine;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

@Service
public class AudioRecorderService {

    public static final float SAMPLE_RATE = 16_000.0f;
    public static final int SAMPLE_SIZE_BITS = 16;
    public static final int CHANNELS = 1;
    // 50 ms at 16 kHz, 16-bit mono = 1600 bytes
    static final int FRAME_BYTES = 1600;
    static final double DEFAULT_SPEECH_RMS_THRESHOLD = 450.0;
    static final int PRE_SPEECH_FRAMES = 6;
    static final int SILENCE_FRAMES_TO_END = 8;
    static final int MIN_SPEECH_FRAMES = 3;
    static final int INTERIM_EMIT_FRAMES = 20;
    static final int MAX_UTTERANCE_FRAMES = 300;

    public record MicrophoneInfo(int index, String name, String description) {
    }

    public record LiveChunk(Path wavFile, boolean isFinal) {
    }

    record UtteranceChunk(byte[] pcmBytes, boolean isFinal) {
    }

    public List<MicrophoneInfo> listMicrophones() {
        AudioFormat format = audioFormat();
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);
        Mixer.Info[] mixers = AudioSystem.getMixerInfo();
        List<MicrophoneInfo> result = new ArrayList<>();
        for (int i = 0; i < mixers.length; i++) {
            Mixer mixer = AudioSystem.getMixer(mixers[i]);
            if (mixer.isLineSupported(info)) {
                result.add(new MicrophoneInfo(i, mixers[i].getName(), mixers[i].getDescription()));
            }
        }
        return result;
    }

    public Path recordToTempWav(int seconds) throws LineUnavailableException, IOException {
        return recordToTempWav(seconds, null);
    }

    public Path recordToTempWav(int seconds, Integer micIndex) throws LineUnavailableException, IOException {
        AudioFormat format = audioFormat();
        TargetDataLine line = openLine(format, micIndex);
        line.start();

        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        long endTimeMillis = System.currentTimeMillis() + (seconds * 1000L);

        try {
            while (System.currentTimeMillis() < endTimeMillis) {
                int read = line.read(chunk, 0, chunk.length);
                if (read > 0) {
                    buffer.write(chunk, 0, read);
                }
            }
        } finally {
            line.stop();
            line.close();
        }

        return writeTempWav(buffer.toByteArray(), format);
    }

    public void recordLive(
            Integer micIndex,
            BooleanSupplier keepRunning,
            Consumer<LiveChunk> onChunkReady
    ) throws LineUnavailableException, IOException {
        AudioFormat format = audioFormat();
        TargetDataLine line = openLine(format, micIndex);
        line.start();

        VadSegmenter segmenter = new VadSegmenter(
                DEFAULT_SPEECH_RMS_THRESHOLD,
                PRE_SPEECH_FRAMES,
                SILENCE_FRAMES_TO_END,
                MIN_SPEECH_FRAMES,
                INTERIM_EMIT_FRAMES,
                MAX_UTTERANCE_FRAMES
        );
        byte[] frame = new byte[FRAME_BYTES];

        try {
            while (keepRunning.getAsBoolean()) {
                int read = readFully(line, frame);
                if (read <= 0) {
                    continue;
                }
                byte[] chunk = (read == frame.length) ? frame.clone() : java.util.Arrays.copyOf(frame, read);
                UtteranceChunk utterance = segmenter.acceptFrame(chunk);
                if (utterance != null) {
                    onChunkReady.accept(new LiveChunk(writeTempWav(utterance.pcmBytes(), format), utterance.isFinal()));
                }
            }
            UtteranceChunk trailing = segmenter.flush();
            if (trailing != null) {
                onChunkReady.accept(new LiveChunk(writeTempWav(trailing.pcmBytes(), format), trailing.isFinal()));
            }
        } finally {
            line.stop();
            line.close();
        }
    }

    private int readFully(TargetDataLine line, byte[] buffer) {
        int offset = 0;
        while (offset < buffer.length) {
            int read = line.read(buffer, offset, buffer.length - offset);
            if (read <= 0) {
                break;
            }
            offset += read;
        }
        return offset;
    }

    private TargetDataLine openLine(AudioFormat format, Integer micIndex) throws LineUnavailableException {
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);
        if (micIndex != null) {
            Mixer.Info[] mixers = AudioSystem.getMixerInfo();
            if (micIndex < 0 || micIndex >= mixers.length) {
                throw new LineUnavailableException("Neplatný index mikrofonu: " + micIndex);
            }
            Mixer mixer = AudioSystem.getMixer(mixers[micIndex]);
            if (!mixer.isLineSupported(info)) {
                throw new LineUnavailableException("Mikrofon na indexu " + micIndex + " nepodporuje 16kHz mono PCM.");
            }
            TargetDataLine line = (TargetDataLine) mixer.getLine(info);
            line.open(format);
            return line;
        }

        if (!AudioSystem.isLineSupported(info)) {
            throw new LineUnavailableException("Mikrofon (16kHz mono PCM) není dostupný.");
        }
        TargetDataLine line = (TargetDataLine) AudioSystem.getLine(info);
        line.open(format);
        return line;
    }

    private static AudioFormat audioFormat() {
        return new AudioFormat(SAMPLE_RATE, SAMPLE_SIZE_BITS, CHANNELS, true, false);
    }

    private static Path writeTempWav(byte[] pcmBytes, AudioFormat format) throws IOException {
        Path tempWav = Files.createTempFile("stt-recording-", ".wav");
        try (AudioInputStream ais = new AudioInputStream(
                new ByteArrayInputStream(pcmBytes),
                format,
                pcmBytes.length / format.getFrameSize())) {
            AudioSystem.write(ais, AudioFileFormat.Type.WAVE, tempWav.toFile());
        }
        return tempWav;
    }

    static double computeRms(byte[] pcm16Le) {
        int samples = pcm16Le.length / 2;
        if (samples == 0) {
            return 0.0;
        }
        double sumSquares = 0.0;
        for (int i = 0; i + 1 < pcm16Le.length; i += 2) {
            short sample = (short) ((pcm16Le[i] & 0xFF) | (pcm16Le[i + 1] << 8));
            sumSquares += (double) sample * sample;
        }
        return Math.sqrt(sumSquares / samples);
    }

    static final class VadSegmenter {
        private final double speechThreshold;
        private final int preSpeechFrames;
        private final int silenceFramesToEnd;
        private final int minSpeechFrames;
        private final int interimEmitFrames;
        private final int maxUtteranceFrames;

        private final Deque<byte[]> preBuffer = new ArrayDeque<>();
        private final ByteArrayOutputStream utteranceBuffer = new ByteArrayOutputStream();
        private boolean inSpeech = false;
        private int speechFrames = 0;
        private int silentFrames = 0;
        private int totalFramesInUtterance = 0;
        private int framesSinceLastInterim = 0;

        VadSegmenter(
                double speechThreshold,
                int preSpeechFrames,
                int silenceFramesToEnd,
                int minSpeechFrames,
                int interimEmitFrames,
                int maxUtteranceFrames
        ) {
            this.speechThreshold = speechThreshold;
            this.preSpeechFrames = preSpeechFrames;
            this.silenceFramesToEnd = silenceFramesToEnd;
            this.minSpeechFrames = minSpeechFrames;
            this.interimEmitFrames = interimEmitFrames;
            this.maxUtteranceFrames = maxUtteranceFrames;
        }

        UtteranceChunk acceptFrame(byte[] frame) {
            boolean isSpeech = computeRms(frame) >= speechThreshold;

            if (!inSpeech) {
                if (isSpeech) {
                    inSpeech = true;
                    speechFrames = 1;
                    silentFrames = 0;
                    totalFramesInUtterance = 0;
                    framesSinceLastInterim = 1;
                    for (byte[] pre : preBuffer) {
                        utteranceBuffer.writeBytes(pre);
                        totalFramesInUtterance++;
                    }
                    preBuffer.clear();
                    utteranceBuffer.writeBytes(frame);
                    totalFramesInUtterance++;
                } else {
                    if (preSpeechFrames > 0) {
                        if (preBuffer.size() >= preSpeechFrames) {
                            preBuffer.removeFirst();
                        }
                        preBuffer.addLast(frame);
                    }
                }
                return null;
            }

            utteranceBuffer.writeBytes(frame);
            totalFramesInUtterance++;
            framesSinceLastInterim++;
            if (isSpeech) {
                speechFrames++;
                silentFrames = 0;
            } else {
                silentFrames++;
            }

            if (silentFrames >= silenceFramesToEnd || totalFramesInUtterance >= maxUtteranceFrames) {
                return finishUtterance();
            }

            if (interimEmitFrames > 0
                    && framesSinceLastInterim >= interimEmitFrames
                    && speechFrames >= minSpeechFrames) {
                framesSinceLastInterim = 0;
                return new UtteranceChunk(utteranceBuffer.toByteArray(), false);
            }
            return null;
        }

        UtteranceChunk flush() {
            if (!inSpeech) {
                return null;
            }
            return finishUtterance();
        }

        private UtteranceChunk finishUtterance() {
            UtteranceChunk result = (speechFrames >= minSpeechFrames)
                    ? new UtteranceChunk(utteranceBuffer.toByteArray(), true)
                    : null;
            utteranceBuffer.reset();
            inSpeech = false;
            speechFrames = 0;
            silentFrames = 0;
            totalFramesInUtterance = 0;
            framesSinceLastInterim = 0;
            return result;
        }
    }
}
