// Общие правила: какие адреса считать одним сайтом и куда сайты честно отправляют сами.
// Подключается и на страницах, и в фоне.
(() => {
  // Вход, оплата и «поделиться»: сюда ведут кнопки, а не ссылки.
  const KNOWN = ["accounts.google.com", "pay.google.com", "appleid.apple.com", "facebook.com", "login.live.com",
    "login.microsoftonline.com", "github.com", "vk.com", "vk.ru", "ok.ru", "passport.yandex.ru", "passport.yandex.com",
    "passport.yandex.uz", "oauth.yandex.ru", "oauth.yandex.com", "account.mail.ru", "oauth.mail.ru", "telegram.org",
    "t.me", "wa.me", "api.whatsapp.com", "x.com", "twitter.com", "discord.com", "steamcommunity.com", "id.twitch.tv",
    "auth0.com", "okta.com", "esia.gosuslugi.ru", "id.egov.uz", "sso.egov.uz", "one.id", "id.tbank.ru", "id.sber.ru",
    "paypal.com", "stripe.com", "yookassa.ru", "yoomoney.ru", "nspk.ru", "click.uz", "payme.uz", "paycom.uz", "paynet.uz"];

  function site(host) {
    if (/^[\d.]+$|:/.test(host)) return host;
    const parts = host.split(".");
    // example.co.uk, example.com.tr: имя сайта стоит третьим с конца.
    const deep = parts.length > 2 && parts.at(-1).length === 2 && /^(com?|net|org|gov|edu|ac|gob|ne|or|go)$/.test(parts.at(-2));
    return parts.slice(deep ? -3 : -2).join(".");
  }

  const name = (host) => site(host).split(".")[0];

  // google.com и google.ru тоже один сайт.
  const same = (a, b) => site(a) === site(b) || (name(a).length > 3 && !/^\d/.test(a) && name(a) === name(b));

  const known = (host) => KNOWN.some((k) => host === k || host.endsWith("." + k));

  const api = { site, name, same, known };
  if (globalThis.document) window[Symbol.for("zebra.sites")] = api;
  else globalThis.sites = api;
})();
