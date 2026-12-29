"""Свои ресурсы «Зебры»: папка res (виджет поиска) и заставка.

Заставка при запуске: вместо значка приложения Android сразу показывает появляющуюся зебру.

Анимация и тема собираются aapt2 в отдельный пакет ресурсов 0x80, который дописывается
к таблице основы: номера её собственных ресурсов при этом не меняются.
"""
import re
import shutil
import subprocess
import zipfile

import restable
import zebra

PACKAGE_ID = 0x80
SIZE = 288              # dp, размер значка заставки в Android
SCALE = 0.1405 * zebra.LOGO_SCALE   # подобрано по телефону: как логотип, который потом рисует приложение
NUDGE = (1.4, 0.9)      # dp, там же приложение рисует свой логотип
EASE = '<pathInterpolator android:pathData="M 0 0 C 0.165 0.84 0.44 1 1 1"/>'
DRAW, EARS, EYES, POP, BLINK = 700, 300, 620, 260, 1050     # как в Zebra.java


def _animator(prop, start, end, duration, delay=0, extra=""):
    return (f'<objectAnimator android:propertyName="{prop}" android:valueFrom="{start}" android:valueTo="{end}" '
            f'android:valueType="floatType" android:duration="{duration}" android:startOffset="{delay}" {extra}>'
            f'<aapt:attr name="android:interpolator">{EASE}</aapt:attr></objectAnimator>')


def _target(name, *animators):
    return (f'<target android:name="{name}"><aapt:attr name="android:animation"><set>{"".join(animators)}'
            "</set></aapt:attr></target>")


def _circle(x, y, a, b):
    return f"M {x - a} {y} a {a} {b} 0 1 0 {2 * a} 0 a {a} {b} 0 1 0 {-2 * a} 0 Z"


def _line(name, points, width, color):
    path = "M " + " L ".join(f"{x} {y}" for x, y in points)
    return (f'<path android:name="{name}" android:pathData="{path}" android:strokeColor="{color}" android:strokeWidth="{width}" '
            'android:strokeLineCap="round" android:strokeLineJoin="round" android:trimPathEnd="0"/>')


def drawable():
    white, black = "#FFFFFFFF", "#FF000000"
    shapes, targets = [_line("letter", zebra.Z, zebra.WIDTH, white)], [_target("letter", _animator("trimPathEnd", 0, 1, DRAW))]
    for i, (x, y, turn) in enumerate(zebra.EARS):
        a, b = zebra.EAR
        shapes.append(f'<group android:name="ear{i}" android:translateX="{x}" android:translateY="{y}" android:pivotY="{b}" '
                      f'android:rotation="{turn}" android:scaleX="0" android:scaleY="0">'
                      f'<path android:fillColor="{white}" android:pathData="{_circle(0, 0, a, b)}"/></group>')
        delay = EARS + 80 * i
        targets.append(_target(f"ear{i}", _animator("scaleX", 0, 1, POP, delay), _animator("scaleY", 0, 1, POP, delay)))
    for i, points in enumerate(zebra.STRIPES):
        shapes.append(_line(f"stripe{i}", points, zebra.STRIPE, black))
        targets.append(_target(f"stripe{i}", _animator("trimPathEnd", 0, 1, POP, EYES + 60 * i)))
    e = zebra.EYE
    for i, (x, y) in enumerate(zebra.EYES):
        shapes.append(f'<group android:name="eye{i}" android:pivotX="{x}" android:pivotY="{y}" android:scaleX="0">'
                      f'<path android:fillColor="{black}" android:pathData="{_circle(x, y, e, e)}"/>'
                      f'<path android:fillColor="{white}" android:pathData="{_circle(x + e * 0.32, y - e * 0.35, e * 0.32, e * 0.32)}"/></group>')
        targets.append(_target(f"eye{i}", _animator("scaleX", 0, 1, POP, EYES), _animator(
            "scaleY", 1, 0.1, 130, BLINK, 'android:repeatCount="1" android:repeatMode="reverse"')))
    shift = [SIZE / 2 + n - c * SCALE for c, n in zip(zebra.CENTER, NUDGE)]
    return f"""<?xml version="1.0" encoding="utf-8"?>
<animated-vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt">
<aapt:attr name="android:drawable">
<vector android:width="{SIZE}dp" android:height="{SIZE}dp" android:viewportWidth="{SIZE}" android:viewportHeight="{SIZE}">
<group android:translateX="{shift[0]:.2f}" android:translateY="{shift[1]:.2f}" android:scaleX="{SCALE}" android:scaleY="{SCALE}">
{"".join(shapes)}
</group></vector></aapt:attr>
{"".join(targets)}
</animated-vector>"""


def icon():
    """Зебра одним цветом для виджета."""
    return ('<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" '
            'android:viewportWidth="660" android:viewportHeight="660"><group android:translateX="-190.5" android:translateY="-188.3">'
            f'<path android:fillColor="#FFFFFFFF" android:pathData="{zebra.FRONT}"/></group></vector>')


STYLE = """<?xml version="1.0" encoding="utf-8"?>
<resources><style name="ZebraLaunch" parent="@android:style/Theme">
<item name="android:windowSplashScreenBackground">@android:color/black</item>
<item name="android:windowSplashScreenAnimatedIcon">@drawable/zebra_splash</item>
<item name="android:windowSplashScreenAnimationDuration">1000</item>
</style></resources>"""


def build(work, aapt2, android_jar, parent):
    """Возвращает файлы, таблицу ресурсов, номер темы (наследует тему parent основы) и манифест с компонентами."""
    res = work / "res"
    shutil.copytree("res", res)
    manifest = work / "AndroidManifest.xml"
    shutil.move(res / "AndroidManifest.xml", manifest)
    for sub, name, text in (("drawable", "zebra_splash", drawable()), ("drawable", "ic_zebra", icon()), ("values", "styles", STYLE)):
        (res / sub).mkdir(parents=True, exist_ok=True)
        (res / sub / f"{name}.xml").write_text(text, encoding="utf-8")

    def run(*cmd):
        r = subprocess.run([str(c) for c in cmd], capture_output=True, text=True, errors="replace")
        if r.returncode:
            raise SystemExit(f"aapt2: {r.stderr[-2000:]}")
        return r.stdout

    run(aapt2, "compile", "--dir", res, "-o", work / "res.zip")
    run(aapt2, "link", "-I", android_jar, "--manifest", manifest, "--package-id", hex(PACKAGE_ID), "--min-sdk-version", "31",
        "--java", work / "java", "--custom-package", "org.zebra",
        "-o", work / "splash.apk", work / "res.zip")
    style = int(re.search(r"resource (0x\w+) style/ZebraLaunch", run(aapt2, "dump", "resources", work / "splash.apk"))[1], 16)
    with zipfile.ZipFile(work / "splash.apk") as z:
        table = z.read("resources.arsc")
        files = {n: z.read(n) for n in z.namelist() if n.startswith("res/")}
        components = z.read("AndroidManifest.xml")
    return files, restable.set_parent(table, style, parent), style, components
