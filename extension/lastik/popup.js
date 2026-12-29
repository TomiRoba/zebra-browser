import { clean, getSettings, saveSettings, parseSite } from './core.js';

const $ = (id) => document.getElementById(id);
const settings = await getSettings();
const save = () => saveSettings(settings);

async function showLast() {
  const { last } = await chrome.storage.local.get('last');
  $('status').textContent = last ? 'Последняя очистка: ' + new Date(last.at).toLocaleString('ru') : 'Ещё ничего не стирали';
}

function showSites() {
  $('sites').replaceChildren(...settings.keepSites.map((site) => {
    const li = document.createElement('li');
    const button = document.createElement('button');
    button.type = 'button';
    button.textContent = 'Убрать';
    button.setAttribute('aria-label', 'Убрать ' + site);
    button.onclick = () => {
      settings.keepSites = settings.keepSites.filter((s) => s !== site);
      save();
      showSites();
    };
    li.append(site, button);
    return li;
  }));
}

for (const box of document.querySelectorAll('[data-type]')) {
  box.checked = settings.types[box.dataset.type];
  box.onchange = () => { settings.types[box.dataset.type] = box.checked; save(); };
}
for (const id of ['onStartup', 'onLastTab']) {
  $(id).checked = settings[id];
  $(id).onchange = () => { settings[id] = $(id).checked; save(); };
}
for (const id of ['days', 'everyMinutes']) {
  $(id).value = String(settings[id]);
  $(id).onchange = () => { settings[id] = Number($(id).value); save(); };
}

$('add').onsubmit = (event) => {
  event.preventDefault();
  const site = parseSite($('site').value);
  if (!site) { $('status').textContent = 'Введите адрес сайта, например example.com'; return; }
  if (!settings.keepSites.includes(site)) settings.keepSites.push(site);
  $('site').value = '';
  save();
  showSites();
};

// Стирание нельзя отменить, поэтому кнопку нужно подержать.
const HOLD_MS = 900;
const IDLE = 'Удерживайте, чтобы стереть';
let holdTimer = 0;
let busy = false;
let labelTimer = 0;

function setLabel(text) {
  const label = $('label');
  clearTimeout(labelTimer);
  label.classList.add('swap');
  labelTimer = setTimeout(() => { label.textContent = text; label.classList.remove('swap'); }, 120);
}

async function run() {
  if (busy) return;
  busy = true;
  $('status').textContent = 'Стираю…';
  try {
    if (await clean('manual')) {
      $('clean').classList.add('done');
      setLabel('✓ Стёрто');
      await showLast();
      await new Promise((r) => setTimeout(r, 1500));
    } else {
      $('status').textContent = 'Отметьте, что стирать';
    }
  } catch (error) {
    $('status').textContent = 'Не получилось: ' + error.message;
  } finally {
    $('clean').classList.remove('done', 'holding');
    setLabel(IDLE);
    busy = false;
  }
}

function press() {
  if (busy || holdTimer) return;
  $('clean').classList.add('holding');
  setLabel('Держите…');
  holdTimer = setTimeout(() => { holdTimer = 0; run(); }, HOLD_MS);
}

function release() {
  if (!holdTimer) return;
  clearTimeout(holdTimer);
  holdTimer = 0;
  $('clean').classList.remove('holding');
  setLabel(IDLE);
}

$('clean').onpointerdown = (e) => { if (e.button === 0) press(); };
for (const type of ['pointerup', 'pointerleave', 'pointercancel', 'blur']) $('clean').addEventListener(type, release);
$('clean').oncontextmenu = (e) => e.preventDefault();
$('clean').onkeydown = (e) => { if ((e.key === 'Enter' || e.key === ' ') && !e.repeat) { e.preventDefault(); press(); } };
$('clean').onkeyup = release;
// Экранный диктор нажимает без касания: у такого щелчка нет удержания.
$('clean').onclick = (e) => { if (e.detail === 0 && !holdTimer) run(); };

showSites();
showLast();
