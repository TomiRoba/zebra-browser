"""Рисует иконки «Зебры» и «Ластика»."""
from PIL import Image, ImageDraw, ImageChops

import leaf

N = 1728  # 16x от 108dp
SCALE = 50 / 661  # высота листка 50dp, влезает в круг


def _fit(points):
    """Из координат логотипа в центр полотна 108x108dp."""
    k = N / 108
    return [((54 + (x - 520) * SCALE) * k, (54 + (y - 518) * SCALE) * k) for x, y in points]


def glyph():
    """Маска листка (255 = чернила)."""
    m = Image.new("L", (N, N), 0)
    d = ImageDraw.Draw(m)
    for part in leaf.silhouette():
        d.polygon(_fit(part), fill=255)
    for part in leaf.stripes():
        d.polygon(_fit(part), fill=0)
    return m


def foreground():
    im = Image.new("RGBA", (N, N), "white")
    im.paste((0, 0, 0, 255), (0, 0), glyph())
    return im


def monochrome():
    im = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    im.putalpha(glyph())
    return im


def legacy(round_):
    """Старый формат: видимая часть 72dp из 108 плюс маска формы."""
    a = N // 6
    im = foreground().crop((a, a, N - a, N - a))
    mask = Image.new("L", im.size, 0)
    d = ImageDraw.Draw(mask)
    box = (0, 0, im.width - 1, im.height - 1)
    d.ellipse(box, fill=255) if round_ else d.rounded_rectangle(box, im.width // 5, fill=255)
    im.putalpha(ImageChops.multiply(im.getchannel("A"), mask))
    return im


def eraser(size):
    im = Image.new("RGBA", (512, 512), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle((0, 0, 511, 511), 100, fill="white")
    d.polygon([(90, 290), (290, 90), (420, 220), (220, 420), (160, 420), (90, 350)], fill="black")
    d.polygon([(118, 318), (190, 246), (264, 320), (208, 392), (172, 392), (118, 338)], fill="white")
    d.rectangle((90, 404, 430, 424), fill="black")
    return im.resize((size, size), Image.LANCZOS)


if __name__ == "__main__":
    import os
    os.makedirs("work", exist_ok=True)
    sheet = Image.new("RGB", (1300, 320), "#888")
    for i, im in enumerate((legacy(True), legacy(False), monochrome(), eraser(256))):
        im = im.resize((256, 256), Image.LANCZOS)
        sheet.paste(im, (30 + i * 310, 32), im)
    sheet.save("work/icons.png")
