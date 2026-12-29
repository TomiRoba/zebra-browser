"""Логотип «Зебры»: буква Z с ушками.

Рисунок задан в клетке 100x100; те же числа стоят в src/org/zebra/Zebra.java.
BACK и FRONT переведены в координаты логотипа основы: чёрная кайма (видна на светлом фоне)
и белая зебра с вырезанными глазами и полосами.
"""
from math import atan2, cos, hypot, pi, radians, sin

Z = [(29, 37), (71, 37), (29, 79), (71, 79)]
WIDTH = 18
EARS = [(36, 20, -14), (64, 20, 14)]        # центр и наклон
EAR = (5.5, 11)
EYES, EYE = [(42, 37), (58, 37)], 3.6
STRIPES, STRIPE = [((41.5, 53.5), (51, 63)), ((33.5, 61.5), (43, 71))], 4
CENTER = (50, 48.5)
LOGO, LOGO_SCALE = (520.5, 518.3), 8.0      # середина и масштаб в координатах основы
RIM = 3


def _ellipse(x, y, a, b, turn=0, n=32):
    t = radians(turn)
    return [(x + a * cos(i * 2 * pi / n) * cos(t) - b * sin(i * 2 * pi / n) * sin(t),
             y + a * cos(i * 2 * pi / n) * sin(t) + b * sin(i * 2 * pi / n) * cos(t)) for i in range(n)]


def _capsule(p, q, r, n=14):
    a = atan2(q[1] - p[1], q[0] - p[0])
    end = lambda c, start: [(c[0] + r * cos(start + pi * i / n), c[1] + r * sin(start + pi * i / n)) for i in range(n + 1)]
    return end(q, a - pi / 2) + end(p, a + pi / 2)


def _outline(line, r, n=14):
    """Контур толстой ломаной одним многоугольником: наложения частей закрасили бы вырезы."""
    def side(points):
        out = []
        for i, (p, q) in enumerate(zip(points, points[1:])):
            a = atan2(q[1] - p[1], q[0] - p[0])
            if i + 2 < len(points):
                b = atan2(points[i + 2][1] - q[1], points[i + 2][0] - q[0])
                turn = (b - a + pi) % (2 * pi) - pi
            else:
                turn = pi                               # закруглённый конец
            if turn > 0:                                # внешняя сторона поворота: дуга
                out += [(q[0] + r * cos(a - pi / 2 + turn * k / n), q[1] + r * sin(a - pi / 2 + turn * k / n)) for k in range(n + 1)]
            else:                                       # внутренняя: одна точка пересечения
                mid, reach = a - pi / 2 + turn / 2, r / cos(turn / 2)
                out.append((q[0] + reach * cos(mid), q[1] + reach * sin(mid)))
        return out
    return side(line) + side(line[::-1])


def body(rim=0):
    return [_outline(Z, WIDTH / 2 + rim)] + [_ellipse(x, y, EAR[0] + rim, EAR[1] + rim, turn) for x, y, turn in EARS]


def holes():
    return [_ellipse(x, y, EYE, EYE) for x, y in EYES] + [_capsule(p, q, STRIPE / 2) for p, q in STRIPES]


def glints():
    return [_ellipse(x + EYE * 0.32, y - EYE * 0.35, EYE * 0.32, EYE * 0.32, n=16) for x, y in EYES]


def _notched(outline):
    """Полосы выходят за край буквы, поэтому это не дырки, а выемки в её контуре."""
    for p, q in STRIPES:
        size = hypot(q[0] - p[0], q[1] - p[1])
        u, r = ((q[0] - p[0]) / size, (q[1] - p[1]) / size), STRIPE / 2
        v = (-u[1], u[0])                               # вдоль края
        along = lambda c: (c[0] - p[0]) * v[0] + (c[1] - p[1]) * v[1]
        depth = lambda c: (c[0] - p[0]) * u[0] + (c[1] - p[1]) * u[1]
        for i, (a, b) in enumerate(zip(outline, outline[1:] + outline[:1])):
            if abs(depth(a) - depth(b)) < 0.01 and abs(depth(a)) < 1 and min(along(a), along(b)) < -r and max(along(a), along(b)) > r:
                turn = atan2(u[1], u[0])
                cap = [(q[0] + r * cos(turn + pi / 2 - pi * k / 14), q[1] + r * sin(turn + pi / 2 - pi * k / 14)) for k in range(15)]
                edge = lambda s: (p[0] + u[0] * depth(a) + v[0] * r * s, p[1] + u[1] * depth(a) + v[1] * r * s)
                notch = [edge(1), *cap, edge(-1)]
                outline = outline[:i + 1] + (notch if along(a) > 0 else notch[::-1]) + outline[i + 1:]
                break
        else:
            raise ValueError("полоса не попала на край буквы")
    return outline


def _svg(polygons):
    place = lambda p: " ".join(f"{LOGO[i] + (p[i] - CENTER[i]) * LOGO_SCALE:.1f}" for i in (0, 1))
    return " ".join("M " + " L ".join(place(p) for p in poly) + " Z" for poly in polygons)


# Вырезы идут в обратную сторону: при заливке nonzero они остаются прозрачными.
BACK = _svg(body(RIM))
_letter, *_ears = body()
FRONT = _svg([_notched(_letter), *_ears] + [h[::-1] for h in holes()[:len(EYES)]] + glints())
