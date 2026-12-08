import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace

from stt_nemo.audio import write_pcm16_wav
from stt_nemo.config import DEFAULT_MODEL, resolve_model_name
from stt_nemo.transcriber import extract_transcription_result, prepare_wav_16k_mono


class TranscriberTests(unittest.TestCase):
    def test_resolve_model_aliases(self) -> None:
        self.assertEqual(resolve_model_name(None), DEFAULT_MODEL)
        self.assertEqual(resolve_model_name("parakeet"), "nvidia/parakeet-tdt-0.6b-v3")
        self.assertEqual(resolve_model_name("canary"), "nvidia/canary-1b-v2")
        self.assertEqual(resolve_model_name("/tmp/custom.nemo"), "/tmp/custom.nemo")

    def test_extract_transcription_result_from_hypothesis_with_timestamps(self) -> None:
        hyp = SimpleNamespace(
            text="Dobrý den, jak se máte?",
            timestamp={
                "segment": [
                    {"start": 0.12, "end": 1.45, "segment": "Dobrý den,"},
                    {"start": 1.5, "end": 2.3, "segment": "jak se máte?"},
                ]
            },
        )
        res = extract_transcription_result([hyp], model_name=DEFAULT_MODEL, language="cs")
        self.assertEqual(res.text, "Dobrý den, jak se máte?")
        self.assertEqual(res.language, "cs")
        self.assertEqual(len(res.segments), 2)
        self.assertEqual(res.segments[0].start, 0.12)
        self.assertEqual(res.segments[1].text, "jak se máte?")

    def test_prepare_wav_16k_mono_reuses_standard_wav(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            wav_path = Path(tmp) / "ok.wav"
            write_pcm16_wav(b"\x00\x00" * 1600, wav_path, sample_rate=16000)
            resolved, should_delete = prepare_wav_16k_mono(wav_path)
            self.assertEqual(resolved, wav_path)
            self.assertFalse(should_delete)


if __name__ == "__main__":
    unittest.main()
