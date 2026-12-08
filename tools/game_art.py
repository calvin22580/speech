"""
Game pictures for the talking games (Update Brief 4, 2.7), drawn from simple shapes and the existing word pictures, so no
AI art is needed. Each is 512 x 512 on white, like the other game pictures, and is a slot a designer can replace.

    python3 tools/game_art.py            draws all of them
    python3 tools/game_art.py box        draws only game_box.webp
"""
import math
import os
import sys

from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
IMAGES = os.path.join(ROOT, 'content', 'assets', 'images')
S = 1024  # drawn at twice the size, then made smaller for smooth edges


def rgb(h, a=255):
    return (int(h[1:3], 16), int(h[3:5], 16), int(h[5:7], 16), a)


def canvas():
    return Image.new('RGBA', (S, S), (255, 255, 255, 0))


def shadow(img, box, alpha=50, blur=18):
    layer = Image.new('RGBA', img.size, (0, 0, 0, 0))
    ImageDraw.Draw(layer).ellipse(box, fill=(27, 42, 58, alpha))
    img.alpha_composite(layer.filter(ImageFilter.GaussianBlur(blur)))


def sticker(img, word, cx, cy, d, turn=0):
    """A word picture as a round white sticker centred on (cx, cy), d across."""
    st = Image.new('RGBA', (d, d), (0, 0, 0, 0))
    ImageDraw.Draw(st).ellipse([0, 0, d - 1, d - 1], fill=(255, 255, 255, 255))
    pic = Image.open(os.path.join(IMAGES, word + '.webp')).convert('RGBA').resize((int(d * 0.8), int(d * 0.8)), Image.LANCZOS)
    st.alpha_composite(pic, (int(d * 0.1), int(d * 0.1)))
    mask = Image.new('L', (d, d), 0)
    ImageDraw.Draw(mask).ellipse([0, 0, d - 1, d - 1], fill=255)
    st.putalpha(mask)
    ImageDraw.Draw(st).ellipse([3, 3, d - 4, d - 4], outline=rgb('#D5DCE4'), width=7)
    st = st.rotate(turn, resample=Image.BICUBIC, expand=True)
    shadow(img, [cx - d * 0.45, cy + d * 0.3, cx + d * 0.45, cy + d * 0.55], 40, 10)
    img.alpha_composite(st, (int(cx - st.width / 2), int(cy - st.height / 2)))


def card(img, word, cx, cy, side, turn=0):
    """A word picture on its white rounded card."""
    c = Image.new('RGBA', (side, side), (0, 0, 0, 0))
    d = ImageDraw.Draw(c)
    d.rounded_rectangle([0, 0, side - 1, side - 1], radius=int(side * 0.2), fill=(255, 255, 255, 255), outline=rgb('#E3E8EE'), width=4)
    pic = Image.open(os.path.join(IMAGES, word + '.webp')).convert('RGBA').resize((int(side * 0.84), int(side * 0.84)), Image.LANCZOS)
    m = Image.new('L', pic.size, 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, pic.width - 1, pic.height - 1], radius=int(side * 0.15), fill=255)
    pic.putalpha(m)
    c.alpha_composite(pic, (int(side * 0.08), int(side * 0.08)))
    c = c.rotate(turn, resample=Image.BICUBIC, expand=True)
    shadow(img, [cx - side * 0.5, cy + side * 0.35, cx + side * 0.5, cy + side * 0.6], 45, 14)
    img.alpha_composite(c, (int(cx - c.width / 2), int(cy - c.height / 2)))


def save(img, name):
    out = Image.new('RGB', img.size, (255, 255, 255))
    out.paste(img, (0, 0), img)
    out = out.resize((512, 512), Image.LANCZOS)
    path = os.path.join(IMAGES, name + '.webp')
    out.save(path, 'WEBP', quality=88)
    print('Wrote', os.path.relpath(path, ROOT))


def busy():
    """A bush with a picture peeking out, and a magnifying glass."""
    img = canvas()
    shadow(img, [150, 760, 870, 860], 45, 20)
    d = ImageDraw.Draw(img)
    for x, y in [(230, 250), (180, 360), (600, 190)]:
        d.line([(x, y - 26), (x, y + 26)], fill=rgb('#FFB627'), width=14)
        d.line([(x - 26, y), (x + 26, y)], fill=rgb('#FFB627'), width=14)
    sticker(img, 'W0004', 400, 330, 310, turn=8)
    d = ImageDraw.Draw(img)
    for cx, cy, r, col in [(510, 650, 300, '#3E9A48'), (330, 600, 170, '#5DB85A'), (690, 590, 180, '#5DB85A'), (510, 540, 160, '#6CC867'),
                           (250, 700, 130, '#4FA84E'), (770, 690, 140, '#4FA84E'), (510, 740, 220, '#4FA84E')]:
        d.ellipse([cx - r, cy - r * 0.8, cx + r, cy + r * 0.8], fill=rgb(col))
    for cx, cy, col in [(300, 560, '#FF6B8B'), (700, 540, '#FFD23F'), (420, 700, '#FFFFFF'), (640, 690, '#FF6B8B')]:
        for a in range(5):
            ang = a * 2 * math.pi / 5
            d.ellipse([cx + math.cos(ang) * 16 - 13, cy + math.sin(ang) * 16 - 13, cx + math.cos(ang) * 16 + 13, cy + math.sin(ang) * 16 + 13], fill=rgb(col))
        d.ellipse([cx - 9, cy - 9, cx + 9, cy + 9], fill=rgb('#FFB300'))
    # magnifying glass
    cx, cy, r = 700, 300, 128
    d.line([(cx + r * 0.7, cy + r * 0.7), (cx + r * 1.55, cy + r * 1.55)], fill=rgb('#7A5230'), width=58)
    d.ellipse([cx + r * 1.4, cy + r * 1.4, cx + r * 1.72, cy + r * 1.72], fill=rgb('#7A5230'))
    d.ellipse([cx - r - 24, cy - r - 24, cx + r + 24, cy + r + 24], fill=rgb('#FFB627'))
    glass = Image.new('RGBA', img.size, (0, 0, 0, 0))
    gd = ImageDraw.Draw(glass)
    gd.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(214, 240, 255, 255))
    gd.ellipse([cx - r * 0.62, cy - r * 0.7, cx - r * 0.18, cy - r * 0.32], fill=(255, 255, 255, 220))
    img.alpha_composite(glass)
    save(img, 'game_busy')


def box():
    """A present box with a question mark, giving a little shake."""
    img = canvas()
    shadow(img, [190, 820, 834, 900], 50, 20)
    d = ImageDraw.Draw(img)
    paper, ribbon = rgb('#E85D75'), rgb('#FFD23F')
    x0, x1, y0, y1 = 230, 794, 430, 860
    d.rounded_rectangle([x0, y0, x1, y1], radius=36, fill=paper)
    d.rectangle([x0 + (x1 - x0) * 0.72, y0, x1 - 18, y1 - 18], fill=rgb('#D04E66'))
    d.rectangle([462, y0, 562, y1], fill=ribbon)
    # lid, a little lifted and tilted
    lid = Image.new('RGBA', (640, 260), (0, 0, 0, 0))
    ld = ImageDraw.Draw(lid)
    ld.rounded_rectangle([0, 120, 639, 259], radius=30, fill=paper)
    ld.rectangle([0, 120, 639, 150], fill=rgb('#F27C91'))
    ld.rectangle([270, 120, 370, 259], fill=ribbon)
    ld.ellipse([150, 10, 318, 150], fill=ribbon)
    ld.ellipse([322, 10, 490, 150], fill=ribbon)
    ld.ellipse([196, 50, 272, 110], fill=rgb('#E8B800'))
    ld.ellipse([368, 50, 444, 110], fill=rgb('#E8B800'))
    ld.ellipse([280, 60, 360, 140], fill=ribbon)
    lid = lid.rotate(-7, resample=Image.BICUBIC, expand=True)
    img.alpha_composite(lid, (512 - lid.width // 2 + 10, 225))
    d = ImageDraw.Draw(img)
    # the question mark tag
    d.ellipse([400, 540, 624, 764], fill=(255, 255, 255, 255))
    d.arc([458, 572, 566, 668], start=200, end=60, fill=paper, width=34)
    d.line([(548, 650), (512, 690)], fill=paper, width=34)
    d.ellipse([494, 706, 530, 742], fill=paper)
    # shake lines
    for sx, sy, a in [(150, 520, 200), (120, 640, 180), (874, 520, -20), (904, 640, 0)]:
        d.arc([sx - 60, sy - 60, sx + 60, sy + 60], start=a - 40, end=a + 40, fill=rgb('#4AA8FF'), width=18)
    save(img, 'game_box')


def describe():
    """A speech bubble with a secret card, and four pictures to choose from with the right one ringed."""
    img = canvas()
    d = ImageDraw.Draw(img)
    # the speech bubble with its tail
    shadow(img, [60, 420, 560, 500], 35, 18)
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([60, 70, 560, 450], radius=90, fill=rgb('#4AA8FF'))
    d.polygon([(170, 430), (300, 430), (150, 560)], fill=rgb('#4AA8FF'))
    # the secret card, face down, a little tilted
    secret = Image.new('RGBA', (250, 250), rgb('#7A5CD6'))
    sd = ImageDraw.Draw(secret)
    for k in range(-250, 250, 46):
        sd.line([(k, 0), (k + 250, 250)], fill=rgb('#8C72E0'), width=16)
    mask = Image.new('L', secret.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, 249, 249], radius=48, fill=255)
    secret.putalpha(mask)
    sd = ImageDraw.Draw(secret)
    sd.rounded_rectangle([0, 0, 249, 249], radius=48, outline=(255, 255, 255, 255), width=10)
    sd.arc([80, 48, 170, 138], start=200, end=60, fill=(255, 255, 255, 255), width=26)
    sd.line([(156, 124), (126, 158)], fill=(255, 255, 255, 255), width=26)
    sd.ellipse([111, 172, 141, 202], fill=(255, 255, 255, 255))
    secret = secret.rotate(-6, resample=Image.BICUBIC, expand=True)
    img.alpha_composite(secret, (310 - secret.width // 2, 260 - secret.height // 2))
    # four pictures to choose from, the cat ringed
    side = 200
    spots = [(580, 610, 'W0001'), (810, 610, 'W0004'), (580, 840, 'W0035'), (810, 840, 'W0007')]
    for cx, cy, word in spots:
        card(img, word, cx, cy, side)
    d = ImageDraw.Draw(img)
    cx, cy = 810, 610
    d.rounded_rectangle([cx - side / 2 - 16, cy - side / 2 - 16, cx + side / 2 + 16, cy + side / 2 + 16], radius=56, outline=rgb('#FFB627'), width=18)
    # a tick on the ringed card
    d.ellipse([cx + 52, cy - 142, cx + 142, cy - 52], fill=rgb('#3FB950'))
    d.line([(cx + 74, cy - 98), (cx + 92, cy - 78), (cx + 122, cy - 116)], fill=(255, 255, 255, 255), width=14, joint='curve')
    save(img, 'game_describe')


DRAW = {'busy': busy, 'box': box, 'describe': describe}

if __name__ == '__main__':
    for name in (sys.argv[1:] or DRAW):
        DRAW[name]()
