package cz.demo.sttapp.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AudioRecorderServiceTest {

    @Test
    void segmentsSpeechBetweenSilenceFramesAndEmitsInterim() {
        AudioRecorderService.VadSegmenter segmenter =
                new AudioRecorderService.VadSegmenter(450.0, 2, 3, 2, 3, 50);

        byte[] silent = pcmFrame((short) 10);
        byte[] speech = pcmFrame((short) 2000);

        // Pre-speech silence
        assertNull(segmenter.acceptFrame(silent));
        assertNull(segmenter.acceptFrame(silent));
        assertNull(segmenter.acceptFrame(silent));

        // Speech frames (3rd speech frame hits interimEmitFrames=3)
        assertNull(segmenter.acceptFrame(speech));
        assertNull(segmenter.acceptFrame(speech));
        AudioRecorderService.UtteranceChunk interim = segmenter.acceptFrame(speech);
        assertNotNull(interim);
        assertEquals(false, interim.isFinal());

        // Trailing silence triggers final utterance emit
        assertNull(segmenter.acceptFrame(silent));
        assertNull(segmenter.acceptFrame(silent));
        AudioRecorderService.UtteranceChunk finalChunk = segmenter.acceptFrame(silent);

        assertNotNull(finalChunk);
        assertTrue(finalChunk.isFinal());
        // 2 pre-speech + 3 speech + 3 silence = 8 frames
        assertEquals(8 * AudioRecorderService.FRAME_BYTES, finalChunk.pcmBytes().length);
    }

    @Test
    void ignoresShortNoiseSpikeBelowMinSpeechFrames() {
        AudioRecorderService.VadSegmenter segmenter =
                new AudioRecorderService.VadSegmenter(450.0, 1, 2, 3, 0, 50);

        byte[] silent = pcmFrame((short) 5);
        byte[] spike = pcmFrame((short) 2500);

        assertNull(segmenter.acceptFrame(spike));
        assertNull(segmenter.acceptFrame(silent));
        assertNull(segmenter.acceptFrame(silent));
    }

    @Test
    void computesRmsAccurately() {
        byte[] frame = pcmFrame((short) 1000);
        double rms = AudioRecorderService.computeRms(frame);
        assertTrue(Math.abs(rms - 1000.0) < 0.01);
    }

    private static byte[] pcmFrame(short amplitude) {
        byte[] bytes = new byte[AudioRecorderService.FRAME_BYTES];
        for (int i = 0; i < bytes.length; i += 2) {
            bytes[i] = (byte) (amplitude & 0xFF);
            bytes[i + 1] = (byte) ((amplitude >> 8) & 0xFF);
        }
        return bytes;
    }
}
