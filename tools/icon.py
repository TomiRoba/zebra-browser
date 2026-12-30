"""Рисует иконки «Зебры» и «Ластика»."""
from PIL import Image, ImageDraw, ImageChops

import zebra

N = 1728  # 16x от 108dp
SCALE = 0.68  # dp на клетку рисунка: зебра с ушками влезает в круг


def _fit(points):
    """Из координат рисунка в центр полотна 108x108dp."""
    k = N / 108
    return [((54 + (x - zebra.CENTER[0]) * SCALE) * k, (54 + (y - zebra.CENTER[1]) * SCALE) * k) for x, y in points]


def glyph():
    """Маска зебры (255 = белое)."""
    m = Image.new("L", (N, N), 0)
    d = ImageDraw.Draw(m)
    for parts, value in ((zebra.body(), 255), (zebra.holes(), 0), (zebra.glints(), 255)):
        for part in parts:
            d.polygon(_fit(part), fill=value)
    return m


def foreground():
    """Передний слой: вокруг зебры прозрачно, фон задан отдельным цветом в build.py."""
    im = Image.new("RGBA", (N, N), (255, 255, 255, 0))
    im.putalpha(glyph())
    return im


def monochrome():
    im = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    im.putalpha(glyph())
    return im


def legacy(round_):
    """Старый формат: видимая часть 72dp из 108 плюс маска формы."""
    a = N // 6
    im = Image.new("RGBA", (N, N), "black")
    im.alpha_composite(foreground())
    im = im.crop((a, a, N - a, N - a))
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


def jump(size):
    """Две страницы и стрелка на следующую."""
    im = Image.new("RGBA", (512, 512), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle((0, 0, 511, 511), 100, fill="white")
    d.rounded_rectangle((80, 130, 290, 390), 36, outline="black", width=30)
    d.rounded_rectangle((210, 130, 432, 390), 36, fill="black")
    d.line((262, 260, 370, 260), fill="white", width=28)
    d.line([(325, 205), (380, 260), (325, 315)], fill="white", width=28, joint="curve")
    return im.resize((size, size), Image.LANCZOS)


def anchor(size):
    """Якорь: остаёмся на месте."""
    im = Image.new("RGBA", (512, 512), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle((0, 0, 511, 511), 100, fill="white")
    d.ellipse((206, 76, 306, 176), outline="black", width=30)
    d.line((256, 165, 256, 420), fill="black", width=34)
    d.line((176, 222, 336, 222), fill="black", width=32)
    d.arc((104, 130, 408, 434), 10, 170, fill="black", width=34)
    d.polygon([(70, 330), (110, 240), (166, 318)], fill="black")
    d.polygon([(442, 330), (402, 240), (346, 318)], fill="black")
    return im.resize((size, size), Image.LANCZOS)


if __name__ == "__main__":
    import os
    os.makedirs("work", exist_ok=True)
    sheet = Image.new("RGB", (1920, 320), "#888")
    for i, im in enumerate((legacy(True), legacy(False), monochrome(), eraser(256), jump(256), anchor(256))):
        im = im.resize((256, 256), Image.LANCZOS)
        sheet.paste(im, (30 + i * 310, 32), im)
    sheet.save("work/icons.png")
