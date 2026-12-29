(() => {
  const key = Symbol.for("zebra.pages"), turn = window[key];
  delete window[key];
  const TAP = 250;      // дольше палец держат, а не тапают, мс
  const GAP = 300;      // пауза между тапами, мс
  const SLIP = 12;      // насколько палец может съехать за тап
  const NEAR = 48;      // насколько далеко может быть второй тап
  const TEXT = 6;       // поле вокруг букв, которое ещё считается текстом
  const BUSY = "a,button,input,select,textarea,label,summary,img,picture,svg,video,audio,canvas,iframe,object,embed,"
    + "[onclick],[contenteditable]:not([contenteditable=false]),[role=button],[role=link],[role=tab],[role=menuitem],"
    + "[role=option],[role=checkbox],[role=radio],[role=switch],[role=slider],[role=textbox]";

  let down = null, first = null, scrolled = -Infinity;

  const far = (a, b, max) => Math.hypot(a.x - b.x, a.y - b.y) > max;

  function onText(x, y) {
    const node = document.caretPositionFromPoint(x, y)?.offsetNode;
    if (node?.nodeType !== Node.TEXT_NODE || !node.data.trim()) return false;
    const range = document.createRange();
    range.selectNodeContents(node);
    return [...range.getClientRects()].some((r) =>
      x >= r.left - TEXT && x <= r.right + TEXT && y >= r.top - TEXT && y <= r.bottom + TEXT);
  }

  function empty(event, touch) {
    const target = event.composedPath()[0];
    if (!(target instanceof Element)) return false;
    for (const node of event.composedPath()) {
      if (node instanceof Element && node.matches(BUSY)) return false;
    }
    return getComputedStyle(target).cursor !== "pointer"
      && getSelection().isCollapsed
      && !onText(touch.clientX, touch.clientY);
  }

  // Правая половина экрана ведёт вперёд, левая назад. Внутри фрейма виден только экран целиком.
  function right(touch) {
    if (window !== top) return touch.screenX >= screen.width / 2;
    return touch.clientX - visualViewport.offsetLeft >= visualViewport.width / 2;
  }

  const listen = (type, handler, passive = true) => addEventListener(type, handler, { capture: true, passive });

  listen("scroll", (event) => { scrolled = event.timeStamp; });

  listen("touchstart", (event) => {
    const t = event.touches[0];
    // Тап, который останавливает прокрутку, не считается.
    const single = event.isTrusted && event.touches.length === 1 && event.timeStamp - scrolled > 150;
    down = single ? { x: t.screenX, y: t.screenY, time: event.timeStamp } : null;
    if (!single) first = null;
  });

  listen("touchcancel", () => { down = first = null; });

  listen("touchend", (event) => {
    const t = event.changedTouches[0], tap = { x: t.screenX, y: t.screenY, time: event.timeStamp };
    const start = down, before = first;
    down = first = null;
    if (!start || tap.time - start.time > TAP || far(start, tap, SLIP) || !empty(event, t)) return;
    if (!before || start.time - before.time > GAP || far(before, tap, NEAR)) {
      first = tap;
      return;
    }
    if (event.cancelable) event.preventDefault();   // без увеличения страницы
    turn(right(t) ? "next" : "back");
  }, false);
})();
