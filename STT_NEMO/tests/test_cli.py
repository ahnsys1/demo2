import io
import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from stt_nemo import audio as audio_mod
from stt_nemo.cli import run_cli
from stt_nemo.transcriber import TranscriptSegment, TranscriptionResult


class FakeTranscriber:
    def __init__(self, model_name: str, device: str, language: str) -> None:
        self.model_name = model_name
        self.device = device
        self.language = language
        self.loaded = False

    def load(self) -> None:
        self.loaded = True

    def transcribe_file(self, audio_path: Path, timestamps: bool = False) -> TranscriptionResult:  # noqa: ARG002
        return TranscriptionResult(
            text="Český přepis funguje.",
            language=self.language,
            model=self.model_name,
            segments=[TranscriptSegment(start=0.0, end=1.25, text="Český přepis funguje.")],
        )


class CliTests(unittest.TestCase):
    def test_list_models(self) -> None:
        out = io.StringIO()
        err = io.StringIO()
        code = run_cli(["--list-models"], out=out, err=err)
        self.assertEqual(code, 0)
        self.assertIn("nvidia/parakeet-tdt-0.6b-v3", out.getvalue())

    def test_transcribe_file_json_and_save_output(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            audio_file = Path(tmp) / "input.wav"
            audio_file.write_bytes(b"RIFF")
            out_file = Path(tmp) / "out.json"
            out = io.StringIO()
            err = io.StringIO()

            code = run_cli(
                ["--file", str(audio_file), "--json", "--output", str(out_file)],
                out=out,
                err=err,
                transcriber_factory=FakeTranscriber,  # type: ignore[arg-type]
            )
            self.assertEqual(code, 0)
            payload = json.loads(out.getvalue())
            self.assertEqual(payload["text"], "Český přepis funguje.")
            self.assertEqual(payload["language"], "cs")
            self.assertTrue(out_file.is_file())

    def test_live_mode_prints_to_stdout(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            wav = Path(tmp) / "utt.wav"
            wav.write_bytes(b"RIFF")
            out = io.StringIO()
            err = io.StringIO()

            def fake_record_live(keep_running, on_chunk_ready, mic_index=None):  # noqa: ARG001
                on_chunk_ready(audio_mod.LiveAudioChunk(wav_path=wav, is_final=True))

            with patch.object(audio_mod, "record_live", side_effect=fake_record_live):
                code = run_cli(
                    ["--live", "--model", "parakeet"],
                    out=out,
                    err=err,
                    transcriber_factory=FakeTranscriber,  # type: ignore[arg-type]
                )

            self.assertEqual(code, 0)
            self.assertIn("Český přepis funguje.", out.getvalue())


if __name__ == "__main__":
    unittest.main()
