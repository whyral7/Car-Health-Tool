"""Crops the renders alike, fades their shadows at the edges, and writes the pictures and CarPictures.kt for the app.

    pip install pillow numpy
    python pack.py <folder with <body>_hero0, <body>_hero1 and <body>_top0 as .png and .log> <app/src/main folder>
"""
import re
import sys

import numpy as np
from PIL import Image

src, main = sys.argv[1:3]
BODIES = dict(hatchback='HATCHBACK', sedan='SEDAN', suv5='SUV5', suv7='SUV7')
CROP = dict(hero=(.02, .08, .92, .97), top=(0, 0, 1, 1))
SHADOW = dict(hero=.72, top=.34)     # soft enough for the light floor, still there on the dark one
WHEELS = ('FRONT_LEFT', 'FRONT_RIGHT', 'REAR_LEFT', 'REAR_RIGHT')


def picture(source, view, target):
    l, t, r, b = CROP[view]
    im = Image.open(source).convert('RGBA'); w, h = im.size
    a = np.asarray(im.crop((round(l*w), round(t*h), round(r*w), round(b*h)))).astype(float).copy()
    h, w = a.shape[:2]
    y, x = np.mgrid[0:h, 0:w]
    fade = np.clip(np.minimum.reduce([x, y, w - 1 - x, h - 1 - y])/(w*.09), 0, 1); fade = fade*fade*(3 - 2*fade)
    shadow = (a[..., 3] < 250) & (a[..., :3].max(-1) < 40)     # the car itself never fades
    a[..., 3] = np.where(shadow, a[..., 3]*fade*SHADOW[view], a[..., 3])
    Image.fromarray(a.astype(np.uint8)).save(target, quality=86, method=6)


def places(log, view):
    l, t, r, b = CROP[view]
    return {n: f'Offset({(float(x) - l)/(r - l):.3f}f, {(float(y) - t)/(b - t):.3f}f)' for n, x, y in re.findall(r'SPOT (\w+) (\S+) (\S+)', open(log).read())}


code = []
for name, body in BODIES.items():
    for view, lamps, end in (('hero', 0, 'hero'), ('hero', 1, 'hero_lit'), ('top', 0, 'top')):
        picture(f'{src}/{name}_{view}{lamps}.png', view, f'{main}/res/drawable-nodpi/car_{name}_{end}.webp')
    hero, top = places(f'{src}/{name}_hero0.log', 'hero'), places(f'{src}/{name}_top0.log', 'top')
    spots = ',\n            '.join(f'Area.{k} to {v}' for k, v in hero.items() if k not in WHEELS and 'LAMP' not in k)
    wheels = ',\n            '.join(f'Wheel.{k} to {top[k]}' for k in WHEELS)
    code.append(f"""    Body.{body} to CarPicture(
        R.drawable.car_{name}_hero, R.drawable.car_{name}_hero_lit, R.drawable.car_{name}_top,
        spots = mapOf(
            {spots},
        ),
        lamps = listOf({hero['LAMP_LEFT']}, {hero['LAMP_RIGHT']}),
        wheels = mapOf(
            {wheels},
        ),
    ),
""")
open(f'{main}/java/com/carhealth/obd/ui/CarPictures.kt', 'w').write("""package com.carhealth.obd.ui

import androidx.annotation.DrawableRes
import androidx.compose.ui.geometry.Offset
import com.carhealth.obd.R
import com.carhealth.obd.codes.Area
import com.carhealth.obd.data.Body
import com.carhealth.obd.health.Wheel

/** The pictures of one body type. Places are fractions of a picture's width and height. */
class CarPicture(
    @param:DrawableRes val hero: Int, @param:DrawableRes val heroLit: Int, @param:DrawableRes val top: Int,
    val spots: Map<Area, Offset>, val lamps: List<Offset>, val wheels: Map<Wheel, Offset>,
)

/** Written by art/pack.py. Do not edit by hand. */
val CAR_PICTURES = mapOf(
""" + ''.join(code) + ')\n')
