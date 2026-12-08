"""Microphone capture and RMS-based Voice Activity Detection (VAD)."""

from __future__ import annotations

import math
import queue
import struct
import tempfile
import wave
from collections import deque
from dataclasses import dataclass
from pathlib import Path
from typing import Callable

from .config import CHANNELS, SAMPLE_RATE, VadConfig


@dataclass(frozen=True)
class MicrophoneInfo:
    index: int
    name: str
    max_input_channels: int
    default_samplerate: float


@dataclass(frozen=True)
class LiveAudioChunk:
    wav_path: Path
    is_final: bool


@dataclass(frozen=True)
class UtteranceBytes:
    pcm_bytes: bytes
    is_final: bool


def compute_rms_pcm16(pcm16_le: bytes) -> float:
    """Return normalized RMS amplitude in [0.0, 1.0] for 16-bit signed LE PCM."""
    sample_count = len(pcm16_le) // 2
    if sample_count == 0:
        return 0.0
    samples = struct.unpack(f"<{sample_count}h", pcm16_le[: sample_count * 2])
    sum_sq = sum(s * s for s in samples)
    return math.sqrt(sum_sq / sample_count) / 32768.0


def write_pcm16_wav(pcm_bytes: bytes, path: Path, sample_rate: int = SAMPLE_RATE) -> Path:
    with wave.open(str(path), "wb") as wf:
        wf.setnchannels(CHANNELS)
        wf.setsampwidth(2)
        wf.setframerate(sample_rate)
        wf.writeframes(pcm_bytes)
    return path


def create_temp_wav(pcm_bytes: bytes, sample_rate: int = SAMPLE_RATE) -> Path:
    fd, tmp_name = tempfile.mkstemp(prefix="stt-nemo-", suffix=".wav")
    Path(tmp_name).unlink(missing_ok=True)
    # Re-create cleanly with wave.open using closed fd
    import os

    os.close(fd)
    return write_pcm16_wav(pcm_bytes, Path(tmp_name), sample_rate=sample_rate)


class VadSegmenter:
    """Segments continuous 16-bit PCM frames into interim and final speech chunks."""

    def __init__(self, config: VadConfig | None = None) -> None:
        self.config = config or VadConfig()
        self._pre_buffer: deque[bytes] = deque(maxlen=self.config.pre_speech_frames)
        self._utterance_buffer = bytearray()
        self._in_speech = False
        self._speech_frames = 0
        self._silent_frames = 0
        self._total_frames = 0
        self._frames_since_interim = 0

    def accept_frame(self, frame: bytes) -> UtteranceBytes | None:
        is_speech = compute_rms_pcm16(frame) >= self.config.speech_rms_threshold

        if not self._in_speech:
            if is_speech:
                self._in_speech = True
                self._speech_frames = 1
                self._silent_frames = 0
                self._total_frames = 0
                self._frames_since_interim = 1
                for pre in self._pre_buffer:
                    self._utterance_buffer.extend(pre)
                    self._total_frames += 1
                self._pre_buffer.clear()
                self._utterance_buffer.extend(frame)
                self._total_frames += 1
            else:
                if self.config.pre_speech_frames > 0:
                    self._pre_buffer.append(frame)
            return None

        self._utterance_buffer.extend(frame)
        self._total_frames += 1
        self._frames_since_interim += 1

        if is_speech:
            self._speech_frames += 1
            self._silent_frames = 0
        else:
            self._silent_frames += 1

        if (
            self._silent_frames >= self.config.silence_frames_to_end
            or self._total_frames >= self.config.max_utterance_frames
        ):
            return self._finish_utterance()

        if (
            self.config.interim_emit_frames > 0
            and self._frames_since_interim >= self.config.interim_emit_frames
            and self._speech_frames >= self.config.min_speech_frames
        ):
            self._frames_since_interim = 0
            return UtteranceBytes(pcm_bytes=bytes(self._utterance_buffer), is_final=False)

        return None

    def flush(self) -> UtteranceBytes | None:
        if not self._in_speech:
            return None
        return self._finish_utterance()

    def _finish_utterance(self) -> UtteranceBytes | None:
        result = (
            UtteranceBytes(pcm_bytes=bytes(self._utterance_buffer), is_final=True)
            if self._speech_frames >= self.config.min_speech_frames
            else None
        )
        self._utterance_buffer.clear()
        self._in_speech = False
        self._speech_frames = 0
        self._silent_frames = 0
        self._total_frames = 0
        self._frames_since_interim = 0
        return result


def list_microphones() -> list[MicrophoneInfo]:
    import sounddevice as sd

    devices = sd.query_devices()
    mics: list[MicrophoneInfo] = []
    for idx, dev in enumerate(devices):
        if int(dev.get("max_input_channels", 0)) > 0:
            mics.append(
                MicrophoneInfo(
                    index=idx,
                    name=str(dev.get("name", f"Device {idx}")),
                    max_input_channels=int(dev["max_input_channels"]),
                    default_samplerate=float(dev.get("default_samplerate", SAMPLE_RATE)),
                )
            )
    return mics


def record_fixed_duration(seconds: int, mic_index: int | None = None) -> Path:
    import sounddevice as sd

    if seconds <= 0:
        raise ValueError("Délka nahrávání musí být kladné číslo.")

    total_frames = int(seconds * SAMPLE_RATE)
    recording = sd.rec(
        total_frames,
        samplerate=SAMPLE_RATE,
        channels=CHANNELS,
        dtype="int16",
        device=mic_index,
    )
    sd.wait()
    return create_temp_wav(recording.tobytes(), sample_rate=SAMPLE_RATE)


def record_live(
    keep_running: Callable[[], bool],
    on_chunk_ready: Callable[[LiveAudioChunk], None],
    mic_index: int | None = None,
    vad_config: VadConfig | None = None,
) -> None:
    import sounddevice as sd

    cfg = vad_config or VadConfig()
    segmenter = VadSegmenter(cfg)
    audio_queue: queue.Queue[bytes] = queue.Queue()

    def callback(indata, frames, time_info, status) -> None:  # noqa: ARG001
        audio_queue.put(bytes(indata))

    with sd.RawInputStream(
        samplerate=cfg.sample_rate,
        blocksize=cfg.frame_samples,
        device=mic_index,
        dtype="int16",
        channels=CHANNELS,
        callback=callback,
    ):
        while keep_running():
            try:
                frame = audio_queue.get(timeout=0.1)
            except queue.Empty:
                continue
            chunk = segmenter.accept_frame(frame)
            if chunk is not None:
                wav_path = create_temp_wav(chunk.pcm_bytes, sample_rate=cfg.sample_rate)
                on_chunk_ready(LiveAudioChunk(wav_path=wav_path, is_final=chunk.is_final))

    trailing = segmenter.flush()
    if trailing is not None:
        wav_path = create_temp_wav(trailing.pcm_bytes, sample_rate=cfg.sample_rate)
        on_chunk_ready(LiveAudioChunk(wav_path=wav_path, is_final=trailing.is_final))
