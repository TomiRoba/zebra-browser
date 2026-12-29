// Общая логика «Ластика»: настройки и сама очистка.
export const DEFAULTS = {
  types: { history: true, cache: true, downloads: false, formData: false, cookies: false, siteData: false },
  days: 0,              // 0 = за всё время
  onStartup: true,
  onLastTab: false,
  everyMinutes: 0,      // 0 = таймер выключен
  keepSites: [],
};

export async function getSettings() {
  const { settings = {} } = await chrome.storage.local.get('settings');
  return { ...DEFAULTS, ...settings, types: { ...DEFAULTS.types, ...settings.types } };
}

export async function saveSettings(settings) {
  await chrome.storage.local.set({ settings });
}

export function parseSite(text) {
  const raw = text.trim().toLowerCase();
  if (!raw) return null;
  try {
    const host = new URL(raw.includes('://') ? raw : 'https://' + raw).hostname.replace(/^www\./, '');
    return host.includes('.') ? host : null;
  } catch {
    return null;
  }
}

export function originsFor(sites) {
  return sites.flatMap((s) => ['https://' + s, 'http://' + s, 'https://www.' + s, 'http://www.' + s]);
}

// Chrome не умеет исключать сайты для истории, загрузок и форм,
// поэтому очистка идёт двумя отдельными вызовами.
export function buildCalls(settings, now = Date.now()) {
  const since = settings.days > 0 ? now - settings.days * 86400000 : 0;
  const t = settings.types;
  const plain = {};
  if (t.history) plain.history = true;
  if (t.downloads) plain.downloads = true;
  if (t.formData) plain.formData = true;
  const perSite = {};
  if (t.cache) perSite.cache = true;
  if (t.cookies) perSite.cookies = true;
  if (t.siteData) {
    for (const k of ['cacheStorage', 'fileSystems', 'indexedDB', 'localStorage', 'serviceWorkers']) perSite[k] = true;
  }
  const calls = [];
  if (Object.keys(plain).length) calls.push([{ since }, plain]);
  if (Object.keys(perSite).length) {
    const opts = { since };
    if (settings.keepSites.length) opts.excludeOrigins = originsFor(settings.keepSites);
    calls.push([opts, perSite]);
  }
  return calls;
}

export async function clean(reason) {
  const calls = buildCalls(await getSettings());
  for (const [opts, what] of calls) await chrome.browsingData.remove(opts, what);
  if (calls.length) await chrome.storage.local.set({ last: { at: Date.now(), reason } });
  return calls.length > 0;
}
