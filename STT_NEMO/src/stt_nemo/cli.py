"""CLI entry point for STT_NEMO (Czech Speech-to-Text via NVIDIA NeMo)."""

from __future__ import annotations

import argparse
import json
import queue
import signal
import sys
import threading
from dataclasses import asdict
from pathlib import Path
from typing import TextIO

from . import audio as audio_mod
from .config import DEFAULT_LANGUAGE, DEFAULT_MODEL, SUPPORTED_MODELS, resolve_model_name
from .transcriber import NemoTranscriber, TranscriptionResult


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="stt-nemo",
        description="Český Speech-to-Text (STT) pomocí NVIDIA NeMo ASR",
    )
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument(
        "--live",
        action="store_true",
        help="Online nahrávání z mikrofonu s okamžitým přepisem na stdout",
    )
    mode.add_argument(
        "-f",
        "--file",
        type=Path,
        help="Cesta k audio souboru (wav, mp3, flac, ogg, m4a...)",
    )
    mode.add_argument(
        "-r",
        "--record",
        type=int,
        metavar="SEKUNDY",
        help="Nahraje zvuk z mikrofonu po zadaný počet sekund",
    )
    mode.add_argument(
        "--list-mics",
        action="store_true",
        help="Vypíše dostupné mikrofony a jejich indexy",
    )
    mode.add_argument(
        "--list-models",
        action="store_true",
        help="Vypíše doporučené NeMo modely pro češtinu",
    )

    parser.add_argument(
        "--mic",
        type=int,
        default=None,
        help="Index mikrofonu (viz --list-mics)",
    )
    parser.add_argument(
        "-m",
        "--model",
        default=DEFAULT_MODEL,
        help=f"NeMo model nebo cesta k .nemo souboru (výchozí: {DEFAULT_MODEL})",
    )
    parser.add_argument(
        "-l",
        "--language",
        default=DEFAULT_LANGUAGE,
        help=f"Jazyk rozpoznávání (výchozí: {DEFAULT_LANGUAGE})",
    )
    parser.add_argument(
        "--device",
        default="auto",
        choices=["auto", "cpu", "cuda"],
        help="Zařízení pro výpočet (výchozí: auto)",
    )
    parser.add_argument(
        "-t",
        "--timestamps",
        action="store_true",
        help="Vypíše segmenty s časovými značkami (pokud je model podporuje)",
    )
    parser.add_argument(
        "-j",
        "--json",
        action="store_true",
        help="Výstup ve formátu JSON",
    )
    parser.add_argument(
        "-o",
        "--output",
        type=Path,
        default=None,
        help="Uloží přepis do souboru",
    )
    return parser


def format_result(result: TranscriptionResult, json_output: bool = False, timestamps: bool = False) -> str:
    if json_output:
        return json.dumps(asdict(result), ensure_ascii=False, indent=2)
    if timestamps and result.segments:
        return "\n".join(
            f"[{seg.start:6.2f}s -> {seg.end:6.2f}s] {seg.text}" for seg in result.segments
        )
    return result.text


def _write_output(output_path: Path, content: str, append: bool = False) -> None:
    output_path.parent.mkdir(parents=True, exist_ok=True)
    mode = "a" if append else "w"
    with output_path.open(mode, encoding="utf-8") as fh:
        fh.write(content + "\n")


def _print_models(out: TextIO) -> int:
    out.write("Doporučené NVIDIA NeMo modely pro češtinu:\n")
    for name, desc in SUPPORTED_MODELS.items():
        marker = " (výchozí)" if name == DEFAULT_MODEL else ""
        out.write(f"  {name}{marker}\n    {desc}\n")
    out.write("Aliasy: parakeet -> nvidia/parakeet-tdt-0.6b-v3, canary -> nvidia/canary-1b-v2\n")
    out.flush()
    return 0


def _print_mics(out: TextIO) -> int:
    mics = audio_mod.list_microphones()
    if not mics:
        out.write("Nebyly nalezeny žádné dostupné mikrofony.\n")
        out.flush()
        return 0
    out.write("Dostupné mikrofony:\n")
    for mic in mics:
        out.write(
            f"  [{mic.index}] {mic.name} (kanály: {mic.max_input_channels}, {int(mic.default_samplerate)} Hz)\n"
        )
    out.flush()
    return 0


def _run_live(
    transcriber: NemoTranscriber,
    args: argparse.Namespace,
    out: TextIO,
    err: TextIO,
) -> int:
    err.write(f"Načítám NeMo model '{transcriber.model_name}' (při prvním spuštění se automaticky stáhne)...\n")
    err.flush()
    transcriber.load()

    keep_running = threading.Event()
    keep_running.set()
    chunk_queue: queue.Queue[audio_mod.LiveAudioChunk | None] = queue.Queue()
    interactive = hasattr(out, "isatty") and out.isatty()

    prev_sigint = signal.getsignal(signal.SIGINT)
    signal.signal(signal.SIGINT, lambda *_: keep_running.clear())

    def worker() -> None:
        while keep_running.is_set() or not chunk_queue.empty():
            try:
                chunk = chunk_queue.get(timeout=0.15)
            except queue.Empty:
                continue
            if chunk is None:
                break
            if not chunk.is_final and not chunk_queue.empty():
                chunk.wav_path.unlink(missing_ok=True)
                continue
            try:
                result = transcriber.transcribe_file(chunk.wav_path, timestamps=args.timestamps)
                if result.text:
                    if chunk.is_final:
                        formatted = format_result(result, json_output=args.json, timestamps=args.timestamps)
                        if interactive and not args.json:
                            out.write("\r\033[K")
                        out.write(formatted + "\n")
                        out.flush()
                        if args.output is not None:
                            _write_output(args.output, formatted, append=True)
                    elif not args.json:
                        prefix = "\r\033[K... " if interactive else "[...] "
                        out.write(prefix + result.text + ("" if interactive else "\n"))
                        out.flush()
            except Exception as exc:  # noqa: BLE001
                err.write(f"Chyba při průběžném přepisu: {exc}\n")
                err.flush()
            finally:
                chunk.wav_path.unlink(missing_ok=True)

    err.write("Model připraven. Mluvte česky do mikrofonu (ukončení: Ctrl+C)...\n")
    err.flush()
    t = threading.Thread(target=worker, daemon=True)
    t.start()
    try:
        audio_mod.record_live(
            keep_running=keep_running.is_set,
            on_chunk_ready=chunk_queue.put,
            mic_index=args.mic,
        )
    finally:
        keep_running.clear()
        chunk_queue.put(None)
        t.join(timeout=10.0)
        signal.signal(signal.SIGINT, prev_sigint)
    return 0


def run_cli(
    argv: list[str] | None = None,
    out: TextIO | None = None,
    err: TextIO | None = None,
    transcriber_factory: type[NemoTranscriber] = NemoTranscriber,
) -> int:
    out_stream = out or sys.stdout
    err_stream = err or sys.stderr
    parser = build_parser()
    args = parser.parse_args(argv)

    if args.list_models:
        return _print_models(out_stream)

    if args.list_mics:
        return _print_mics(out_stream)

    if not args.live and args.file is None and args.record is None:
        parser.print_help(err_stream)
        return 2

    if args.record is not None and args.record <= 0:
        err_stream.write("Chyba: --record musí být kladné číslo (sekundy).\n")
        return 2

    resolved_model = resolve_model_name(args.model)
    transcriber = transcriber_factory(
        model_name=resolved_model,
        device=args.device,
        language=args.language,
    )

    if args.live:
        try:
            return _run_live(transcriber, args, out_stream, err_stream)
        except Exception as exc:  # noqa: BLE001
            err_stream.write(f"Chyba online režimu: {exc}\n")
            return 1

    temp_wav: Path | None = None
    try:
        if args.record is not None:
            err_stream.write(f"Nahrávám z mikrofonu ({args.record} s)...\n")
            err_stream.flush()
            temp_wav = audio_mod.record_fixed_duration(args.record, mic_index=args.mic)
            target_audio = temp_wav
            err_stream.write("Nahrávání dokončeno, spouštím přepis...\n")
            err_stream.flush()
        else:
            target_audio = args.file

        result = transcriber.transcribe_file(target_audio, timestamps=args.timestamps)
        formatted = format_result(result, json_output=args.json, timestamps=args.timestamps)
        out_stream.write(formatted + "\n")
        out_stream.flush()
        if args.output is not None:
            _write_output(args.output, formatted, append=False)
            err_stream.write(f"Výstup uložen do: {args.output}\n")
        return 0
    except Exception as exc:  # noqa: BLE001
        err_stream.write(f"Chyba při zpracování: {exc}\n")
        return 1
    finally:
        if temp_wav is not None:
            temp_wav.unlink(missing_ok=True)


def main() -> int:
    return run_cli()


if __name__ == "__main__":
    sys.exit(main())
