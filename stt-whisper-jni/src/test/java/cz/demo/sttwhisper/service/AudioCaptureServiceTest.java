package cz.demo.sttwhisper.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AudioCaptureServiceTest {

    @Test
    void convertsPcm16LittleEndianToNormalizedFloat32() {
        byte[] pcm = new byte[]{
                0x00, 0x40, // +16384 -> +0.5f
                0x00, (byte) 0xC0 // -16384 -> -0.5f
        };
        float[] samples = AudioCaptureService.pcm16ToFloat32(pcm);
        assertEquals(2, samples.length);
        assertEquals(0.5f, samples[0], 0.0001f);
        assertEquals(-0.5f, samples[1], 0.0001f);
    }

    @Test
    void segmentsSpeechWithInterimAndFinalChunks() {
        AudioCaptureService.VadSegmenter segmenter =
                new AudioCaptureService.VadSegmenter(450.0, 2, 3, 2, 3, 50);

        byte[] silent = pcmFrame((short) 10);
        byte[] speech = pcmFrame((short) 2000);

        assertNull(segmenter.acceptFrame(silent));
        assertNull(segmenter.acceptFrame(silent));
        assertNull(segmenter.acceptFrame(speech));
        assertNull(segmenter.acceptFrame(speech));

        AudioCaptureService.UtteranceBytes interim = segmenter.acceptFrame(speech);
        assertNotNull(interim);
        assertFalse(interim.isFinal());

        assertNull(segmenter.acceptFrame(silent));
        assertNull(segmenter.acceptFrame(silent));
        AudioCaptureService.UtteranceBytes finalChunk = segmenter.acceptFrame(silent);

        assertNotNull(finalChunk);
        assertTrue(finalChunk.isFinal());
        assertEquals(8 * AudioCaptureService.FRAME_BYTES, finalChunk.pcmBytes().length);
    }

    private static byte[] pcmFrame(short amplitude) {
        byte[] bytes = new byte[AudioCaptureService.FRAME_BYTES];
        for (int i = 0; i < bytes.length; i += 2) {
            bytes[i] = (byte) (amplitude & 0xFF);
            bytes[i + 1] = (byte) ((amplitude >> 8) & 0xFF);
        }
        return bytes;
    }
}
