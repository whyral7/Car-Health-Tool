"""Crops the four renders alike, fades their shadows at the edges and saves them for the app.

    python pack.py <folder with hero0 hero1 top0 top1 .png and .log> <res folder>
"""
import re
import sys

import numpy as np
from PIL import Image

src, res = sys.argv[1:3]
CROP = dict(hero=(0, .04, .92, 1), top=(0, 0, 1, 1))
for view, (l, t, r, b) in CROP.items():
    for lamps, name in enumerate(('dark', 'lit')):
        im = Image.open(f'{src}/{view}{lamps}.png').convert('RGBA')
        w, h = im.size
        im = im.crop((round(l*w), round(t*h), round(r*w), round(b*h)))
        a = np.asarray(im).astype(float).copy()
        h, w = a.shape[:2]
        y, x = np.mgrid[0:h, 0:w]
        edge = np.minimum.reduce([x, y, w - 1 - x, h - 1 - y])/(w*.09)
        fade = np.clip(edge, 0, 1); fade = fade*fade*(3 - 2*fade)
        solid = a[..., 3] > 250                      # the car itself never fades
        a[..., 3] = np.where(solid, a[..., 3], a[..., 3]*fade)
        Image.fromarray(a.astype(np.uint8)).save(f'{res}/drawable-nodpi/car_{view}_{name}.webp', quality=88, method=6)
    for name, x, y in re.findall(r'SPOT (\w+) (\S+) (\S+)', open(f'{src}/{view}0.log').read()):
        print(view, name, f'{(float(x) - l)/(r - l):.3f}f, {(float(y) - t)/(b - t):.3f}f')
