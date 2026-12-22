#!/usr/bin/env python3
"""Build alpha sprite sheets from 帅哥's real animated avatar videos.

Source: ~/workspace/avatars/avatar-1797135260231641991-2-*-rgba.webm
(green-screen keyed renders). Output: res/drawable-nodpi/sprite_<state>.png
Grid 10 cols, frame 128x160, 24fps (every frame of the 5s/24fps source, v2.6 smoother).
Also dumps preview frames to /tmp/sprite_preview for preview_v25.py.
"""
import os, subprocess, tempfile
from PIL import Image
import numpy as np

SRC = os.path.expanduser("~/workspace/avatars")
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "res/drawable-nodpi")
PREVIEW = "/tmp/sprite_preview"
STATES = {
    "idle": "attempt-257a32ffb231",
    "working": "working-attempt-9732067b5255",
    "waking": "waking-attempt-626d3551516c",
    "making": "making_something-attempt-b3c8bf568cc4",
    "milestone": "milestone_level_up-attempt-310376841e29",
}
FW, FH, COLS = 128, 160, 10
FPS = 24  # v2.6: every source frame, silky playback


def key_green(im):
    """Chroma-key green screen -> RGBA with despill + soft edge (numpy)."""
    a = np.asarray(im.convert("RGB")).astype(np.int16)
    r, g, b = a[..., 0], a[..., 1], a[..., 2]
    dom = g - np.maximum(r, b)
    alpha = np.where(dom > 60, 0, np.where(dom > 18,
                     (255 * (60 - dom) / 42).astype(np.int16), 255))
    g2 = np.where((alpha > 0) & (g > np.maximum(r, b)), np.maximum(r, b), g)
    out = np.dstack([r, g2, b, alpha]).astype(np.uint8)
    return Image.fromarray(out, "RGBA")


def build(state, suffix):
    src = os.path.join(SRC, f"avatar-1797135260231641991-2-{suffix}-rgba.webm")
    with tempfile.TemporaryDirectory() as td:
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", src,
                        "-vf", f"fps={FPS}", os.path.join(td, "f%03d.png")],
                       check=True)
        names = sorted(os.listdir(td))
        frames = [key_green(Image.open(os.path.join(td, n))) for n in names]
    if state == "working":
        # v2.6 fix: gray desktop strip at bottom of source frames.
        for i, f in enumerate(frames):
            a = np.asarray(f).copy()
            bot = a[int(f.height * 0.82):].astype(np.int16)
            gray = (bot[..., :3].max(2) - bot[..., :3].min(2) < 14) & \
                   (bot[..., 0] > 70) & (bot[..., 0] < 190)
            bot[..., 3] = np.where(gray, 0, bot[..., 3])
            a[int(f.height * 0.82):] = bot.astype(np.uint8)
            frames[i] = Image.fromarray(a, "RGBA")
    # union bbox of opaque pixels -> stable crop, no jitter
    box = None
    for f in frames:
        bb = f.getchannel("A").point(lambda a: 255 if a > 40 else 0).getbbox()
        if bb:
            box = bb if box is None else (min(box[0], bb[0]), min(box[1], bb[1]),
                                          max(box[2], bb[2]), max(box[3], bb[3]))
    pad = 6
    box = (max(0, box[0] - pad), max(0, box[1] - pad),
           min(480, box[2] + pad), min(480, box[3] + pad))
    if state == "working":
        box = (box[0], box[1], box[2], min(box[3], 432))  # above desk edge
    rows = (len(frames) + COLS - 1) // COLS
    sheet = Image.new("RGBA", (COLS * FW, rows * FH), (0, 0, 0, 0))
    os.makedirs(PREVIEW, exist_ok=True)
    for i, f in enumerate(frames):
        crop = f.crop(box)
        crop.thumbnail((FW, FH), Image.LANCZOS)
        cell = Image.new("RGBA", (FW, FH), (0, 0, 0, 0))
        cell.alpha_composite(crop, ((FW - crop.width) // 2, FH - crop.height))
        sheet.alpha_composite(cell, ((i % COLS) * FW, (i // COLS) * FH))
        cell.save(os.path.join(PREVIEW, f"{state}_{i:02d}.png"))
    # quantize with alpha preserved to keep APK small
    q = sheet.quantize(colors=128, method=Image.FASTOCTREE)
    path = os.path.join(OUT, f"sprite_{state}.png")
    q.save(path, optimize=True)
    print(state, len(frames), "frames crop", box, os.path.getsize(path) // 1024, "KB")


if __name__ == "__main__":
    for s, suf in STATES.items():
        build(s, suf)
