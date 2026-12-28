#!/usr/bin/env python3
"""Draws the tinykey app icon (1024x1024, opaque) into App/Assets.xcassets. Needs numpy and Pillow."""
import os

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

S, SS = 1024, 4                       # output size, supersampling for smooth bar edges
MINT, CYAN = np.array([61, 219, 158], np.float32), np.array([51, 199, 242], np.float32)
HEIGHTS = [0.26, 0.46, 0.64, 0.40, 0.22]   # same as LogoMark in App/UI.swift
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "App", "Assets.xcassets",
                   "AppIcon.appiconset", "icon-1024.png")

y, x = np.mgrid[0:S, 0:S].astype(np.float32) / S

# background: deep ink, a little lighter toward the top-left, with a faint mint glow in the middle
t = np.clip(0.65 * y + 0.35 * x, 0, 1)[..., None]
bg = np.array([24, 29, 40], np.float32) * (1 - t) + np.array([7, 9, 13], np.float32) * t
d = np.sqrt((x - 0.5) ** 2 + (y - 0.5) ** 2)
bg += np.exp(-(d / 0.32) ** 2)[..., None] * MINT * 0.14
img = Image.fromarray(np.clip(bg, 0, 255).astype(np.uint8), "RGB")

# five rounded bars
W = S * SS
bw, gap = 0.088 * W, 0.058 * W
x0 = (W - (len(HEIGHTS) * bw + (len(HEIGHTS) - 1) * gap)) / 2
big = Image.new("L", (W, W), 0)
draw = ImageDraw.Draw(big)
for i, h in enumerate(HEIGHTS):
    left = x0 + i * (bw + gap)
    draw.rounded_rectangle([left, W / 2 - h * W / 2, left + bw, W / 2 + h * W / 2], radius=bw / 2, fill=255)
mask = big.resize((S, S), Image.LANCZOS)

# soft glow under the bars, then the bars in a mint -> cyan gradient
glow = mask.filter(ImageFilter.GaussianBlur(34)).point(lambda v: int(v * 0.55))
img = Image.composite(Image.new("RGB", (S, S), tuple(int(c) for c in MINT)), img, glow)
g = np.clip(0.75 * (x - 0.3) / 0.4 + 0.25 * (y - 0.3) / 0.4, 0, 1)[..., None]
grad = Image.fromarray((MINT * (1 - g) + CYAN * g).astype(np.uint8), "RGB")
img.paste(grad, (0, 0), mask)

img.save(OUT)
print("wrote", os.path.normpath(OUT))
