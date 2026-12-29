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

$('clean').onclick = async () => {
  $('clean').disabled = true;
  $('status').textContent = 'Стираю…';
  try {
    if (await clean('manual')) await showLast();
    else $('status').textContent = 'Отметьте, что стирать';
  } catch (error) {
    $('status').textContent = 'Не получилось: ' + error.message;
  } finally {
    $('clean').disabled = false;
  }
};

showSites();
showLast();
