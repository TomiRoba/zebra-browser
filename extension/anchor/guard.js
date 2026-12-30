// Работает в мире страницы: перехватывает переходы, которые сайт или реклама делают без ссылки под пальцем.
(() => {
  const key = Symbol.for("zebra.sites"), { site, name, same, known } = window[key];
  delete window[key];
  const RECENT = 3000;      // сколько после тапа переход считается его следствием, мс
  const EMPTY = 300;        // страница-посредник: букв меньше, и её никто не трогал
  const BACK = /^(redirect(_?ur[il])?|return(_?(ur[il]|to))?|callback(_?url)?|continue|success_?url|samlrequest)$/i;

  const here = [location, ...[...location.ancestorOrigins].map(parse)].map((l) => l?.hostname).filter(Boolean);
  const nativeOpen = window.open;
  let allowed = [], tap = null, touched = false, pass = false;

  function parse(url) {
    try { return new URL(url, document.baseURI); } catch { return null; }
  }

  function store(url) {
    return url.protocol === "market:" || (url.protocol === "intent:" && /com\.android\.vending|market:/.test(url.href));
  }

  /** Можно ли странице самой открыть этот адрес. */
  function fine(address) {
    const url = parse(address);
    if (pass || !url) return true;
    const web = /^https?:$/.test(url.protocol);
    if (!web && !store(url)) return true;
    // Сокращатели ссылок и возврат после входа: пустая страница, которую не трогали.
    if (window === top && !touched && (document.body?.innerText ?? "").trim().length < EMPTY) return true;
    if (!web) return false;
    const host = url.hostname;
    if (!host || known(host) || allowed.includes(site(host)) || here.some((h) => same(h, host))) return true;
    // Вернуться туда, откуда пришли, и пойти по адресу, который назван в адресе страницы.
    const from = document.referrer && parse(document.referrer);
    if (window === top && from && same(from.hostname, host)) return true;
    if (window === top && decode(location.search + location.hash).includes("//" + host)) return true;
    // Вход или оплата с обратным адресом на этот сайт.
    for (const [k, v] of url.searchParams) {
      if (BACK.test(k) && (/^saml/i.test(k) || here.some((h) => same(h, parse(v)?.hostname ?? "")))) return true;
    }
    if (!tap || performance.now() - tap.time > RECENT) return false;
    // Сайт открывает скриптом ту самую ссылку, на которую нажали, или кнопку «Открыть в YouTube».
    return (tap.host && same(tap.host, host)) || (name(host).length > 3 && tap.text.includes(name(host)));
  }

  function decode(text) {
    try { return decodeURIComponent(text); } catch { return text; }
  }

  function blocked(address, fresh) {
    const detail = JSON.stringify({ url: parse(address).href, fresh });
    document.dispatchEvent(new CustomEvent("zebra-anchor-blocked", { detail }));
  }

  /** true, если переход остановлен. */
  function stop(address, fresh) {
    if (fine(address)) return false;
    blocked(address, fresh);
    return true;
  }

  document.addEventListener("zebra-anchor-allowed", (event) => { allowed = JSON.parse(event.detail); });
  document.addEventListener("zebra-anchor-go", (event) => {
    pass = true;
    location.href = event.detail;
    pass = false;
  });

  // --- тапы и ссылки ---------------------------------------------------------
  const link = (event) => event.composedPath().find((n) => n instanceof Element && n.matches("a[href],area[href]"));
  const address = (a) => (typeof a.href === "string" ? a.href : a.href.baseVal);

  /** Прозрачная ссылка поверх страницы: тап предназначался не ей. */
  function veil(a) {
    if (a.innerText?.trim() || a.querySelector("img,svg,video,canvas,picture")) return false;
    const big = [a, ...a.querySelectorAll("*")].some((n) => {
      const r = n.getBoundingClientRect();
      return r.width * r.height > innerWidth * innerHeight / 4;
    });
    return big && [a, ...a.querySelectorAll("*")].every((n) => getComputedStyle(n).backgroundImage === "none");
  }

  addEventListener("pointerdown", (event) => {
    if (!event.isTrusted) return;
    touched = true;
    const a = link(event), real = a && !veil(a);
    const button = event.composedPath().find((n) => n instanceof Element && n.matches("a,button,[role=button],[role=link]"));
    const text = ((button?.innerText ?? "") + " " + (button?.getAttribute("aria-label") ?? "")).toLowerCase();
    tap = { time: performance.now(), a, host: real ? parse(address(a))?.hostname : "", text: text.length < 80 ? text : "" };
    if (window !== top && tap.host) {
      document.dispatchEvent(new CustomEvent("zebra-anchor-tapped", { detail: tap.host }));
    }
  }, { capture: true, passive: true });

  addEventListener("click", (event) => {
    const a = link(event);
    if (!a || event.defaultPrevented) return;
    // Настоящую ссылку не трогаем, если её адрес не подменили во время тапа.
    if (event.isTrusted && !veil(a) && (a !== tap?.a || same(tap.host || "", parse(address(a))?.hostname ?? ""))) return;
    if (stop(address(a), a.target === "_blank")) event.preventDefault();
  });

  if (window === top) {
    navigation.addEventListener("navigate", (event) => {
      if (event.destination.sameDocument || !event.cancelable || event.downloadRequest !== null) return;
      const swapped = tap?.a && performance.now() - tap.time < RECENT
        && !same(tap.host || "", parse(event.destination.url)?.hostname ?? "");
      if (event.userInitiated && !swapped) return;
      if (stop(event.destination.url, false)) event.preventDefault();
    });
  }

  // --- новые вкладки ---------------------------------------------------------
  /**
   * Вместо пустого окна: настоящее открывается, когда станет известен адрес или понадобится содержимое.
   * Реклама открывает пустое окно и потом подставляет в него адрес.
   */
  function blank(open, dead) {
    let real = null, opener = window;
    const ensure = () => (real ??= open("about:blank"));
    const go = (url) => {
      if (dead) return;
      if (stop(url, true)) dead = true;
      else if (real) real.location.href = url;
      else real = open(parse(url)?.href ?? url);
    };
    const place = {
      assign: go, replace: go, reload() {}, toString: () => "about:blank",
      get href() { return "about:blank"; }, set href(url) { go(url); },
    };
    return new Proxy({}, {
      get(_, k) {
        if (k === "location") return dead || !real ? place : real.location;
        if (k === "closed") return dead || Boolean(real?.closed);
        if (k === "opener") return opener;
        if (k === "close") return () => { if (real) real.close(); dead = true; };
        if (k === "focus" || k === "blur") return () => real?.[k]();
        if (dead || k === "then") return undefined;
        const w = ensure(), value = w?.[k];
        return typeof value === "function" && !value.prototype ? value.bind(w) : value;
      },
      set(_, k, value) {
        if (k === "location") go(String(value));
        else if (k === "opener") opener = value;
        else if (!dead) { const w = ensure(); if (w) w[k] = value; }
        return true;
      },
    });
  }

  function hook(w, native) {
    w.open = function open(url = "", target = "_blank", features) {
      const own = /^_(self|parent|top)$/i.test(target);
      const real = (to) => native.call(w, to, target, features);
      const text = String(url);
      if (own && (window === top || /^_self$/i.test(target))) return real(url);   // это увидит navigate
      if (!text || text === "about:blank") return own ? real(url) : blank(real, false);
      return stop(text, !own) ? blank(real, true) : real(url);
    };
  }
  hook(window, nativeOpen);

  // Чистый window.open достают из только что созданного пустого фрейма.
  const seen = new WeakSet([window]);
  for (const [prop, pick] of [["contentWindow", (w) => w], ["contentDocument", (d) => d?.defaultView]]) {
    const old = Object.getOwnPropertyDescriptor(HTMLIFrameElement.prototype, prop);
    Object.defineProperty(HTMLIFrameElement.prototype, prop, {
      ...old,
      get() {
        const value = old.get.call(this);
        try {
          const w = pick(value);
          if (w && !seen.has(w) && w.location.href === "about:blank") {
            hook(w, w.open);
            seen.add(w);
          }
        } catch { /* чужой фрейм */ }
        return value;
      },
    });
  }

  // Скрипт сам «нажимает» ссылку или отправляет форму. Вставленные ссылки поймает и click выше.
  const click = HTMLElement.prototype.click;
  HTMLElement.prototype.click = function () {
    if (this instanceof HTMLAnchorElement && this.href && !this.isConnected && stop(this.href, this.target === "_blank")) return;
    click.call(this);
  };
  const dispatch = EventTarget.prototype.dispatchEvent;
  EventTarget.prototype.dispatchEvent = function (event) {
    if (event?.type === "click" && this instanceof HTMLAnchorElement && this.href && !this.isConnected
      && stop(this.href, this.target === "_blank")) return false;
    return dispatch.call(this, event);
  };
  const submit = HTMLFormElement.prototype.submit;
  HTMLFormElement.prototype.submit = function () {
    const target = this.getAttribute("target"), to = this.getAttribute("action");
    if (target && !/^_self$/i.test(target) && to && stop(to, true)) return;
    submit.call(this);
  };
})();
