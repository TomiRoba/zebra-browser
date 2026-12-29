import { clean, getSettings } from './core.js';

const ALARM = 'timer';

async function syncAlarm() {
  const { everyMinutes } = await getSettings();
  const current = await chrome.alarms.get(ALARM);
  if (!everyMinutes) {
    if (current) await chrome.alarms.clear(ALARM);
  } else if (!current || current.periodInMinutes !== everyMinutes) {
    await chrome.alarms.create(ALARM, { periodInMinutes: everyMinutes });
  }
}

// Одна проверка на запуск браузера: storage.session живёт до его закрытия.
// Самый первый запуск после установки ничего не стирает.
async function checkStartup() {
  const { started } = await chrome.storage.session.get('started');
  if (started) return;
  await chrome.storage.session.set({ started: true });
  const { installed } = await chrome.storage.local.get('installed');
  if (!installed) {
    await chrome.storage.local.set({ installed: true });
  } else if ((await getSettings()).onStartup) {
    await clean('startup');
  }
  await syncAlarm();
}

let startup;
const ready = () => (startup ??= checkStartup().catch((e) => { startup = undefined; console.error(e); }));

chrome.runtime.onStartup.addListener(ready);
chrome.runtime.onInstalled.addListener(ready);
chrome.tabs.onCreated.addListener(ready);

chrome.tabs.onRemoved.addListener(async () => {
  await ready();
  if (!(await getSettings()).onLastTab) return;
  if ((await chrome.tabs.query({})).length === 0) await clean('lastTab');
});

chrome.alarms.onAlarm.addListener(async (alarm) => {
  await ready();
  if (alarm.name === ALARM) await clean('timer');
});

chrome.storage.onChanged.addListener((changes, area) => {
  if (area === 'local' && changes.settings) syncAlarm();
});

ready();
