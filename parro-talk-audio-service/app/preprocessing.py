import os
import re
import subprocess

from app.logging_config import logger


def get_audio_duration(file_path: str) -> float:
    try:
        result = subprocess.run(
            [
                "ffprobe", "-v", "error",
                "-show_entries", "format=duration",
                "-of", "default=noprint_wrappers=1:nokey=1",
                file_path,
            ],
            capture_output=True,
            text=True,
            timeout=10,
        )
        return float(result.stdout.strip())
    except Exception as exc:
        logger.warning("Could not get audio duration: %s", exc)
        return 0


def extract_audio_chunk(input_path: str, output_path: str, start_time: float, duration: float):
    cmd = [
        "ffmpeg", "-i", input_path,
        "-ss", f"{start_time:.3f}",
        "-t", f"{duration:.3f}",
        "-acodec", "libmp3lame",
        "-q:a", "2",
        output_path, "-y",
    ]
    subprocess.run(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    logger.info("Created chunk: %s (start=%.3fs, duration=%.3fs)", output_path, start_time, duration)


def detect_silence(audio_path: str, threshold: str = "-50dB", min_duration: float = 2.5):
    logger.info("Detecting silence in %s (threshold=%s, min_duration=%ss)...", audio_path, threshold, min_duration)
    cmd = [
        "ffmpeg", "-i", audio_path,
        "-af", f"silencedetect=noise={threshold}:d={min_duration}",
        "-f", "null", "-",
    ]
    # result = subprocess.run(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, text=True, encoding='utf-8')

    result = subprocess.run(
        cmd,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.PIPE,
        text=False
    )

    stderr = result.stderr.decode("utf-8", errors="replace")

    silences = []
    current_start = None

    # for line in result.stderr.splitlines():
    for line in stderr.splitlines():
        if "silence_start:" in line:
            match = re.search(r"silence_start:\s+([\d\.]+)", line)
            if match:
                current_start = float(match.group(1))
        elif "silence_end:" in line:
            match = re.search(r"silence_end:\s+([\d\.]+)", line)
            if match and current_start is not None:
                end_time = float(match.group(1))
                silences.append({"start": current_start, "end": end_time})
                current_start = None

    logger.info("Detected %s silence intervals.", len(silences))
    return silences


def find_chunk_boundaries(
    audio_path: str,
    total_duration: float,
    chunk_duration: int = 600,
    search_back: float = 30.0,
    search_forward: float = 15.0,
) -> list[tuple[float, float]]:
    if total_duration <= 0:
        return []

    silences = detect_silence(audio_path, threshold="-45dB", min_duration=0.4)
    boundaries: list[tuple[float, float]] = []
    pos = 0.0

    while total_duration - pos > chunk_duration:
        target = pos + chunk_duration
        win_start = target - search_back
        win_end = min(total_duration, target + search_forward)
        candidates = [
            s for s in silences
            if win_start <= (s["start"] + s["end"]) / 2.0 <= win_end
        ]
        if candidates:
            best = max(candidates, key=lambda s: s["end"] - s["start"])
            cut = (best["start"] + best["end"]) / 2.0
        else:
            cut = float(target)
        boundaries.append((pos, cut))
        pos = cut

    if pos < total_duration:
        boundaries.append((pos, total_duration))

    return boundaries


def build_speech_segments(
    silences: list,
    total_duration: float,
    min_speech_duration: float = 0.3,
    padding: float = 0.3,
):
    raw_segments = []
    current_time = 0.0

    for silence in silences:
        if silence["start"] > current_time:
            speech_duration = silence["start"] - current_time
            if speech_duration >= min_speech_duration:
                raw_segments.append({
                    "original_start": max(0.0, current_time - padding),
                    "original_end": min(total_duration, silence["start"] + padding),
                })
        current_time = silence["end"]

    if current_time < total_duration:
        speech_duration = total_duration - current_time
        if speech_duration >= min_speech_duration:
            raw_segments.append({
                "original_start": max(0.0, current_time - padding),
                "original_end": min(total_duration, total_duration + padding),
            })

    speech_segments = []
    for seg in raw_segments:
        if speech_segments and seg["original_start"] <= speech_segments[-1]["original_end"]:
            speech_segments[-1]["original_end"] = max(
                speech_segments[-1]["original_end"],
                seg["original_end"],
            )
        else:
            speech_segments.append(seg)

    logger.info("Built %s speech segments.", len(speech_segments))
    return speech_segments


def build_time_mapping(speech_segments: list):
    mapping = []
    processed_time = 0.0

    for segment in speech_segments:
        duration = segment["original_end"] - segment["original_start"]
        mapping.append({
            "processed_start": processed_time,
            "processed_end": processed_time + duration,
            "original_start": segment["original_start"],
            "original_end": segment["original_end"],
        })
        processed_time += duration

    return mapping


def create_processed_audio(audio_path: str, speech_segments: list, output_path: str):
    if len(speech_segments) == 0:
        raise ValueError("No speech segments found to process.")

    logger.info("Extracting and merging %s speech segments into %s...", len(speech_segments), output_path)
    filter_script_path = f"{output_path}_filter.txt"
    filter_str = ""

    for i, segment in enumerate(speech_segments):
        start = segment["original_start"]
        end = segment["original_end"]
        logger.debug(
            "Segment %s: original=[%.3f, %.3f]s",
            i,
            segment["original_start"],
            segment["original_end"],
        )
        filter_str += f"[0:a]atrim=start={start}:end={end},asetpts=PTS-STARTPTS[a{i}];\n"

    concat_inputs = "".join([f"[a{i}]" for i in range(len(speech_segments))])
    filter_str += f"{concat_inputs}concat=n={len(speech_segments)}:v=0:a=1[outa]"

    with open(filter_script_path, "w") as file:
        file.write(filter_str)

    cmd = [
        "ffmpeg", "-i", audio_path,
        "-filter_complex_script", filter_script_path,
        "-map", "[outa]",
        "-q:a", "2",
        output_path, "-y",
    ]

    try:
        subprocess.run(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, check=True)
        logger.info("Successfully created silence-removed audio: %s", output_path)
    finally:
        if os.path.exists(filter_script_path):
            os.remove(filter_script_path)


def _find_mapping_segment(processed_time: float, mapping: list) -> dict:
    for segment in mapping:
        if segment["processed_start"] <= processed_time <= segment["processed_end"]:
            return segment

    if processed_time < mapping[0]["processed_start"]:
        return mapping[0]

    return mapping[-1]


def _remap_within_segment(processed_time: float, segment: dict) -> float:
    processed_duration = segment["processed_end"] - segment["processed_start"]
    if processed_duration == 0:
        return segment["original_start"]

    clamped = max(segment["processed_start"], min(segment["processed_end"], processed_time))
    ratio = (clamped - segment["processed_start"]) / processed_duration
    original_duration = segment["original_end"] - segment["original_start"]
    return segment["original_start"] + (ratio * original_duration)


def _remap_word_interval(start: float, end: float, mapping: list) -> tuple[float, float]:
    if not mapping:
        return start, max(start, end)

    midpoint = (start + max(start, end)) / 2.0
    anchor = _find_mapping_segment(midpoint, mapping)
    orig_start = _remap_within_segment(start, anchor)
    orig_end = _remap_within_segment(max(start, end), anchor)
    return orig_start, max(orig_start, orig_end)


def remap_timestamp(processed_time: float, mapping: list) -> float:
    if not mapping:
        return processed_time

    segment = _find_mapping_segment(processed_time, mapping)
    return _remap_within_segment(processed_time, segment)


def remap_words(words_data: list, mapping: list) -> list:
    if not mapping or not words_data:
        return words_data

    for word in words_data:
        word_start, word_end = _remap_word_interval(word["start"], word["end"], mapping)
        word["start"] = word_start
        word["end"] = word_end

    return words_data


def remap_segments(segments_data: list, mapping: list):
    logger.info("Remapping chunk timestamps to original audio timeline.")
    for segment in segments_data:
        words = segment.get("words") or []
        if words:
            for word in words:
                word_start, word_end = _remap_word_interval(word["start"], word["end"], mapping)
                word["start"] = word_start
                word["end"] = word_end

            segment["start"] = words[0]["start"]
            segment["end"] = max(words[0]["start"], words[-1]["end"])
        else:
            orig_start = remap_timestamp(segment["start"], mapping)
            orig_end = remap_timestamp(segment["end"], mapping)
            segment["start"] = orig_start
            segment["end"] = max(orig_start, orig_end)
