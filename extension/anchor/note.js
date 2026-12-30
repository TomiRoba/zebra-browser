// Связь страницы с фоном и сообщение «Переход остановлен».
(() => {
  const send = (message) => chrome.runtime.sendMessage(message).catch(() => {});
  const tell = (type, detail) => document.dispatchEvent(new CustomEvent("zebra-anchor-" + type, { detail }));
  const RU = navigator.language.startsWith("ru");
  const SHOWN = 800;      // сколько видно сообщение, мс
  let hide = () => {};

  document.addEventListener("zebra-anchor-blocked", (event) => {
    const { url, fresh } = JSON.parse(event.detail);
    send({ type: "blocked", url, fresh });
  });
  send({ type: "allowed" }).then((list) => list?.length && tell("allowed", JSON.stringify(list)));

  if (window !== top) {
    // Будим фон заранее: ему может понадобиться остановить переход из этого фрейма.
    addEventListener("touchstart", (event) => event.isTrusted && send({ type: "wake" }), { capture: true, passive: true });
    document.addEventListener("zebra-anchor-tapped", (event) => send({ type: "tapped", host: event.detail }));
  }

  chrome.runtime.onMessage.addListener((message) => {
    if (message.type === "stop") window.stop();
    if (message.type === "allowed") tell("allowed", JSON.stringify(message.list));
    if (message.type === "note" && window === top) show(message);
  });

  function show({ url, fresh }) {
    hide();
    const { protocol, hostname } = new URL(url), web = /^https?:$/.test(protocol);
    const where = web ? hostname.replace(/^www\./, "") : "Google Play";
    const box = document.createElement("div"), root = box.attachShadow({ mode: "closed" });
    box.popover = "manual";
    box.style.cssText = "all:initial!important;position:fixed!important;inset:auto 12px 16px!important;z-index:2147483647!important;"
      + "display:block!important;margin:0 auto!important;max-width:480px!important;background:none!important;color-scheme:only light!important";
    root.innerHTML = `<style>
      div { display: flex; align-items: center; gap: 12px; padding: 8px 8px 8px 18px; border-radius: 18px;
        background: #111; color: #fff; border: 1px solid #333; font: 15px/1.35 system-ui, sans-serif;
        animation: in .12s cubic-bezier(.23, 1, .32, 1) }
      p { flex: 1; min-width: 0; margin: 0 } small { display: block; font-size: 13px; color: #aaa }
      b { display: block; font-weight: 500; overflow: hidden; text-overflow: ellipsis; white-space: nowrap }
      button { all: unset; flex: none; padding: 12px 18px; border-radius: 12px; border: 1px solid #777; font-weight: 500 }
      button:active { background: #444 }
      @keyframes in { from { opacity: 0; transform: translateY(12px) } }
      @media (prefers-reduced-motion: reduce) { div { animation: none } }
      </style><div role="status"><p><small></small><b></b></p><button></button></div>`;
    root.querySelector("small").textContent = RU ? "Переход остановлен" : "Redirect blocked";
    root.querySelector("b").textContent = where;
    const button = root.querySelector("button"), born = performance.now();
    button.textContent = RU ? "Перейти" : "Open";
    button.addEventListener("click", (event) => {
      // Второй тап, который предназначался странице, не считается.
      if (!event.isTrusted || performance.now() - born < 200) return;
      hide();
      if (web) send({ type: "open", url, fresh });
      else tell("go", url);
    });
    // Тап по сообщению не должен доходить до рекламы под ним.
    for (const type of ["pointerdown", "pointerup", "touchstart", "touchend", "mousedown", "mouseup", "click"]) {
      box.addEventListener(type, (event) => event.stopPropagation(), { passive: true });
    }
    document.documentElement.append(box);
    box.showPopover?.();
    // Исчезает само; пока на сообщении палец, ждёт.
    let timer = 0;
    const wait = () => { clearTimeout(timer); timer = setTimeout(() => hide(), SHOWN); };
    box.addEventListener("pointerdown", () => clearTimeout(timer));
    for (const type of ["pointerup", "pointercancel"]) box.addEventListener(type, wait);
    wait();
    hide = () => { clearTimeout(timer); box.remove(); hide = () => {}; };
  }
})();
