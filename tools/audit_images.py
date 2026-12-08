#!/usr/bin/env python3
"""Checks that every word picture shows its word: a vision model names what it sees and says whether a young child
would call the picture by that word. Prints the doubtful ones and writes them to a JSON report for a person to review.

  GEMINI_API_KEY_FILE=... python3 tools/audit_images.py [--out report.json]
"""
import argparse, base64, csv, json, os, sys, time, urllib.request
from concurrent.futures import ThreadPoolExecutor

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
IMG = os.path.join(ROOT, "content", "assets", "images")
MODEL = os.environ.get("AUDIT_MODEL", "gemini-3.8-flash")


def key():
    k = os.environ.get("GEMINI_API_KEY")
    if not k and os.environ.get("GEMINI_API_KEY_FILE"):
        k = open(os.environ["GEMINI_API_KEY_FILE"]).read().strip()
    if not k:
        sys.exit("Set GEMINI_API_KEY or GEMINI_API_KEY_FILE")
    return k


def check(row):
    path = os.path.join(IMG, row["item_id"] + ".webp")
    if not os.path.exists(path):
        return row["item_id"], row["text"], {"match": False, "shows": "(no picture)", "why": "missing file"}
    q = (f"This picture is shown to a 4 to 8 year old in a speech practice game. They must say the word \"{row['text']}\" "
         f"(category: {row['category']}). First say in a few words what the picture mainly shows. Then judge: would a child "
         f"name this picture \"{row['text']}\" rather than some other word? Answer false if the main subject is a different thing "
         f"(for example a bird when the word is cage, or a tooth when the word is toes). "
         "Reply as JSON: {\"shows\": string, \"match\": boolean, \"why\": string}.")
    body = {"contents": [{"parts": [{"inlineData": {"mimeType": "image/webp", "data": base64.b64encode(open(path, "rb").read()).decode()}}, {"text": q}]}],
            "generationConfig": {"responseMimeType": "application/json", "temperature": 0}}
    req = urllib.request.Request(f"https://generativelanguage.googleapis.com/v1beta/models/{MODEL}:generateContent",
                                 data=json.dumps(body).encode(), headers={"x-goog-api-key": key(), "Content-Type": "application/json"})
    for attempt in range(5):
        try:
            d = json.load(urllib.request.urlopen(req, timeout=120))
            return row["item_id"], row["text"], json.loads(d["candidates"][0]["content"]["parts"][-1]["text"])
        except Exception as e:
            if attempt == 4:
                return row["item_id"], row["text"], {"match": None, "shows": "", "why": f"error {e}"}
            time.sleep(5 * (attempt + 1))


def main():
    ap = argparse.ArgumentParser(); ap.add_argument("--out", default="image_audit.json"); ap.add_argument("--ids")
    a = ap.parse_args()
    ids = set(a.ids.split(",")) if a.ids else None
    rows = [r for r in csv.DictReader(open(os.path.join(ROOT, "content", "wordbank.csv"), encoding="utf-8"))
            if r["type"] == "word" and (not ids or r["item_id"] in ids)]
    bad = []
    with ThreadPoolExecutor(8) as ex:
        for i, (iid, word, res) in enumerate(ex.map(check, rows)):
            if res.get("match") is not True:
                bad.append({"id": iid, "word": word, **res}); print(iid, word, res, flush=True)
    json.dump(bad, open(a.out, "w"), indent=1, ensure_ascii=False)
    print(f"{len(rows)} checked, {len(bad)} doubtful", flush=True)


if __name__ == "__main__":
    main()
