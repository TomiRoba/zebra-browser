"""Заставка при запуске: вместо значка приложения Android сразу показывает растущий листок.

Анимация и тема собираются aapt2 в отдельный пакет ресурсов 0x80, который дописывается
к таблице основы: номера её собственных ресурсов при этом не меняются.
"""
import re
import struct
import subprocess
import zipfile

import leaf
import restable

PACKAGE_ID = 0x80
SIZE = 288              # dp, размер значка заставки в Android
SCALE = 0.1405          # подобрано по телефону: как листок, который потом рисует приложение
CENTER = (520.5, 518.3) # середина листа
NUDGE = (1.4, 0.9)      # dp, там же приложение рисует свой листок
GROW, FIRST, STEP, OPEN = 700, 220, 45, 360
EASE = '<pathInterpolator android:pathData="M 0 0 C 0.165 0.84 0.44 1 1 1"/>'


def _animator(prop, start, end, duration, delay=0):
    return (f'<objectAnimator android:propertyName="{prop}" android:valueFrom="{start}" android:valueTo="{end}" '
            f'android:valueType="floatType" android:duration="{duration}" android:startOffset="{delay}">'
            f'<aapt:attr name="android:interpolator">{EASE}</aapt:attr></objectAnimator>')


def _target(name, *animators):
    return (f'<target android:name="{name}"><aapt:attr name="android:animation"><set>{"".join(animators)}'
            "</set></aapt:attr></target>")


def drawable():
    stripes = re.split(r" (?=M )", leaf.FRONT)
    half = len(stripes) // 2
    groups, targets = [], [_target("leaf", _animator("scaleX", 0, 1, GROW), _animator("scaleY", 0, 1, GROW),
                                   _animator("rotation", -22, 0, GROW))]
    for i in range(len(stripes)):
        path = stripes[i // 2 if i % 2 == 0 else half + i // 2]     # стороны листа чередуются
        x, y = path.split()[1:3]
        groups.append(f'<group android:name="s{i}" android:pivotX="{x}" android:pivotY="{y}" android:scaleX="0" android:scaleY="0">'
                      f'<path android:fillColor="#FFFFFFFF" android:pathData="{path}"/></group>')
        delay = FIRST + i * STEP
        targets.append(_target(f"s{i}", _animator("scaleX", 0, 1, OPEN, delay), _animator("scaleY", 0, 1, OPEN, delay)))
    shift = [SIZE / 2 + n - c * SCALE for c, n in zip(CENTER, NUDGE)]
    return f"""<?xml version="1.0" encoding="utf-8"?>
<animated-vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt">
<aapt:attr name="android:drawable">
<vector android:width="{SIZE}dp" android:height="{SIZE}dp" android:viewportWidth="{SIZE}" android:viewportHeight="{SIZE}">
<group android:translateX="{shift[0]:.2f}" android:translateY="{shift[1]:.2f}" android:scaleX="{SCALE}" android:scaleY="{SCALE}">
<group android:name="leaf" android:pivotX="{leaf.STEM[0]}" android:pivotY="{leaf.STEM[1]}" android:scaleX="0" android:scaleY="0">
{"".join(groups)}
</group></group></vector></aapt:attr>
{"".join(targets)}
</animated-vector>"""


STYLE = """<?xml version="1.0" encoding="utf-8"?>
<resources><style name="ZebraLaunch" parent="@android:style/Theme">
<item name="android:windowSplashScreenBackground">@android:color/black</item>
<item name="android:windowSplashScreenAnimatedIcon">@drawable/zebra_splash</item>
<item name="android:windowSplashScreenAnimationDuration">1000</item>
</style></resources>"""


def build(work, aapt2, android_jar, parent):
    """Возвращает файлы, таблицу ресурсов и номер темы, которая наследует тему parent основы."""
    res = work / "res"
    for sub, name, text in (("drawable", "zebra_splash", drawable()), ("values", "styles", STYLE)):
        (res / sub).mkdir(parents=True, exist_ok=True)
        (res / sub / f"{name}.xml").write_text(text, encoding="utf-8")
    manifest = work / "AndroidManifest.xml"
    manifest.write_text('<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="org.zebra.splash"/>')

    def run(*cmd):
        r = subprocess.run([str(c) for c in cmd], capture_output=True, text=True, errors="replace")
        if r.returncode:
            raise SystemExit(f"aapt2: {r.stderr[-2000:]}")
        return r.stdout

    run(aapt2, "compile", "--dir", res, "-o", work / "res.zip")
    run(aapt2, "link", "-I", android_jar, "--manifest", manifest, "--package-id", hex(PACKAGE_ID), "--min-sdk-version", "31",
        "-o", work / "splash.apk", work / "res.zip")
    style = int(re.search(r"resource (0x\w+) style/ZebraLaunch", run(aapt2, "dump", "resources", work / "splash.apk"))[1], 16)
    with zipfile.ZipFile(work / "splash.apk") as z:
        table = z.read("resources.arsc")
        files = {n: z.read(n) for n in z.namelist() if n.startswith("res/")}
    return files, restable.set_parent(table, style, parent), style
