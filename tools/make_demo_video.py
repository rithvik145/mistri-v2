"""Turn the frames written by DemoVideoFrames.kt into an MP4 with captions.

Usage: python3 tools/make_demo_video.py <frames_dir> <out.mp4>
Needs Pillow and ffmpeg.
"""
import json, os, subprocess, sys, tempfile, textwrap
from PIL import Image, ImageDraw, ImageFont

W, H = 720, 1600          # output size (even numbers for h264)
CAP_H = 230               # caption bar height
FPS = 10
BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
REG = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
BG = (18, 22, 28)

def font(path, size): return ImageFont.truetype(path, size)

def card(lines, sub):
    img = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(img)
    y = 520
    for text, size, bold in lines:
        f = font(BOLD if bold else REG, size)
        for line in textwrap.wrap(text, 30 if size > 40 else 40):
            w = d.textlength(line, font=f)
            d.text(((W - w) / 2, y), line, font=f, fill=(240, 240, 240))
            y += size + 14
        y += 24
    f = font(REG, 26)
    y = max(y + 40, 1100)
    for line in textwrap.wrap(sub, 44):
        w = d.textlength(line, font=f)
        d.text(((W - w) / 2, y), line, font=f, fill=(255, 196, 0))
        y += 38
    return img

def framed(path, caption, step, total):
    shot = Image.open(path).convert("RGB")
    h = H - CAP_H
    scale = min(W / shot.width, h / shot.height)
    shot = shot.resize((int(shot.width * scale), int(shot.height * scale)), Image.LANCZOS)
    img = Image.new("RGB", (W, H), BG)
    img.paste(shot, ((W - shot.width) // 2, 0))
    d = ImageDraw.Draw(img)
    d.rectangle([0, h, W, H], fill=BG)
    f = font(REG, 27)
    y = h + 22
    for line in textwrap.wrap(caption, 46)[:4]:
        d.text((24, y), line, font=f, fill=(245, 245, 245))
        y += 37
    tag = font(BOLD, 20)
    label = f"SIMULATED DATA  ·  {step}/{total}"
    tw = d.textlength(label, font=tag)
    d.rounded_rectangle([W - tw - 40, H - 50, W - 12, H - 14], 8, fill=(200, 60, 20))
    d.text((W - tw - 26, H - 44), label, font=tag, fill="white")
    return img

def main(frames_dir, out):
    caps = json.load(open(os.path.join(frames_dir, "captions.json")))
    tmp = tempfile.mkdtemp()
    seq = []
    def add(img, seconds):
        p = os.path.join(tmp, f"s{len(seq):04d}.png"); img.save(p); seq.append((p, seconds))
    add(card([("Mistri 3.0", 64, True), ("How it works: a walkthrough", 36, False)],
             "This is the real app code running on a computer with simulated vibration data. "
             "It was not recorded on a phone. Shop names and numbers are made-up examples."), 5)
    for i, c in enumerate(caps, 1):
        add(framed(os.path.join(frames_dir, c["file"]), c["caption"], i, len(caps)), c["seconds"])
    add(card([("Screening tool, not a certified diagnosis", 40, True)],
             "Phone sensors sample at about 100–500 Hz, so the app only sees vibration up to half "
             "of that rate. It shows the rate it measured. Test on real machines before relying on it."), 5)
    lst = os.path.join(tmp, "list.txt")
    with open(lst, "w") as f:
        for p, s in seq: f.write(f"file '{p}'\nduration {s}\n")
        f.write(f"file '{seq[-1][0]}'\n")
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "concat", "-safe", "0", "-i", lst,
                    "-vf", f"fps={FPS},format=yuv420p", "-c:v", "libx264", "-crf", "23",
                    "-movflags", "+faststart", out], check=True)

if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
