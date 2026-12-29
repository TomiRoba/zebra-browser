# Зебра

Чёрно-белый браузер для Android на Chromium. Сделано с ❤️ в Ташкенте.

- **uBlock Origin** 1.77.4 (полный, Manifest V2) встроен и включён.
- **I still don't care about cookies** 1.1.9 убирает окна о куки.
- **Ластик**, своё расширение, стирает историю и кэш при запуске, по таймеру или кнопкой, которую нужно удержать.
- Все сайты открываются тёмными: если у сайта нет тёмной темы, браузер затемняет его сам.
- При запуске сразу появляется Z с ушками и моргает, без неподвижного логотипа (Android 12 и новее).

Нужен Android 10 или новее и 64-битный ARM.

## Установка

Скачайте `Zebra-arm64.apk` из [последнего релиза](https://github.com/TomiRoba/zebra-browser/releases/latest). Браузер раз в день проверяет релизы этого репозитория и предлагает скачать новую версию; установку подтверждаете вы.

## Как это устроено

«Зебра» не пересобирает Chromium. `build.py` берёт готовый APK [Bare Browser](https://github.com/BareBrowser/bare-browser) 2.3.0 (Chromium 159), меняет имя, значок, цвета, строки и источник обновлений, добавляет расширения и подписывает результат своим ключом.

## Сборка

Нужны Windows, Python 3 с Pillow, JDK 21, OpenSSL и Android SDK (`ANDROID_HOME`, build-tools 36.0.0, platform 36). Положите файлы, скрипт сверит хеши первых трёх:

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

## Новая версия

Поднимите `VERSION` в `build.py`, соберите APK и создайте релиз с тегом `vX.Y.Z` и файлом `Zebra-arm64.apk`.

Идеи анимаций взяты из каталога [open-ui](https://github.com/21ar/open-ui); код свой.

Лицензии: [LICENSE](LICENSE) и [NOTICE.md](NOTICE.md).
