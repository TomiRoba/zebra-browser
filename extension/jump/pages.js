// Ищет на странице ссылку на следующую или предыдущую страницу списка.
// Скрипты работают в мире самой страницы: иначе не нажать ссылки вида javascript:goPage(2).
(() => {
  const CLICK = "a,button,input[type=button],input[type=submit],[role=button],[role=link],[onclick]";
  const NUMBER = /^\[?\s*(\d{1,6})\s*\]?$/;
  const OTHER = "[class*=carousel i],[class*=slider i],[class*=swiper i],[class*=slick i],[class*=owl- i],[class*=calendar i],[class*=datepicker i]";
  const PAGES = "[class*=pag i],[id*=pag i],[class*=paging i],[role=navigation],nav";
  const ACTIVE = /(^|[-_\s])(active|current|selected|on|now)($|[-_\s])/i;
  const OFF = /(^|[-_\s])disabled($|[-_\s])/i;
  const WORDS = {
    next: /^(next( page)?|следующая( страница)?|следующие|след|впер[её]д|далее|дальше|keyingi( sahifa)?|다음( ?페이지)?|下一页|下一頁|次へ|次のページ)$/i,
    back: /^(prev|previous( page)?|предыдущая( страница)?|предыдущие|пред|назад|oldingi( sahifa)?|이전( ?페이지)?|上一页|上一頁|前へ|前のページ)$/i,
  };
  const ONE = { next: /^[>›→▶❯⟩]$/, back: /^[<‹←◀❮⟨]$/ };
  const TWO = { next: /^(>>|»)$/, back: /^(<<|«)$/ };

  const seen = (el) => el.checkVisibility() && el.getClientRects().length > 0;
  const off = (el) => el.disabled || el.getAttribute("aria-disabled") === "true" || OFF.test(el.className)
    || OFF.test(el.parentElement?.className ?? "");
  const text = (el) => (el.value && el.tagName === "INPUT" ? el.value : el.innerText || "").trim();
  const number = (el) => Number(NUMBER.exec(text(el))?.[1] ?? 0);
  const names = (el) => [text(el), el.getAttribute("aria-label"), el.title, el.querySelector("img")?.alt]
    .filter(Boolean).map((name) => name.replace(/\s+/g, " ").trim());

  // Номер текущей страницы среди её соседей: пометка сайта, номер без ссылки или единственный непохожий.
  function current(items) {
    const marked = items.filter((el) => [el, el.parentElement, el.firstElementChild]
      .some((one) => one && (one.hasAttribute("aria-current") || ACTIVE.test(one.className))));
    if (marked.length === 1) return marked[0];
    const plain = items.filter((el) => !el.closest(CLICK) || (el.tagName === "A" && !el.hasAttribute("href") && !el.onclick));
    if (plain.length === 1) return plain[0];
    const looks = new Map();
    for (const el of items) {
      const s = getComputedStyle(el.firstElementChild ?? el), look = `${s.color}|${s.fontWeight}|${s.backgroundColor}`;
      looks.set(look, [...(looks.get(look) ?? []), el]);
    }
    const alone = [...looks.values()].filter((list) => list.length === 1);
    return looks.size === 2 && alone.length === 1 ? alone[0][0] : null;
  }

  function byNumber(links, step) {
    const done = new Set();
    for (const link of links) {
      if (!number(link)) continue;
      let box = link.parentElement;
      for (let up = 0; box && box !== document.body && up < 4; up++, box = box.parentElement) {
        if (done.has(box)) break;
        done.add(box);
        const items = [...box.querySelectorAll("*")].filter((el) => number(el) && !(el.parentElement !== box && number(el.parentElement)) && seen(el));
        if (items.length < 2) continue;
        if (items.length > 25 || !rising(items)) break;           // календарь или таблица
        const now = current(items);
        if (!now) continue;
        const want = number(now) + step, to = want > 0 && links.find((el) => box.contains(el) && number(el) === want);
        if (to) return to;
        break;
      }
    }
    return null;
  }

  const rising = (items) => items.every((el, i) => !i || number(el) > number(items[i - 1]));

  function byName(links, way) {
    const near = (el) => el.closest(PAGES)
      || links.some((other) => number(other) && (other.parentElement === el.parentElement || other.parentElement?.parentElement === el.parentElement?.parentElement));
    const real = (el) => el.tagName === "A" && el.hasAttribute("href") && !/^#/.test(el.getAttribute("href"));
    const word = (el) => names(el).some((name) => WORDS[way].test(name.replace(/[\s.<>‹›«»←→]+$|^[\s<>‹›«»←→]+/g, "")));
    return links.find((el) => word(el) && (near(el) || real(el)))
      ?? links.find((el) => near(el) && names(el).some((name) => ONE[way].test(name)))
      ?? links.find((el) => near(el) && !links.some((one) => near(one) && names(one).some((name) => ONE.next.test(name) || ONE.back.test(name)))
        && names(el).some((name) => TWO[way].test(name)));
  }

  function find(way) {
    const links = [...document.querySelectorAll(CLICK)].filter((el) => !el.closest(OTHER) && seen(el) && !off(el));
    const rel = way === "next" ? "next" : "prev";
    return links.find((el) => el.relList?.contains(rel))
      ?? byNumber(links, way === "next" ? 1 : -1)
      ?? byName(links, way);
  }

  window[Symbol.for("zebra.pages")] = (way) => {
    const link = find(way);
    if (link) return link.click();
    const head = document.querySelector(`head link[rel~=${way === "next" ? "next" : "prev"}][href]`);
    if (head && new URL(head.href).origin === location.origin) location.assign(head.href);
  };
})();
