<div align="center">

<img src="docs/logo.png" alt="Зебра" width="128" />

# Зебра

**Чёрно-белый браузер для Android на Chromium.**<br>
uBlock Origin внутри, все сайты тёмные,<br>
а на новой вкладке живёт Z с ушками.

<a href="https://github.com/TomiRoba/zebra-browser/releases/latest/download/Zebra-arm64.apk"><img alt="Скачать «Зебру» для Android" height="56" src="docs/buttons/android.svg"></a>
<a href="https://t.me/TomiRoba"><img alt="Написать в Telegram" height="56" src="docs/buttons/telegram.svg"></a>

[![версия](https://img.shields.io/github/v/release/TomiRoba/zebra-browser?style=flat&labelColor=1c1c1f&color=ffffff&label=%D0%B2%D0%B5%D1%80%D1%81%D0%B8%D1%8F&logo=github&logoColor=ffffff)](https://github.com/TomiRoba/zebra-browser/releases/latest)
[![загрузки](https://img.shields.io/github/downloads/TomiRoba/zebra-browser/total?style=flat&labelColor=1c1c1f&color=ffffff&label=%D0%B7%D0%B0%D0%B3%D1%80%D1%83%D0%B7%D0%BA%D0%B8&logo=icloud&logoColor=ffffff)](https://github.com/TomiRoba/zebra-browser/releases)
[![платформа](https://img.shields.io/badge/%D0%BF%D0%BB%D0%B0%D1%82%D1%84%D0%BE%D1%80%D0%BC%D0%B0-Android%2010%2B-ffffff?style=flat&labelColor=1c1c1f&logo=android&logoColor=ffffff)](https://github.com/TomiRoba/zebra-browser/releases/latest)
[![Java](https://img.shields.io/badge/%D1%8F%D0%B7%D1%8B%D0%BA-Java-ffffff?style=flat&labelColor=1c1c1f&logo=openjdk&logoColor=ffffff)](https://github.com/TomiRoba/zebra-browser)
[![лицензия](https://img.shields.io/github/license/TomiRoba/zebra-browser?style=flat&labelColor=1c1c1f&color=ffffff&label=%D0%BB%D0%B8%D1%86%D0%B5%D0%BD%D0%B7%D0%B8%D1%8F)](LICENSE)

---

![Зебра, зебра в инкогнито, строка поиска в разных стилях и «Ластик»](docs/cards.webp)

</div>

## ✨ Что умеет

- 🛡️ **uBlock Origin**, полный, встроен и включён.
- 🍪 **Окна о куки** убираются сами.
- 🌑 **Все сайты тёмные**, даже если у сайта нет тёмной темы.
- 🧽 **Ластик** стирает историю и кэш при запуске, по таймеру или кнопкой.
- 🔎 **Строка поиска** для главного экрана: голос, фото, инкогнито, свои сайты.
- 🕶️ **Инкогнито удержанием**: подержите зебру 0,4 секунды, и она наденет очки и шляпу.
- 🧩 **Своё меню и кнопки**: пункты можно скрыть, вернуть и переставить.
- 🎙️ **Голосовой ввод на самом телефоне**: русский, узбекский и английский. Звук никуда не отправляется.
- 🔄 Сама находит новые версии.
- 📖 Бесплатно, с открытым кодом.
- ❤️ Сделано в Ташкенте.

<details>
<summary><b>Все возможности подробно</b></summary>

- **uBlock Origin** 1.77.4 (полный, Manifest V2) встроен и включён.
- **I still don't care about cookies** 1.1.9 убирает окна о куки.
- **Ластик**, своё расширение, стирает историю и кэш при запуске, по таймеру или кнопкой, которую нужно удержать.
- **Прыжок**, своё расширение: два тапа по пустому месту справа открывают следующую страницу сайта, слева предыдущую (там, где есть номера страниц или «дальше» и «назад»). Работает и в инкогнито; выключается в меню браузера: «Функции «Зебры»».
- Ярлыки сайтов показывают логотип, взятый с самого сайта, а не букву.
- Все сайты открываются тёмными: если у сайта нет тёмной темы, браузер затемняет его сам.
- При запуске сразу появляется Z с ушками и моргает, без неподвижного логотипа (Android 12 и новее).
- **Строка поиска** для главного экрана: голос, фото, инкогнито, свои сайты; меняются цвета, форма, размер, значки и текст. Настройки: «Функции «Зебры»» в меню браузера или «Строка поиска» при удержании значка «Зебры».
- **Инкогнито удержанием**: подержите зебру на новой вкладке 0,4 секунды, она наденет очки и шляпу и откроет инкогнито. Время меняется в меню браузера: «Функции «Зебры»».
- **Микрофон в строке поиска** виден сразу, пока строка пуста.
- **Своё меню и кнопки**: «Настроить меню» в конце меню скрывает, возвращает и переставляет пункты; кнопку у адресной строки, включая uBlock Origin, можно заменить или убрать, если её удержать.
- **Голосовой ввод** распознаёт речь на самом телефоне с помощью [tinyasr](https://github.com/dkaraush/tinyasr): браузер сам понимает, говорят по-русски, по-узбекски или по-английски. Звук никуда не отправляется; модели (около 75 МБ) скачиваются один раз с GitHub.

</details>

## 📥 Установка

Нужен Android 10 или новее и 64-битный ARM.

Скачайте `Zebra-arm64.apk` из [последнего релиза](https://github.com/TomiRoba/zebra-browser/releases/latest). Браузер раз в день проверяет релизы этого репозитория и предлагает скачать новую версию; установку подтверждаете вы.

## 🛠️ Как это устроено

«Зебра» не пересобирает Chromium. `build.py` берёт готовый APK [Bare Browser](https://github.com/BareBrowser/bare-browser) 2.3.0 (Chromium 159), меняет имя, значок, цвета, строки и источник обновлений, добавляет расширения и подписывает результат своим ключом.

<details>
<summary><b>Сборка</b></summary>

Нужны Windows, Python 3 с Pillow, JDK 21, OpenSSL, Rust с целью `aarch64-linux-android` и Android SDK (`ANDROID_HOME`, build-tools 36.0.0, platform 36, NDK). Исходники tinyasr скрипт скачает сам. Положите файлы, скрипт сверит хеши первых трёх:

| Файл | Откуда |
|---|---|
| `base/Bare-2.3.0-arm64-v8a.apk` | релиз v2.3.0 BareBrowser/bare-browser |
| `base/uBlock0_1.77.4.chromium.crx` | релиз 1.77.4 gorhill/uBlock |
| `base/cookies-1.1.9.crx` | Chrome Web Store, id `edibdbjcniadpccecjdfdjjppcpchdlm` |
| `tools/apktool_3.0.3.jar` | релиз v3.0.3 iBotPeaches/Apktool |

```
python build.py          # out/Zebra-arm64.apk
python build.py --test   # отдельное приложение версии 0.9.0 для проверок
```

Ключ подписи создаётся в `keys/` при первой сборке. Без него нельзя выпустить обновление для уже установленной «Зебры», поэтому храните копию.

</details>

<details>
<summary><b>Новая версия</b></summary>

Поднимите `VERSION` в `build.py`, соберите APK и создайте релиз с тегом `vX.Y.Z` и файлом `Zebra-arm64.apk`.

</details>

## 📜 Лицензии

[LICENSE](LICENSE) и [NOTICE.md](NOTICE.md). Идеи анимаций взяты из каталога [open-ui](https://github.com/21ar/open-ui); код свой.
