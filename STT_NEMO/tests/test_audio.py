import struct
import unittest

from stt_nemo.audio import VadSegmenter, compute_rms_pcm16
from stt_nemo.config import VadConfig


def make_pcm_frame(amplitude: int, samples: int = 800) -> bytes:
    return struct.pack(f"<{samples}h", *([amplitude] * samples))


class AudioTests(unittest.TestCase):
    def test_compute_rms_pcm16(self) -> None:
        frame = make_pcm_frame(16384)
        rms = compute_rms_pcm16(frame)
        self.assertAlmostEqual(rms, 0.5, places=4)
        self.assertEqual(compute_rms_pcm16(b""), 0.0)

    def test_vad_segmenter_emits_interim_and_final(self) -> None:
        cfg = VadConfig(
            speech_rms_threshold=0.02,
            pre_speech_frames=2,
            silence_frames_to_end=3,
            min_speech_frames=2,
            interim_emit_frames=3,
            max_utterance_frames=50,
        )
        seg = VadSegmenter(cfg)
        silent = make_pcm_frame(50)
        speech = make_pcm_frame(4000)

        self.assertIsNone(seg.accept_frame(silent))
        self.assertIsNone(seg.accept_frame(silent))
        self.assertIsNone(seg.accept_frame(speech))
        self.assertIsNone(seg.accept_frame(speech))

        interim = seg.accept_frame(speech)
        self.assertIsNotNone(interim)
        self.assertFalse(interim.is_final)

        self.assertIsNone(seg.accept_frame(silent))
        self.assertIsNone(seg.accept_frame(silent))
        final_chunk = seg.accept_frame(silent)
        self.assertIsNotNone(final_chunk)
        self.assertTrue(final_chunk.is_final)
        # 2 pre-speech + 3 speech + 3 silence = 8 frames * 800 samples * 2 bytes
        self.assertEqual(len(final_chunk.pcm_bytes), 8 * 800 * 2)

    def test_vad_segmenter_ignores_short_spike(self) -> None:
        cfg = VadConfig(
            speech_rms_threshold=0.02,
            pre_speech_frames=1,
            silence_frames_to_end=2,
            min_speech_frames=3,
            interim_emit_frames=0,
            max_utterance_frames=50,
        )
        seg = VadSegmenter(cfg)
        silent = make_pcm_frame(20)
        spike = make_pcm_frame(5000)

        self.assertIsNone(seg.accept_frame(spike))
        self.assertIsNone(seg.accept_frame(silent))
        self.assertIsNone(seg.accept_frame(silent))


if __name__ == "__main__":
    unittest.main()
