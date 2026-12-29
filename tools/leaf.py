"""Логотип «Зебры»: чёрный лист с белыми полосами между прожилками.

Координаты общие с кодом основы: черешок в точке (235, 840.7), верх листа справа.
"""
from math import hypot, pi, sin

STEM, TIP = (235.0, 840.7), (806.0, 196.0)
WIDTH, BOW, STRIPES = 205.0, -34.0, 7
_len = hypot(TIP[0] - STEM[0], TIP[1] - STEM[1])
_ax = ((TIP[0] - STEM[0]) / _len, (TIP[1] - STEM[1]) / _len)
_n = (-_ax[1], _ax[0])


def _half(t):
    return WIDTH * max(0.0, sin(pi * t ** 0.88)) ** 0.85


def _point(t, across):
    """t вдоль листа (0..1), across поперёк в единицах полуширины (-1..1)."""
    side = across * _half(t) + BOW * sin(pi * t)
    d = t * _len
    return STEM[0] + _ax[0] * d + _n[0] * side, STEM[1] + _ax[1] * d + _n[1] * side


def silhouette():
    ts = [i / 60 for i in range(61)]
    return [[_point(t, 1) for t in ts] + [_point(t, -1) for t in reversed(ts)]]


def stripes():
    """Клинья: у края широкие, к середине сужаются, стороны сдвинуты через одну."""
    out, step = [], 0.80 / STRIPES
    for side in (1, -1):
        for i in range(STRIPES):
            mid = 0.075 + step * (i + (0.25 if side > 0 else 0.62))
            lean, outer, inner = 0.13, step * 0.36, step * 0.13
            edge = lambda s, sign: (min(0.985, mid + lean * s ** 1.3 + sign * (inner + (outer - inner) * s)), side * s)
            ss = [0.09 + 0.80 * k / 10 for k in range(11)]
            low = [_point(*edge(s, -1)) for s in ss]
            high = [_point(*edge(s, 1)) for s in ss]
            out.append(low + high[::-1])
    return out


def svg(polygons):
    return " ".join("M " + " L ".join(f"{x:.1f} {y:.1f}" for x, y in p) + " Z" for p in polygons)


BACK, FRONT = svg(silhouette()), svg(stripes())

# Слово «zebra» одной линией (единицы шрифта, ось Y вверх).
_E = "A 310 405 0 0 1"
WORD = " ".join([
    "M 95 905 H 575 L 115 95 H 595",
    f"M 885 500 H 1505 {_E} 885 500 {_E} 1432 240",
    f"M 1795 1480 V 0 M 1795 500 {_E} 2415 500 {_E} 1795 500".replace("A 310 405 0 0 1 2415", "A 310 405 0 0 0 2415").replace("A 310 405 0 0 1 1795", "A 310 405 0 0 0 1795"),
    "M 2705 1000 V 0 M 2705 500 A 330 405 0 0 0 3035 905",
    f"M 3235 500 A 310 405 0 0 0 3855 500 A 310 405 0 0 0 3235 500 M 3855 1000 V 0",
])
