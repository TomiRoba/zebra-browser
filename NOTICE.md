# Чужие части в APK

«Зебра» не связана с Google, Bare Browser, uBlock Origin и I still don't care about cookies.

- **Bare Browser** 2.3.0, основа приложения. BSD 3-Clause, текст ниже. Исходники: https://github.com/BareBrowser/bare-browser/tree/v2.3.0
- **Chromium** © The Chromium Authors, BSD 3-Clause. https://chromium.googlesource.com/chromium/src/+/main/LICENSE
- **uBlock Origin** 1.77.4 © Raymond Hill и участники, GPL-3.0, без изменений. Исходники: https://github.com/gorhill/uBlock/releases/tag/1.77.4
- **I still don't care about cookies** 1.1.9 © OhMyGuus и сообщество, автор оригинала Daniel Kladnik, GPL-3.0. Изменён только `manifest.json`: добавлен `key`, убран `update_url`; удалена папка `_metadata`. Исходники: https://github.com/OhMyGuus/I-Still-Dont-Care-About-Cookies/releases/tag/v1.1.9
- **tinyasr** © авторы tinyasr, GPL-3.0-or-later с [дополнительным разрешением](https://github.com/dkaraush/tinyasr/blob/8bdecc4d2bdd3eb53f3c7961372f8b102ea86dd0/LICENSE-EXCEPTION.md), без изменений: `libzebravoice.so` собран из него и `native/voice.c`. Модели речи приложение скачивает из того же репозитория. Исходники: https://github.com/dkaraush/tinyasr/tree/8bdecc4d2bdd3eb53f3c7961372f8b102ea86dd0. Текст GPL-3.0: https://www.gnu.org/licenses/gpl-3.0.html
- **Silero VAD** (часть моделей tinyasr) © Silero Team, MIT. https://github.com/snakers4/silero-vad
- **ZXing core** © ZXing authors, Apache-2.0. https://github.com/zxing/zxing

Списки лицензий Chromium открываются в самом браузере: Настройки → О браузере.

## Bare Browser

```
BSD 3-Clause License

Copyright (c) 2026, Bare contributors

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:

1. Redistributions of source code must retain the above copyright notice, this
   list of conditions and the following disclaimer.

2. Redistributions in binary form must reproduce the above copyright notice,
   this list of conditions and the following disclaimer in the documentation
   and/or other materials provided with the distribution.

3. Neither the name of the copyright holder nor the names of its
   contributors may be used to endorse or promote products derived from
   this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
```
