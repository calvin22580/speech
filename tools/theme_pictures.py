#!/usr/bin/env python3
"""Makes the theme, garden, season and visitor pictures (Update Brief 4, 2.6, 2.5 and 2.4) from pictures the app already has, so they match
the rest of the art.

Each theme in content/themes.json names its map decorations (deco_<name>) and each themed dress-up item in
content/config.json has a picture item_<id>. The garden that grows has plants (plant_<name>) and a garden friend
(garden_<animal>). All are cut out of an existing word, avatar or sentence picture: the white background is made
see-through with the same cut_out() that tools/gen_images.py uses. Nothing is drawn by AI and no network is needed.

  python3 tools/theme_pictures.py            # makes any that are missing
  python3 tools/theme_pictures.py --force    # makes them all again
"""
import csv
import os
import sys

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_images import cut_out  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
IMAGES = os.path.join(ROOT, "content", "assets", "images")

# New picture -> the picture it is cut from: a word from the word bank, or an existing picture file name.
SOURCES = {
    # Map decorations, four per theme.
    "deco_dinosaur": "dinosaur", "deco_volcano": "volcano", "deco_dragon": "dragon", "deco_leaf": "leaf",
    "deco_football": "football", "deco_goal": "goal", "deco_trophy": "trophy", "deco_medal": "medal",
    "deco_unicorn": "av_unicorn", "deco_rainbow": "rainbow", "deco_castle": "castle", "deco_gem": "gem",
    "deco_car": "car", "deco_bus": "bus", "deco_truck": "truck", "deco_jet": "jet",
    "deco_giraffe": "giraffe", "deco_elephant": "elephant", "deco_zebra": "zebra", "deco_monkey": "monkey",
    "deco_rocket": "rocket", "deco_earth": "earth", "deco_moon": "ss_moon", "deco_star": "star",
    # Themed dress-up items, two per theme.
    "item_t_dino": "dinosaur", "item_t_leaf": "leaf",
    "item_t_medal": "medal", "item_t_scarf": "scarf",
    "item_t_gem": "gem", "item_t_heart": "heart",
    "item_t_goggles": "goggles", "item_t_car": "car",
    "item_t_feather": "feather", "item_t_daisy": "daisy",
    "item_t_star": "star", "item_t_moon": "ss_moon",
    # The garden that grows: a new plant every 50 words, cycling through these, and a seed before the first one.
    "plant_daisy": "daisy", "plant_tulip": "tulip", "plant_rose": "rose", "plant_bush": "bush", "plant_thistle": "thistle",
    "plant_mushroom": "mushroom", "plant_corn": "corn", "plant_cabbage": "cabbage", "plant_lettuce": "lettuce",
    "plant_tree": "orchard", "plant_seed": "seed",
    # The garden friend that grows bigger: a hedgehog, or a rabbit for a child whose own friend is the hedgehog.
    "garden_hedgehog": "av_hedgehog", "garden_rabbit": "av_rabbit",
    # A world that changes (content/world.json): seasonal map pictures (some reuse the pictures above)...
    "season_snowman": "snowman", "season_sledge": "sledge", "season_scarf": "scarf",
    "season_wreath": "wreath", "season_gift": "gift", "season_reindeer": "deer",
    "season_chick": "chick", "season_egg": "egg", "season_duck": "duck",
    "season_sun": "sun", "season_bucket": "bucket", "season_shell": "shell", "season_kite": "kite",
    "season_apple": "apple",
    # ...and the weekly visitors.
    "visitor_hedgehog": "av_hedgehog", "visitor_whale": "av_whale", "visitor_robot": "robot", "visitor_owl": "av_owl",
    "visitor_penguin": "av_penguin", "visitor_fox": "av_fox", "visitor_octopus": "av_octopus", "visitor_koala": "av_koala",
    "visitor_turtle": "av_turtle", "visitor_bear": "av_bear", "visitor_dolphin": "av_dolphin", "visitor_monkey": "av_monkey",
    "visitor_frog": "av_frog", "visitor_lion": "av_lion",
}

# Pictures with a hole in the middle (the wreath): the white inside is made see-through too.
HOLES = {"season_wreath"}

# Kept on their full square, not trimmed, so the dress-up positions for the animal friends (AvatarFit) still fit.
UNTRIMMED = {"garden_hedgehog", "garden_rabbit"}


def no_shadow(img):
    """Clears the soft grey shadow under the picture: pale, greyish pixels joined to the see-through edge, bottom quarter only."""
    import numpy as np
    from collections import deque
    a = np.asarray(img).astype(np.int16)
    h, w, _ = a.shape
    rgb = a[:, :, :3]
    pale = (rgb.min(axis=2) > 170) & ((rgb.max(axis=2) - rgb.min(axis=2)) < 34)
    clear = a[:, :, 3] < 40
    top = int(h * 0.72)
    gone = np.zeros((h, w), bool)
    q = deque((y, x) for y in range(top, h) for x in range(w) if clear[y, x])
    seen = clear.copy()
    while q:
        y, x = q.popleft()
        for ny, nx in ((y + 1, x), (y - 1, x), (y, x + 1), (y, x - 1)):
            if top <= ny < h and 0 <= nx < w and not seen[ny, nx] and pale[ny, nx]:
                seen[ny, nx] = True
                gone[ny, nx] = True
                q.append((ny, nx))
    out = np.asarray(img).copy()
    out[gone, 3] = 0
    return Image.fromarray(out)


def no_hole(img):
    """Clears the white joined to the middle of the picture, for a ring-shaped picture such as a wreath."""
    import numpy as np
    from collections import deque
    a = np.asarray(img).astype(np.int16)
    h, w, _ = a.shape
    pale = (a[:, :, :3].min(axis=2) > 225) & (a[:, :, 3] > 0)
    out = np.asarray(img).copy()
    start = (h // 2, w // 2)
    if not pale[start]:
        return img
    seen = np.zeros((h, w), bool)
    seen[start] = True
    q = deque([start])
    while q:
        y, x = q.popleft()
        out[y, x, 3] = 0
        for ny, nx in ((y + 1, x), (y - 1, x), (y, x + 1), (y, x - 1)):
            if 0 <= ny < h and 0 <= nx < w and not seen[ny, nx] and pale[ny, nx]:
                seen[ny, nx] = True
                q.append((ny, nx))
    return Image.fromarray(out)


def main(argv):
    force = "--force" in argv
    words = {r["text"]: r["item_id"] for r in csv.DictReader(open(os.path.join(ROOT, "content", "wordbank.csv"), encoding="utf-8"))
             if r["type"] == "word"}
    made = 0
    for name, source in SOURCES.items():
        out = os.path.join(IMAGES, name + ".webp")
        if os.path.exists(out) and not force:
            continue
        src = os.path.join(IMAGES, words.get(source, source) + ".webp")
        if not os.path.exists(src):
            sys.exit(f"{name}: no picture for {source}")
        img = cut_out(Image.open(src))
        if name.startswith("item_"):
            img = no_shadow(img)  # a worn item has no shadow under it
        if name in HOLES:
            img = no_hole(img)
        # Trim the see-through edges so the picture fills its square, then put it back on a square canvas.
        box = None if name in UNTRIMMED else img.getchannel("A").point(lambda a: 255 if a > 24 else 0).getbbox()
        if name in UNTRIMMED:
            img = img.resize((384, 384), Image.LANCZOS)
        if box:
            img = img.crop(box)
            side = max(img.size)
            square = Image.new("RGBA", (side, side), (0, 0, 0, 0))
            square.paste(img, ((side - img.width) // 2, (side - img.height) // 2))
            img = square.resize((384, 384), Image.LANCZOS)
        img.save(out, "WEBP", quality=86, method=6)
        made += 1
    print(f"Made {made} pictures")


if __name__ == "__main__":
    main(sys.argv[1:])
