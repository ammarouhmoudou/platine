"""Start screens for the Y1, 480x360: the still first logo, and the moments of the start animation that follows it.
Same mark and colours as BootScreen.java and Theme.java. Drawn 4x and scaled down."""
import math, os
from PIL import Image, ImageDraw, ImageFont
HERE = os.path.dirname(os.path.abspath(__file__)); K = 4; W, H = 480, 360
NOIR, BLANC = ((0, 0, 0), (237, 237, 237)), ((244, 244, 242), (10, 10, 10))
def mark(d, look, cx, cy, r, deg=165, sweep=360, button=True):
    bg, fg = look; s = r / 54; st = 11.5 * s
    box = [(cx - r - st / 2) * K, (cy - r - st / 2) * K, (cx + r + st / 2) * K, (cy + r + st / 2) * K]
    if sweep >= 360: d.ellipse(box, outline=fg, width=round(st * K))
    elif sweep > 0: d.arc(box, deg - 90, deg - 90 + sweep, fill=fg, width=round(st * K))
    if button: b = 13 * s; d.ellipse([(cx - b) * K, (cy - b) * K, (cx + b) * K, (cy + b) * K], fill=fg)
    if sweep > 0:                                          # the notch, a radial cut in the background colour
        a = math.radians(deg); ux, uy = math.sin(a), -math.cos(a); px, py = -uy, ux; h = 2.5 * s
        i, o = r - st, r + st
        d.polygon([((cx + ux * q + px * e) * K, (cy + uy * q + py * e) * K) for q, e in ((i, -h), (o, -h), (o, h), (i, h))], fill=bg)
def word(d, look, y, size=26, track=.32, n=7):
    f = ImageFont.truetype('C:/Windows/Fonts/segoeuib.ttf' if size > 60 else 'C:/Windows/Fonts/seguisb.ttf', size * K); t = 'platine'
    ws = [f.getlength(c) for c in t]; total = sum(ws) + track * size * K * 6; x = W * K / 2 - total / 2
    for i, c in enumerate(t):
        if i < n: d.text((x, y * K), c, font=f, fill=look[1], anchor='ls')
        x += ws[i] + track * size * K
def frame(look, fn):
    im = Image.new('RGB', (W * K, H * K), look[0]); fn(ImageDraw.Draw(im), look); return im.resize((W, H), Image.LANCZOS)
ease = lambda t: 1 - (1 - t) ** 3
# each design: t 0..1 -> picture; t = 0 is also the still logo that shows first, so nothing jumps when the animation begins
def a(t): return lambda d, l: mark(d, l, 240, 180, 54, 165 - 720 * (1 - ease(t)))                      # the mark spins and settles
def b(t): return lambda d, l: (mark(d, l, 240, 148, 54), word(d, l, 268, n=min(7, int(t * 9))))        # the mark, then its name
def c(t): return lambda d, l: mark(d, l, 240, 180, 54, 165, 360 * ease(t) if t < 1 else 360)           # the button, then the ring draws itself
def e(t): return lambda d, l: mark(d, l, 240, 84, 190, 165 - 360 * (1 - ease(t)))                      # a huge wheel, cut by the top edge
SETS = {'A': a, 'B': b, 'C': c, 'D': e}
if __name__ == '__main__':
    lab = ImageFont.truetype('C:/Windows/Fonts/seguisb.ttf', 30)
    for name, look in (('noir', NOIR), ('blanc', BLANC)):
        G = 24; sheet = Image.new('RGB', (70 + 4 * (W + G), 60 + 4 * (H + G)), (128, 128, 128)); d = ImageDraw.Draw(sheet)
        for j, h in enumerate(('First logo', 'Animation, start', 'Animation, middle', 'Animation, end')): d.text((70 + j * (W + G), 12), h, font=lab, fill=(255, 255, 255))
        for i, (k, fn) in enumerate(SETS.items()):
            d.text((22, 60 + i * (H + G) + H // 2), k, font=lab, fill=(255, 255, 255), anchor='lm')
            for j, t in enumerate((0, .12, .4, 1)): sheet.paste(frame(look, fn(t)), (70 + j * (W + G), 60 + i * (H + G)))
        sheet.save(os.path.join(HERE, name + '.png'))
        # moving preview: the four side by side, animation 2.5 s, then a rest
        f = ImageFont.truetype('C:/Windows/Fonts/seguisb.ttf', 22); g = 12; frames = []
        for n in range(51):
            im = Image.new('RGB', (2 * W + 3 * g, 2 * H + 3 * g), (128, 128, 128)); d = ImageDraw.Draw(im)
            for i, (k, fn) in enumerate(SETS.items()):
                x, y = g + i % 2 * (W + g), g + i // 2 * (H + g)
                im.paste(frame(look, fn(n / 50)), (x, y)); d.text((x + 14, y + H - 34), k, font=f, fill=look[1])
            frames.append(im.convert('L').quantize(16))
        frames[0].save(os.path.join(HERE, name + '.gif'), save_all=True, append_images=frames[1:], duration=[700] + [50] * 49 + [1800], loop=0)
