"""
Busy picture scenes (Update Brief 4, 2.7): the park, kitchen and beach that the child searches for hidden pictures.

The scenes are drawn by the apps from simple shapes, so they stay sharp at any size, work offline and need no AI art.

    python3 tools/busy_scenes.py --build     writes content/busy_scenes.json from the drawings below
    python3 tools/busy_scenes.py --preview   also draws each scene to content/build/busy_<id>.png to look at
    python3 tools/busy_scenes.py --art       redraws the game picture content/assets/images/game_busy.webp

tools/validate_content.py calls `check(...)` to read content/busy_scenes.json into the content pack.

The format: a scene is 100 units tall and `width` units wide. `back` is the scenery, drawn first. Each of the 12
`spots` is a hiding place: a picture sticker `s` units across is centred on (x, y), turned `r` degrees, and the spot's
`cover` shapes are drawn over it, so only part of the picture shows. A found picture rises above its cover.

Shapes: {"k": kind, "p": numbers, "c": colour}. Colours are "#RRGGBB" or "#RRGGBBAA".
  rect  p = [x, y, w, h] or [x, y, w, h, corner radius]
  oval  p = [centre x, centre y, radius x, radius y]
  poly  p = [x1, y1, x2, y2, ...], filled
  line  p = [x1, y1, x2, y2, ...], drawn with round ends, "w" units wide
  grad  p = [x, y, w, h], filled from colour "c" at the top to "c2" at the bottom

These are pictures, not practice words, so there is no SLT sign-off status.
"""
import json
import math
import os
import random
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PATH = os.path.join(ROOT, 'content', 'busy_scenes.json')
KINDS = ('rect', 'oval', 'poly', 'line', 'grad')
SPOTS = 12
STICKER = 15

# ---------------------------------------------------------------- shape helpers


def _n(v):
    return round(v, 2)


def rect(x, y, w, h, c, r=0):
    return {'k': 'rect', 'p': [_n(x), _n(y), _n(w), _n(h)] + ([_n(r)] if r else []), 'c': c}


def oval(cx, cy, rx, ry, c):
    return {'k': 'oval', 'p': [_n(cx), _n(cy), _n(rx), _n(ry)], 'c': c}


def circle(cx, cy, r, c):
    return oval(cx, cy, r, r, c)


def poly(points, c):
    return {'k': 'poly', 'p': [_n(v) for xy in points for v in xy], 'c': c}


def line(points, w, c):
    return {'k': 'line', 'p': [_n(v) for xy in points for v in xy], 'w': _n(w), 'c': c}


def grad(x, y, w, h, c, c2):
    return {'k': 'grad', 'p': [_n(x), _n(y), _n(w), _n(h)], 'c': c, 'c2': c2}


def spot(x, y, cover, s=STICKER, r=0):
    out = {'x': _n(x), 'y': _n(y), 's': _n(s), 'cover': cover}
    if r:
        out['r'] = r
    return out


def cloud(cx, cy, k=1.0, c='#FFFFFF'):
    return [oval(cx - 7 * k, cy + 1.5 * k, 6 * k, 4 * k, c), oval(cx, cy - 1 * k, 7 * k, 5.5 * k, c),
            oval(cx + 7 * k, cy + 1.5 * k, 6 * k, 4 * k, c), rect(cx - 12 * k, cy + 1 * k, 24 * k, 4.5 * k, c, 2.2 * k)]


def bush(cx, base, w, dark='#3E9A48', light='#5DB85A'):
    """A round bush sitting on the ground at y = base."""
    h = w * 0.62
    return [oval(cx, base - h * 0.42, w * 0.5, h * 0.48, dark),
            circle(cx - w * 0.26, base - h * 0.5, w * 0.26, light), circle(cx + w * 0.22, base - h * 0.56, w * 0.28, light),
            circle(cx, base - h * 0.78, w * 0.25, light), circle(cx - w * 0.06, base - h * 0.62, w * 0.2, '#6CC867'),
            oval(cx, base - h * 0.08, w * 0.46, h * 0.1, dark)]


def tree(x, base, h, leaf='#4FA84E', leaf2='#66C163', trunk='#9B6A3C'):
    r = h * 0.3
    top = base - h
    return [rect(x - h * 0.05, base - h * 0.55, h * 0.1, h * 0.55, trunk, h * 0.02),
            line([(x, base - h * 0.35), (x + h * 0.12, base - h * 0.5)], h * 0.035, trunk),
            circle(x - r * 0.55, top + r * 1.25, r * 0.75, leaf), circle(x + r * 0.6, top + r * 1.2, r * 0.8, leaf),
            circle(x, top + r * 0.8, r * 0.9, leaf2), circle(x - r * 0.25, top + r * 1.45, r * 0.6, leaf2),
            circle(x + r * 0.35, top + r * 0.55, r * 0.35, '#7ED07A')]


def flowers(cx, base, n, w, seed):
    rnd = random.Random(seed)
    out = []
    for i in range(n):
        x = cx - w / 2 + w * (i + 0.5) / n + rnd.uniform(-0.8, 0.8)
        h = rnd.uniform(4.5, 7.5)
        out.append(line([(x, base), (x, base - h)], 0.6, '#3E8E41'))
        out.append(oval(x + 1.1, base - h * 0.45, 1.3, 0.6, '#4CAF50'))
    for i in range(n):
        x = cx - w / 2 + w * (i + 0.5) / n + rnd.uniform(-0.8, 0.8)
        h = rnd.uniform(4.5, 7.5)
        col = rnd.choice(['#FF6B8B', '#FFD23F', '#B37DFF', '#FF8C42', '#FFFFFF'])
        for a in range(5):
            ang = a * 2 * math.pi / 5
            out.append(circle(x + math.cos(ang) * 1.1, base - h + math.sin(ang) * 1.1, 0.95, col))
        out.append(circle(x, base - h, 0.75, '#FFB300' if col != '#FFD23F' else '#E8730C'))
    return out


def rock(cx, base, w, h, c='#9AA5B1', c2='#B9C3CC'):
    return [poly([(cx - w / 2, base), (cx - w * 0.42, base - h * 0.6), (cx - w * 0.15, base - h), (cx + w * 0.2, base - h * 0.95),
                  (cx + w * 0.46, base - h * 0.5), (cx + w / 2, base)], c),
            poly([(cx - w * 0.3, base - h * 0.62), (cx - w * 0.12, base - h * 0.9), (cx + w * 0.14, base - h * 0.86), (cx - w * 0.05, base - h * 0.6)], c2)]


def stripes_rect(x, y, w, h, n, cols, r=0):
    out = []
    sw = w / n
    for i in range(n):
        out.append(rect(x + i * sw, y, sw + 0.05, h, cols[i % len(cols)]))
    return out


def reeds(x, base, n, h, seed):
    rnd = random.Random(seed)
    out = []
    for i in range(n):
        xx = x + i * 1.6 + rnd.uniform(-0.4, 0.4)
        hh = h * rnd.uniform(0.7, 1.0)
        lean = rnd.uniform(-1.2, 1.2)
        out.append(line([(xx, base), (xx + lean, base - hh)], 0.9, '#3E8E41' if i % 2 else '#56A845'))
        if i % 3 == 1:
            out.append(oval(xx + lean, base - hh + 1.4, 0.8, 2.2, '#8D5A2B'))
    return out

# ---------------------------------------------------------------- the park


def park():
    W = 240
    back = [grad(0, 0, W, 60, '#9FDcff'.upper(), '#E6F7FF'),
            circle(26, 15, 11, '#FFF3B0'), circle(26, 15, 7.5, '#FFD54A')]
    back += cloud(78, 14, 1.0) + cloud(206, 10, 0.8)
    back += [oval(30, 60, 62, 15, '#A6D98A'), oval(130, 62, 72, 17, '#B4E09A'), oval(225, 60, 50, 14, '#A6D98A'),
             rect(0, 56, W, 44, '#86CC66')]
    # mown stripes
    for i in range(6):
        back.append(poly([(i * 44 - 10, 100), (i * 44 + 12, 100), (i * 44 + 30, 56), (i * 44 + 22, 56)], '#8FD36F'))
    # path
    back.append(poly([(150, 100), (176, 100), (168, 84), (150, 74), (146, 66), (152, 58), (146, 58), (136, 66), (138, 76), (154, 86)], '#EED9A6'))
    # pond
    back += [oval(108, 82, 27, 9, '#4FB3E8'), oval(108, 81, 24, 7.5, '#6EC6F0'), oval(100, 79.5, 9, 2, '#A7E1FA'),
             oval(122, 83, 5, 1.2, '#A7E1FA')]
    # duck on the pond
    back += [oval(118, 79, 3.4, 2, '#FFD23F'), circle(121, 76.4, 1.6, '#FFD23F'), poly([(122.4, 76.2), (124.3, 76.8), (122.4, 77.2)], '#FF8C42'),
             circle(121.3, 76, 0.35, '#3A3A3A')]
    # trees in the back
    back += tree(12, 66, 34) + tree(196, 64, 30, '#58AE4F', '#73C468')
    # swings
    back += [line([(58, 74), (64, 50), (70, 74)], 1.2, '#C6533B'), line([(84, 74), (90, 50), (96, 74)], 1.2, '#C6533B'),
             line([(62, 51), (92, 51)], 1.4, '#C6533B'), line([(73, 51), (73, 66)], 0.4, '#555555'), line([(81, 51), (81, 66)], 0.4, '#555555'),
             rect(71.5, 66, 11, 1.6, '#2F7DD1', 0.6)]
    # bench
    back += [rect(30, 82, 1.4, 6, '#6B4A2B'), rect(48, 82, 1.4, 6, '#6B4A2B')]
    # picnic blanket
    back.append(poly([(176, 92), (204, 92), (210, 99), (170, 99)], '#E53950'))
    for i in range(5):
        back.append(line([(178 + i * 6, 92), (174 + i * 7, 99)], 0.6, '#FFFFFF'))
    back += [line([(173, 95.5), (207, 95.5)], 0.6, '#FFFFFF')]
    back += flowers(222, 90, 6, 14, 3)
    back += [circle(72, 92, 0.8, '#FFFFFF'), circle(140, 96, 0.8, '#FFD23F'), circle(14, 94, 0.8, '#FFFFFF'), circle(230, 70, 0.8, '#FF6B8B')]

    spots = [
        # 1 peeking out of the big tree's leaves
        spot(4, 42, [circle(-1, 47, 7, '#4FA84E'), circle(4, 50, 6, '#66C163'), circle(10, 47.5, 5, '#4FA84E')], r=-8),
        # 2 behind a bush at the foot of the tree
        spot(28, 56, bush(28, 72, 20)),
        # 3 under the bench
        spot(40, 84, [rect(28, 78, 24, 2.4, '#8C5E34', 0.6), rect(28, 73, 24, 2.2, '#A26E3E', 0.6), rect(28, 69, 24, 2.2, '#A26E3E', 0.6),
                      rect(31, 68, 1.4, 12, '#6B4A2B'), rect(47.6, 68, 1.4, 12, '#6B4A2B'), rect(28, 86, 24, 1.2, '#8C5E34')], s=12),
        # 4 behind a cloud
        spot(78, 9.5, cloud(78, 17.5, 1.05), s=13, r=10),
        # 5 behind the swing's seat and a little hill of grass
        spot(77, 69, [rect(70, 66.5, 14, 2.2, '#2F7DD1', 0.8), oval(77, 76, 10, 4, '#7BC65C')], s=13),
        # 6 in the reeds at the pond
        spot(88, 76, reeds(82, 84, 9, 11, 7), s=13),
        # 7 behind a stone
        spot(132, 85, rock(132, 96, 16, 9)),
        # 8 behind a bush on the hill
        spot(118, 47, bush(118, 61, 18, '#4A9E4C', '#62BC5D'), s=13),
        # 9 behind the tree on the right
        spot(196, 38, [circle(190, 47, 6, '#58AE4F'), circle(200, 49, 6.5, '#73C468'), circle(195, 52, 5, '#58AE4F')], s=13),
        # 10 behind the picnic basket
        spot(187, 84, [rect(180, 86, 15, 9, '#C9883E', 1.2), line([(182, 89), (193, 89)], 0.6, '#A86B2C'), line([(182, 92), (193, 92)], 0.6, '#A86B2C'),
                       line([(182, 86.5), (184, 81), (191, 81), (193, 86.5)], 1.0, '#A86B2C'), rect(179.5, 85, 16, 2.2, '#E53950', 0.8)], s=13, r=6),
        # 11 in the flower bed
        spot(222, 82, flowers(222, 92, 7, 16, 11), s=13),
        # 12 behind the hedge on the far right
        spot(232, 55.5, [rect(220, 63, 22, 10, '#3E9A48', 4), circle(224, 64, 4, '#4FA84E'), circle(231, 63.5, 4.4, '#5DB85A'), circle(238, 64, 4, '#4FA84E')], s=13),
    ]
    return {'id': 'park', 'name': 'the park', 'width': W, 'back': back, 'spots': spots}

# ---------------------------------------------------------------- the kitchen


def kitchen():
    W = 240
    back = [rect(0, 0, W, 64, '#FFF1D0')]
    # tiles behind the worktop
    for i in range(int(W / 6) + 1):
        back.append(line([(i * 6, 44), (i * 6, 60)], 0.25, '#E8D7B0'))
    back += [line([(0, 44), (W, 44)], 0.3, '#E8D7B0'), line([(0, 50), (W, 50)], 0.25, '#E8D7B0'), line([(0, 56), (W, 56)], 0.25, '#E8D7B0')]
    # floor tiles
    back.append(rect(0, 64, W, 36, '#F2D3A4'))
    for i in range(int(W / 10) + 1):
        for j in range(4):
            if (i + j) % 2 == 0:
                back.append(rect(i * 10, 64 + j * 9, 10, 9, '#E7C08A'))
    # window with sky
    back += [rect(12, 8, 34, 28, '#FFFFFF', 1.5), rect(14, 10, 30, 24, '#9EDBFF'), oval(22, 17, 5, 2.4, '#FFFFFF'), circle(38, 15, 3, '#FFD54A'),
             rect(28.4, 10, 1.2, 24, '#FFFFFF'), rect(14, 21.4, 30, 1.2, '#FFFFFF'), rect(10, 35, 38, 2.4, '#E6E6E6', 0.8)]
    # pelmet above the window
    back.append(rect(8, 4, 42, 4, '#E85D75', 1.2))
    # table on the left
    back += [rect(56, 68, 1.6, 22, '#9B6A3C'), rect(92, 68, 1.6, 22, '#9B6A3C')]
    # wall clock
    back += [circle(66, 18, 6, '#FFFFFF'), circle(66, 18, 5.2, '#FFFDF5'), line([(66, 18), (66, 14.5)], 0.7, '#333333'), line([(66, 18), (68.6, 19)], 0.7, '#333333'),
             circle(66, 18, 6, '#00000000')]
    back.append({'k': 'oval', 'p': [66, 18, 6, 6], 'c': '#FFFFFF00'})
    # upper cupboards
    back += [rect(104, 6, 54, 24, '#7CC4A4', 1.2), rect(106, 8, 24, 20, '#3F7F66', 1), rect(106, 17.4, 24, 1.2, '#6AAE90'),
             rect(132, 8, 24, 20, '#8FD1B3', 1), circle(134, 24, 0.9, '#FFFFFF')]
    # shelf with jars
    back += [rect(162, 30, 32, 1.6, '#B07D4F'), rect(164, 22, 6, 8, '#FFE08A', 1), rect(164, 21, 6, 2, '#E85D75', 0.6)]
    # worktop and lower cupboards
    back += [rect(98, 62, 98, 30, '#7CC4A4'), rect(96, 58, 102, 4.5, '#D9D2C8', 1)]
    back += [rect(100, 65, 22, 25, '#3F7F66', 1), rect(100, 77, 22, 1.2, '#6AAE90')]
    for x in (124, 148):
        back.append(rect(x, 65, 22, 25, '#8FD1B3', 1))
    back += [circle(129, 70, 0.9, '#FFFFFF'), circle(153, 70, 0.9, '#FFFFFF')]
    # oven
    back += [rect(172, 64, 24, 27, '#E9EDF1', 1), rect(174, 68, 20, 2, '#C7CED6', 0.8), rect(175, 72, 18, 15, '#3B3F45', 1.5)]
    # hob
    back += [rect(170, 56.5, 26, 2, '#3B3F45', 0.6)]
    # fridge
    back += [rect(202, 10, 32, 82, '#EAF0F5', 3), line([(202.5, 38), (233.5, 38)], 0.6, '#C7D0D8'), rect(205, 26, 1.6, 8, '#B9C3CC', 0.8),
             rect(205, 42, 1.6, 12, '#B9C3CC', 0.8), circle(220, 20, 2, '#FF6B8B'), rect(224, 46, 6, 5, '#FFD23F', 0.6), circle(214, 50, 1.8, '#5BC0EB')]
    back += [rect(0, 92, W, 0.6, '#D7AE76')]

    open_door = [poly([(106, 8), (119, 6.5), (119, 29.5), (106, 28)], '#8FD1B3'), line([(106, 8), (119, 6.5), (119, 29.5), (106, 28), (106, 8)], 0.4, '#6AAE90'),
                 circle(117, 24, 0.8, '#FFFFFF')]
    spots = [
        # 1 behind the curtain
        spot(16, 22, [poly([(8, 8), (20, 8), (22, 18), (19, 30), (21, 40), (8, 40)], '#E85D75'), line([(12, 10), (12, 38)], 0.5, '#D1475F'),
                      line([(16, 10), (17, 38)], 0.5, '#D1475F'), poly([(50, 8), (40, 8), (38, 20), (41, 40), (50, 40)], '#E85D75')], s=13),
        # 2 in the plant pot on the window sill
        spot(40, 26, [oval(36, 29, 2.4, 5, '#4CAF50'), oval(44, 28, 2.4, 5.5, '#3E9A48'), oval(40, 30, 2.2, 4.2, '#66BB6A'),
                      poly([(34, 30), (46, 30), (44, 36), (36, 36)], '#E07A4F'), rect(33.5, 29.5, 13, 2, '#C9643B', 0.6)], s=12, r=-6),
        # 3 in the fruit bowl
        spot(70, 58, [oval(70, 64, 11, 4.5, '#5BC0EB'), poly([(59, 63), (81, 63), (77, 68), (63, 68)], '#5BC0EB'), circle(63, 61.6, 2.6, '#FF6B3D'),
                      circle(77, 61.8, 2.4, '#7BC65C'), oval(70, 62.4, 4, 1.6, '#FFD23F')], s=13, r=5),
        # 4 under the tablecloth
        spot(75, 79, [poly([(50, 66), (100, 66), (102, 78), (96, 76), (90, 79), (84, 76), (77, 79), (70, 76), (63, 79), (56, 76), (48, 78)], '#FFFFFF'),
                      line([(52, 70), (98, 70)], 0.8, '#E85D75'), line([(51, 74), (99, 74)], 0.8, '#E85D75')], s=13),
        # 5 in the open cupboard
        spot(122, 18, open_door, s=13),
        # 6 behind the kettle
        spot(112, 50, [oval(112, 55, 6.5, 5.5, '#E85D75'), rect(106, 57, 13, 2.2, '#C9475E', 1), line([(117.5, 52.5), (121, 49)], 1.6, '#E85D75'),
                       line([(108, 50), (116, 50)], 1.0, '#C9475E')], s=12),
        # 7 behind a jar on the shelf
        spot(181, 18, [rect(175, 21, 9, 9, '#C8E6F5', 1.4), rect(175, 19.5, 9, 2.4, '#5BC0EB', 0.8), rect(186, 24, 6, 6, '#FFB3C1', 1), rect(186, 23, 6, 1.8, '#7BC65C', 0.6)], s=12, r=8),
        # 8 behind the saucepan on the hob
        spot(183, 45, [rect(176, 50, 15, 7, '#9AA5B1', 1.4), rect(175, 49.5, 17, 1.8, '#7E8A96', 0.8), line([(191, 52), (197, 52)], 1.4, '#3B3F45'),
                       circle(183.5, 48.5, 1, '#7E8A96')], s=12),
        # 9 in the oven, through the glass
        spot(184, 79, [rect(175, 72, 18, 15, '#3B3F4570', 1.5), rect(175, 72, 18, 2.5, '#3B3F45'), rect(175, 85, 18, 2, '#3B3F45'),
                       line([(176.5, 74), (180, 74)], 0.5, '#FFFFFF99')], s=12),
        # 10 in the low cupboard with its door open
        spot(114, 74, [poly([(100, 65), (111, 63.5), (111, 91.5), (100, 90)], '#8FD1B3'), line([(100, 65), (111, 63.5), (111, 91.5), (100, 90), (100, 65)], 0.4, '#6AAE90'),
                       circle(109, 70, 0.8, '#FFFFFF')], s=12),
        # 11 behind the fridge
        spot(201, 68, [rect(202, 10, 32, 82, '#EAF0F5', 3), line([(202.5, 38), (233.5, 38)], 0.6, '#C7D0D8'), rect(205, 42, 1.6, 12, '#B9C3CC', 0.8),
                       rect(205, 26, 1.6, 8, '#B9C3CC', 0.8), circle(214, 50, 1.8, '#5BC0EB'), rect(224, 46, 6, 5, '#FFD23F', 0.6)], s=13, r=-8),
        # 12 in the shopping bag on the floor
        spot(146, 83, [poly([(138, 88), (154, 88), (153, 99), (139, 99)], '#F4A259'), line([(141, 88), (143, 83), (149, 83), (151, 88)], 0.9, '#C97A35'),
                       rect(137.5, 87, 17, 2, '#E58E3E', 0.6)], s=13),
    ]
    # the clock helper shapes above include two see-through placeholders; drop them
    back = [s for s in back if not s['c'].endswith('00') or len(s['c']) == 7]
    for sp in spots:
        sp['cover'] = [s for s in sp['cover'] if not (len(s['c']) == 9 and s['c'].endswith('00'))]
    return {'id': 'kitchen', 'name': 'the kitchen', 'width': W, 'back': back, 'spots': spots}

# ---------------------------------------------------------------- the beach


def wave(x0, x1, y, amp, c, w=0.8, step=6):
    pts = []
    x = x0
    k = 0
    while x <= x1 + 0.01:
        pts.append((x, y + (amp if k % 2 else -amp)))
        x += step / 2
        k += 1
    return line(pts, w, c)


def beach():
    W = 240
    back = [grad(0, 0, W, 42, '#8FD3FF', '#DDF3FF'), circle(212, 14, 11, '#FFF3B0'), circle(212, 14, 7.5, '#FFD54A')]
    back += cloud(150, 12, 0.85)
    # gulls
    back += [line([(96, 18), (99, 16), (102, 18)], 0.6, '#5A6B7B'), line([(104, 13), (106.5, 11.5), (109, 13)], 0.6, '#5A6B7B')]
    # sea
    back += [rect(0, 40, W, 24, '#3FA9E0'), rect(0, 40, W, 3, '#2E8FC8')]
    for i, y in enumerate((47, 53, 59)):
        back.append(wave(4 + i * 5, W - 6, y, 0.6, '#9AD9F7', 0.6, 8))
    # boat on the sea
    back += [line([(176, 44), (176, 28)], 0.8, '#7A5230'), poly([(176.6, 29), (186, 41), (176.6, 41)], '#FFFFFF'), poly([(175.4, 31), (169, 41), (175.4, 41)], '#FFD23F')]
    # sand
    back += [poly([(0, 62), (40, 60), (90, 63), (140, 61), (190, 63), (W, 61), (W, 100), (0, 100)], '#F6DC9C'),
             wave(0, W, 62.5, 0.7, '#FFFFFF', 1.2, 10)]
    rnd = random.Random(5)
    for i in range(40):
        back.append(circle(rnd.uniform(2, W - 2), rnd.uniform(68, 99), 0.35, '#E3C27A'))
    # rocks on the left
    back += rock(14, 76, 30, 18, '#8E99A6', '#AEB8C2') + rock(32, 80, 16, 9, '#9AA5B1')
    # rock pool
    back += [oval(26, 92, 15, 5.5, '#8E99A6'), oval(26, 92, 12.5, 4, '#5BC6EE')]
    # umbrella and towel
    back += [poly([(46, 84), (72, 84), (76, 96), (42, 96)], '#5BC0EB'), line([(48, 87.5), (73, 87.5)], 1, '#FFFFFF'), line([(46, 92), (75, 92)], 1, '#FFFFFF'),
             line([(64, 54), (60, 88)], 1.0, '#7A5230')]
    umb = []
    rim = [(46 + 6 * i, 61 + 1.6 * math.sin(math.pi * i / 6)) for i in range(7)]
    for i in range(6):
        umb.append(poly([(64, 52), rim[i], rim[i + 1]], '#E53950' if i % 2 == 0 else '#FFFFFF'))
        umb.append(oval((rim[i][0] + rim[i + 1][0]) / 2, (rim[i][1] + rim[i + 1][1]) / 2, 3, 1.2, '#E53950' if i % 2 == 0 else '#FFFFFF'))
    back += umb + [circle(64, 52, 0.9, '#7A5230')]
    # beach huts at the back on the right
    for i, col in enumerate(('#5BC0EB', '#FFD23F', '#FF8FB1', '#7BC65C')):
        x = 112 + i * 16
        back += [rect(x, 49, 13, 14, col), poly([(x - 1, 50), (x + 6.5, 44), (x + 14, 50)], '#E53950' if i % 2 else '#FFFFFF'),
                 rect(x + 4, 54, 5, 9, '#FFFFFF')]
    # starfish and shell
    back += [poly([(104, 96), (105, 93.5), (106, 96), (108.5, 96), (106.5, 97.4), (107.3, 99.8), (105, 98.4), (102.7, 99.8), (103.5, 97.4), (101.5, 96)], '#FF8C42'),
             oval(160, 97, 2.2, 1.6, '#FFC2D1')]
    # windbreak poles
    back += [line([(198, 70), (198, 90)], 0.8, '#7A5230'), line([(212, 70), (212, 90)], 0.8, '#7A5230'), line([(226, 70), (226, 90)], 0.8, '#7A5230')]

    hut = [rect(160, 49, 13, 14, '#7BC65C'), poly([(159, 50), (166.5, 44), (174, 50)], '#E53950'), rect(164, 54, 5, 9, '#FFFFFF')]
    spots = [
        # 1 behind the big rock
        spot(14, 62, rock(14, 76, 30, 14, '#8E99A6', '#AEB8C2'), r=-6),
        # 2 in the rock pool
        spot(26, 88, [oval(26, 92.6, 12.5, 3.4, '#5BC6EEB0'), line([(18, 92), (34, 92)], 0.5, '#FFFFFF88'), oval(26, 96.4, 15, 1.8, '#8E99A6')], s=12),
        # 3 behind the beach bag under the umbrella
        spot(57, 80, [poly([(50, 82), (64, 82), (63, 94), (51, 94)], '#FF8C42'), line([(53, 82), (55, 77), (59, 77), (61, 82)], 0.9, '#D96C1E'),
                      rect(51, 86, 12, 1.6, '#FFFFFF')], s=13, r=-6),
        # 4 peeking over a wave
        spot(96, 48, [poly([(84, 51), (88, 48.5), (92, 50), (96, 48), (100, 50), (104, 48.5), (108, 51), (108, 56), (84, 56)], '#3FA9E0'),
                      wave(84, 108, 50, 0.8, '#FFFFFF', 0.9, 8)], s=12, r=6),
        # 5 behind a cloud
        spot(150, 6.5, cloud(150, 13, 0.95), s=12),
        # 6 in the boat
        spot(170, 37, [poly([(160, 40), (190, 40), (186, 47), (164, 47)], '#E53950'), rect(160, 39.5, 30, 1.8, '#B72C40', 0.6),
                       circle(168, 43.5, 1, '#FFFFFF'), circle(176, 43.5, 1, '#FFFFFF')], s=12),
        # 7 behind the green beach hut
        spot(173, 55, hut, s=11, r=8),
        # 8 behind the sandcastle
        spot(110, 69, [rect(100, 78, 20, 12, '#E9C676'), rect(103, 72, 14, 7, '#E9C676'), rect(99, 75, 5, 4, '#E9C676'), rect(116, 75, 5, 4, '#E9C676'),
                       rect(103, 70.5, 3, 2, '#E9C676'), rect(108.5, 70.5, 3, 2, '#E9C676'), rect(114, 70.5, 3, 2, '#E9C676'),
                       rect(107.5, 83, 5, 7, '#C9A253', 2.5), line([(110, 70.5), (110, 64)], 0.4, '#7A5230'), poly([(110.2, 64), (114, 65.5), (110.2, 67)], '#E53950')], s=13),
        # 9 behind the bucket
        spot(132, 80, [poly([(125, 84), (139, 84), (137, 95), (127, 95)], '#5BC0EB'), rect(124.5, 83.5, 15, 2, '#3E9FCC', 0.8),
                       line([(126, 84), (132, 79), (138, 84)], 0.5, '#3E9FCC'), line([(141, 96), (145, 80)], 0.8, '#E53950'), oval(145.4, 79, 1.8, 2.6, '#E53950')], s=12, r=8),
        # 10 buried in the sand
        spot(172, 86, [oval(172, 92, 13, 6, '#EDCF85'), oval(170, 90.6, 8, 2.4, '#F6DC9C'), circle(166, 93, 0.4, '#D9B565'), circle(177, 92, 0.4, '#D9B565')], s=13),
        # 11 behind the windbreak
        spot(212, 66, stripes_rect(198, 70, 28, 14, 6, ['#2F7DD1', '#FFFFFF']) + [line([(198, 69), (198, 90)], 0.8, '#7A5230'),
                       line([(212, 69), (212, 90)], 0.8, '#7A5230'), line([(226, 69), (226, 90)], 0.8, '#7A5230')], s=13),
        # 12 behind the deckchair
        spot(231, 80, [poly([(224, 80), (236, 80), (240, 96), (228, 96)], '#FF8FB1'), poly([(226.4, 80), (229, 80), (233, 96), (230.4, 96)], '#FFFFFF'),
                       poly([(231.4, 80), (234, 80), (238, 96), (235.4, 96)], '#FFFFFF'), line([(223, 80), (227, 98)], 0.8, '#7A5230'),
                       line([(237, 80), (241, 98)], 0.8, '#7A5230')], s=12),
    ]
    back = [s for s in back if not (len(s['c']) == 9 and s['c'].endswith('00'))]
    for sp in spots:
        sp['cover'] = [s for s in sp['cover'] if not (len(s['c']) == 9 and s['c'].endswith('00'))]
    return {'id': 'beach', 'name': 'the beach', 'width': W, 'back': back, 'spots': spots}


def scenes():
    return [park(), kitchen(), beach()]

# ---------------------------------------------------------------- checking (called by validate_content.py)


def _colour(c):
    return isinstance(c, str) and len(c) in (7, 9) and c[0] == '#' and all(ch in '0123456789abcdefABCDEF' for ch in c[1:])


def _shape_problem(s):
    k = s.get('k')
    p = s.get('p')
    if k not in KINDS:
        return f'unknown kind {k!r}'
    if not isinstance(p, list) or not all(isinstance(v, (int, float)) for v in p):
        return 'p must be a list of numbers'
    need = {'rect': (4, 5), 'oval': (4,), 'grad': (4,)}.get(k)
    if need and len(p) not in need:
        return f'{k} needs {" or ".join(map(str, need))} numbers'
    if k in ('poly', 'line') and (len(p) < 4 or len(p) % 2):
        return f'{k} needs an even number of numbers (at least two points)'
    if k == 'poly' and len(p) < 6:
        return 'poly needs at least three points'
    if not _colour(s.get('c')):
        return f'bad colour {s.get("c")!r}'
    if k == 'grad' and not _colour(s.get('c2')):
        return f'bad colour c2 {s.get("c2")!r}'
    if k == 'line' and not (isinstance(s.get('w'), (int, float)) and s['w'] > 0):
        return 'line needs a width w above 0'
    return None


def check(root, errors, warnings):
    """Validates content/busy_scenes.json. Returns (pack entry or None, report lines)."""
    path = os.path.join(root, 'content', 'busy_scenes.json')
    if not os.path.exists(path):
        warnings.append('content/busy_scenes.json is missing: Busy picture has no scenes')
        return None, []
    try:
        data = json.load(open(path, encoding='utf-8'))
    except ValueError as e:
        errors.append(f'busy_scenes.json: not valid JSON ({e})')
        return None, []
    out = []
    seen = set()
    for i, sc in enumerate(data.get('scenes', [])):
        sid = str(sc.get('id', '')).strip()
        where = f'busy_scenes.json scene {i + 1} ({sid or "no id"})'
        if not sid or sid in seen:
            errors.append(f'{where}: needs a unique id')
        seen.add(sid)
        if not str(sc.get('name', '')).strip():
            errors.append(f'{where}: no name')
        w = sc.get('width')
        if not isinstance(w, (int, float)) or not 100 <= w <= 400:
            errors.append(f'{where}: width must be 100 to 400 units')
            w = 240
        for j, s in enumerate(sc.get('back', [])):
            prob = _shape_problem(s)
            if prob:
                errors.append(f'{where} back shape {j + 1}: {prob}')
        spots = sc.get('spots', [])
        if len(spots) != SPOTS:
            errors.append(f'{where}: needs exactly {SPOTS} hiding places (found {len(spots)})')
        for j, sp in enumerate(spots):
            x, y, s = sp.get('x'), sp.get('y'), sp.get('s')
            if not all(isinstance(v, (int, float)) for v in (x, y, s)) or not (0 <= x <= w and 0 <= y <= 100 and 8 <= s <= 20):
                errors.append(f'{where} spot {j + 1}: x, y must be inside the scene and s 8 to 20')
            if not sp.get('cover'):
                errors.append(f'{where} spot {j + 1}: nothing covers the picture')
            for k, c in enumerate(sp.get('cover', [])):
                prob = _shape_problem(c)
                if prob:
                    errors.append(f'{where} spot {j + 1} cover shape {k + 1}: {prob}')
        out.append({'id': sid, 'name': sc.get('name', ''), 'width': w, 'back': sc.get('back', []), 'spots': spots})
    if not out:
        errors.append('busy_scenes.json: no scenes')
    lines = ['## Busy picture scenes', '', ', '.join(f'{s["id"]} ({len(s["back"])} shapes, {len(s["spots"])} hiding places)' for s in out), '']
    return out, lines

# ---------------------------------------------------------------- drawing previews and the game picture


def _rgba(c):
    c = c.lstrip('#')
    return tuple(int(c[i:i + 2], 16) for i in (0, 2, 4)) + ((int(c[6:8], 16),) if len(c) == 8 else (255,))


def draw(img, shapes, k, ox=0.0, oy=0.0):
    """Draws shapes onto a PIL RGBA image at k pixels per unit, offset by (ox, oy) units."""
    from PIL import Image, ImageDraw
    for s in shapes:
        layer = Image.new('RGBA', img.size, (0, 0, 0, 0))
        d = ImageDraw.Draw(layer)
        p = s['p']
        col = _rgba(s['c'])
        X = lambda v: (v + ox) * k
        Y = lambda v: (v + oy) * k
        if s['k'] == 'rect':
            r = p[4] * k if len(p) > 4 else 0
            d.rounded_rectangle([X(p[0]), Y(p[1]), X(p[0] + p[2]), Y(p[1] + p[3])], radius=r, fill=col)
        elif s['k'] == 'oval':
            d.ellipse([X(p[0] - p[2]), Y(p[1] - p[3]), X(p[0] + p[2]), Y(p[1] + p[3])], fill=col)
        elif s['k'] == 'poly':
            d.polygon([(X(p[i]), Y(p[i + 1])) for i in range(0, len(p), 2)], fill=col)
        elif s['k'] == 'line':
            pts = [(X(p[i]), Y(p[i + 1])) for i in range(0, len(p), 2)]
            wd = max(1, int(s['w'] * k))
            d.line(pts, fill=col, width=wd, joint='curve')
            for pt in (pts[0], pts[-1]):
                d.ellipse([pt[0] - wd / 2, pt[1] - wd / 2, pt[0] + wd / 2, pt[1] + wd / 2], fill=col)
        elif s['k'] == 'grad':
            top, bot = col, _rgba(s['c2'])
            y0, y1 = int(Y(p[1])), int(Y(p[1] + p[3]))
            for yy in range(y0, y1):
                t = (yy - y0) / max(1, y1 - y0 - 1)
                cc = tuple(int(top[i] + (bot[i] - top[i]) * t) for i in range(4))
                d.line([(X(p[0]), yy), (X(p[0] + p[2]), yy)], fill=cc)
        img.alpha_composite(layer)


def render(scene, k=6, pictures=None, found=()):
    """The whole scene as a PIL image; pictures maps spot index to a word picture file to put in that spot."""
    from PIL import Image, ImageDraw
    S = 2
    img = Image.new('RGBA', (int(scene['width'] * k * S), int(100 * k * S)), (255, 255, 255, 255))
    draw(img, scene['back'], k * S)
    for i, sp in enumerate(scene['spots']):
        pic = (pictures or {}).get(i)
        if pic is None:
            draw(img, sp['cover'], k * S)
            continue
        size = int(sp['s'] * k * S)
        st = Image.new('RGBA', (size, size), (0, 0, 0, 0))
        m = Image.new('L', (size, size), 0)
        ImageDraw.Draw(m).ellipse([0, 0, size - 1, size - 1], fill=255)
        ImageDraw.Draw(st).ellipse([0, 0, size - 1, size - 1], fill=(255, 255, 255, 255))
        word = Image.open(pic).convert('RGBA').resize((int(size * 0.8), int(size * 0.8)))
        st.alpha_composite(word, (int(size * 0.1), int(size * 0.1)))
        st.putalpha(m)
        st = st.rotate(-sp.get('r', 0), resample=Image.BICUBIC)
        lift = sp['s'] * 0.45 * k * S if i in found else 0
        pos = (int(sp['x'] * k * S - size / 2), int(sp['y'] * k * S - size / 2 - lift))
        if i in found:
            draw(img, sp['cover'], k * S)
            img.alpha_composite(st, pos)
        else:
            img.alpha_composite(st, pos)
            draw(img, sp['cover'], k * S)
    return img.resize((img.width // S, img.height // S), Image.LANCZOS)


def build(preview=False):
    data = {'note': 'Made by tools/busy_scenes.py --build. Each scene is 100 units tall; see that file for the format.', 'scenes': scenes()}
    with open(PATH, 'w', encoding='utf-8') as f:
        json.dump(data, f, separators=(',', ':'))
        f.write('\n')
    print(f'Wrote {os.path.relpath(PATH, ROOT)} ({os.path.getsize(PATH) // 1024} KB)')
    if preview:
        out = os.path.join(ROOT, 'content', 'build')
        os.makedirs(out, exist_ok=True)
        images = os.path.join(ROOT, 'content', 'assets', 'images')
        words = sorted(f for f in os.listdir(images) if f.startswith('W'))
        for n, sc in enumerate(data['scenes']):
            pics = {i: os.path.join(images, words[(n * 12 + i) * 7 % len(words)]) for i in range(SPOTS)}
            render(sc, 6, pics, found={0, 5}).convert('RGB').save(os.path.join(out, f'busy_{sc["id"]}.png'))
            render(sc, 6).convert('RGB').save(os.path.join(out, f'busy_{sc["id"]}_empty.png'))
        print('Previews in content/build/busy_*.png')


def art():
    """game_busy.webp: a corner of the park with a magnifying glass, 512 x 512 on white like the other game pictures."""
    from PIL import Image, ImageDraw
    sc = park()
    k = 512 / 62
    img = render(sc, k, {6: os.path.join(ROOT, 'content', 'assets', 'images', 'W0011.webp'), 7: os.path.join(ROOT, 'content', 'assets', 'images', 'W0040.webp')})
    x0 = int(96 * k)
    crop = img.crop((x0, int(38 * k), x0 + 512, int(38 * k) + 512)).convert('RGBA')
    S = 2
    big = crop.resize((1024, 1024), Image.LANCZOS)
    d = ImageDraw.Draw(big)
    cx, cy, r = 600, 470, 230
    d.line([(cx + r * 0.68, cy + r * 0.68), (cx + r * 1.45, cy + r * 1.45)], fill=(122, 82, 48, 255), width=70)
    d.ellipse([cx - r - 26, cy - r - 26, cx + r + 26, cy + r + 26], fill=(255, 182, 39, 255))
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(220, 243, 255, 140))
    d.ellipse([cx - r * 0.6, cy - r * 0.7, cx - r * 0.2, cy - r * 0.35], fill=(255, 255, 255, 170))
    mask = Image.new('L', big.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, 1023, 1023], radius=180, fill=255)
    out = Image.new('RGBA', big.size, (255, 255, 255, 255))
    out.paste(big, (0, 0), mask)
    out = out.resize((512, 512), Image.LANCZOS).convert('RGB')
    path = os.path.join(ROOT, 'content', 'assets', 'images', 'game_busy.webp')
    out.save(path, 'WEBP', quality=88)
    print(f'Wrote {os.path.relpath(path, ROOT)}')


if __name__ == '__main__':
    args = sys.argv[1:]
    if '--build' in args or '--preview' in args:
        build('--preview' in args)
    if '--art' in args:
        art()
    if not args:
        print(__doc__)
