#!/usr/bin/env python3
"""Minimal CLI worker wrapping faster-whisper and emitting JSON to stdout."""

import argparse
import json
import sys
import wave
from pathlib import Path

import av
import numpy as np
from faster_whisper import WhisperModel, available_models, download_model

# PyAV 19+ removed `metadata_errors` from `av.open`, which faster-whisper 1.2.x passes.
_orig_av_open = av.open


def _compat_av_open(*args, **kwargs):
    try:
        return _orig_av_open(*args, **kwargs)
    except TypeError as exc:
        if "metadata_errors" in str(exc) and "metadata_errors" in kwargs:
            kwargs = dict(kwargs)
            kwargs.pop("metadata_errors", None)
            return _orig_av_open(*args, **kwargs)
        raise


av.open = _compat_av_open


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Transcribe audio using faster-whisper")
    parser.add_argument("--file", help="Path to audio file (required unless --stream or --list-models is used)")
    parser.add_argument("--stream", action="store_true", help="Keep model loaded and read audio paths from stdin")
    parser.add_argument("--list-models", action="store_true", help="List available models and whether they are cached locally")
    parser.add_argument("--model", default="small", help="Whisper model name or local path")
    parser.add_argument("--model-dir", default=None, help="Optional directory/cache for downloaded models")
    parser.add_argument("--language", default="cs", help="Language code or 'auto'")
    parser.add_argument("--device", default="cpu", help="Device: cpu, cuda, auto")
    parser.add_argument("--compute-type", default="int8", help="CTranslate2 compute type")
    parser.add_argument("--beam-size", type=int, default=5, help="Beam search width")
    parser.add_argument("--vad-filter", action="store_true", help="Enable Silero VAD filter")
    return parser.parse_args()


def ensure_model(model_name_or_path: str, model_dir: str | None) -> str:
    candidate = Path(model_name_or_path)
    if candidate.is_dir():
        return str(candidate)

    # If a non-existent local path was given (e.g. models/small), download that model into it
    if ("/" in model_name_or_path or "\\" in model_name_or_path) and not candidate.exists():
        candidate.mkdir(parents=True, exist_ok=True)
        print(
            f"[STT] Model '{candidate.name}' chybí v '{candidate}', stahuji z webu...",
            file=sys.stderr,
            flush=True,
        )
        return download_model(candidate.name, output_dir=str(candidate))

    try:
        return download_model(model_name_or_path, local_files_only=True, cache_dir=model_dir)
    except Exception:  # noqa: BLE001
        print(
            f"[STT] Model '{model_name_or_path}' není v lokální cache, stahuji z webu...",
            file=sys.stderr,
            flush=True,
        )
        path = download_model(model_name_or_path, local_files_only=False, cache_dir=model_dir)
        print(f"[STT] Model '{model_name_or_path}' úspěšně stažen.", file=sys.stderr, flush=True)
        return path


def load_audio_input(audio_path: Path):
    """Fast path for 16kHz 16-bit mono WAV files; falls back to file path for other formats."""
    if audio_path.suffix.lower() == ".wav":
        try:
            with wave.open(str(audio_path), "rb") as wf:
                if wf.getnchannels() == 1 and wf.getsampwidth() == 2 and wf.getframerate() == 16000:
                    pcm = wf.readframes(wf.getnframes())
                    return np.frombuffer(pcm, dtype=np.int16).astype(np.float32) / 32768.0
        except Exception:  # noqa: BLE001
            pass
    return str(audio_path)


def transcribe_file(model: WhisperModel, audio_path: Path, language: str | None, beam_size: int, vad_filter: bool) -> dict:
    if not audio_path.is_file():
        return {"error": f"Audio file not found: {audio_path}"}

    segments_iter, info = model.transcribe(
        load_audio_input(audio_path),
        language=language,
        beam_size=beam_size,
        vad_filter=vad_filter,
    )

    segments = []
    full_text_parts = []
    for seg in segments_iter:
        text = seg.text.strip()
        segments.append({
            "start": round(seg.start, 2),
            "end": round(seg.end, 2),
            "text": text,
        })
        if text:
            full_text_parts.append(text)

    return {
        "text": " ".join(full_text_parts),
        "language": info.language,
        "languageProbability": round(info.language_probability, 4),
        "duration": round(info.duration, 2),
        "segments": segments,
    }


def list_models_status(model_dir: str | None) -> list[dict]:
    items = []
    for name in available_models():
        downloaded = False
        try:
            download_model(name, local_files_only=True, cache_dir=model_dir)
            downloaded = True
        except Exception:  # noqa: BLE001
            downloaded = False
        items.append({"name": name, "downloaded": downloaded})
    return items


def main() -> int:
    args = parse_args()
    if args.list_models:
        print(json.dumps(list_models_status(args.model_dir), ensure_ascii=False), flush=True)
        return 0

    if not args.stream and not args.file:
        print(json.dumps({"error": "Either --file or --stream must be specified"}, ensure_ascii=False), flush=True)
        return 2

    language = None if args.language.lower() == "auto" else args.language

    try:
        resolved_model = ensure_model(args.model, args.model_dir)
        model = WhisperModel(
            resolved_model,
            device=args.device,
            compute_type=args.compute_type,
        )

        if args.stream:
            print(json.dumps({"status": "ready"}, ensure_ascii=False), flush=True)
            for raw_line in sys.stdin:
                line = raw_line.strip()
                if not line:
                    continue
                if line.upper() == "QUIT":
                    break
                try:
                    result = transcribe_file(model, Path(line), language, args.beam_size, args.vad_filter)
                except Exception as exc:  # noqa: BLE001
                    result = {"error": str(exc)}
                print(json.dumps(result, ensure_ascii=False), flush=True)
            return 0

        audio_path = Path(args.file)
        result = transcribe_file(model, audio_path, language, args.beam_size, args.vad_filter)
        print(json.dumps(result, ensure_ascii=False), flush=True)
        if "error" in result:
            return 2 if "not found" in result["error"] else 1
        return 0
    except KeyboardInterrupt:
        return 0
    except Exception as exc:  # noqa: BLE001
        print(json.dumps({"error": str(exc)}, ensure_ascii=False), flush=True)
        return 1


if __name__ == "__main__":
    sys.exit(main())
