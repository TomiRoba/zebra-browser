importScripts("sites.js");
const { site, same, known } = sites;

const host = (url) => { try { return new URL(url).hostname; } catch { return ""; } };
const tell = (tabId, message) => chrome.tabs.sendMessage(tabId, message, { frameId: 0 }).catch(() => {});
const sleep = (ms) => new Promise((done) => setTimeout(done, ms));
const tapped = new Map();     // вкладка → ссылка, на которую нажали внутри фрейма

// Кнопку «Перейти» запоминаем: с этого сайта на тот больше не спрашиваем. Из инкогнито на диск ничего не пишем.
const area = (tab) => (tab.incognito ? chrome.storage.session : chrome.storage.local);
async function allowed(tab) {
  const from = site(host(tab.url));
  return (await area(tab).get(from))[from] ?? [];
}

async function handle(message, sender) {
  const tab = sender.tab;
  if (!tab) return;
  if (message.type === "allowed") return allowed(tab);
  if (message.type === "tapped") tapped.set(tab.id, { host: message.host, time: Date.now() });
  if (message.type === "blocked") tell(tab.id, { type: "note", url: message.url, fresh: message.fresh });
  if (message.type === "open") {
    const from = site(host(tab.url)), to = site(host(message.url));
    const list = [...new Set([...await allowed(tab), to])];
    await area(tab).set({ [from]: list });
    chrome.tabs.sendMessage(tab.id, { type: "allowed", list }).catch(() => {});
    if (message.fresh) await chrome.tabs.create({ url: message.url, windowId: tab.windowId, openerTabId: tab.id });
    else await chrome.tabs.update(tab.id, { url: message.url });
  }
}

chrome.runtime.onMessage.addListener((message, sender, reply) => {
  handle(message, sender).then(reply, () => reply());
  return true;
});

// Рекламный фрейм уводит всю вкладку. Страница этого не видит, поэтому останавливаем отсюда.
chrome.webRequest.onBeforeRequest.addListener(async ({ tabId, url, initiator }) => {
  if (tabId < 0 || !initiator) return;
  const tab = await chrome.tabs.get(tabId).catch(() => null);
  const now = host(tab?.url), from = host(initiator), to = host(url);
  if (!now || !from || same(from, now) || same(to, now) || known(to)) return;
  const last = tapped.get(tabId);
  if (last && Date.now() - last.time < 3000 && same(last.host, to)) return;
  if ((await allowed(tab)).includes(site(to))) return;
  await tell(tabId, { type: "stop" });
  // Быстрый сервер мог успеть ответить: тогда возвращаемся на страницу, с которой увели.
  for (let i = 0; i < 40; i++) {
    const { url: at, status } = await chrome.tabs.get(tabId).catch(() => ({}));
    if (!at) return;
    if (!same(host(at), now)) {
      await chrome.tabs.goBack(tabId).catch(() => {});
      await loaded(tabId, now);
      break;
    }
    if (status === "complete" && i > 3) break;
    await sleep(50);
  }
  tell(tabId, { type: "note", url, fresh: false });
}, { urls: ["http://*/*", "https://*/*"], types: ["main_frame"] });

async function loaded(tabId, now) {
  for (let i = 0; i < 60; i++) {
    await sleep(50);
    const tab = await chrome.tabs.get(tabId).catch(() => null);
    if (!tab || (tab.status === "complete" && same(host(tab.url), now))) return;
  }
}

chrome.tabs.onRemoved.addListener((id) => tapped.delete(id));
