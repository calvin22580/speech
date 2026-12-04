#!/usr/bin/env python3
"""Draws the picture library with Gemini image generation through the half-price Batch API (run once, results are committed).

The API key comes from GEMINI_API_KEY or the file named by GEMINI_API_KEY_FILE; it is never stored in the repository.
One locked style prompt keeps every picture consistent. Pictures are saved as 512 px WebP in content/assets/images.

  python3 tools/gen_images.py words [--ids W0001,W0002] [--force]     # one picture per word
  python3 tools/gen_images.py extra                                  # stickers, sound characters, avatars (content/extra_images.json)
"""
import argparse, base64, csv, io, json, os, sys, time, urllib.request
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "content", "assets", "images")
API = "https://generativelanguage.googleapis.com/v1beta/"
MODEL = "gemini-3.1-flash-image"
STYLE = ("Children's picture-book illustration of {subject}. Style: soft gouache and cut-paper look, rounded friendly shapes, gentle shading, "
         "warm saturated colours, thick confident forms, no outlines. One clear subject, centred, filling about 70 percent of the frame, "
         "instantly recognisable to a four-year-old. Plain pure white background, a small soft shadow under the subject. "
         "No text, no letters, no numbers, no border, no extra objects.")


def key():
    k = os.environ.get("GEMINI_API_KEY")
    if not k and os.environ.get("GEMINI_API_KEY_FILE"):
        k = open(os.environ["GEMINI_API_KEY_FILE"]).read().strip()
    if not k:
        sys.exit("Set GEMINI_API_KEY or GEMINI_API_KEY_FILE")
    return k


def call(path, body=None):
    req = urllib.request.Request(API + path, data=json.dumps(body).encode() if body is not None else None,
                                 headers={"x-goog-api-key": key(), "Content-Type": "application/json"})
    for attempt in range(6):
        try:
            return json.load(urllib.request.urlopen(req, timeout=300))
        except urllib.error.HTTPError as e:
            msg = e.read().decode()[:200]
            if e.code in (429, 500, 503) and attempt < 5:
                time.sleep(10 * (attempt + 1)); continue
            raise RuntimeError(f"{e.code} {msg}")
        except Exception:
            if attempt < 5:
                time.sleep(5); continue
            raise


def word_jobs(ids):
    rows = list(csv.DictReader(open(os.path.join(ROOT, "content", "wordbank.csv"), encoding="utf-8")))
    sentences = {r["item_id"]: r["text"] for r in rows if r["type"] == "sentence"}
    special = json.load(open(os.path.join(ROOT, "content", "image_prompts.json")))
    jobs = []
    for r in rows:
        if r["type"] != "word" or (ids and r["item_id"] not in ids):
            continue
        w = r["text"]
        if w in special:
            subject = special[w]
        else:
            art = {"a": "a ", "an": "an ", "some": "some "}.get(r["article"], "")
            subject = f"{art}{w} ({r['category']}; as in the sentence \"{sentences.get(r['sentence_ids'], '')}\"). Show only the {w} itself"
        jobs.append((r["item_id"], STYLE.format(subject=subject)))
    return jobs


EXTRA = {}


def extra_jobs(ids):
    EXTRA.update(json.load(open(os.path.join(ROOT, "content", "extra_images.json"), encoding="utf-8")))
    return [(k, v["subject"] if v.get("raw") else STYLE.format(subject=v["subject"])) for k, v in EXTRA.items() if not ids or k in ids]


def cut_out(img):
    """Makes the white background transparent: flood-fills near-white from the edges, then softens the edge."""
    import numpy as np
    from collections import deque
    a = np.asarray(img.convert("RGB")).astype(np.int16)
    h, w, _ = a.shape
    near = (a.min(axis=2) > 236) & ((a.max(axis=2) - a.min(axis=2)) < 16)
    bg = np.zeros((h, w), bool)
    q = deque()
    for x in range(w):
        q.append((0, x)); q.append((h - 1, x))
    for y in range(h):
        q.append((y, 0)); q.append((y, w - 1))
    while q:
        y, x = q.popleft()
        if y < 0 or x < 0 or y >= h or x >= w or bg[y, x] or not near[y, x]:
            continue
        bg[y, x] = True
        q.extend(((y + 1, x), (y - 1, x), (y, x + 1), (y, x - 1)))
    alpha = Image.fromarray(((~bg) * 255).astype("uint8"))
    from PIL import ImageFilter
    alpha = alpha.filter(ImageFilter.MinFilter(3)).filter(ImageFilter.GaussianBlur(1.2))
    out = img.convert("RGBA"); out.putalpha(alpha)
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("what", choices=["words", "extra"]); ap.add_argument("--ids"); ap.add_argument("--force", action="store_true")
    ap.add_argument("--chunk", type=int, default=60)
    args = ap.parse_args()
    os.makedirs(OUT, exist_ok=True)
    ids = set(args.ids.split(",")) if args.ids else None
    jobs = word_jobs(ids) if args.what == "words" else extra_jobs(ids)
    if not args.force:
        jobs = [j for j in jobs if not os.path.exists(os.path.join(OUT, j[0] + ".webp"))]
    print(f"{len(jobs)} pictures to draw", flush=True)
    names = []
    for i in range(0, len(jobs), args.chunk):
        part = jobs[i:i + args.chunk]
        reqs = [{"request": {"contents": [{"parts": [{"text": p}]}],
                             "generationConfig": {"responseModalities": ["IMAGE"], "imageConfig": {
                                 "aspectRatio": EXTRA.get(k, {}).get("aspect", "1:1"), "imageSize": EXTRA.get(k, {}).get("size", "512")}}},
                 "metadata": {"key": k}} for k, p in part]
        d = call(f"models/{MODEL}:batchGenerateContent", {"batch": {"display_name": f"{args.what}-{i}", "input_config": {"requests": {"requests": reqs}}}})
        names.append(d["name"]); print("submitted", d["name"], len(part), flush=True)
    saved, missing = 0, []
    pending = list(names)
    while pending:
        time.sleep(30)
        for n in list(pending):
            d = call(n)
            state = d.get("metadata", {}).get("state", "")
            if not d.get("done") and "FAILED" not in state and "CANCELLED" not in state and "EXPIRED" not in state:
                continue
            pending.remove(n)
            for x in d.get("response", {}).get("inlinedResponses", {}).get("inlinedResponses", []):
                k = x.get("metadata", {}).get("key")
                try:
                    parts = x["response"]["candidates"][0]["content"]["parts"]
                    data = [p for p in parts if "inlineData" in p][-1]["inlineData"]["data"]
                    img = Image.open(io.BytesIO(base64.b64decode(data)))
                    spec = EXTRA.get(k, {})
                    if spec.get("size", "512") == "512":
                        img = img.resize((512, 512), Image.LANCZOS)
                    img = cut_out(img) if spec.get("cut") else img.convert("RGB")
                    img.save(os.path.join(OUT, k + ".webp"), "WEBP", quality=86, method=6)
                    saved += 1
                except Exception as e:
                    missing.append(k)
            print(n, state, "saved so far", saved, flush=True)
    print(f"done. saved {saved}; missing {missing}; estimated spend ${saved * 0.023:.2f}")


if __name__ == "__main__":
    main()
