"""NVIDIA NeMo ASR transcriber with Czech model defaults and audio normalization."""

from __future__ import annotations

import shutil
import subprocess
import tempfile
import wave
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

from .config import DEFAULT_LANGUAGE, SAMPLE_RATE, resolve_model_name


@dataclass(frozen=True)
class TranscriptSegment:
    start: float
    end: float
    text: str


@dataclass(frozen=True)
class TranscriptionResult:
    text: str
    language: str
    model: str
    segments: list[TranscriptSegment] = field(default_factory=list)


def _is_standard_16k_mono_wav(audio_path: Path) -> bool:
    if audio_path.suffix.lower() != ".wav":
        return False
    try:
        with wave.open(str(audio_path), "rb") as wf:
            return (
                wf.getnchannels() == 1
                and wf.getsampwidth() == 2
                and wf.getframerate() == SAMPLE_RATE
            )
    except wave.Error:
        return False


def prepare_wav_16k_mono(audio_path: Path) -> tuple[Path, bool]:
    """Ensure audio is 16 kHz mono 16-bit WAV. Returns (path, should_delete)."""
    if not audio_path.is_file():
        raise FileNotFoundError(f"Audio soubor neexistuje: {audio_path}")

    if _is_standard_16k_mono_wav(audio_path):
        return audio_path, False

    ffmpeg_bin = shutil.which("ffmpeg")
    if not ffmpeg_bin:
        raise RuntimeError(
            "Pro převod ne-16kHz/ne-WAV audio souboru je vyžadován 'ffmpeg' v PATH."
        )

    fd, tmp_name = tempfile.mkstemp(prefix="stt-nemo-conv-", suffix=".wav")
    import os

    os.close(fd)
    target = Path(tmp_name)

    cmd = [
        ffmpeg_bin,
        "-y",
        "-i",
        str(audio_path),
        "-ac",
        "1",
        "-ar",
        str(SAMPLE_RATE),
        "-sample_fmt",
        "s16",
        "-loglevel",
        "error",
        str(target),
    ]
    proc = subprocess.run(cmd, capture_output=True, text=True, check=False)
    if proc.returncode != 0:
        target.unlink(missing_ok=True)
        raise RuntimeError(f"ffmpeg selhal při převodu audia: {proc.stderr.strip()}")
    return target, True


def extract_transcription_result(
    raw_output: Any,
    model_name: str,
    language: str = DEFAULT_LANGUAGE,
) -> TranscriptionResult:
    """Normalize NeMo transcribe() output across CTC/Transducer/Canary versions."""
    if not raw_output:
        return TranscriptionResult(text="", language=language, model=model_name)

    first = raw_output[0] if isinstance(raw_output, (list, tuple)) else raw_output

    if isinstance(first, str):
        return TranscriptionResult(text=first.strip(), language=language, model=model_name)

    text = str(getattr(first, "text", "") or "").strip()
    segments: list[TranscriptSegment] = []

    raw_ts = getattr(first, "timestamp", None)
    if isinstance(raw_ts, dict):
        segment_items = raw_ts.get("segment") or []
        for seg in segment_items:
            if not isinstance(seg, dict):
                continue
            seg_text = str(seg.get("segment", seg.get("text", ""))).strip()
            if not seg_text:
                continue
            start = float(seg.get("start", 0.0))
            end = float(seg.get("end", start))
            segments.append(TranscriptSegment(start=round(start, 2), end=round(end, 2), text=seg_text))

    return TranscriptionResult(text=text, language=language, model=model_name, segments=segments)


class NemoTranscriber:
    """Wraps NVIDIA NeMo ASRModel for Czech speech-to-text."""

    def __init__(
        self,
        model_name: str | None = None,
        device: str = "auto",
        language: str = DEFAULT_LANGUAGE,
    ) -> None:
        self.model_name = resolve_model_name(model_name)
        self.device = device
        self.language = language
        self._model: Any = None

    def load(self) -> None:
        if self._model is not None:
            return

        import torch
        from nemo.collections.asr.models import ASRModel

        map_location = self._resolve_device(torch)
        local_path = Path(self.model_name)
        if local_path.is_file():
            self._model = ASRModel.restore_from(
                restore_path=str(local_path),
                map_location=map_location,
            )
        else:
            self._model = ASRModel.from_pretrained(
                model_name=self.model_name,
                map_location=map_location,
            )

        self._model.eval()

    def _resolve_device(self, torch_mod: Any) -> str:
        if self.device == "auto":
            return "cuda" if torch_mod.cuda.is_available() else "cpu"
        return self.device

    def transcribe_file(self, audio_path: Path, timestamps: bool = False) -> TranscriptionResult:
        self.load()
        wav_path, should_delete = prepare_wav_16k_mono(audio_path)
        try:
            kwargs: dict[str, Any] = {"verbose": False}
            if timestamps:
                kwargs["timestamps"] = True

            if "canary" in self.model_name.lower():
                kwargs["source_lang"] = self.language
                kwargs["target_lang"] = self.language

            try:
                output = self._model.transcribe([str(wav_path)], **kwargs)
            except TypeError:
                # Fallback if older/specific model signature rejects extra kwargs
                output = self._model.transcribe([str(wav_path)])

            return extract_transcription_result(output, model_name=self.model_name, language=self.language)
        finally:
            if should_delete:
                wav_path.unlink(missing_ok=True)
