"""Configuration defaults and supported Czech NeMo ASR models."""

from dataclasses import dataclass

DEFAULT_MODEL = "nvidia/parakeet-tdt-0.6b-v3"
DEFAULT_LANGUAGE = "cs"
SAMPLE_RATE = 16_000
CHANNELS = 1

SUPPORTED_MODELS: dict[str, str] = {
    "nvidia/parakeet-tdt-0.6b-v3": (
        "Výchozí – 600M FastConformer-TDT, 25 evropských jazyků včetně češtiny, "
        "automatická interpunkce a velká písmena"
    ),
    "nvidia/canary-1b-v2": (
        "1B Encoder-Decoder model pro 25 evropských jazyků včetně češtiny "
        "(vyšší nároky na paměť, podpora i překladu)"
    ),
}

MODEL_ALIASES: dict[str, str] = {
    "parakeet": "nvidia/parakeet-tdt-0.6b-v3",
    "parakeet-v3": "nvidia/parakeet-tdt-0.6b-v3",
    "canary": "nvidia/canary-1b-v2",
}


def resolve_model_name(model_name: str | None) -> str:
    if not model_name:
        return DEFAULT_MODEL
    cleaned = model_name.strip()
    return MODEL_ALIASES.get(cleaned.lower(), cleaned)


@dataclass(frozen=True)
class VadConfig:
    sample_rate: int = SAMPLE_RATE
    frame_duration_ms: int = 50
    speech_rms_threshold: float = 0.015
    pre_speech_frames: int = 6
    silence_frames_to_end: int = 10
    min_speech_frames: int = 3
    interim_emit_frames: int = 20
    max_utterance_frames: int = 300

    @property
    def frame_samples(self) -> int:
        return int(self.sample_rate * self.frame_duration_ms / 1000)
