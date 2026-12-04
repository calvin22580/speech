#!/usr/bin/env python3
"""Pre-records every spoken line with Gemini text-to-speech (run once, results are committed).

The API key is read from the GEMINI_API_KEY environment variable or from the file named by GEMINI_API_KEY_FILE.
It is never written to the repository or the apps. Each clip is transcribed back to catch wrong words, trimmed,
levelled and saved as AAC. content/assets/audio/manifest.json maps the exact spoken text to its file; the apps look
lines up by text and fall back to the device voice for anything not recorded (names, custom words).

Several lines are recorded per request, separated by long pauses and split apart afterwards, because the speech\nmodels allow only about 100 requests a day on the first paid tier.\n\n  python3 tools/gen_audio.py [--only words|sentences|lines|leadins] [--limit N] [--budget-usd 8]
"""
import argparse, base64, csv, io, json, os, re, subprocess, sys, tempfile, threading, time, urllib.request, wave
from concurrent.futures import ThreadPoolExecutor
import numpy as np

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "content", "assets", "audio")
API = "https://generativelanguage.googleapis.com/v1beta/"
TTS_MODEL = os.environ.get("TTS_MODEL", "gemini-3.8-flash-lite-tts")
CHECK_MODEL = "gemini-flash-latest"
USD_PER_AUDIO_SECOND = 25 * 20 / 1e6  # 25 tokens per second at $20 per million (listed rate; an estimate for 3.8)
STYLE_WORD = "warm, clear and friendly, speaking slowly and carefully to a young child"
STYLE_SENTENCE = "warm, clear and friendly, at a gentle unhurried pace, speaking to a young child"
STYLE_LEADIN = "warm, clear and friendly, at a gentle pace, as the start of a sentence that will be finished in a moment"
STYLE_CHEER = "bright, warm and encouraging, speaking to a young child"

lock = threading.Lock()
spent = 0.0


def key():
    k = os.environ.get("GEMINI_API_KEY")
    if not k and os.environ.get("GEMINI_API_KEY_FILE"):
        k = open(os.environ["GEMINI_API_KEY_FILE"]).read().strip()
    if not k:
        sys.exit("Set GEMINI_API_KEY or GEMINI_API_KEY_FILE")
    return k


def post(path, body):
    req = urllib.request.Request(API + path, data=json.dumps(body).encode(), headers={"x-goog-api-key": key(), "Content-Type": "application/json"})
    for attempt in range(6):
        try:
            return json.load(urllib.request.urlopen(req, timeout=120))
        except urllib.error.HTTPError as e:
            msg = e.read().decode()[:200]
            if e.code in (429, 500, 503) and attempt < 5:
                time.sleep(5 * (attempt + 1)); continue
            raise RuntimeError(f"{e.code} {msg}")
        except Exception:
            if attempt < 5:
                time.sleep(3); continue
            raise


def tts(text, voice, style):
    global spent
    d = post("interactions", {
        "model": TTS_MODEL,
        "input": [{"type": "user_input", "content": [{"type": "text", "text": text, "annotations": [{"type": "speech_metadata", "style": style}]}]}],
        "response_format": {"type": "audio"},
        "generation_config": {"speech_config": [{"voice": voice}]},
    })
    audio = [c for s in d["steps"] if s["type"] == "model_output" for c in s["content"] if c["type"] == "audio"][-1]
    wav = base64.b64decode(audio["data"])
    with lock:
        spent += max(0, len(wav) - 44) / 48000 * USD_PER_AUDIO_SECOND
    return wav


def transcribe(wav):
    global spent
    d = post(f"models/{CHECK_MODEL}:generateContent", {
        "contents": [{"parts": [{"inlineData": {"mimeType": "audio/wav", "data": base64.b64encode(wav).decode()}},
                                {"text": "Transcribe exactly what is said. Reply with only the words spoken."}]}],
        "generationConfig": {"temperature": 0}})
    with lock:
        spent += 0.0004
    return d["candidates"][0]["content"]["parts"][0]["text"].strip()


def norm(s):
    s = s.lower().replace("’", "'")
    s = re.sub(r"\b(three)\b", "3", s); s = re.sub(r"\b(two)\b", "2", s); s = re.sub(r"\b(one)\b", "1", s)
    return re.sub(r"[^a-z0-9]+", "", s)


def process(wav):
    """Trim silence, level to a common loudness; returns (samples int16, rate)."""
    w = wave.open(io.BytesIO(wav))
    rate = w.getframerate()
    x = np.frombuffer(w.readframes(w.getnframes()), dtype=np.int16).astype(np.float32) / 32768
    if x.size == 0:
        raise RuntimeError("empty audio")
    win = max(1, rate // 100)
    env = np.sqrt(np.convolve(x * x, np.ones(win) / win, mode="same"))
    loud = np.where(env > 10 ** (-42 / 20))[0]
    if loud.size == 0:
        raise RuntimeError("silent audio")
    a = max(0, loud[0] - int(0.04 * rate)); b = min(x.size, loud[-1] + int(0.12 * rate))
    x = x[a:b]
    active = env[a:b] > 10 ** (-35 / 20)
    rms = np.sqrt(np.mean(x[active] ** 2)) if active.any() else np.sqrt(np.mean(x ** 2))
    gain = min(10 ** (-20 / 20) / max(rms, 1e-6), 0.89 / max(np.abs(x).max(), 1e-6))
    x = x * gain
    fade = int(0.01 * rate)
    x[:fade] *= np.linspace(0, 1, fade); x[-fade:] *= np.linspace(1, 0, fade)
    return (x * 32767).astype(np.int16), rate


def encode(samples, rate, path):
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as t:
        w = wave.open(t, "wb"); w.setnchannels(1); w.setsampwidth(2); w.setframerate(rate); w.writeframes(samples.tobytes()); w.close()
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", t.name, "-c:a", "aac", "-b:a", "56k", "-ar", "24000", "-ac", "1", "-movflags", "+faststart", path], check=True)
    os.unlink(t.name)


def split(wav, expected):
    """Splits one recording of several lines, separated by long pauses, into its lines."""
    w = wave.open(io.BytesIO(wav))
    rate = w.getframerate()
    x = np.frombuffer(w.readframes(w.getnframes()), dtype=np.int16).astype(np.float32) / 32768
    win = max(1, rate // 100)
    env = np.sqrt(np.convolve(x * x, np.ones(win) / win, mode="same"))
    loud = env > 10 ** (-40 / 20)
    segs, start, gap = [], None, 0
    for i in range(0, len(x), win):
        if loud[i:i + win].any():
            if start is None:
                start = i
            gap = 0
        elif start is not None:
            gap += win
            if gap > 0.9 * rate:
                segs.append((start, i - gap + win)); start = None
    if start is not None:
        segs.append((start, len(x)))
    segs = [(a, b) for a, b in segs if b - a > 0.08 * rate]
    if len(segs) != expected:
        return None
    out = []
    for a, b in segs:
        a = max(0, a - int(0.15 * rate)); b = min(len(x), b + int(0.25 * rate))
        buf = io.BytesIO()
        o = wave.open(buf, "wb"); o.setnchannels(1); o.setsampwidth(2); o.setframerate(rate); o.writeframes((x[a:b] * 32767).astype(np.int16).tobytes()); o.close()
        out.append(buf.getvalue())
    return out


def spoken(text):
    t = text.strip()
    t = t[0].upper() + t[1:]
    return t if t[-1] in ".!?," else t + "."


ACCEPT_UNVERIFIED = False


def record_chunk(jobs, voice, style, check=True):
    """Records several lines in one request (the speech model allows few requests a day), then checks each line."""
    results = {}
    todo = list(jobs)
    for attempt in range(3):
        if not todo:
            break
        wav = tts(" <long pause> ".join(spoken(j[1]) for j in todo), voice, style)
        parts = split(wav, len(todo))
        if parts is None:
            if len(todo) > 1 and attempt == 1:   # pauses not found: try the two halves separately
                half = len(todo) // 2
                results.update(record_chunk(todo[:half], voice, style, check)); results.update(record_chunk(todo[half:], voice, style, check))
                todo = []
            continue
        again = []
        for job, part in zip(todo, parts):
            file, text, _ = job
            heard = transcribe(part) if check else text
            if norm(heard) != norm(text) and not (ACCEPT_UNVERIFIED and attempt == 2):
                results[file] = (text, False, heard); again.append(job); continue
            samples, rate = process(part)
            encode(samples, rate, os.path.join(OUT, file))
            results[file] = (text, True, "")
        todo = again
    for file, text, _ in todo:
        results.setdefault(file, (text, False, "pauses not found"))
    return results


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--only"); ap.add_argument("--limit", type=int); ap.add_argument("--budget-usd", type=float, default=8.0)
    ap.add_argument("--threads", type=int, default=3); ap.add_argument("--force", action="store_true")
    ap.add_argument("--accept-unverified", action="store_true", help="keep the third take even if the transcript check fails")
    args = ap.parse_args()
    global ACCEPT_UNVERIFIED
    ACCEPT_UNVERIFIED = args.accept_unverified
    os.makedirs(OUT, exist_ok=True)
    conf = json.load(open(os.path.join(ROOT, "content", "voice_lines.json")))
    cfg = json.load(open(os.path.join(ROOT, "content", "config.json")))
    voice = conf["voice"]
    rows = list(csv.DictReader(open(os.path.join(ROOT, "content", "wordbank.csv"), encoding="utf-8")))
    jobs = []
    if args.only in (None, "words"):
        jobs += [(r["item_id"] + ".m4a", r["text"], STYLE_WORD) for r in rows if r["type"] == "word"]
    if args.only in (None, "sentences"):
        jobs += [(r["item_id"] + ".m4a", r["text"], STYLE_SENTENCE) for r in rows if r["type"] == "sentence"]
    if args.only in (None, "lines"):
        for t in conf["lines"]:
            jobs.append(("ui_" + re.sub(r"[^a-z0-9]+", "_", t.lower()).strip("_")[:48] + ".m4a", t, STYLE_CHEER))
    if args.only in (None, "leadins"):
        seen = set()
        for stem in cfg["carrierStems"]:
            forms = [stem["text"].replace("___", "").strip()]
            if stem.get("usesArticle"):
                base = stem["text"].replace("a ___", "").strip()
                forms += [base + " an", base + " some", base]
            for f in forms:
                if f and f not in seen:
                    seen.add(f); jobs.append(("lead_" + re.sub(r"[^a-z0-9]+", "_", f.lower()).strip("_") + ".m4a", f, STYLE_LEADIN))
        for d in cfg["describingWords"]:
            jobs.append(("lead_" + d["text"] + ".m4a", d["text"], STYLE_LEADIN))
        # Action words are said after the noun ("dog running"), so they are recorded as the end of a phrase.
        for d in cfg.get("actionWords", []):
            jobs.append(("tail_" + d["text"] + ".m4a", d["text"], STYLE_WORD))
    manifest_path = os.path.join(OUT, "manifest.json")
    manifest = json.load(open(manifest_path)) if os.path.exists(manifest_path) else {}
    if not args.force:
        jobs = [j for j in jobs if not (manifest.get(j[1]) == j[0] and os.path.exists(os.path.join(OUT, j[0])))]
    if args.limit:
        jobs = jobs[: args.limit]
    print(f"{len(jobs)} clips to record with {voice} on {TTS_MODEL}", flush=True)
    sizes = {STYLE_WORD: 20, STYLE_SENTENCE: 10, STYLE_CHEER: 8, STYLE_LEADIN: 12}
    chunks = []
    for style, size in sizes.items():
        group = [j for j in jobs if j[2] == style]
        chunks += [(group[i:i + size], style) for i in range(0, len(group), size)]
    print(f"{len(chunks)} requests", flush=True)
    failed, done = [], 0

    def run(chunk):
        group, style = chunk
        if spent > args.budget_usd:
            return {j[0]: (j[1], False, "budget reached") for j in group}
        try:
            return record_chunk(group, voice, style)
        except Exception as e:
            return {j[0]: (j[1], False, str(e)[:160]) for j in group}

    with ThreadPoolExecutor(args.threads) as ex:
        for res in ex.map(run, chunks):
            for file, (text, ok, note) in res.items():
                done += 1
                if ok:
                    manifest[text] = file
                else:
                    failed.append((file, text, note))
            json.dump(manifest, open(manifest_path, "w"), ensure_ascii=False, indent=0, sort_keys=True)
            print(f"{done}/{len(jobs)} spent ${spent:.2f} failed {len(failed)}", flush=True)
    print(f"done. recorded {done - len(failed)}, failed {len(failed)}, estimated spend ${spent:.2f}")
    for f in failed:
        print("FAILED", f)


if __name__ == "__main__":
    main()
