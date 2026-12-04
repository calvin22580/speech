#!/usr/bin/env python3
"""Records every speech sound on its own: the pure sound, said once ("k", not the letter name "kay").

One request per sound, because these clips are too short to split apart reliably. Each take is checked by a listening
model; up to three ways of asking are tried. Clips are saved as snd_<id>.m4a and listed in the audio manifest under
"sound:<id>". Anything that could not be confirmed is printed at the end so that a person can listen to it.

  GEMINI_API_KEY_FILE=... python3 tools/gen_sounds.py [--only k,g] [--force] [--budget-usd 2]
"""
import argparse, base64, json, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_audio as g

# id: (what to ask the voice to say, in order of preference; how the sound is described; a word that starts or ends with it)
SOUNDS = {
    "k": (["k", "kh", "ck"], "the short unvoiced back-of-the-mouth stop /k/", "car"),
    "g": (["g", "gh", "guh"], "the short voiced stop /ɡ/", "goat"),
    "t": (["t", "th", "tuh"], "the short unvoiced tongue-tip stop /t/", "toes"),
    "d": (["d", "dh", "duh"], "the short voiced tongue-tip stop /d/", "dog"),
    "p": (["p", "ph", "puh"], "the short unvoiced lip stop /p/", "pig"),
    "b": (["b", "bh", "buh"], "the short voiced lip stop /b/", "bed"),
    "f": (["fff", "ffff", "f"], "the long quiet hiss /f/", "fish"),
    "v": (["vvv", "vvvv", "v"], "the long buzzing sound /v/", "van"),
    "s": (["sss", "ssss", "s"], "the long hiss /s/", "sun"),
    "z": (["zzz", "zzzz", "z"], "the long buzz /z/", "zip"),
    "sh": (["shh", "shhh", "sh"], "the long hushing sound /ʃ/", "shoe"),
    "ch": (["ch", "tch", "chuh"], "the short sound /tʃ/", "chair"),
    "j": (["j", "dj", "juh"], "the short voiced sound /dʒ/", "jam"),
    "l": (["lll", "llll", "l"], "the long sound /l/", "leaf"),
    "r": (["rrr", "rrrr", "r"], "the long English sound /r/, not rolled", "rabbit"),
    "th": (["thh", "thhh", "th"], "the long quiet tongue-between-teeth sound /θ/", "thumb"),
    "dh": (["thh", "thhh", "th"], "the long buzzing tongue-between-teeth sound /ð/", "this"),
    "m": (["mmm", "mmmm", "m"], "the long humming sound /m/", "moon"),
    "n": (["nnn", "nnnn", "n"], "the long sound /n/", "nose"),
    "ng": (["nng", "ngg", "ng"], "the long back-of-the-mouth humming sound /ŋ/", "ring"),
    "h": (["hh", "hhh", "h"], "the breathy sound /h/", "hat"),
    "w": (["w", "wuh", "woo"], "the short gliding sound /w/", "window"),
    "y": (["y", "yuh", "yih"], "the short gliding sound /j/", "yo-yo"),
}


def style(what, word):
    return ("A speech and language therapist modelling one speech sound for a young child, clearly and warmly. Say only "
            f"{what}, as in the word '{word}', one time. It is the pure sound on its own: never the name of the letter, "
            "never a word, and with no vowel added after it.")


def judge(wav, what, word):
    """Asks a listening model what it hears. Returns (ok, note)."""
    d = g.post(f"models/{g.CHECK_MODEL}:generateContent", {
        "contents": [{"parts": [{"inlineData": {"mimeType": "audio/wav", "data": base64.b64encode(wav).decode()}},
                                {"text": f"A speaker was asked to say {what} (as in '{word}') on its own, one time, as the pure speech sound. "
                                         "Listen and answer with one word followed by a short reason. PURE if it is that sound alone, said once "
                                         "(a very slight breath after a stop is fine). NAME if it is the name of a letter (such as 'kay' or 'dee'). "
                                         "VOWEL if a clear vowel is added (such as 'kuh'). REPEATED if it is said more than once. OTHER for anything else."}]}],
        "generationConfig": {"temperature": 0}})
    with g.lock:
        g.spent += 0.0004
    text = d["candidates"][0]["content"]["parts"][0]["text"].strip()
    return text.upper().startswith("PURE"), text[:120]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--only"); ap.add_argument("--force", action="store_true"); ap.add_argument("--budget-usd", type=float, default=2.0)
    args = ap.parse_args()
    conf = json.load(open(os.path.join(g.ROOT, "content", "voice_lines.json")))
    manifest_path = os.path.join(g.OUT, "manifest.json")
    manifest = json.load(open(manifest_path)) if os.path.exists(manifest_path) else {}
    wanted = args.only.split(",") if args.only else list(SOUNDS)
    unsure = []
    for sid in wanted:
        tries, what, word = SOUNDS[sid]
        file, key = f"snd_{sid}.m4a", f"sound:{sid}"
        if not args.force and manifest.get(key) == file and os.path.exists(os.path.join(g.OUT, file)):
            continue
        if g.spent > args.budget_usd:
            print("budget reached"); break
        kept, note = None, ""
        for text in tries:
            try:
                wav = g.tts(text, conf["voice"], style(what, word))
                ok, note = judge(wav, what, word)
            except Exception as e:
                print(sid, "error", str(e)[:160], flush=True)
                if "429" in str(e):
                    kept = None; note = "daily limit"; break
                continue
            # The first take is kept as a stand-in until a better one passes.
            if kept is None or ok:
                kept = wav
            if ok:
                break
        if kept is None:
            unsure.append((sid, note or "not recorded")); continue
        samples, rate = g.process(kept)
        g.encode(samples, rate, os.path.join(g.OUT, file))
        manifest[key] = file
        json.dump(manifest, open(manifest_path, "w"), ensure_ascii=False, indent=0, sort_keys=True)
        if not note.upper().startswith("PURE"):
            unsure.append((sid, note))
        print(sid, "ok" if note.upper().startswith("PURE") else "kept, not confirmed", f"spent ${g.spent:.2f}", flush=True)
    print(f"done. estimated spend ${g.spent:.2f}")
    for u in unsure:
        print("LISTEN TO", u)


if __name__ == "__main__":
    main()
