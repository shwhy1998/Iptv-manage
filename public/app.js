const main = document.querySelector('#main');
const topbar = document.querySelector('#topbar');
const sidebarPulse = document.querySelector('#sidebar-pulse');
const verText = document.querySelector('#ver-text');
const drawer = document.querySelector('#drawer');
const drawerBackdrop = document.querySelector('#drawer-backdrop');
const floatingBulk = document.querySelector('#floating-bulk');
const modal = document.querySelector('#modal');
const toast = document.querySelector('#toast');

const ICONS = {
  tv: '<rect width="20" height="15" x="2" y="7" rx="2" ry="2"/><polyline points="17 2 12 7 7 2"/>',
  image: '<rect width="18" height="18" x="3" y="3" rx="2" ry="2"/><circle cx="9" cy="9" r="2"/><path d="m21 15-3.086-3.086a2 2 0 0 0-2.828 0L6 21"/>',
  radio: '<path d="M4.9 19.1C1 15.2 1 8.8 4.9 4.9"/><path d="M7.8 16.2c-2.3-2.3-2.3-6.1 0-8.5"/><circle cx="12" cy="12" r="2"/><path d="M16.2 7.8c2.3 2.3 2.3 6.1 0 8.5"/><path d="M19.1 4.9C23 8.8 23 15.1 19.1 19"/>',
  sliders: '<line x1="4" x2="4" y1="21" y2="14"/><line x1="4" x2="4" y1="10" y2="3"/><line x1="12" x2="12" y1="21" y2="12"/><line x1="12" x2="12" y1="8" y2="3"/><line x1="20" x2="20" y1="21" y2="16"/><line x1="20" x2="20" y1="12" y2="3"/><line x1="2" x2="6" y1="14" y2="14"/><line x1="10" x2="14" y1="8" y2="8"/><line x1="18" x2="22" y1="16" y2="16"/>',
  monitor: '<rect width="20" height="14" x="2" y="3" rx="2"/><line x1="8" x2="16" y1="21" y2="21"/><line x1="12" x2="12" y1="17" y2="21"/>',
  sun: '<circle cx="12" cy="12" r="4"/><path d="M12 2v2"/><path d="M12 20v2"/><path d="m4.93 4.93 1.41 1.41"/><path d="m17.66 17.66 1.41 1.41"/><path d="M2 12h2"/><path d="M20 12h2"/><path d="m6.34 17.66-1.41 1.41"/><path d="m19.07 4.93-1.41 1.41"/>',
  moon: '<path d="M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z"/>',
  plus: '<path d="M5 12h14"/><path d="M12 5v14"/>',
  more: '<circle cx="12" cy="12" r="1"/><circle cx="19" cy="12" r="1"/><circle cx="5" cy="12" r="1"/>',
  search: '<circle cx="11" cy="11" r="8"/><path d="m21 21-4.3-4.3"/>',
  list: '<line x1="8" x2="21" y1="6" y2="6"/><line x1="8" x2="21" y1="12" y2="12"/><line x1="8" x2="21" y1="18" y2="18"/><line x1="3" x2="3.01" y1="6" y2="6"/><line x1="3" x2="3.01" y1="12" y2="12"/><line x1="3" x2="3.01" y1="18" y2="18"/>',
  grid: '<rect width="7" height="7" x="3" y="3" rx="1"/><rect width="7" height="7" x="14" y="3" rx="1"/><rect width="7" height="7" x="14" y="14" rx="1"/><rect width="7" height="7" x="3" y="14" rx="1"/>',
  grip: '<circle cx="9" cy="5" r="1"/><circle cx="9" cy="12" r="1"/><circle cx="9" cy="19" r="1"/><circle cx="15" cy="5" r="1"/><circle cx="15" cy="12" r="1"/><circle cx="15" cy="19" r="1"/>',
  copy: '<rect width="14" height="14" x="8" y="8" rx="2" ry="2"/><path d="M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2"/>',
  upload: '<path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="17 8 12 3 7 8"/><line x1="12" x2="12" y1="3" y2="15"/>',
  download: '<path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" x2="12" y1="15" y2="3"/>',
  sparkles: '<path d="m12 3-1.9 5.8a2 2 0 0 1-1.3 1.3L3 12l5.8 1.9a2 2 0 0 1 1.3 1.3L12 21l1.9-5.8a2 2 0 0 1 1.3-1.3L21 12l-5.8-1.9a2 2 0 0 1-1.3-1.3Z"/>',
  folder: '<path d="M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z"/>',
  check: '<polyline points="20 6 9 17 4 12"/>',
  checkSquare: '<rect width="18" height="18" x="3" y="3" rx="2"/><path d="m9 12 2 2 4-4"/>',
  trash: '<path d="M3 6h18"/><path d="M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6"/><path d="M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2"/>',
  x: '<path d="M18 6 6 18"/><path d="m6 6 12 12"/>',
  refresh: '<path d="M21 12a9 9 0 1 1-9-9c2.52 0 4.93 1 6.74 2.74L21 8"/><path d="M21 3v5h-5"/>',
  calendar: '<rect width="18" height="18" x="3" y="4" rx="2"/><line x1="16" x2="16" y1="2" y2="6"/><line x1="8" x2="8" y1="2" y2="6"/><line x1="3" x2="21" y1="10" y2="10"/>',
  link: '<path d="M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71"/><path d="M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71"/>',
  chevronDown: '<path d="m6 9 6 6 6-6"/>',
  smartphone: '<rect width="14" height="20" x="5" y="2" rx="2" ry="2"/><path d="M12 18h.01"/>',
  activity: '<polyline points="22 12 18 12 15 21 9 3 6 12 2 12"/>',
  arrowRight: '<path d="M5 12h14"/><path d="m12 5 7 7-7 7"/>',
  arrowUp: '<path d="m18 15-6-6-6 6"/>',
  arrowDown: '<path d="m6 9 6 6 6-6"/>',
  edit: '<path d="M17 3a2.85 2.83 0 1 1 4 4L7.5 20.5 2 22l1.5-5.5Z"/><path d="m15 5 4 4"/>'
};

const ico = (name, size = 16) =>
  `<svg class="ico" style="width:${size}px;height:${size}px" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${ICONS[name] || ''}</svg>`;

// 注入静态图标
for (const el of document.querySelectorAll('[data-ico]')) {
  el.innerHTML = ico(el.dataset.ico, 17);
}

// 状态
const VALID_PAGES = new Set(['overview', 'channels', 'devices', 'settings']);
function readHashPage() {
  const h = location.hash.replace(/^#\/?/, '').trim();
  return VALID_PAGES.has(h) ? h : 'overview';
}
function setPageHash(nextPage) {
  page = VALID_PAGES.has(nextPage) ? nextPage : 'overview';
  const targetHash = '#' + page;
  if (location.hash !== targetHash) {
    try { history.replaceState(null, '', targetHash); } catch { location.hash = targetHash; }
  }
}
function bestOrigin() {
  const isLocal = location.hostname === '127.0.0.1' || location.hostname === 'localhost';
  if (isLocal && runtime.lanOrigin) return runtime.lanOrigin;
  return previewData?.origin || `${location.protocol}//${location.hostname}:${runtime.port}`;
}

let state = null;
let version = '';
let runtime = { app: 'TVLab', port: 8787, publicBaseUrl: '', lanOrigin: '', discoveryPort: 18788, discoveryActive: false, version: '1.0.0' };
let page = readHashPage();
let settingsTab = sessionStorage.getItem('tvlab-settings-tab') === 'epg' ? 'epg' : 'general';
let viewMode = localStorage.getItem('tvlab-view') || 'list';
let groupFilter = sessionStorage.getItem('tvlab-group') || '';
let channelQuery = '';
let previewMode = 'playable';
let selectMode = false;
const selectedChannels = new Set();
let draft = null;
let editingSource = null;
let editingTv = null;
const tvStatus = new Map();
let gatewayTest = null;
let gatewayTestedAt = 0;
let epgSources = [];
let builtinCatalog = { source: 'embedded', repoUrl: '', syncedAt: '', items: [] };
let builtinLogos = [];
let hostedApk = { apk: null, downloadUrl: '' };
let pairingInfo = { code: '', expiresAt: '' };
let liveClients = [];
let probeResults = new Map();
let probingChannels = false;
let uploadingApk = false;
let pullingRepoApk = false;
let deviceDraft = null;
let logoResults = new Map();
let previewData = null;
let refreshingLogos = false;
let syncingLogoRepo = false;
let toastTimer = null;
let dragSourceId = null;

function setBuiltinCatalog(cat) {
  if (Array.isArray(cat)) {
    builtinCatalog = { source: 'embedded', repoUrl: '', syncedAt: '', items: cat };
  } else if (cat && Array.isArray(cat.items)) {
    builtinCatalog = cat;
  }
  builtinLogos = builtinCatalog.items || [];
}

function previewResolvedLineURL(l) {
  const proto = (l.protocol || 'rtp').toLowerCase();
  const target = (l.target || '').trim();
  if (!target) return '';
  if (proto === 'http' || proto === 'https') return target;
  const base = (state?.gateway?.baseUrl || '').trim().replace(/\/+$/, '');
  const token = (state?.gateway?.token || '').trim();
  let fcc = '';
  let fccType = 'telecom';
  if (proto === 'rtp') {
    if (l.mode === 'inherit') {
      fcc = (state?.fcc || '').trim();
      fccType = state?.fccType || 'telecom';
    } else if (l.mode === 'custom') {
      fcc = (l.fcc || '').trim();
      fccType = l.fccType || 'telecom';
    }
  }
  if (!base) {
    let raw = `${proto}://${target}`;
    if (fcc) raw += `/?fcc=${fcc}${fccType === 'huawei' ? '&fcc-type=huawei' : ''}`;
    return raw;
  }
  const params = [];
  if (fcc) {
    params.push(`fcc=${fcc}`);
    if (fccType === 'huawei') params.push('fcc-type=huawei');
  }
  if (token) params.push(`r2h-token=${encodeURIComponent(token)}`);
  return `${base}/${proto}/${target}${params.length ? '?' + params.join('&') : ''}`;
}

const esc = v => String(v ?? '').replace(/[&<>"']/g, ch => ({
  '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
})[ch]);

const newId = () => Array.from(crypto.getRandomValues(new Uint8Array(12)),
  b => b.toString(16).padStart(2, '0')).join('');

const newLine = () => ({ protocol: 'rtp', target: '', label: '高清', mode: 'inherit', fcc: '', fccType: 'telecom' });

// ==================== 自定义下拉选择器（支持分组与搜索） ====================

function renderSelect({ name, id = '', value = '', options = [], groups = null, placeholder = '请选择', searchable = false, searchPlaceholder = '输入关键词搜索…' }) {
  const flat = groups ? groups.flatMap(g => g.options) : options;
  const matched = flat.find(o => String(o.value) === String(value));
  const label = matched ? matched.label : placeholder;
  const renderOpt = o => {
    const sel = String(o.value) === String(value);
    const searchText = `${o.label} ${o.value} ${o.keywords || ''}`.toLowerCase();
    return `<button type="button" class="c-select-opt" data-opt-value="${esc(o.value)}" data-opt-label="${esc(o.label)}" data-search="${esc(searchText)}" aria-selected="${sel}">
      <span class="c-select-opt-text">${esc(o.label)}</span>
      ${sel ? ico('check', 14) : ''}
    </button>`;
  };
  let listHTML = '';
  if (groups) {
    listHTML = groups.map(g => {
      const opts = g.options.map(renderOpt).join('');
      if (!opts) return '';
      return g.label
        ? `<div class="c-select-group" data-opt-group><div class="c-select-group-label">${esc(g.label)}</div>${opts}</div>`
        : `<div class="c-select-group" data-opt-group>${opts}</div>`;
    }).join('');
  } else {
    listHTML = options.map(renderOpt).join('');
  }
  return `<div class="c-select" data-c-select>
    <input type="hidden" name="${esc(name)}" ${id ? `id="${esc(id)}"` : ''} value="${esc(value)}">
    <button type="button" class="c-select-trigger" data-c-select-trigger aria-expanded="false">
      <span class="c-select-label ${matched ? '' : 'is-placeholder'}">${esc(label)}</span>
      <span class="c-select-chevron">${ico('chevronDown', 14)}</span>
    </button>
    <div class="c-select-menu" data-c-select-menu hidden>
      ${searchable ? `<div class="c-select-search-wrap"><input type="search" class="c-select-search" data-c-select-search placeholder="${esc(searchPlaceholder)}"></div>` : ''}
      <div class="c-select-list" data-c-select-list>${listHTML}<div class="c-select-empty" data-c-select-empty hidden>没有匹配项</div></div>
    </div>
  </div>`;
}

let activeSelectPortal = null; // { sel, menu }

function closeAllSelects(except = null) {
  if (activeSelectPortal && activeSelectPortal.sel !== except) {
    const { sel, menu } = activeSelectPortal;
    sel.classList.remove('is-open');
    const trig = sel.querySelector('[data-c-select-trigger]');
    if (trig) trig.setAttribute('aria-expanded', 'false');
    menu.hidden = true;
    if (sel.isConnected && menu.parentElement !== sel) {
      sel.appendChild(menu);
    } else if (!sel.isConnected) {
      menu.remove();
    }
    activeSelectPortal = null;
  }
}

function positionSelectMenu(selectEl, menu) {
  const trig = selectEl.querySelector('[data-c-select-trigger]');
  if (!trig || !menu) return;
  const r = trig.getBoundingClientRect();
  const menuW = Math.max(r.width, 180);
  const left = Math.max(8, Math.min(r.left, window.innerWidth - menuW - 8));
  const spaceBelow = window.innerHeight - r.bottom - 12;
  const openUp = spaceBelow < 200 && r.top > spaceBelow;
  menu.style.left = `${left}px`;
  menu.style.width = `${menuW}px`;
  if (openUp) {
    menu.style.top = 'auto';
    menu.style.bottom = `${window.innerHeight - r.top + 6}px`;
  } else {
    menu.style.bottom = 'auto';
    menu.style.top = `${r.bottom + 6}px`;
  }
}

document.addEventListener('click', e => {
  const opt = e.target.closest('[data-opt-value]');
  if (opt) {
    e.stopPropagation();
    const sel = activeSelectPortal?.sel || opt.closest('[data-c-select]');
    const menu = activeSelectPortal?.menu || opt.closest('[data-c-select-menu]');
    if (!sel || !menu) return;
    const input = sel.querySelector('input[type="hidden"]');
    const lbl = sel.querySelector('.c-select-label');
    const val = opt.dataset.optValue;
    const text = opt.dataset.optLabel;
    const changed = input.value !== val;
    input.value = val;
    if (lbl) {
      lbl.textContent = text;
      lbl.classList.remove('is-placeholder');
    }
    for (const o of menu.querySelectorAll('[data-opt-value]')) {
      const active = o === opt;
      o.setAttribute('aria-selected', active);
      const oldIco = o.querySelector('.ico');
      if (active && !oldIco) o.insertAdjacentHTML('beforeend', ico('check', 14));
      else if (!active && oldIco) oldIco.remove();
    }
    closeAllSelects();
    if (changed) input.dispatchEvent(new Event('change', { bubbles: true }));
    return;
  }

  const trig = e.target.closest('[data-c-select-trigger]');
  if (trig) {
    e.stopPropagation();
    const sel = trig.closest('[data-c-select]');
    const wasOpen = activeSelectPortal?.sel === sel;
    closeAllSelects();
    if (!wasOpen) {
      const menu = sel.querySelector('[data-c-select-menu]');
      if (!menu) return;
      const host = sel.closest('dialog') || document.body;
      host.appendChild(menu);
      activeSelectPortal = { sel, menu };
      sel.classList.add('is-open');
      trig.setAttribute('aria-expanded', 'true');
      menu.hidden = false;
      positionSelectMenu(sel, menu);
      const search = menu.querySelector('[data-c-select-search]');
      if (search) {
        search.value = '';
        search.dispatchEvent(new Event('input', { bubbles: true }));
        requestAnimationFrame(() => search.focus({ preventScroll: true }));
      } else {
        const list = menu.querySelector('[data-c-select-list]');
        const active = menu.querySelector('[aria-selected="true"]');
        if (list && active) {
          list.scrollTop = Math.max(0, active.offsetTop - Math.floor(list.clientHeight / 2) + Math.floor(active.offsetHeight / 2));
        }
      }
    }
    return;
  }

  if (!e.target.closest('[data-c-select-menu]')) {
    closeAllSelects();
  }
});

document.addEventListener('input', e => {
  const search = e.target.closest('[data-c-select-search]');
  if (!search) return;
  const menu = search.closest('[data-c-select-menu]');
  const term = search.value.trim().toLowerCase();
  let visibleCount = 0;
  for (const opt of menu.querySelectorAll('[data-opt-value]')) {
    const match = !term || (opt.dataset.search || '').includes(term);
    opt.hidden = !match;
    if (match) visibleCount++;
  }
  for (const grp of menu.querySelectorAll('[data-opt-group]')) {
    const anyVis = Array.from(grp.querySelectorAll('[data-opt-value]')).some(o => !o.hidden);
    grp.hidden = !anyVis;
  }
  const empty = menu.querySelector('[data-c-select-empty]');
  if (empty) empty.hidden = visibleCount > 0;
});

document.addEventListener('keydown', e => {
  if (e.key === 'Escape') {
    if (activeSelectPortal) {
      e.preventDefault();
      closeAllSelects();
    } else if (!modal.open && drawer.classList.contains('open')) closeDrawer();
    return;
  }
  if (e.key === '/' && !e.ctrlKey && !e.metaKey && !e.altKey && page === 'channels' && !modal.open && drawerBackdrop.hidden) {
    const active = document.activeElement;
    if (active && active.matches('input,textarea,select,[contenteditable]')) return;
    const input = main.querySelector('[name="channel-search"]');
    if (input) {
      e.preventDefault();
      input.focus();
      input.select();
    }
  }
});
window.addEventListener('resize', () => closeAllSelects());
document.addEventListener('scroll', e => {
  if (!activeSelectPortal) return;
  const t = e.target;
  if (t instanceof Element && t.closest('[data-c-select-menu]')) return;
  closeAllSelects();
}, true);

function notice(msg, isErr = false) {
  clearTimeout(toastTimer);
  (modal.open ? modal : document.body).appendChild(toast);
  toast.textContent = msg;
  toast.className = isErr ? 'visible error' : 'visible';
  toastTimer = setTimeout(() => { toast.className = ''; }, isErr ? 5000 : 2800);
}

function setModalHTML(html) {
  const keepToast = modal.contains(toast);
  if (keepToast) document.body.appendChild(toast);
  modal.innerHTML = html;
  if (keepToast && modal.open) modal.appendChild(toast);
}

function isEditingInMain() {
  const el = document.activeElement;
  return Boolean(el && main.contains(el) && el.matches('input,textarea,select'));
}

async function api(path, options) {
  const res = await fetch(new URL(path.slice(1), document.baseURI), options);
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(data.error || `请求失败 (${res.status})`);
  return data;
}

async function saveState(next, message = '已保存') {
  const res = await api('/api/state', {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json', 'If-Match': version },
    body: JSON.stringify(next)
  });
  version = res.version;
  state = res.state || next;
  notice(message);
}

async function uploadLogoFile(file) {
  if (!/^image\/(png|jpeg|webp|gif)$/.test(file.type)) {
    throw new Error('请选择 PNG、JPEG、WebP 或 GIF 图片');
  }
  if (file.size > 2 * 1024 * 1024) {
    throw new Error('单张台标不能超过 2 MiB');
  }
  const buf = await file.arrayBuffer();
  const res = await fetch(new URL('api/logos/upload', document.baseURI), {
    method: 'POST',
    headers: { 'Content-Type': file.type },
    body: buf
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(data.error || '上传台标失败');
  return data.logo;
}

function groupNames(cfg) {
  return [...new Set([...(cfg.groups || []), ...cfg.channels.map(c => c.group)])].filter(Boolean);
}

function restoreDeviceGroups(cfg) {
  if (!Array.isArray(cfg?.channels)) throw new Error('备份缺少频道列表');
  const known = new Set(groupNames(cfg));
  const missing = new Set();
  for (const device of cfg.tvDevices || []) {
    for (const g of device.allowedGroups || []) {
      if (!known.has(g) && typeof g === 'string' && g.trim()) missing.add(g);
    }
  }
  if (missing.size) cfg.groups = [...known, ...missing];
  return missing.size;
}

function sortChannelsByGroup(cfg) {
  const groups = [...groupNames(cfg), ''];
  const order = new Map(groups.map((g, i) => [g, i]));
  cfg.channels.sort((a, b) => (order.get(a.group) ?? 9999) - (order.get(b.group) ?? 9999));
}

function logoSrc(ch, saved = true) {
  if (!ch.logo) return '';
  if (ch.logo.startsWith('builtin:')) return './api/logo-builtin/' + encodeURIComponent(ch.logo.slice(8));
  if (saved && ch.id) return './api/logo-preview/' + encodeURIComponent(ch.id);
  if (/^https?:\/\//i.test(ch.logo)) return ch.logo;
  return '';
}

// ==================== 主题管理（自动 / 浅色 / 深色） ====================

const THEME_STORAGE_KEY = 'tvlab-theme';
const themeMql = window.matchMedia('(prefers-color-scheme: dark)');
let themeMode = (() => {
  const saved = localStorage.getItem(THEME_STORAGE_KEY);
  return (saved === 'light' || saved === 'dark') ? saved : 'auto';
})();
let resolvedTheme = themeMode === 'auto' ? (themeMql.matches ? 'dark' : 'light') : themeMode;

function themeIconName(mode) {
  return mode === 'light' ? 'sun' : mode === 'dark' ? 'moon' : 'monitor';
}

function themeLabelText(mode) {
  return mode === 'light' ? '浅色' : mode === 'dark' ? '深色' : '自动';
}

function updateThemeControls() {
  for (const btn of document.querySelectorAll('.theme-switch [data-action="set-theme"]')) {
    btn.setAttribute('aria-pressed', String(btn.dataset.value === themeMode));
  }
  const mobileBtn = document.querySelector('.topbar-theme-mobile');
  if (mobileBtn) {
    mobileBtn.innerHTML = ico(themeIconName(themeMode), 15);
    mobileBtn.title = `当前：${themeLabelText(themeMode)}（点击切换主题）`;
    mobileBtn.setAttribute('aria-label', mobileBtn.title);
  }
}

function applyTheme(mode, persist = true) {
  themeMode = (mode === 'light' || mode === 'dark') ? mode : 'auto';
  if (persist) {
    try { localStorage.setItem(THEME_STORAGE_KEY, themeMode); } catch {}
  }
  resolvedTheme = themeMode === 'auto' ? (themeMql.matches ? 'dark' : 'light') : themeMode;
  document.documentElement.dataset.theme = resolvedTheme;
  const meta = document.querySelector('meta[name="theme-color"]');
  if (meta) meta.content = resolvedTheme === 'dark' ? '#131821' : '#f1f5f9';
  updateThemeControls();
  syncAllLogosForTheme();
}

themeMql.addEventListener('change', () => {
  if (themeMode === 'auto') applyTheme('auto', false);
});

updateThemeControls();

// ==================== 浅色模式透明白字台标选择性转墨 ====================

const logoShapeCache = new Map();
const lightLogoCache = new Map(); // abs origSrc -> dataURL | origSrc

function absUrl(src) {
  try { return new URL(src, document.baseURI).href; } catch { return src; }
}

function balanceLogoSize(img) {
  if (!img || !img.naturalWidth || !img.naturalHeight) return;
  const orig = img.dataset.origSrc || img.currentSrc || img.src;
  const key = absUrl(orig);
  const shape = (img.naturalWidth / img.naturalHeight) >= 1.75 ? 'wide' : 'std';
  if (key) logoShapeCache.set(key, shape);
  img.dataset.logoShape = shape;
}

function clampByte(n) {
  return n < 0 ? 0 : n > 255 ? 255 : Math.round(n);
}

function adaptLogoForLight(img) {
  if (resolvedTheme !== 'light' || !img || !img.naturalWidth || !img.naturalHeight) return;
  const orig = img.dataset.origSrc;
  if (!orig) return;
  const key = absUrl(orig);
  if (lightLogoCache.has(key)) {
    const cached = lightLogoCache.get(key);
    if (img.getAttribute('src') !== cached) img.src = cached;
    return;
  }
  try {
    const maxSide = 160;
    const scale = Math.min(1, maxSide / Math.max(img.naturalWidth, img.naturalHeight));
    const w = Math.max(1, Math.round(img.naturalWidth * scale));
    const h = Math.max(1, Math.round(img.naturalHeight * scale));
    const canvas = document.createElement('canvas');
    canvas.width = w;
    canvas.height = h;
    const ctx = canvas.getContext('2d', { willReadFrequently: true });
    if (!ctx) return;
    ctx.drawImage(img, 0, 0, w, h);
    const id = ctx.getImageData(0, 0, w, h);
    const d = id.data;

    // Detect solid-background badge logos by inspecting outer border opacity
    let borderTotal = 0;
    let borderOpaque = 0;
    for (let x = 0; x < w; x++) {
      borderTotal += 2;
      if (d[(x * 4) + 3] > 200) borderOpaque++;
      if (d[(((h - 1) * w + x) * 4) + 3] > 200) borderOpaque++;
    }
    for (let y = 1; y < h - 1; y++) {
      borderTotal += 2;
      if (d[(y * w * 4) + 3] > 200) borderOpaque++;
      if (d[(((y * w) + (w - 1)) * 4) + 3] > 200) borderOpaque++;
    }
    if (borderTotal > 0 && borderOpaque / borderTotal > 0.65) {
      lightLogoCache.set(key, orig);
      return;
    }

    // Measure share of bright neutral (white/light-gray) visible pixels
    let visible = 0;
    let lightNeutral = 0;
    for (let i = 0; i < d.length; i += 4) {
      if (d[i + 3] <= 35) continue;
      visible++;
      const r = d[i], g = d[i + 1], b = d[i + 2];
      const max = r > g ? (r > b ? r : b) : (g > b ? g : b);
      const min = r < g ? (r < b ? r : b) : (g < b ? g : b);
      const sat = max - min;
      const luma = 0.299 * r + 0.587 * g + 0.114 * b;
      if (luma > 185 && sat < 48) lightNeutral++;
    }
    if (!visible || lightNeutral / visible < 0.12) {
      lightLogoCache.set(key, orig);
      return;
    }

    // Selectively convert neutral whites/light-grays to Graphite slate ink; keep colored marks intact
    for (let i = 0; i < d.length; i += 4) {
      if (d[i + 3] <= 20) continue;
      const r = d[i], g = d[i + 1], b = d[i + 2];
      const max = r > g ? (r > b ? r : b) : (g > b ? g : b);
      const min = r < g ? (r < b ? r : b) : (g < b ? g : b);
      const sat = max - min;
      const luma = 0.299 * r + 0.587 * g + 0.114 * b;
      const nw = Math.max(0, Math.min(1, (62 - sat) / 38));
      const lw = Math.max(0, Math.min(1, (luma - 125) / 100));
      const t = nw * lw;
      if (t <= 0) continue;
      const inv = (255 - luma) * 0.42;
      const tr = 20 + inv;
      const tg = 30 + inv;
      const tb = 46 + inv;
      d[i] = clampByte(r * (1 - t) + tr * t);
      d[i + 1] = clampByte(g * (1 - t) + tg * t);
      d[i + 2] = clampByte(b * (1 - t) + tb * t);
    }
    ctx.putImageData(id, 0, 0);
    const adapted = canvas.toDataURL('image/png');
    lightLogoCache.set(key, adapted);
    if (resolvedTheme === 'light' && img.isConnected) img.src = adapted;
  } catch {
    lightLogoCache.set(key, orig);
  }
}

function syncAllLogosForTheme() {
  for (const img of document.querySelectorAll('img[data-logo-img]')) {
    const orig = img.dataset.origSrc;
    if (!orig) continue;
    if (resolvedTheme === 'dark') {
      if (img.getAttribute('src') !== orig) img.src = orig;
    } else {
      const key = absUrl(orig);
      if (lightLogoCache.has(key)) {
        const cached = lightLogoCache.get(key);
        if (img.getAttribute('src') !== cached) img.src = cached;
      } else if (img.complete && img.naturalWidth > 0) {
        adaptLogoForLight(img);
      }
    }
  }
}

document.addEventListener('load', e => {
  if (!(e.target instanceof HTMLImageElement) || !e.target.hasAttribute('data-logo-img')) return;
  balanceLogoSize(e.target);
  const orig = e.target.dataset.origSrc;
  if (resolvedTheme === 'light' && orig && e.target.getAttribute('src') === orig) {
    adaptLogoForLight(e.target);
  }
}, true);

function logoImgSrc(orig) {
  if (resolvedTheme !== 'light') return orig;
  return lightLogoCache.get(absUrl(orig)) || orig;
}

function logoShapeAttr(src) {
  const cached = logoShapeCache.get(absUrl(src));
  return `data-logo-img data-orig-src="${esc(src)}"${cached ? ` data-logo-shape="${cached}"` : ''}`;
}

function logoTile(ch, saved = true) {
  const initials = ch.name?.match(/^CCTV-(.+)$/i)?.[1] || Array.from(ch.name || '台').slice(0, 2).join('');
  const src = logoSrc(ch, saved);
  if (!src) return `<span class="logo-tile is-empty"><span class="initials">${esc(initials)}</span></span>`;
  return `<span class="logo-tile"><img ${logoShapeAttr(src)} src="${esc(logoImgSrc(src))}" alt="" loading="lazy" onerror="this.parentElement.classList.add('is-empty');this.replaceWith(Object.assign(document.createElement('span'),{className:'initials',textContent:'${esc(initials)}'}))"></span>`;
}

function epgLabel(sourceId, epgId) {
  if (!epgId) return '';
  const src = epgSources.find(s => s.id === sourceId);
  const ch = src?.channels?.find(c => c.id === epgId);
  return ch ? ch.name : epgId;
}

function logoTag(ch) {
  const res = logoResults.get(ch.id);
  if (res && res.source === ch.logo) return res.error ? `失败` : '已刷新';
  if (!ch.logo) return '未设置';
  if (ch.logo.startsWith('builtin:')) return '内置';
  if (ch.logo.startsWith('uploaded:')) return '本地';
  if (/^https?:\/\//i.test(ch.logo)) return '远程';
  return '其他';
}

function formatHHMM(xmltvTime) {
  if (!xmltvTime || xmltvTime.length < 12) return '';
  return `${xmltvTime.slice(8, 10)}:${xmltvTime.slice(10, 12)}`;
}

function parseXmltvMs(ts) {
  if (!ts) return NaN;
  const m = String(ts).trim().match(/^(\d{4})(\d{2})(\d{2})(\d{2})(\d{2})(\d{2})(?:\s*([+-]\d{2})(\d{2}))?/);
  if (!m) return NaN;
  const [, y, mo, d, h, mi, s, tzH, tzM] = m;
  const iso = `${y}-${mo}-${d}T${h}:${mi}:${s}${tzH ? `${tzH}:${tzM}` : '+08:00'}`;
  return Date.parse(iso);
}

function logoDisplayName(ref) {
  if (!ref) return '未设置台标';
  if (ref.startsWith('builtin:')) {
    const file = ref.slice(8);
    const item = builtinLogos.find(b => b.file === file);
    return item ? item.name : file;
  }
  if (ref.startsWith('uploaded:')) return '本地上传台标';
  if (/^https?:\/\//i.test(ref)) return '自定义链接台标';
  return ref;
}

function filteredChannels() {
  const term = channelQuery.trim().toLowerCase();
  return state.channels.filter(ch => {
    if (groupFilter && ':' + (ch.group || '') !== groupFilter) return false;
    if (!term) return true;
    const hay = [ch.name, ch.group, ...ch.lines.map(l => `${l.target} ${l.label}`)].join(' ').toLowerCase();
    return hay.includes(term);
  });
}

function formatBytes(n) {
  if (!n || n <= 0) return '0 B';
  if (n >= 1024 * 1024) return `${(n / (1024 * 1024)).toFixed(2)} MB`;
  if (n >= 1024) return `${(n / 1024).toFixed(1)} KB`;
  return `${n} B`;
}

// ==================== 侧边栏与顶栏状态更新 ====================

function renderTopbar() {
  if (verText) verText.textContent = `v${runtime.version}`;
  for (const btn of document.querySelectorAll('.nav-item')) {
    if (btn.dataset.page === page) btn.setAttribute('aria-current', 'page');
    else btn.removeAttribute('aria-current');
  }

  if (sidebarPulse && state) {
    const gwUrl = (state.gateway?.baseUrl || '').trim();
    let gwDot = '';
    let gwText = '未配置';
    if (gwUrl) {
      if (!gatewayTest) { gwDot = ''; gwText = '检测中…'; }
      else if (gatewayTest.ok) { gwDot = 'ok'; gwText = `${gatewayTest.latencyMs ?? 0}ms`; }
      else { gwDot = 'bad'; gwText = '离线'; }
    }
    const discOn = Boolean(runtime.discoveryActive);
    const discPort = runtime.discoveryPort || 18788;
    const origin = bestOrigin();
    sidebarPulse.innerHTML = `<div class="pulse-row">
        <span class="pulse-label"><span class="status-dot ${gwDot}"></span>转发网关</span>
        <span class="pulse-val mono">${esc(gwText)}</span>
      </div>
      <div class="pulse-row">
        <span class="pulse-label"><span class="status-dot ${discOn ? 'accent' : ''}"></span>自动发现</span>
        <span class="pulse-val mono">${discOn ? `UDP ${discPort}` : '手动'}</span>
      </div>
      <div class="pulse-addr">
        <span class="pulse-addr-text mono" title="${esc(origin)}">${esc(origin.replace(/^https?:\/\//i, ''))}</span>
        <button type="button" class="icon-btn-tiny" data-action="copy-text" data-text="${esc(origin)}" title="复制服务地址">${ico('copy', 13)}</button>
      </div>`;
  }

  if (!topbar || !state) return;
  const mobileBrand = `<button type="button" class="topbar-brand-mobile" data-page="overview" aria-label="TVLab 首页">
    <svg viewBox="0 0 32 32" width="22" height="22" fill="none" aria-hidden="true">
      <defs>
        <linearGradient id="tvlabTopBg" x1="4" y1="0" x2="28" y2="32" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stop-color="#119795"/>
          <stop offset="100%" stop-color="#0a5455"/>
        </linearGradient>
      </defs>
      <rect width="32" height="32" rx="7.6" fill="url(#tvlabTopBg)"/>
      <rect x="0.4" y="0.4" width="31.2" height="31.2" rx="7.2" stroke="rgba(94,234,212,0.38)" stroke-width="0.8"/>
      <path d="M12.1 6.9 16 10.7 19.9 6.9" stroke="#fff" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
      <rect x="6.5" y="10.7" width="19" height="14.1" rx="3.2" stroke="#fff" stroke-width="2"/>
      <path d="M14.3 14.9 19.25 17.75 14.3 20.6 Z" fill="#5eead4"/>
    </svg>
  </button>`;

  let title = '概览';
  let sub = '运行状态、在线终端与频道分布';
  let actions = `<button type="button" class="btn sm soft" data-action="refresh-overview">${ico('refresh', 13)} 刷新状态</button>`;

  if (page === 'channels') {
    const groups = groupNames(state);
    const counts = new Map();
    for (const c of state.channels) counts.set(c.group || '', (counts.get(c.group || '') || 0) + 1);
    const hasUngrouped = counts.has('');
    if (groupFilter && ![...groups, ...(hasUngrouped ? [''] : [])].includes(groupFilter.slice(1))) groupFilter = '';
    const vis = filteredChannels();
    const totalLines = vis.reduce((s, c) => s + c.lines.length, 0);
    title = !groupFilter ? '全部频道' : groupFilter === ':' ? '未分组' : groupFilter.slice(1);
    sub = `${vis.length} 个频道 · ${totalLines} 条线路`;
    actions = `<button type="button" class="btn sm ghost" data-action="open-import">${ico('upload', 13)} 批量导入</button>
      <button type="button" class="btn sm ghost" data-action="open-automatch">${ico('sparkles', 13)} 智能匹配</button>
      <button type="button" class="btn sm primary" data-action="new-ch">${ico('plus', 14)} 新增频道</button>`;
  } else if (page === 'devices') {
    const onlineCnt = liveClients.filter(c => c.online).length;
    const boundCnt = (state.tvDevices || []).length;
    title = '设备与客户端';
    sub = `${onlineCnt} 台在线 · ${boundCnt} 台已绑定`;
    actions = `<button type="button" class="btn sm ghost" data-action="open-adb-bootstrap">${ico('upload', 13)} ADB 装机</button>
      <button type="button" class="btn sm ghost" data-action="reload-clients">${ico('refresh', 13)} 刷新状态</button>
      <button type="button" class="btn sm primary" data-action="device-add">${ico('plus', 14)} 添加电视</button>`;
  } else if (page === 'settings') {
    title = '设置';
    sub = '网关、FCC、台标仓库、EPG 与备份';
    actions = `<div class="sub-tabs" role="tablist" aria-label="设置分类">
      <button type="button" class="sub-tab" data-action="set-settings-tab" data-value="general" aria-selected="${settingsTab === 'general'}">基础与网络</button>
      <button type="button" class="sub-tab" data-action="set-settings-tab" data-value="epg" aria-selected="${settingsTab === 'epg'}">EPG 节目单</button>
    </div>`;
  }

  topbar.innerHTML = `<div class="topbar-title-group">
    ${mobileBrand}
    <h1 class="topbar-title">${esc(title)}</h1>
    <span class="topbar-sub tnum">${esc(sub)}</span>
    <button type="button" class="btn sm icon-only soft topbar-theme-mobile" data-action="cycle-theme" title="当前：${esc(themeLabelText(themeMode))}（点击切换主题）" aria-label="切换主题">${ico(themeIconName(themeMode), 15)}</button>
  </div>
  <div class="topbar-actions">${actions}</div>`;
  updateThemeControls();
}

// ==================== 悬浮批量条 ====================

function renderFloatingBulk() {
  if (page !== 'channels' || !selectMode) {
    floatingBulk.hidden = true;
    document.body.classList.remove('has-bulk');
    return;
  }
  const vis = filteredChannels();
  const allVisSelected = vis.length > 0 && vis.every(c => selectedChannels.has(c.id));
  floatingBulk.hidden = false;
  document.body.classList.add('has-bulk');
  floatingBulk.innerHTML = `<span>已选 ${selectedChannels.size} 个频道</span>
    <button type="button" data-action="bulk-toggle-all">${allVisSelected ? '取消全选' : '全选当前'}</button>
    <button type="button" data-action="bulk-move" ${selectedChannels.size ? '' : 'disabled'}>迁移分组</button>
    <button type="button" class="danger-pill" data-action="bulk-delete" ${selectedChannels.size ? '' : 'disabled'}>删除</button>
    <button type="button" data-action="exit-select">完成</button>`;
}

// ==================== 主页面渲染 ====================

function renderChannelsPage() {
  const groups = groupNames(state);
  const counts = new Map();
  for (const c of state.channels) counts.set(c.group || '', (counts.get(c.group || '') || 0) + 1);
  const hasUngrouped = counts.has('');
  if (groupFilter && ![...groups, ...(hasUngrouped ? [''] : [])].includes(groupFilter.slice(1))) groupFilter = '';
  const vis = filteredChannels();

  const groupItems = [
    ['', '全部', state.channels.length],
    ...groups.map(g => [':' + g, g, counts.get(g) || 0]),
    ...(hasUngrouped ? [[':', '未分组', counts.get('')]] : [])
  ];

  const probeBadge = ch => {
    const p = probeResults.get(ch.id);
    if (!p) return '';
    return `<span class="probe-dot ${p.ok ? 'ok' : 'bad'}" title="${esc(p.detail)}"></span>`;
  };

  let bodyHTML = '';
  if (!vis.length) {
    bodyHTML = `<div class="card empty-state">
      <span class="empty-motif">${ico('tv', 32)}</span>
      <div class="empty-title">${state.channels.length ? '没有找到匹配的频道' : '还没有添加频道'}</div>
      <div>${state.channels.length ? '尝试清空搜索词或切换其他分组。' : '批量导入 M3U / TXT 后可自动合并同名多线路并匹配内置台标。'}</div>
      ${state.channels.length ? '' : '<button type="button" class="btn primary" data-action="open-import" style="margin-top:6px;">批量导入 M3U / TXT</button>'}
    </div>`;
  } else if (viewMode === 'grid') {
    bodyHTML = `<div class="ch-grid">${vis.map(ch => {
      const sel = selectedChannels.has(ch.id);
      const epg = epgLabel(ch.epgSourceId, ch.epgId);
      const primary = ch.lines[0] || {};
      const proto = (primary.protocol || 'rtp').toUpperCase();
      const fccOn = ch.lines.some(l => l.protocol === 'rtp' && (l.mode === 'custom' ? Boolean(l.fcc) : l.mode === 'inherit' && Boolean(state.fcc)));
      return `<article class="ch-card ${sel ? 'is-selected' : ''}" data-ch-card="${esc(ch.id)}">
        <div class="ch-card-top">
          ${selectMode ? `<input class="ch-check" type="checkbox" name="select-ch" value="${esc(ch.id)}" ${sel ? 'checked' : ''}>` : ''}
          ${logoTile(ch, true)}
          <div class="ch-card-info">
            <div class="ch-card-title-row">
              ${probeBadge(ch)}
              <strong class="ch-card-title" title="${esc(ch.name)}">${esc(ch.name)}</strong>
            </div>
            <div class="ch-card-meta">
              <span>${esc(ch.group || '未分组')}</span>
              <span>·</span>
              <span class="tnum">${ch.lines.length} 线路</span>
            </div>
          </div>
          ${fccOn ? '<span class="pill ok ch-card-fcc">FCC</span>' : ''}
        </div>
        <div class="ch-card-bar">
          <div class="ch-card-stream">
            <span class="proto-chip">${esc(proto)}</span>
            <span class="mono truncate" title="${esc(primary.target || '')}">${esc(primary.target || '未配置地址')}</span>
          </div>
          <div class="ch-card-bar-actions">
            ${epg
              ? `<button type="button" class="epg-trigger" data-action="preview-epg" data-id="${esc(ch.id)}" title="${esc(epg)} · 查看今日节目单"><span class="epg-dot"></span>节目单</button>`
              : '<span class="epg-none">无 EPG</span>'}
            ${selectMode ? '' : `<button type="button" class="ch-card-edit-btn" data-action="edit-ch" data-id="${esc(ch.id)}">编辑</button>`}
          </div>
        </div>
      </article>`;
    }).join('')}</div>`;
  } else {
    bodyHTML = `<section class="card ch-list">
      <div class="ch-list-head" aria-hidden="true">
        <span></span>
        <span style="text-align:center;">台标</span>
        <span>频道</span>
        <span>主线路地址</span>
        <span class="ch-col-lines">线路</span>
        <span class="ch-col-epg">EPG</span>
        <span style="text-align:right;">${selectMode ? '' : '操作'}</span>
      </div>
      ${vis.map(ch => {
        const sel = selectedChannels.has(ch.id);
        const epg = epgLabel(ch.epgSourceId, ch.epgId);
        const primary = ch.lines[0] || {};
        const proto = (primary.protocol || 'rtp').toUpperCase();
        const fccOn = ch.lines.some(l => l.protocol === 'rtp' && (l.mode === 'custom' ? Boolean(l.fcc) : l.mode === 'inherit' && Boolean(state.fcc)));
        return `<article class="ch-row ${sel ? 'is-selected' : ''}" draggable="${!selectMode}" data-ch-id="${esc(ch.id)}">
          ${selectMode
            ? `<input class="ch-check" type="checkbox" name="select-ch" value="${esc(ch.id)}" ${sel ? 'checked' : ''}>`
            : `<span class="ch-drag" title="按住上下拖动排序">${ico('grip', 14)}</span>`}
          ${logoTile(ch, true)}
          <div class="ch-main">
            <div class="ch-name-line">${probeBadge(ch)}<strong>${esc(ch.name)}</strong></div>
            <div class="ch-group-label">${esc(ch.group || '未分组')}</div>
          </div>
          <div class="ch-stream-cell">
            <span class="proto-chip">${esc(proto)}</span>
            <span class="mono truncate" title="${esc(primary.target || '')}">${esc(primary.target || '—')}</span>
          </div>
          <div class="ch-lines-col">
            <span class="ch-meta-text">${ch.lines.length} 线${fccOn ? ' · FCC' : ''}</span>
          </div>
          <div class="ch-epg-col">
            ${epg
              ? `<button type="button" class="pill accent btn-pill" data-action="preview-epg" data-id="${esc(ch.id)}" title="${esc(epg)} · 查看今日节目单"><span class="pill-text">${esc(epg)}</span></button>`
              : '<span class="ch-epg-empty">—</span>'}
          </div>
          <div class="ch-actions">
            ${selectMode ? '' : `<button type="button" class="btn sm ghost" data-action="edit-ch" data-id="${esc(ch.id)}">编辑</button>`}
          </div>
        </article>`;
      }).join('')}
    </section>`;
  }

  return `<div class="ch-toolbar-stack">
    <div class="group-bar">
      ${groupItems.map(([val, name, cnt]) => `<button type="button" class="group-pill" data-action="filter-group" data-value="${esc(val)}" aria-pressed="${val === groupFilter}"><span>${esc(name)}</span><small>${cnt}</small></button>`).join('')}
      <button type="button" class="btn sm ghost" data-action="open-groups" style="margin-left:auto;">${ico('folder', 13)} 管理分组</button>
    </div>
    <div class="filter-bar">
      <div class="search-wrap">
        <span class="search-ico">${ico('search', 14)}</span>
        <input type="search" name="channel-search" placeholder="搜索频道名或组播地址…" value="${esc(channelQuery)}">
        <span class="search-kbd" aria-hidden="true">/</span>
      </div>
      <div class="filter-bar-right">
        <button type="button" class="btn sm ghost" data-action="probe-channels" ${probingChannels || !vis.length ? 'disabled' : ''}>${ico('activity', 13)} ${probingChannels ? '体检中…' : '线路体检'}</button>
        <button type="button" class="btn sm ${selectMode ? 'tint' : 'ghost'}" data-action="toggle-select">${ico('checkSquare', 13)} ${selectMode ? '退出多选' : '批量多选'}</button>
        <div class="seg-control" role="group" aria-label="视图切换">
          <button type="button" data-action="set-view" data-value="list" aria-pressed="${viewMode === 'list'}">${ico('list', 13)} 列表</button>
          <button type="button" data-action="set-view" data-value="grid" aria-pressed="${viewMode === 'grid'}">${ico('grid', 13)} 卡片</button>
        </div>
      </div>
    </div>
  </div>
  ${bodyHTML}`;
}

async function ensureGatewayStatus(force = false) {
  const baseUrl = (state?.gateway?.baseUrl || '').trim();
  if (!baseUrl) { gatewayTest = null; return; }
  if (!force && gatewayTest && Date.now() - gatewayTestedAt < 30000) return;
  try {
    gatewayTest = await api('/api/gateway/test', {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ baseUrl, token: state.gateway?.token || '' })
    });
    gatewayTestedAt = Date.now();
  } catch (err) {
    gatewayTest = { ok: false, detail: err.message };
  }
}

function renderOverviewPage() {
  const totalCh = state.channels.length;
  const totalLines = state.channels.reduce((s, c) => s + c.lines.length, 0);
  const fccCount = state.channels.filter(ch => ch.lines.some(l => l.protocol === 'rtp' && (l.mode === 'custom' ? Boolean(l.fcc) : l.mode === 'inherit' && Boolean(state.fcc)))).length;
  const epgLinked = state.channels.filter(c => c.epgId && c.epgSourceId).length;
  const epgPct = totalCh ? Math.round((epgLinked / totalCh) * 100) : 0;
  const latestEpgTime = epgSources.map(s => s.refreshedAt).filter(Boolean).sort().pop();
  const epgSub = latestEpgTime
    ? `最近更新 ${new Date(latestEpgTime).toLocaleTimeString('zh-CN', { timeZone: 'Asia/Shanghai', hour: '2-digit', minute: '2-digit', hour12: false })}`
    : (state.epgSources.length ? '尚未刷新' : '未配置 EPG 源');

  const gwUrl = (state.gateway?.baseUrl || '').trim();
  const gwHost = gwUrl.replace(/^https?:\/\//i, '');
  let gwVal = '未配置';
  let gwIsText = true;
  let gwStatus = '';
  let gwSub = '前往设置填写 rtp2httpd 地址';
  if (gwUrl) {
    if (!gatewayTest) {
      gwVal = '检测中';
      gwSub = gwHost;
    } else if (gatewayTest.ok) {
      gwVal = `${gatewayTest.latencyMs ?? 0}<small>ms</small>`;
      gwIsText = false;
      gwStatus = '<span class="status-inline ok"><span class="status-dot ok"></span>正常</span>';
      gwSub = gwHost;
    } else {
      gwVal = '离线';
      gwStatus = '<span class="status-inline bad"><span class="status-dot bad"></span>异常</span>';
      gwSub = gatewayTest.detail || gwHost;
    }
  }

  let probeOk = 0, probeBad = 0;
  for (const ch of state.channels) {
    const r = probeResults.get(ch.id);
    if (!r) continue;
    if (r.ok) probeOk++; else probeBad++;
  }
  const chSub = (probeOk + probeBad) > 0
    ? `${totalLines} 线路 · 体检 ${probeOk} 正常${probeBad ? ` / ${probeBad} 异常` : ''}`
    : `${totalLines} 线路 · ${fccCount} 开启 FCC`;

  const onlineList = liveClients.filter(c => c.online);
  const boundCount = (state.tvDevices || []).length;
  const apkMeta = hostedApk?.apk;
  const origin = bestOrigin();
  const m3uUrl = `${origin}/playlist.m3u`;
  const bootstrapUrl = `${origin}/tv/bootstrap`;

  const groups = groupNames(state);
  const counts = new Map();
  for (const c of state.channels) counts.set(c.group || '', (counts.get(c.group || '') || 0) + 1);
  const groupSegs = [
    ...groups.map(g => ({ val: ':' + g, name: g, count: counts.get(g) || 0 })),
    ...(counts.has('') ? [{ val: ':', name: '未分组', count: counts.get('') }] : [])
  ].filter(s => s.count > 0).sort((a, b) => b.count - a.count);
  const maxGroupCnt = groupSegs.length ? groupSegs[0].count : 1;

  return `<section class="ov-metrics" aria-label="核心运行指标">
    <button type="button" class="ov-hero" data-page="devices">
      <div class="ov-metric-label">
        <span>在线电视</span>
        <span class="tnum" style="color:var(--muted);">${boundCount} 已绑定</span>
      </div>
      <div class="ov-hero-val">${onlineList.length}<small>台</small></div>
      <div class="ov-metric-note">${esc(apkMeta ? `托管客户端 v${apkMeta.version}` : '暂未托管客户端 APK')}</div>
    </button>

    <div class="ov-supports">
      <button type="button" class="ov-support" data-page="channels">
        <div class="ov-metric-label">
          <span>频道总数</span>
          ${probeBad ? `<span class="status-inline bad"><span class="status-dot bad"></span>${probeBad} 异常</span>` : ''}
        </div>
        <div class="ov-support-val">${totalCh}<small>个</small></div>
        <div class="ov-metric-note tnum">${esc(chSub)}</div>
      </button>

      <button type="button" class="ov-support" data-page="settings">
        <div class="ov-metric-label">
          <span>转发网关</span>
          ${gwStatus}
        </div>
        <div class="ov-support-val ${gwIsText ? 'is-text' : ''}">${gwVal}</div>
        <div class="ov-metric-note mono">${esc(gwSub)}</div>
      </button>

      <button type="button" class="ov-support" data-page="settings">
        <div class="ov-metric-label">
          <span>EPG 覆盖</span>
          <span class="tnum" style="color:var(--muted);">${epgLinked}/${totalCh}</span>
        </div>
        <div class="ov-support-val">${epgPct}<small>%</small></div>
        <div class="ov-metric-note tnum">${esc(epgSub)}</div>
      </button>
    </div>
  </section>

  <div class="ov-layout">
    <div class="ov-col">
      <section class="card card-pad">
        <div class="section-head">
          <h2>实时收看与终端</h2>
          <button type="button" class="btn sm ghost" data-page="devices">管理设备</button>
        </div>
        ${onlineList.length
          ? `<div class="ov-live-list">${onlineList.map(c => {
              const chObj = state.channels.find(x => x.id === c.channelId || x.name === c.channelName);
              return `<div class="ov-live-row">
                ${chObj ? logoTile(chObj, true) : `<span class="logo-tile is-empty">${ico('monitor', 15)}</span>`}
                <div class="ov-live-info">
                  <div class="ov-live-title">
                    <span class="live-dot"></span>
                    <span>${esc(c.name || c.model || c.clientId)}</span>
                    ${c.appVersion ? `<span class="tnum" style="font-size:11.5px;font-weight:500;color:var(--muted);">v${esc(c.appVersion)}</span>` : ''}
                  </div>
                  <div class="ov-live-sub">
                    <span>${c.channelName ? `正在播放 ${esc(c.channelName)}` : '待机中'}</span>
                    ${c.ip ? `<span>·</span><span class="mono">${esc(c.ip)}</span>` : ''}
                  </div>
                </div>
              </div>`;
            }).join('')}</div>`
          : `<div class="ov-live-empty">
              <span class="empty-motif">${ico('monitor', 26)}</span>
              <div class="empty-title">当前没有正在播放的电视终端</div>
              <div style="font-size:12px;">打开 TVLab TV 并通过 6 位配对码接入后，这里会实时显示在看频道</div>
            </div>`}
      </section>

      <section class="card card-pad">
        <div class="section-head">
          <h2>频道分布</h2>
          <span class="section-meta tnum">${groupSegs.length} 个分组</span>
        </div>
        ${groupSegs.length
          ? `<div class="hbar-list">${groupSegs.map((s, i) => {
              const pct = Math.max(4, Math.round((s.count / maxGroupCnt) * 100));
              const alpha = Math.max(0.28, 1 - i * 0.14).toFixed(2);
              return `<button type="button" class="hbar-row" data-action="filter-group" data-value="${esc(s.val)}" title="查看「${esc(s.name)}」频道">
                <span class="hbar-label">${esc(s.name)}</span>
                <span class="hbar-track"><span class="hbar-fill" style="width:${pct}%;opacity:${alpha};display:block;"></span></span>
                <span class="hbar-count">${s.count}</span>
              </button>`;
            }).join('')}</div>`
          : '<div style="color:var(--muted);font-size:13px;padding-top:10px;">暂无频道数据</div>'}
      </section>
    </div>

    <section class="card card-pad">
      <div class="section-head">
        <h2>服务摘要</h2>
        <button type="button" class="btn sm ghost" data-action="open-m3u-preview">M3U 预览</button>
      </div>
      <div class="ov-kv-list">
        <div class="ov-kv">
          <span class="ov-kv-k">TVLab 接入</span>
          <span class="ov-kv-v">
            <span class="mono truncate" title="${esc(origin)}">${esc(origin)}</span>
            <button type="button" class="icon-btn-tiny" data-action="copy-text" data-text="${esc(origin)}" title="复制服务地址">${ico('copy', 13)}</button>
          </span>
        </div>
        <div class="ov-kv">
          <span class="ov-kv-k">标准 M3U</span>
          <span class="ov-kv-v">
            <span class="mono truncate" title="${esc(m3uUrl)}">/playlist.m3u</span>
            <button type="button" class="icon-btn-tiny" data-action="copy-text" data-text="${esc(m3uUrl)}" title="复制 M3U 链接">${ico('copy', 13)}</button>
          </span>
        </div>
        <div class="ov-kv">
          <span class="ov-kv-k">客户端协议</span>
          <span class="ov-kv-v">
            <span class="mono truncate" title="${esc(bootstrapUrl)}">/tv/bootstrap</span>
            <button type="button" class="icon-btn-tiny" data-action="copy-text" data-text="${esc(bootstrapUrl)}" title="复制客户端接口">${ico('copy', 13)}</button>
          </span>
        </div>
        <div class="ov-kv">
          <span class="ov-kv-k">远程配置</span>
          <span class="ov-kv-v">按电视独立下发</span>
        </div>
        <div class="ov-kv">
          <span class="ov-kv-k">托管 APK</span>
          <span class="ov-kv-v">${apkMeta ? `<span class="mono">v${esc(apkMeta.version)}</span>` : '<span style="color:var(--muted);">未上传</span>'}</span>
        </div>
        <div class="ov-kv">
          <span class="ov-kv-k">内置台标</span>
          <span class="ov-kv-v tnum">${builtinLogos.length} 个（${builtinCatalog.source === 'repo' ? '仓库同步' : '内置'}）</span>
        </div>
      </div>
    </section>
  </div>`;
}

function formatPairCode(code) {
  if (!code) return '------';
  return code.length === 6 ? `${code.slice(0, 3)} ${code.slice(3)}` : code;
}

function summarizePolicy(pol) {
  const p = pol || state.clientPolicy || {};
  const bits = [];
  if (p.audioDecoder === 'ffmpeg') bits.push('FFmpeg 音频');
  else if (p.audioDecoder === 'system') bits.push('系统音频');
  if (p.aspectRatio && p.aspectRatio !== 'auto') bits.push(p.aspectRatio === 'fit' ? '原始比例' : p.aspectRatio === 'fill' ? '全屏铺满' : p.aspectRatio);
  if (p.autoSwitchLine === 'on') bits.push('自动切线');
  if (p.autoStartOnBoot === 'on') bits.push('开机自启');
  return bits.length ? bits.join(' · ') : '跟随电视本地';
}

// A completed TV pairing updates both the device list and the server's If-Match tag.
let deviceRefreshId = 0;
let navSeq = 0;
async function refreshDeviceState() {
  if (uploadingApk || pullingRepoApk || page !== 'devices' || modal.open || !drawerBackdrop.hidden) return null;
  const id = ++deviceRefreshId;
  const previous = version;
  const [clients, snap, pair] = await Promise.all([api('/api/clients'), api('/api/state'), api('/api/pairing')]);
  if (page !== 'devices' || id !== deviceRefreshId || previous !== version || modal.open || !drawerBackdrop.hidden || uploadingApk || pullingRepoApk) return null;
  const changed = snap.version !== version || pair.code !== pairingInfo?.code ||
    JSON.stringify(clients.clients || []) !== JSON.stringify(liveClients);
  liveClients = clients.clients || [];
  state = snap.state;
  version = snap.version;
  pairingInfo = pair;
  return Boolean(changed);
}

setInterval(async () => {
  if (!state || document.hidden || page !== 'devices' || modal.open || !drawerBackdrop.hidden || main.contains(document.activeElement) && document.activeElement.matches('input,textarea,summary') || uploadingApk || pullingRepoApk) return;
  try {
    if ((await refreshDeviceState()) === true) {
      const expanded = main.querySelector('.pair-fallback')?.open;
      render();
      if (expanded) main.querySelector('.pair-fallback').open = true;
    }
  } catch { /* Keep the last good snapshot during a transient disconnect. */ }
}, 10000);

function renderDevicesPage() {
  const devices = state.tvDevices || [];
  const origin = bestOrigin();
  const apk = hostedApk?.apk;
  const dlUrl = apk ? `${origin}/tv/app.apk` : '';
  const boundClientIds = new Set(devices.map(d => d.clientId).filter(Boolean));
  const unboundClients = liveClients.filter(c => c.online && !boundClientIds.has(c.clientId));
  const discActive = Boolean(runtime.discoveryActive);
  const discPort = runtime.discoveryPort || 18788;

  const listHtml = devices.map(dev => {
    const live = dev.clientId ? liveClients.find(c => c.clientId === dev.clientId) : null;
    const st = tvStatus.get(dev.id);
    const groupDesc = dev.allowedGroups?.length ? `可见：${dev.allowedGroups.join('、')}` : '全部频道';
    const polDesc = summarizePolicy(dev.policy);
    const statusParts = [];
    if (live?.online) statusParts.push(`在线 · ${live.channelName ? '正在播放 ' + live.channelName : '待机中'}`);
    else if (live) statusParts.push('离线');
    else statusParts.push('待接入');
    if (live?.appVersion) statusParts.push(`v${live.appVersion}`);
    statusParts.push(groupDesc);
    statusParts.push(polDesc);

    return `<div class="source-row">
      <div class="ch-main">
        <div class="ch-name-line">
          ${live?.online ? '<span class="live-dot"></span>' : ''}
          <strong>${esc(dev.name || dev.clientId || dev.address)}</strong>
          ${dev.clientId ? `<span class="pill mono">${esc(dev.clientId)}</span>` : ''}
        </div>
        <div class="ch-sub">${esc(statusParts.join(' · '))}</div>
        ${st ? `<div class="ch-sub" style="color:${st.error ? 'var(--danger)' : 'var(--ok)'};">${esc(st.error || st.info)}</div>` : ''}
      </div>
      <div class="btn-row">
        <button type="button" class="btn sm tint" data-action="device-config" data-id="${esc(dev.id)}">配置与策略</button>
        ${dev.address && apk ? `<button type="button" class="btn sm soft" data-action="adb-install-hosted" data-id="${esc(dev.id)}">ADB 装 v${esc(apk.version)}</button>` : ''}
        <button type="button" class="btn sm danger" data-action="tv-delete" data-id="${esc(dev.id)}">删除</button>
      </div>
    </div>`;
  }).join('');

  return `<div class="devices-top-grid">
    <section class="card card-pad setting-section">
      <div class="section-head">
        <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap;">
          <h2>配对码接入</h2>
          <span class="status-inline ${discActive ? 'ok' : ''}"><span class="status-dot ${discActive ? 'accent' : ''}"></span>${discActive ? `自动发现 · UDP ${discPort}` : '手动地址模式'}</span>
        </div>
        <button type="button" class="btn sm ghost" data-action="refresh-pairing">${ico('refresh', 13)} 换一个</button>
      </div>
      <p class="card-desc">打开 TVLab TV 自动发现同局域网服务，遥控器输入下方 6 位配对码即可绑定（有效 10 分钟）。</p>
      <div class="pair-code-box">
        <span class="pair-code-digits mono">${esc(formatPairCode(pairingInfo?.code))}</span>
        <button type="button" class="btn sm soft" data-action="copy-text" data-text="${esc(pairingInfo?.code || '')}">${ico('copy', 13)} 复制</button>
      </div>
      <details class="pair-fallback">
        <summary>跨网段或未搜到服务？查看手动接入地址</summary>
        <div class="ov-endpoint-row" style="margin-top:8px;">
          <span class="mono truncate">${esc(origin)}</span>
          <button type="button" class="btn sm soft" data-action="copy-text" data-text="${esc(origin)}">${ico('copy', 13)} 复制地址</button>
        </div>
      </details>
      ${unboundClients.length ? `<div style="display:flex;flex-direction:column;gap:8px;margin-top:2px;">
        <div style="font-size:12px;color:var(--accent);font-weight:600;">发现未绑定客户端</div>
        ${unboundClients.map(c => `<div class="ov-endpoint-row">
          <span style="font-size:13px;">${esc(c.name || c.model || c.clientId)} <small class="mono" style="color:var(--muted);">${esc(c.ip || '')}</small></span>
          <button type="button" class="btn sm tint" data-action="bind-client" data-id="${esc(c.clientId)}">绑定</button>
        </div>`).join('')}
      </div>` : ''}
    </section>

    <section class="card card-pad setting-section">
      <div class="section-head">
        <h2>APK 托管与内网 OTA</h2>
        <span class="section-meta mono">${apk ? `v${esc(apk.version)}` : '未托管'}</span>
      </div>
      <p class="card-desc">电视启动检测 <span class="mono">/tv/version</span>，发现新版后从内网 <span class="mono">/tv/app.apk</span> 下载安装。</p>
      <div class="ota-stage-box">
        <div class="ota-stage-info">
          ${apk
            ? `<strong>v${esc(apk.version)} <small style="font-weight:400;color:var(--muted);" class="tnum">· ${esc(formatBytes(apk.size))}</small></strong>
               <span class="mono" style="font-size:11.5px;color:var(--muted);">SHA256 ${esc((apk.sha256 || '').slice(0, 12))}…</span>`
            : `<strong style="color:var(--text-2);">暂未托管客户端安装包</strong>
               <span class="mono" style="font-size:11.5px;color:var(--muted);">${esc(state.apkRepo || 'shwhy1998/tvlab')} Releases</span>`}
        </div>
        <div class="btn-row" style="flex-shrink:0;">
          <button type="button" class="btn sm tint" data-action="pull-repo-apk" ${pullingRepoApk ? 'disabled' : ''}>${ico('download', 13)} ${pullingRepoApk ? '拉取中…' : '仓库拉取'}</button>
          <label class="btn sm soft" style="cursor:pointer;">
            ${ico('upload', 13)} ${uploadingApk ? '上传中…' : '上传 APK'}
            <input type="file" id="apk-upload-input" accept=".apk,application/vnd.android.package-archive" hidden ${uploadingApk ? 'disabled' : ''}>
          </label>
          ${apk ? '<button type="button" class="btn sm danger" data-action="delete-apk">移除</button>' : ''}
        </div>
      </div>
      <div class="card-foot-note">
        ${apk
          ? `<span class="truncate">下载地址：<span class="mono">${esc(dlUrl)}</span></span><button type="button" class="icon-btn-tiny" data-action="copy-text" data-text="${esc(dlUrl)}" title="复制下载地址">${ico('copy', 13)}</button>`
          : '<span>可从仓库一键拉取正式版，或手动上传本地 APK 托管</span>'}
      </div>
    </section>
  </div>

  <section class="card card-pad setting-section">
    <div class="section-head">
      <h2>家庭电视列表</h2>
      <span class="section-meta">可按单台电视独立下发可见分组与播放策略</span>
    </div>
    ${listHtml || `<div class="ov-live-empty">
      <span class="empty-motif">${ico('monitor', 26)}</span>
      <div class="empty-title">还没有已绑定的电视</div>
      <div style="font-size:12px;">输入上方 6 位配对码后自动出现，也可点击右上角「添加电视」预先配置</div>
    </div>`}
  </section>`;
}

function openEpgSourceModal(src) {
  setModalHTML(`<div class="modal-head">
    <h2 id="modal-title">${src ? '编辑 EPG 来源' : '添加 EPG 来源'}</h2>
    <button type="button" class="btn icon-only soft" data-close-modal>${ico('x', 15)}</button>
  </div>
  <form id="epg-source-modal-form" class="modal-body" data-source="${esc(src?.id || '')}">
    <label class="field">
      <span>来源名称</span>
      <input class="input" name="source-name" value="${esc(src?.name || '')}" required placeholder="例如 上海电信 EPG">
    </label>
    <label class="field">
      <span>XMLTV 地址</span>
      <input class="input mono" type="url" name="source-url" value="${esc(src?.url || '')}" required placeholder="https://…/epg.xml">
    </label>
    <div class="btn-row" style="justify-content:flex-end;margin-top:4px;">
      <button type="button" class="btn soft" data-close-modal>取消</button>
      <button type="submit" class="btn primary">${src ? '保存修改' : '添加来源'}</button>
    </div>
  </form>`);
  modal.querySelector('#epg-source-modal-form').addEventListener('submit', async e => {
    e.preventDefault();
    const form = e.currentTarget;
    const id = form.dataset.source;
    const item = {
      id: id || newId(),
      name: form.elements['source-name'].value.trim(),
      url: form.elements['source-url'].value.trim()
    };
    try {
      const next = structuredClone(state);
      if (id) next.epgSources = next.epgSources.map(s => s.id === id ? item : s);
      else next.epgSources.push(item);
      await saveState(next, '已保存 EPG 来源');
      epgSources = await api('/api/epg').catch(() => epgSources);
      modal.close();
      render();
    } catch (err) {
      notice(err.message, true);
    }
  });
  modal.showModal();
}

function renderSettingsPage() {
  const sourceList = state.epgSources.map(src => {
    const rep = epgSources.find(s => s.id === src.id && s.url === src.url);
    let sub = '尚未刷新';
    if (rep?.error) sub = `刷新失败：${rep.error}`;
    else if (rep?.refreshedAt) {
      const t = new Date(rep.refreshedAt).toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai', hour12: false });
      sub = `${rep.channels?.length || 0} 个频道 · 已关联 ${rep.matchedCount || 0} 个 · ${t}`;
    }
    return `<div class="epg-source-item">
      <div class="ch-main">
        <div class="ch-name-line"><strong>${esc(src.name)}</strong></div>
        <div class="ch-sub mono" title="${esc(src.url)}">${esc(src.url)}</div>
        <div class="ch-sub" style="color:var(--accent);">${esc(sub)}</div>
      </div>
      <div class="btn-row" style="flex-shrink:0;">
        <button type="button" class="btn sm soft" data-action="refresh-epg" data-id="${esc(src.id)}">刷新</button>
        <button type="button" class="btn sm soft" data-action="source-edit" data-id="${esc(src.id)}">编辑</button>
        <button type="button" class="btn sm danger" data-action="remove-source" data-id="${esc(src.id)}">删除</button>
      </div>
    </div>`;
  }).join('');

  const bodyHTML = settingsTab === 'epg'
    ? `<section class="card card-pad setting-section">
        <div class="setting-head">
          <h2>电子节目单（EPG）</h2>
          <div class="btn-row">
            <button type="button" class="btn sm soft" data-action="refresh-epg" ${state.epgSources.length ? '' : 'disabled'}>${ico('refresh', 13)} 刷新全部</button>
            <button type="button" class="btn sm tint" data-action="source-add">${ico('plus', 13)} 添加来源</button>
          </div>
        </div>
        <form id="epg-schedule" class="epg-sched-bar">
          <label class="field" style="flex:1;min-width:220px;">
            <span>每日自动刷新时间（北京时间，错过开机自动补刷）</span>
            <input class="input" name="refresh-times" value="${esc(state.epgRefreshTimes.join('、'))}" required>
          </label>
          <button type="submit" class="btn soft">保存时间</button>
        </form>
        <div style="display:flex;flex-direction:column;gap:10px;">${sourceList || '<p style="margin:0;color:var(--muted);font-size:13px;">暂无 EPG 来源，点击右上角「添加来源」配置 XMLTV 地址。</p>'}</div>
      </section>`
    : `<div class="settings-grid">
        <form id="gateway-form" class="card card-pad setting-section">
          <div class="setting-head">
            <h2>转发网关（rtp2httpd）</h2>
            <span class="pill ${gatewayTest ? (gatewayTest.ok ? 'ok' : '') : (state.gateway?.baseUrl ? 'ok' : '')}" ${gatewayTest && !gatewayTest.ok ? 'style="color:var(--danger);background:var(--danger-soft);"' : ''}>${gatewayTest ? (gatewayTest.ok ? `正常 · ${gatewayTest.latencyMs ?? 0}ms` : '连接异常') : (state.gateway?.baseUrl ? '已配置' : '未配置')}</span>
          </div>
          <p style="margin:0;color:var(--muted);font-size:12.5px;">TVLab 自动拼装可播流地址，rtp2httpd 仅作无状态转发引擎。</p>
          <div class="grid-2-wide">
            <label class="field"><span>网关地址（Base URL）</span><input class="input mono" name="gwBaseUrl" value="${esc(state.gateway?.baseUrl || '')}" placeholder="http://192.168.1.1:5140"></label>
            <label class="field"><span>认证令牌（可选）</span><input class="input mono" name="gwToken" value="${esc(state.gateway?.token || '')}" placeholder="留空即无认证"></label>
          </div>
          <div class="btn-row" style="margin-top:auto;">
            <button type="submit" class="btn tint">保存网关</button>
            <button type="button" class="btn soft" data-action="test-gateway-form">测试连通性</button>
            ${gatewayTest ? `<span class="gw-test-inline" title="${esc(gatewayTest.detail)}" style="color:${gatewayTest.ok ? 'var(--ok)' : 'var(--danger)'};">${esc(gatewayTest.detail)}</span>` : ''}
          </div>
        </form>

        <form id="fcc-form" class="card card-pad setting-section">
          <div class="setting-head">
            <h2>默认快速换台（FCC）</h2>
            <span class="pill ${state.fcc ? 'ok' : ''}">${state.fcc ? '已启用' : '未配置'}</span>
          </div>
          <p style="margin:0;color:var(--muted);font-size:12.5px;">RTP 组播频道默认继承此 FCC 地址与协议类型，实现秒级换台。</p>
          <div class="grid-2-wide">
            <label class="field"><span>默认 FCC 地址</span><input class="input mono" name="fcc" value="${esc(state.fcc)}" placeholder="例如 10.0.0.1:7777"></label>
            <div class="field"><span>FCC 协议类型</span>
              ${renderSelect({
                name: 'fccType',
                value: state.fccType === 'huawei' ? 'huawei' : 'telecom',
                options: [
                  { value: 'telecom', label: '电信 / 中兴 / 烽火' },
                  { value: 'huawei', label: '华为' }
                ]
              })}
            </div>
          </div>
          <div style="margin-top:auto;"><button type="submit" class="btn tint">保存 FCC</button></div>
        </form>

        <form id="logo-repo-form" class="card card-pad setting-section">
          <div class="setting-head">
            <h2>台标仓库源</h2>
            <span class="pill">${builtinLogos.length} 个 · ${builtinCatalog.source === 'repo' ? '仓库同步' : '内置快照'}</span>
          </div>
          <p style="margin:0;color:var(--muted);font-size:12.5px;">台标内置在管理台，通过 GitHub 仓库 <span class="mono">logo/</span> 目录维护并可在线同步。</p>
          <label class="field"><span>仓库 Raw 目录地址</span>
            <input class="input mono" type="url" name="logoRepoUrl" value="${esc(state.logoRepoUrl || '')}" required placeholder="https://raw.githubusercontent.com/shwhy1998/tvlab/main/logo">
          </label>
          <div class="btn-row" style="margin-top:auto;">
            <button type="submit" class="btn tint">保存地址</button>
            <button type="button" class="btn soft" data-action="sync-logo-repo" ${syncingLogoRepo ? 'disabled' : ''}>${ico('refresh', 13)} ${syncingLogoRepo ? '同步中…' : '同步仓库'}</button>
            ${builtinCatalog.source === 'repo' ? '<button type="button" class="btn soft" data-action="reset-logo-repo">恢复内置</button>' : ''}
          </div>
        </form>

        <section class="card card-pad setting-section">
          <div class="setting-head">
            <h2>配置备份与恢复</h2>
            <span class="pill">JSON 快照</span>
          </div>
          <p style="margin:0;color:var(--muted);font-size:12.5px;">导出完整 settings.json 留档（含频道、网关、设备策略），或导入历史备份一键恢复。</p>
          <div class="field">
            <span>当前数据摘要</span>
            <div class="backup-summary-bar">${state.channels.length} 个频道 · ${state.epgSources.length} 个 EPG 来源 · ${(state.tvDevices || []).length} 台绑定电视</div>
          </div>
          <div class="btn-row" style="margin-top:auto;">
            <a class="btn tint" href="./api/config/export" download="tvlab-settings.json">${ico('download', 14)} 导出备份</a>
            <label class="btn soft" style="cursor:pointer;">${ico('upload', 14)} 导入恢复<input type="file" id="restore-config-file" accept=".json,application/json" hidden></label>
          </div>
        </section>
      </div>`;

  return bodyHTML;
}

function openM3uPreviewModal() {
  const paint = () => {
    const content = previewMode === 'raw'
      ? (previewData?.rawContent || '正在生成…')
      : (previewData?.content || '正在生成…');
    setModalHTML(`<div class="modal-head">
      <h2 id="modal-title">实时 M3U 订阅预览</h2>
      <button type="button" class="btn icon-only soft" data-close-modal>${ico('x', 15)}</button>
    </div>
    <div class="modal-body">
      <div class="btn-row" style="justify-content:space-between;">
        <div class="seg-control" role="group">
          <button type="button" data-m3u-mode="playable" aria-pressed="${previewMode === 'playable'}">可播地址（网关）</button>
          <button type="button" data-m3u-mode="raw" aria-pressed="${previewMode === 'raw'}">原始组播（Raw）</button>
        </div>
        <button type="button" class="btn sm soft" data-action="copy-text" data-text="${esc(content)}">${ico('copy', 13)} 复制全文</button>
      </div>
      <pre class="code-box mono" style="max-height:48vh;">${esc(content)}</pre>
    </div>`);
    modal.querySelectorAll('[data-m3u-mode]').forEach(b => {
      b.addEventListener('click', () => { previewMode = b.dataset.m3uMode; paint(); });
    });
  };
  paint();
  modal.showModal();
}

function render() {
  closeAllSelects();
  renderTopbar();
  if (page === 'overview') main.innerHTML = renderOverviewPage();
  else if (page === 'channels') main.innerHTML = renderChannelsPage();
  else if (page === 'devices') main.innerHTML = renderDevicesPage();
  else main.innerHTML = renderSettingsPage();
  renderFloatingBulk();
}

function openDeviceDrawer(dev) {
  draft = null;
  const basePol = state.clientPolicy || {};
  deviceDraft = dev
    ? structuredClone(dev)
    : { id: '', name: '', clientId: '', address: '', allowedGroups: [], policy: structuredClone(basePol) };
  if (!deviceDraft.policy) deviceDraft.policy = structuredClone(basePol);
  renderDeviceDrawer();
  drawerOpener = document.activeElement;
  drawer.inert = false;
  drawerBackdrop.hidden = false;
  drawer.setAttribute('aria-hidden', 'false');
  requestAnimationFrame(() => { if (!drawer.inert) { drawer.classList.add('open'); drawer.querySelector('input:not([type=hidden])')?.focus({ preventScroll: true }); } });
}

function renderDeviceDrawer() {
  if (!deviceDraft) return;
  const allGroups = groupNames(state);
  const hasSubset = Array.isArray(deviceDraft.allowedGroups) && deviceDraft.allowedGroups.length > 0;
  const allowed = new Set(hasSubset ? deviceDraft.allowedGroups : allGroups);
  const p = deviceDraft.policy || state.clientPolicy || {};

  drawer.innerHTML = `<div class="drawer-head">
    <h2>${deviceDraft.id ? `配置「${esc(deviceDraft.name || deviceDraft.clientId)}」` : '添加电视设备'}</h2>
    <button type="button" class="btn icon-only soft" data-close-drawer aria-label="关闭">${ico('x', 16)}</button>
  </div>
  <form id="device-drawer-form" class="drawer-body">
    <div class="grid-2">
      <label class="field"><span>设备备注名</span><input class="input" name="dev-name" value="${esc(deviceDraft.name || '')}" required placeholder="例如 客厅小米电视"></label>
      <label class="field"><span>客户端 ID（配对后自动填入）</span><input class="input mono" name="dev-client-id" value="${esc(deviceDraft.clientId || '')}" placeholder="可选，如 tv-living"></label>
    </div>
    <label class="field"><span>ADB 地址（仅首次装包用，可留空）</span><input class="input mono" name="dev-addr" value="${esc(deviceDraft.address || '')}" placeholder="例如 192.168.1.50:5555"></label>
    ${allGroups.length ? `<div class="field">
      <span>该电视可见频道分组</span>
      <div class="group-checks">
        <label class="group-check-chip"><input type="checkbox" name="dev-all-groups" ${hasSubset ? '' : 'checked'}><span>全部频道（含未分组及新增分组）</span></label>
        ${allGroups.map(g => `<label class="group-check-chip"><input type="checkbox" name="dev-group" value="${esc(g)}" ${allowed.has(g) ? 'checked' : ''}><span>${esc(g)}</span></label>`).join('')}
      </div>
    </div>` : ''}
    <div class="setting-head" style="margin-top:6px;">
      <span style="font-size:13px;font-weight:600;color:var(--text-2);">专属远程配置（仅作用于这台电视）</span>
    </div>
    <div class="grid-2">
      <div class="field"><span>画面比例</span>
        ${renderSelect({
          name: 'p-aspectRatio', value: p.aspectRatio || 'auto',
          options: [
            { value: 'auto', label: '保持电视本地' },
            { value: 'fit', label: '原始比例' },
            { value: 'fill', label: '全屏铺满' },
            { value: '16:9', label: '16:9' },
            { value: '4:3', label: '4:3' }
          ]
        })}
      </div>
      <div class="field"><span>音频解码</span>
        ${renderSelect({
          name: 'p-audioDecoder', value: p.audioDecoder || 'ffmpeg',
          options: [
            { value: 'ffmpeg', label: '优先 FFmpeg' },
            { value: 'system', label: '系统默认' },
            { value: 'auto', label: '保持电视本地' }
          ]
        })}
      </div>
      <div class="field"><span>上下键切台方向</span>
        ${renderSelect({
          name: 'p-channelSwitchOrder', value: p.channelSwitchOrder || 'auto',
          options: [
            { value: 'auto', label: '保持电视本地' },
            { value: 'normal', label: '上键上一台' },
            { value: 'reverse', label: '上键下一台' }
          ]
        })}
      </div>
      <div class="field"><span>异常自动切备用线</span>
        ${renderSelect({
          name: 'p-autoSwitchLine', value: p.autoSwitchLine || 'on',
          options: [
            { value: 'on', label: '开启' },
            { value: 'off', label: '关闭' },
            { value: 'auto', label: '保持电视本地' }
          ]
        })}
      </div>
      <div class="field"><span>右上角时钟</span>
        ${renderSelect({
          name: 'p-showClock', value: p.showClock || 'on',
          options: [
            { value: 'on', label: '显示' },
            { value: 'off', label: '隐藏' },
            { value: 'auto', label: '保持电视本地' }
          ]
        })}
      </div>
      <div class="field"><span>频道台标</span>
        ${renderSelect({
          name: 'p-showLogo', value: p.showLogo || 'on',
          options: [
            { value: 'on', label: '显示' },
            { value: 'off', label: '隐藏' },
            { value: 'auto', label: '保持电视本地' }
          ]
        })}
      </div>
      <div class="field"><span>EPG 进度条</span>
        ${renderSelect({
          name: 'p-showEpgProgress', value: p.showEpgProgress || 'on',
          options: [
            { value: 'on', label: '显示' },
            { value: 'off', label: '隐藏' },
            { value: 'auto', label: '保持电视本地' }
          ]
        })}
      </div>
      <div class="field"><span>开机自启</span>
        ${renderSelect({
          name: 'p-autoStartOnBoot', value: p.autoStartOnBoot || 'auto',
          options: [
            { value: 'auto', label: '保持电视本地' },
            { value: 'on', label: '开启' },
            { value: 'off', label: '关闭' }
          ]
        })}
      </div>
      <div class="field"><span>信息栏停留时长</span>
        ${renderSelect({
          name: 'p-osdTimeoutSec', value: String(p.osdTimeoutSec ?? 5),
          options: [
            { value: '0', label: '保持电视本地' },
            { value: '3', label: '3 秒' },
            { value: '5', label: '5 秒' },
            { value: '8', label: '8 秒' },
            { value: '12', label: '12 秒' }
          ]
        })}
      </div>
    </div>
  </form>
  <div class="drawer-foot">
    <div></div>
    <div class="btn-row">
      <button type="button" class="btn soft" data-close-drawer>取消</button>
      <button type="submit" form="device-drawer-form" class="btn primary">保存并推送到该电视</button>
    </div>
  </div>`;
  const all = drawer.querySelector('input[name="dev-all-groups"]');
  if (all) {
    const groups = drawer.querySelectorAll('input[name="dev-group"]');
    all.addEventListener('change', () => {
      if (all.checked) groups.forEach(box => { box.checked = true; });
    });
    groups.forEach(box => box.addEventListener('change', () => { all.checked = false; }));
  }
}

function openAdbBootstrapModal() {
  const apk = hostedApk?.apk;
  setModalHTML(`<div class="modal-head">
    <h2 id="modal-title">ADB 首次装机工具</h2>
    <button type="button" class="btn icon-only soft" data-close-modal>${ico('x', 15)}</button>
  </div>
  <div class="modal-body">
    <p style="margin:0;color:var(--muted);font-size:13px;">仅在第一次给新电视安装 APK 时使用。装好后打开 TVLab TV 用上方 6 位配对码直连，日常无需再开 ADB。</p>
    <label class="field"><span>电视 ADB 地址（局域网 IP 或 IP:5555）</span>
      <input class="input mono" id="adb-boot-addr" placeholder="例如 192.168.1.50:5555" autofocus>
    </label>
    <div id="adb-boot-status" style="font-size:12.5px;color:var(--muted);"></div>
  </div>
  <div class="modal-foot">
    <button type="button" class="btn soft" id="adb-boot-test">测试连接</button>
    ${apk ? `<button type="button" class="btn primary" id="adb-boot-hosted">推装托管 APK v${esc(apk.version)}</button>` : ''}
    <label class="btn ${apk ? 'soft' : 'primary'}" style="cursor:pointer;">选择本地 APK 推装<input type="file" id="adb-boot-file" accept=".apk,application/vnd.android.package-archive" hidden></label>
  </div>`);
  const addrEl = modal.querySelector('#adb-boot-addr');
  const stEl = modal.querySelector('#adb-boot-status');
  const setSt = (msg, isErr = false) => { stEl.style.color = isErr ? 'var(--danger)' : 'var(--ok)'; stEl.textContent = msg; };

  modal.querySelector('#adb-boot-test').addEventListener('click', async () => {
    const address = addrEl.value.trim();
    if (!address) return setSt('请先输入电视 IP', true);
    setSt('正在连接电视（首次请在电视点允许调试）…');
    try {
      const res = await api('/api/adb/test', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ address }) });
      setSt(`已连接：${res.model || address}${res.android ? ' (Android ' + res.android + ')' : ''}`);
    } catch (err) { setSt(err.message, true); }
  });

  const hostedBtn = modal.querySelector('#adb-boot-hosted');
  if (hostedBtn) {
    hostedBtn.addEventListener('click', async () => {
      const address = addrEl.value.trim();
      if (!address) return setSt('请先输入电视 IP', true);
      hostedBtn.disabled = true;
      setSt('正在推送并安装托管 APK（约需 10–30 秒）…');
      try {
        const res = await api('/api/adb/install-hosted-apk', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ address, launch: true }) });
        setSt(`安装成功 (v${res.version})，已在电视启动`);
      } catch (err) { setSt(err.message, true); } finally { hostedBtn.disabled = false; }
    });
  }

  modal.querySelector('#adb-boot-file').addEventListener('change', async e => {
    const file = e.target.files[0];
    const address = addrEl.value.trim();
    if (!file) return;
    if (!address) return setSt('请先输入电视 IP', true);
    setSt(`正在上传并安装 ${file.name}…`);
    try {
      const fd = new FormData();
      fd.append('address', address);
      fd.append('launch', 'true');
      fd.append('file', file);
      await api('/api/adb/install-apk', { method: 'POST', body: fd });
      setSt(`已成功安装 ${file.name} 并在电视启动`);
    } catch (err) { setSt(err.message, true); }
  });
  modal.showModal();
}

// ==================== 右侧抽屉：频道编辑 ====================

function openChannelDrawer(ch) {
  deviceDraft = null;
  draft = ch ? structuredClone(ch) : {
    id: '', name: '', group: groupFilter.slice(1), logo: '', epgId: '', epgSourceId: '', lines: [{ ...newLine(), label: '高清' }]
  };
  if (draft.lines?.length && !draft.lines[0].label) {
    draft.lines[0].label = '高清';
  }
  renderDrawer();
  drawerOpener = document.activeElement;
  drawer.inert = false;
  drawerBackdrop.hidden = false;
  drawer.setAttribute('aria-hidden', 'false');
  requestAnimationFrame(() => { if (!drawer.inert) { drawer.classList.add('open'); drawer.querySelector('input:not([type=hidden])')?.focus({ preventScroll: true }); } });
}

let drawerOpener;
function closeDrawer() {
  closeAllSelects();
  drawer.classList.remove('open');
  drawer.inert = true;
  if (drawerOpener?.isConnected) drawerOpener.focus({ preventScroll: true });
  drawer.setAttribute('aria-hidden', 'true');
  setTimeout(() => {
    if (!drawer.classList.contains('open')) {
      drawerBackdrop.hidden = true;
      draft = null;
      deviceDraft = null;
    }
  }, 220);
}

function renderDrawer() {
  if (!draft) return;
  const groups = groupNames(state);
  const currentEpgVal = draft.epgId ? `${draft.epgSourceId}:${draft.epgId}` : '';
  const epgGroups = [{ label: '', options: [{ value: '', label: '不关联', keywords: 'none 无 清空' }] }];
  for (const src of epgSources) {
    if (src.channels?.length) {
      epgGroups.push({
        label: src.name,
        options: src.channels.map(c => ({
          value: `${src.id}:${c.id}`,
          label: `${c.name} (${c.id})`,
          keywords: `${src.name} ${c.name} ${c.id}`
        }))
      });
    }
  }
  if (draft.epgId && !epgSources.some(s => s.id === draft.epgSourceId && s.channels?.some(c => c.id === draft.epgId))) {
    epgGroups.push({
      label: '当前关联',
      options: [{ value: currentEpgVal, label: `${draft.epgId}`, keywords: draft.epgId }]
    });
  }

  const isSavedLogo = state.channels.some(c => c.id === draft.id && c.logo === draft.logo);

  const linesHTML = draft.lines.map((l, idx) => {
    const isDirect = l.protocol === 'http' || l.protocol === 'https';
    const resolved = previewResolvedLineURL(l);
    return `<div class="line-box" data-line-row>
    <div class="line-box-head">
      <span>线路 ${idx + 1}</span>
      <div class="btn-row">
        ${idx > 0 ? `<button type="button" class="btn sm soft" data-action="line-up" data-index="${idx}">上移</button>` : ''}
        ${draft.lines.length > 1 ? `<button type="button" class="btn sm danger" data-action="line-remove" data-index="${idx}">移除</button>` : ''}
      </div>
    </div>
    <div class="grid-2">
      <div class="field"><span>协议</span>
        ${renderSelect({
          name: 'protocol',
          value: l.protocol || 'rtp',
          options: [
            { value: 'rtp', label: 'RTP' },
            { value: 'udp', label: 'UDP' },
            { value: 'http', label: 'HTTP' },
            { value: 'https', label: 'HTTPS' }
          ]
        })}
      </div>
      <label class="field"><span>${idx === 0 ? '标签（默认高清，可修改）' : '标签（多线路必填）'}</span>
        <input class="input" name="label" value="${esc(l.label)}" placeholder="例如 高清 / 超高清 / 4K">
      </label>
    </div>
    <label class="field"><span>${isDirect ? '直连播放地址' : '组播地址'}</span>
      <input class="input mono" name="target" value="${esc(l.target)}" required placeholder="${isDirect ? 'https://…/live.m3u8' : '233.x.x.x:端口 或 源IP@组播:端口'}">
    </label>
    <div class="fcc-wrap" style="${isDirect ? 'display:none;' : ''}">
      <div class="field"><span>FCC 快速换台</span>
        ${renderSelect({
          name: 'mode',
          value: l.mode || 'inherit',
          options: [
            { value: 'inherit', label: '跟随默认 FCC' },
            { value: 'off', label: '关闭' },
            { value: 'custom', label: '自定义地址' }
          ]
        })}
      </div>
      <div class="grid-2 custom-fcc" style="margin-top:8px;${l.mode === 'custom' ? '' : 'display:none;'}">
        <label class="field"><span>FCC 地址</span><input class="input mono" name="fcc" value="${esc(l.fcc)}" placeholder="IPv4:端口"></label>
        <div class="field"><span>FCC 类型</span>
          ${renderSelect({
            name: 'fccType',
            value: l.fccType === 'huawei' ? 'huawei' : 'telecom',
            options: [
              { value: 'telecom', label: '电信 / 中兴 / 烽火' },
              { value: 'huawei', label: '华为' }
            ]
          })}
        </div>
      </div>
    </div>
    ${resolved ? `<div class="line-resolved mono" title="经网关拼装后的最终播放地址">输出：${esc(resolved)}</div>` : ''}
  </div>`;
  }).join('');

  drawer.innerHTML = `<div class="drawer-head">
    <h2>${draft.id ? '编辑频道' : '新增频道'}</h2>
    <button type="button" class="btn icon-only soft" data-close-drawer aria-label="关闭">${ico('x', 16)}</button>
  </div>
  <form id="drawer-form" class="drawer-body">
    <div class="grid-2">
      <label class="field"><span>频道名称</span><input class="input" name="name" value="${esc(draft.name)}" required placeholder="例如 CCTV-1"></label>
      <div class="field"><span>所属分组</span>
        ${renderSelect({
          name: 'group',
          value: draft.group || '',
          options: [
            { value: '', label: '未分组' },
            ...groups.map(g => ({ value: g, label: g }))
          ]
        })}
      </div>
    </div>
    <div class="field"><span>关联 EPG 节目单</span>
      ${renderSelect({
        name: 'epg-ref',
        value: currentEpgVal,
        groups: epgGroups,
        placeholder: '不关联',
        searchable: true,
        searchPlaceholder: '搜索 EPG 频道名或 ID…'
      })}
    </div>
    <div class="field">
      <span>频道台标</span>
      <input type="hidden" name="logo" value="${esc(draft.logo)}">
      <div class="drawer-logo-row">
        <div class="drawer-logo-info">
          ${logoTile(draft, isSavedLogo)}
          <span class="drawer-logo-name">${esc(logoDisplayName(draft.logo))}</span>
        </div>
        <div class="btn-row">
          <button type="button" class="btn sm soft" data-action="pick-builtin-draft">内置台标库</button>
          ${draft.logo ? '<button type="button" class="btn sm soft" data-action="clear-draft-logo">清除</button>' : ''}
        </div>
      </div>
    </div>
    <div class="setting-head" style="margin-top:4px;">
      <span style="font-size:13px;font-weight:600;color:var(--text-2);">播放线路</span>
      <button type="button" class="btn sm soft" data-action="line-add">${ico('plus', 13)} 添加线路</button>
    </div>
    ${linesHTML}
  </form>
  <div class="drawer-foot">
    <div>${draft.id ? '<button type="button" class="btn danger" data-action="delete-ch">删除频道</button>' : ''}</div>
    <div class="btn-row">
      <button type="button" class="btn soft" data-close-drawer>取消</button>
      <button type="submit" form="drawer-form" class="btn primary">保存</button>
    </div>
  </div>`;
}

function syncDraftFromDrawer() {
  const form = drawer.querySelector('#drawer-form');
  if (!form || !draft) return;
  draft.name = form.elements.name.value.trim();
  draft.group = form.elements.group.value;
  const epgRef = form.elements['epg-ref'].value;
  if (epgRef && epgRef.includes(':')) {
    const i = epgRef.indexOf(':');
    draft.epgSourceId = epgRef.slice(0, i);
    draft.epgId = epgRef.slice(i + 1);
  } else {
    draft.epgSourceId = '';
    draft.epgId = '';
  }
  draft.logo = form.elements.logo.value.trim();
  draft.lines = Array.from(form.querySelectorAll('[data-line-row]')).map(row => ({
    protocol: row.querySelector('[name="protocol"]').value,
    target: row.querySelector('[name="target"]').value.trim(),
    label: row.querySelector('[name="label"]').value.trim(),
    mode: row.querySelector('[name="mode"]').value,
    fcc: row.querySelector('[name="fcc"]').value.trim(),
    fccType: row.querySelector('[name="fccType"]').value
  }));
}

// ==================== 现代自定义弹窗（零原生 alert/confirm/prompt） ====================

function openConfirm({ title, desc, okText = '确认', danger = false }) {
  return new Promise(resolve => {
    setModalHTML(`<div class="modal-head"><h2 id="modal-title">${esc(title)}</h2><button type="button" class="btn icon-only soft" data-modal-res="0">${ico('x', 15)}</button></div>
      <div class="modal-body"><p style="margin:0;color:var(--text-2);">${esc(desc)}</p></div>
      <div class="modal-foot">
        <button type="button" class="btn soft" data-modal-res="0">取消</button>
        <button type="button" class="btn ${danger ? 'danger' : 'primary'}" data-modal-res="1">${esc(okText)}</button>
      </div>`);
    let accepted = false;
    const onClick = e => {
      const b = e.target.closest('[data-modal-res]');
      if (!b) return;
      accepted = b.dataset.modalRes === '1';
      modal.close();
    };
    modal.addEventListener('click', onClick);
    modal.addEventListener('close', () => {
      modal.removeEventListener('click', onClick);
      resolve(accepted);
    }, { once: true });
    modal.showModal();
  });
}

function openLogoUrlModal(ch) {
  setModalHTML(`<div class="modal-head"><h2 id="modal-title">设置「${esc(ch.name)}」台标链接</h2><button type="button" class="btn icon-only soft" data-close-modal>${ico('x', 15)}</button></div>
    <form id="logo-url-form" class="modal-body">
      <label class="field"><span>图片 URL（留空则清除台标）</span>
        <input class="input" type="url" name="url" value="${esc(/^https?:\/\//i.test(ch.logo) ? ch.logo : '')}" placeholder="https://…/logo.png" autofocus>
      </label>
    </form>
    <div class="modal-foot">
      <button type="button" class="btn soft" data-close-modal>取消</button>
      <button type="submit" form="logo-url-form" class="btn primary">保存</button>
    </div>`);
  modal.querySelector('#logo-url-form').addEventListener('submit', async e => {
    e.preventDefault();
    try {
      const next = structuredClone(state);
      next.channels.find(c => c.id === ch.id).logo = e.target.elements.url.value.trim();
      await saveState(next, '已更新台标链接');
      modal.close();
      render();
    } catch (err) {
      notice(err.message, true);
    }
  });
  modal.showModal();
}

function openBuiltinLogoModal(onPick) {
  const renderGrid = q => {
    const term = q.trim().toLowerCase();
    const list = builtinLogos.filter(item =>
      !term || item.name.toLowerCase().includes(term) || item.file.toLowerCase().includes(term) ||
      (item.aliases || []).some(a => a.toLowerCase().includes(term))
    );
    return list.map(item => {
      const src = './api/logo-builtin/' + encodeURIComponent(item.file);
      return `<button type="button" class="builtin-pick" data-pick-file="${esc(item.file)}">
      <img ${logoShapeAttr(src)} src="${esc(logoImgSrc(src))}" alt="" loading="lazy">
      <span>${esc(item.name)}</span>
    </button>`;
    }).join('') || '<p style="color:var(--muted);font-size:13px;">没有匹配的内置台标</p>';
  };

  setModalHTML(`<div class="modal-head">
    <h2 id="modal-title">内置台标库（${builtinLogos.length} 个）</h2>
    <button type="button" class="btn icon-only soft" data-close-modal>${ico('x', 15)}</button>
  </div>
  <div class="modal-body">
    <input class="input" type="search" id="builtin-search" placeholder="搜索央视、卫视或频道名…" autofocus>
    <div class="builtin-grid" id="builtin-grid">${renderGrid('')}</div>
  </div>`);
  modal.querySelector('#builtin-search').addEventListener('input', e => {
    modal.querySelector('#builtin-grid').innerHTML = renderGrid(e.target.value);
  });
  modal.querySelector('#builtin-grid').addEventListener('click', async e => {
    const b = e.target.closest('[data-pick-file]');
    if (!b) return;
    modal.close();
    await onPick('builtin:' + b.dataset.pickFile);
  });
  modal.showModal();
}

// Empty allowedGroups means unrestricted, including ungrouped and future channels.
function changeChannelGroup(cfg, oldName, newName) {
  const next = structuredClone(cfg);
  next.groups = groupNames(next);
  const index = next.groups.indexOf(oldName);
  if (index < 0) throw new Error('分组已变更，请重新操作');
  if (newName) next.groups[index] = newName;
  else next.groups.splice(index, 1);
  for (const channel of next.channels) {
    if (channel.group === oldName) channel.group = newName;
  }
  const remaining = new Set(next.groups);
  for (const device of next.tvDevices || []) {
    if (!device.allowedGroups?.includes(oldName)) continue;
    const groups = device.allowedGroups.map(g => g === oldName ? newName : g).filter(Boolean);
    if (!groups.some(g => remaining.has(g))) {
      throw new Error(`「${device.name || device.clientId || '电视设备'}」仅能查看此分组，请先为它选择其他分组`);
    }
    device.allowedGroups = [...new Set(groups)];
  }
  sortChannelsByGroup(next);
  return next;
}

function openGroupsModal() {
  let renamingIdx = -1;
  let confirmDelIdx = -1;
  let dragIdx = -1;

  const commitOrder = async (fromIdx, toIdx) => {
    if (fromIdx < 0 || toIdx < 0 || fromIdx === toIdx) return;
    const next = structuredClone(state);
    next.groups = groupNames(next);
    const [moved] = next.groups.splice(fromIdx, 1);
    next.groups.splice(toIdx, 0, moved);
    sortChannelsByGroup(next);
    try {
      await saveState(next, '已调整分组顺序');
    } catch (err) {
      return notice(err.message, true);
    }
    render();
    paint();
  };

  const paint = () => {
    const groups = groupNames(state);
    const totalCount = groups.length;
    setModalHTML(`<div class="modal-head">
      <div style="display:flex;align-items:center;gap:8px;">
        <h2 id="modal-title">管理频道分组</h2>
        <span class="pill">${totalCount} 个</span>
      </div>
      <button type="button" class="btn icon-only soft" data-close-modal>${ico('x', 15)}</button>
    </div>
    <div class="modal-body">
      <form id="new-group-form" class="grp-add-bar">
        <input class="input" name="name" placeholder="输入新分组名称，回车添加…" required>
        <button type="submit" class="btn tint">${ico('plus', 14)} 添加</button>
      </form>
      ${groups.length ? `<div class="grp-mgr-list">
        ${groups.map((g, i) => {
          const cnt = state.channels.filter(c => c.group === g).length;
          if (renamingIdx === i) {
            return `<form class="grp-mgr-row is-editing" data-rename-form="${i}">
              <input class="input grp-rename-input" name="val" value="${esc(g)}" required>
              <div class="btn-row" style="flex-shrink:0;">
                <button type="submit" class="btn sm tint">保存</button>
                <button type="button" class="btn sm soft" data-gm="cancel">取消</button>
              </div>
            </form>`;
          }
          if (confirmDelIdx === i) {
            return `<div class="grp-mgr-row is-confirming">
              <span style="font-size:13px;color:var(--text-2);flex:1;min-width:0;">删除「<strong>${esc(g)}</strong>」？${cnt ? `<span style="color:var(--muted);">（${cnt} 个频道将移至未分组）</span>` : ''}</span>
              <div class="btn-row" style="flex-shrink:0;">
                <button type="button" class="btn sm danger" data-gm="confirm-del" data-idx="${i}">确认删除</button>
                <button type="button" class="btn sm soft" data-gm="cancel">取消</button>
              </div>
            </div>`;
          }
          return `<div class="grp-mgr-row" draggable="true" data-grp-idx="${i}">
            <span class="grp-drag" title="按住拖动排序">${ico('grip', 15)}</span>
            <div class="grp-mgr-main" data-gm="rename" data-idx="${i}" title="双击或点击右侧图标重命名">
              <strong class="grp-mgr-name">${esc(g)}</strong>
              <span class="grp-mgr-cnt mono">${cnt} 频道</span>
            </div>
            <div class="grp-mgr-actions">
              <button type="button" class="grp-ico-btn" data-gm="up" data-idx="${i}" ${i === 0 ? 'disabled' : ''} title="上移">${ico('arrowUp', 14)}</button>
              <button type="button" class="grp-ico-btn" data-gm="down" data-idx="${i}" ${i === groups.length - 1 ? 'disabled' : ''} title="下移">${ico('arrowDown', 14)}</button>
              <button type="button" class="grp-ico-btn" data-gm="rename" data-idx="${i}" title="重命名">${ico('edit', 13)}</button>
              <button type="button" class="grp-ico-btn is-danger" data-gm="del" data-idx="${i}" title="删除分组">${ico('trash', 13)}</button>
            </div>
          </div>`;
        }).join('')}
      </div>` : '<div class="ov-live-empty" style="padding:24px 16px;">暂无自定义分组，在上方输入名称即可创建</div>'}
      <div class="grp-mgr-hint">拖动左侧把手或点击上下箭头调整顺序，电视端频道分类将按此顺序显示</div>
    </div>`);

    modal.querySelector('#new-group-form').addEventListener('submit', async e => {
      e.preventDefault();
      const name = e.target.elements.name.value.trim();
      if (!name || name === '未分组' || /[,/]/.test(name)) return notice('分组名无效', true);
      const next = structuredClone(state);
      next.groups = groupNames(next);
      if (next.groups.includes(name)) return notice('该分组已存在', true);
      next.groups.push(name);
      try {
        await saveState(next, `已新增分组「${name}」`);
      } catch (err) {
        return notice(err.message, true);
      }
      renamingIdx = -1;
      confirmDelIdx = -1;
      render();
      paint();
    });

    const renameForm = modal.querySelector('[data-rename-form]');
    if (renameForm) {
      const inp = renameForm.querySelector('input[name="val"]');
      requestAnimationFrame(() => { inp.focus(); inp.select(); });
      inp.addEventListener('keydown', e => {
        if (e.key === 'Escape') { e.stopPropagation(); renamingIdx = -1; paint(); }
      });
      renameForm.addEventListener('submit', async e => {
        e.preventDefault();
        const idx = Number(renameForm.dataset.renameForm);
        const val = inp.value.trim();
        const g = groups[idx];
        if (!val || val === '未分组' || /[,/]/.test(val)) return notice('分组名无效', true);
        if (val !== g && groups.includes(val)) return notice('该分组已存在', true);
        if (val !== g) {
          try {
            await saveState(changeChannelGroup(state, g, val), `已重命名为「${val}」`);
          } catch (err) {
            return notice(err.message, true);
          }
          if (groupFilter === ':' + g) {
            groupFilter = ':' + val;
            try { sessionStorage.setItem('tvlab-group', groupFilter); } catch {}
          }
          render();
        }
        renamingIdx = -1;
        paint();
      });
    }

    modal.querySelectorAll('.grp-mgr-main').forEach(el => {
      el.addEventListener('dblclick', () => {
        renamingIdx = Number(el.dataset.idx);
        confirmDelIdx = -1;
        paint();
      });
    });

    modal.querySelectorAll('[data-gm]').forEach(btn => {
      if (btn.classList.contains('grp-mgr-main')) return;
      btn.addEventListener('click', async () => {
        const idx = Number(btn.dataset.idx);
        const act = btn.dataset.gm;
        if (act === 'cancel') {
          renamingIdx = -1;
          confirmDelIdx = -1;
          paint();
          return;
        }
        if (act === 'rename') {
          renamingIdx = idx;
          confirmDelIdx = -1;
          paint();
          return;
        }
        if (act === 'del') {
          confirmDelIdx = idx;
          renamingIdx = -1;
          paint();
          return;
        }
        if (act === 'up' && idx > 0) return commitOrder(idx, idx - 1);
        if (act === 'down' && idx < groups.length - 1) return commitOrder(idx, idx + 1);
        if (act === 'confirm-del') {
          const g = groups[idx];
          try {
            await saveState(changeChannelGroup(state, g, ''), `已删除分组「${g}」`);
          } catch (err) {
            return notice(err.message, true);
          }
          if (groupFilter === ':' + g) {
            groupFilter = '';
            try { sessionStorage.setItem('tvlab-group', ''); } catch {}
          }
          confirmDelIdx = -1;
          render();
          paint();
        }
      });
    });

    modal.querySelectorAll('.grp-mgr-row[draggable="true"]').forEach(row => {
      row.addEventListener('dragstart', e => {
        dragIdx = Number(row.dataset.grpIdx);
        row.classList.add('dragging');
        e.dataTransfer.effectAllowed = 'move';
      });
      row.addEventListener('dragend', () => {
        dragIdx = -1;
        row.classList.remove('dragging');
        modal.querySelectorAll('.grp-mgr-row.drag-over').forEach(r => r.classList.remove('drag-over'));
      });
      row.addEventListener('dragover', e => {
        const to = Number(row.dataset.grpIdx);
        if (dragIdx < 0 || dragIdx === to) return;
        e.preventDefault();
        modal.querySelectorAll('.grp-mgr-row.drag-over').forEach(r => r.classList.remove('drag-over'));
        row.classList.add('drag-over');
      });
      row.addEventListener('drop', async e => {
        const to = Number(row.dataset.grpIdx);
        if (dragIdx < 0 || dragIdx === to) return;
        e.preventDefault();
        const from = dragIdx;
        dragIdx = -1;
        await commitOrder(from, to);
      });
    });
  };
  paint();
  modal.showModal();
}

function openImportModal() {
  let parsed = null;
  setModalHTML(`<div class="modal-head">
    <h2 id="modal-title">批量导入 M3U / TXT</h2>
    <button type="button" class="btn icon-only soft" data-close-modal>${ico('x', 15)}</button>
  </div>
  <div class="modal-body">
    <div class="btn-row">
      <label class="btn sm soft" style="cursor:pointer;">${ico('upload', 14)} 选择文件<input type="file" id="import-file" accept=".m3u,.m3u8,.txt,text/plain" hidden></label>
      <span style="font-size:12.5px;color:var(--muted);">自动合并同名多线路并匹配内置台标</span>
    </div>
    <textarea class="input mono" id="import-text" rows="6" placeholder="粘贴 M3U 或 TXT 列表（支持 rtp://、udp://、rtp2httpd 链接及 http(s):// 直连源）…"></textarea>
    <div class="btn-row" style="justify-content:space-between;flex-wrap:wrap;">
      <div class="btn-row">
        <label style="font-size:13px;color:var(--text-2);"><input type="checkbox" id="import-replace"> 清空现有频道后覆盖</label>
        <label style="font-size:13px;color:var(--text-2);"><input type="checkbox" id="import-prefer-builtin" checked> 优先匹配内置台标</label>
      </div>
      <button type="button" class="btn sm soft" id="btn-parse">解析预览</button>
    </div>
    <div id="import-preview"></div>
  </div>
  <div class="modal-foot">
    <button type="button" class="btn soft" data-close-modal>取消</button>
    <button type="button" class="btn primary" id="btn-confirm-import" disabled>确认导入</button>
  </div>`);

  const textEl = modal.querySelector('#import-text');
  const previewEl = modal.querySelector('#import-preview');
  const confirmBtn = modal.querySelector('#btn-confirm-import');

  modal.querySelector('#import-file').addEventListener('change', async e => {
    const file = e.target.files[0];
    if (!file) return;
    textEl.value = await file.text();
    modal.querySelector('#btn-parse').click();
  });

  modal.querySelector('#btn-parse').addEventListener('click', async () => {
    try {
      const rep = await api('/api/import/parse', {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          text: textEl.value,
          preferBuiltinLogos: modal.querySelector('#import-prefer-builtin').checked
        })
      });
      parsed = rep;
      const rows = (rep.channels || []).slice(0, 60).map(c =>
        `<tr><td>${esc(c.name)}</td><td>${esc(c.group || '未分组')}</td><td>${c.lines.length}</td><td>${c.logo ? '内置匹配' : '—'}</td></tr>`
      ).join('');
      previewEl.innerHTML = `<p style="margin:0 0 8px;font-size:13px;">识别出 <strong>${rep.channels?.length || 0}</strong> 个频道${rep.skipped?.length ? `（跳过 ${rep.skipped.length} 行）` : ''}</p>
        ${rows ? `<table class="preview-table"><thead><tr><th>频道</th><th>分组</th><th>线路</th><th>台标</th></tr></thead><tbody>${rows}</tbody></table>` : ''}`;
      confirmBtn.disabled = !(rep.channels && rep.channels.length);
    } catch (err) {
      notice(err.message, true);
    }
  });

  confirmBtn.addEventListener('click', async () => {
    if (!parsed?.channels?.length) return;
    confirmBtn.disabled = true;
    try {
      const next = structuredClone(state);
      const replace = modal.querySelector('#import-replace').checked;
      if (replace) { next.channels = []; next.groups = []; }
      const exists = new Set(next.channels.map(c => `${c.group}\0${c.name}`));
      let added = 0;
      for (const item of parsed.channels) {
        const key = `${item.group}\0${item.name}`;
        if (!replace && exists.has(key)) continue;
        exists.add(key);
        next.channels.push({ id: newId(), name: item.name, group: item.group, logo: item.logo || '', epgId: '', epgSourceId: '', lines: item.lines });
        added++;
      }
      if (!added) throw new Error('所有频道已存在');
      next.groups = groupNames(next);
      sortChannelsByGroup(next);
      await saveState(next, `已导入 ${added} 个频道`);
      modal.close();
      render();
    } catch (err) {
      notice(err.message, true);
      confirmBtn.disabled = false;
    }
  });
  modal.showModal();
}

function openAutoMatchModal() {
  setModalHTML(`<div class="modal-head">
    <h2 id="modal-title">一键智能匹配</h2>
    <button type="button" class="btn icon-only soft" data-close-modal>${ico('x', 15)}</button>
  </div>
  <div class="modal-body">
    <label style="display:flex;gap:8px;align-items:center;"><input type="checkbox" id="am-logos" checked> 自动匹配内置台标库（${builtinLogos.length} 个常用台标）</label>
    <label style="display:flex;gap:8px;align-items:center;"><input type="checkbox" id="am-epg" checked> 自动匹配已缓存 EPG 节目单频道</label>
    <label style="display:flex;gap:8px;align-items:center;"><input type="checkbox" id="am-overwrite"> 覆盖已有配置（默认仅补全空缺项）</label>
  </div>
  <div class="modal-foot">
    <button type="button" class="btn soft" data-close-modal>取消</button>
    <button type="button" class="btn primary" id="btn-run-am">开始匹配</button>
  </div>`);

  modal.querySelector('#btn-run-am').addEventListener('click', async e => {
    e.target.disabled = true;
    try {
      const res = await api('/api/channels/auto-match', {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          matchLogos: modal.querySelector('#am-logos').checked,
          matchEpg: modal.querySelector('#am-epg').checked,
          overwrite: modal.querySelector('#am-overwrite').checked
        })
      });
      if (!res.updates.length) { notice('没有可更新的匹配项'); modal.close(); return; }
      const next = structuredClone(state);
      const map = new Map(res.updates.map(u => [u.id, u]));
      for (const ch of next.channels) {
        const u = map.get(ch.id);
        if (!u) continue;
        if (u.logo) ch.logo = u.logo;
        if (u.epgId && u.epgSourceId) { ch.epgSourceId = u.epgSourceId; ch.epgId = u.epgId; }
      }
      await saveState(next, `已匹配台标 ${res.logoCount} 个、EPG ${res.epgCount} 个`);
      modal.close();
      render();
    } catch (err) {
      notice(err.message, true);
      e.target.disabled = false;
    }
  });
  modal.showModal();
}

function renderProgramsList(list) {
  if (!list.length) return '<p style="margin:0;color:var(--muted);font-size:13px;">当前缓存中没有该频道今日节目，请先刷新 EPG 源。</p>';
  const nowMs = Date.now();
  return `<div class="prog-timeline">${list.map(p => {
    const s = parseXmltvMs(p.start);
    const e = parseXmltvMs(p.stop);
    const isNow = Number.isFinite(s) && Number.isFinite(e) && nowMs >= s && nowMs < e;
    const isPast = Number.isFinite(e) && nowMs >= e;
    return `<div class="prog-item ${isNow ? 'is-now' : isPast ? 'is-past' : ''}">
      <time class="mono">${esc(formatHHMM(p.start))} - ${esc(formatHHMM(p.stop))}</time>
      <span style="flex:1;">${esc(p.title)}</span>
      ${isNow ? '<span class="prog-live-pill"><span class="live-dot"></span>正在播出</span>' : ''}
    </div>`;
  }).join('')}</div>`;
}

function scrollCurrentProgram(root) {
  requestAnimationFrame(() => {
    const active = root.querySelector('.prog-item.is-now');
    if (active) active.scrollIntoView({ block: 'center', behavior: 'instant' });
  });
}

async function openProgramsModal(ch) {
  setModalHTML(`<div class="modal-head">
    <h2 id="modal-title">${esc(ch.name)} · 今日节目单</h2>
    <button type="button" class="btn icon-only soft" data-close-modal>${ico('x', 15)}</button>
  </div>
  <div class="modal-body" id="prog-body"><p style="margin:0;color:var(--muted);">读取中…</p></div>`);
  modal.showModal();
  try {
    const res = await api(`/api/epg/programs?source=${encodeURIComponent(ch.epgSourceId)}&channel=${encodeURIComponent(ch.epgId)}`);
    const body = modal.querySelector('#prog-body');
    body.innerHTML = renderProgramsList(res.programs || []);
    scrollCurrentProgram(body);
  } catch (err) {
    modal.querySelector('#prog-body').innerHTML = `<p style="color:var(--danger);margin:0;">${esc(err.message)}</p>`;
  }
}

function openBulkMoveModal() {
  const groups = groupNames(state);
  setModalHTML(`<div class="modal-head">
    <h2 id="modal-title">迁移 ${selectedChannels.size} 个频道</h2>
    <button type="button" class="btn icon-only soft" data-close-modal>${ico('x', 15)}</button>
  </div>
  <div class="modal-body">
    <div class="field"><span>目标分组</span>
      ${renderSelect({
        name: 'bulk-dest',
        id: 'bulk-dest',
        value: '',
        options: [
          { value: '', label: '未分组' },
          ...groups.map(g => ({ value: g, label: g }))
        ]
      })}
    </div>
  </div>
  <div class="modal-foot">
    <button type="button" class="btn soft" data-close-modal>取消</button>
    <button type="button" class="btn primary" id="btn-do-move">确认迁移</button>
  </div>`);
  modal.querySelector('#btn-do-move').addEventListener('click', async e => {
    e.target.disabled = true;
    try {
      const dest = modal.querySelector('#bulk-dest').value;
      const next = structuredClone(state);
      next.groups = groupNames(next);
      let moved = 0;
      for (const c of next.channels) {
        if (selectedChannels.has(c.id) && c.group !== dest) { c.group = dest; moved++; }
      }
      if (!moved) throw new Error('所选频道已在目标分组');
      sortChannelsByGroup(next);
      await saveState(next, `已迁移 ${moved} 个频道`);
      selectedChannels.clear();
      selectMode = false;
      modal.close();
      render();
    } catch (err) {
      notice(err.message, true);
      e.target.disabled = false;
    }
  });
  modal.showModal();
}

// ==================== 事件绑定 ====================

drawerBackdrop.addEventListener('click', closeDrawer);
drawer.addEventListener('click', async e => {
  if (e.target.closest('[data-close-drawer]')) return closeDrawer();
  const btn = e.target.closest('[data-action]');
  if (!btn || !draft) return;
  const { action, index } = btn.dataset;
  if (action === 'pick-builtin-draft') {
    syncDraftFromDrawer();
    openBuiltinLogoModal(async ref => { draft.logo = ref; renderDrawer(); });
  } else if (action === 'clear-draft-logo') {
    syncDraftFromDrawer();
    draft.logo = '';
    renderDrawer();
  } else if (action === 'line-add' || action === 'line-remove' || action === 'line-up') {
    syncDraftFromDrawer();
    const pos = Number(index);
    if (action === 'line-add') draft.lines.push(newLine());
    if (action === 'line-remove') draft.lines.splice(pos, 1);
    if (action === 'line-up') [draft.lines[pos], draft.lines[pos - 1]] = [draft.lines[pos - 1], draft.lines[pos]];
    renderDrawer();
  } else if (action === 'delete-ch') {
    const ok = await openConfirm({ title: `删除「${draft.name}」`, desc: '将同时移除该频道下的所有组播线路，操作不可撤销。', okText: '确认删除', danger: true });
    if (!ok) return;
    const next = structuredClone(state);
    next.groups = groupNames(next);
    next.channels = next.channels.filter(c => c.id !== draft.id);
    try { await saveState(next, '已删除频道'); } catch (err) { notice(err.message, true); return; }
    closeDrawer();
    render();
  }
});

drawer.addEventListener('change', async e => {
  if (e.target.name === 'draft-logo-file') {
    const file = e.target.files[0];
    if (!file) return;
    try {
      syncDraftFromDrawer();
      draft.logo = await uploadLogoFile(file);
      renderDrawer();
      notice('台标已上传');
    } catch (err) {
      notice(err.message, true);
    }
  } else if (e.target.name === 'mode' || e.target.name === 'protocol') {
    syncDraftFromDrawer();
    if (e.target.name === 'protocol' && e.target.value !== 'rtp') {
      const idx = Array.from(drawer.querySelectorAll('[data-line-row]')).indexOf(e.target.closest('[data-line-row]'));
      if (idx >= 0 && draft.lines[idx]) draft.lines[idx].mode = 'off';
    }
    renderDrawer();
  }
});

drawer.addEventListener('submit', async e => {
  e.preventDefault();
  const form = e.target;
  try {
    if (form.id === 'device-drawer-form' && deviceDraft) {
      const allGroups = groupNames(state);
      const checked = Array.from(form.querySelectorAll('input[name="dev-group"]:checked')).map(el => el.value);
      if (allGroups.length > 0 && checked.length === 0) {
        notice('至少保留 1 个可见频道分组', true);
        return;
      }
      const allowedGroups = form.elements['dev-all-groups']?.checked ? [] : checked;
      const dev = {
        id: deviceDraft.id || newId(),
        name: form.elements['dev-name'].value.trim(),
        clientId: form.elements['dev-client-id'].value.trim(),
        address: form.elements['dev-addr'].value.trim(),
        allowedGroups,
        policy: {
          aspectRatio: form.elements['p-aspectRatio'].value,
          audioDecoder: form.elements['p-audioDecoder'].value,
          channelSwitchOrder: form.elements['p-channelSwitchOrder'].value,
          autoSwitchLine: form.elements['p-autoSwitchLine'].value,
          showClock: form.elements['p-showClock'].value,
          showLogo: form.elements['p-showLogo'].value,
          showEpgProgress: form.elements['p-showEpgProgress'].value,
          autoStartOnBoot: form.elements['p-autoStartOnBoot'].value,
          osdTimeoutSec: Number(form.elements['p-osdTimeoutSec'].value || 0)
        }
      };
      const next = structuredClone(state);
      next.tvDevices = next.tvDevices || [];
      if (dev.clientId && next.tvDevices.some(d => d.clientId === dev.clientId && d.id !== dev.id)) return notice('该客户端已绑定，请编辑原设备', true);
      if (deviceDraft.id) next.tvDevices = next.tvDevices.map(d => d.id === deviceDraft.id ? dev : d);
      else next.tvDevices.push(dev);
      await saveState(next, '已保存设备配置并推送更新');
      closeDrawer();
      render();
      return;
    }
    syncDraftFromDrawer();
    const next = structuredClone(state);
    next.groups = groupNames(next);
    const pos = next.channels.findIndex(c => c.id === draft.id);
    if (pos === -1) next.channels.push({ ...draft, id: newId() });
    else next.channels[pos] = draft;
    next.groups = groupNames(next);
    sortChannelsByGroup(next);
    await saveState(next, '已保存频道');
    closeDrawer();
    render();
  } catch (err) {
    notice(err.message, true);
  }
});

modal.addEventListener('click', e => {
  if (e.target.closest('[data-close-modal]')) modal.close();
});
modal.addEventListener('close', () => { closeAllSelects(); if (modal.contains(toast)) document.body.appendChild(toast); });

document.addEventListener('click', async e => {
  const navBtn = e.target.closest('[data-page]');
  if (navBtn && state) {
    const seq = ++navSeq;
    const targetPage = navBtn.dataset.page;
    setPageHash(targetPage);
    selectMode = false;
    selectedChannels.clear();
    editingSource = null;
    editingTv = null;
    render();
    if (targetPage === 'settings' || targetPage === 'overview' || targetPage === 'channels') {
      const nextEpg = await api('/api/epg').catch(() => epgSources);
      if (seq !== navSeq) return;
      epgSources = nextEpg;
    }
    if (targetPage === 'overview') {
      const [prev, clientsInfo, apkInfo] = await Promise.all([
        api('/api/playlist/preview').catch(() => previewData),
        api('/api/clients').catch(() => ({ clients: liveClients })),
        api('/api/apk').catch(() => hostedApk)
      ]);
      if (seq !== navSeq) return;
      previewData = prev;
      liveClients = clientsInfo.clients || [];
      hostedApk = apkInfo;
    }
    if (targetPage === 'devices') {
      const [prev, apkInfo] = await Promise.all([
        api('/api/playlist/preview').catch(() => previewData),
        api('/api/apk').catch(() => hostedApk)
      ]);
      if (seq !== navSeq) return;
      previewData = prev;
      hostedApk = apkInfo;
      await refreshDeviceState().catch(err => { if (seq === navSeq) notice(err.message, true); });
      if (seq !== navSeq) return;
    }
    if (seq === navSeq && page === targetPage && !isEditingInMain() && !modal.open && drawerBackdrop.hidden) {
      render();
    }
    if (targetPage === 'overview') {
      ensureGatewayStatus(false).then(() => {
        if (seq === navSeq && page === 'overview' && !modal.open && drawerBackdrop.hidden) render();
      });
    }
    return;
  }

  const btn = e.target.closest('[data-action]');
  if (btn && state) {
    const { action, id, value, text } = btn.dataset;
    try {
      if (action === 'set-theme') {
        applyTheme(value, true);
        notice(`已切换为${themeLabelText(themeMode)}模式`);
      } else if (action === 'cycle-theme') {
        const order = ['auto', 'light', 'dark'];
        const nextMode = order[(order.indexOf(themeMode) + 1) % order.length];
        applyTheme(nextMode, true);
        notice(`已切换为${themeLabelText(themeMode)}模式`);
      } else if (action === 'filter-group') {
        setPageHash('channels');
        groupFilter = value;
        try { sessionStorage.setItem('tvlab-group', value); } catch {}
        render();
      } else if (action === 'set-view') {
        viewMode = value;
        try { localStorage.setItem('tvlab-view', value); } catch {}
        render();
      } else if (action === 'refresh-overview') {
        const seq = navSeq;
        const previous = version;
        btn.disabled = true;
        try {
          const [snap, epg, clientsInfo, apkInfo, prev] = await Promise.all([
            api('/api/state').catch(() => null),
            api('/api/epg').catch(() => epgSources),
            api('/api/clients').catch(() => ({ clients: liveClients })),
            api('/api/apk').catch(() => hostedApk),
            api('/api/playlist/preview').catch(() => previewData)
          ]);
          if (seq !== navSeq) return;
          if (snap && previous === version && page === 'overview' && !modal.open && drawerBackdrop.hidden) {
            state = snap.state;
            version = snap.version;
            if (snap.runtime) runtime = snap.runtime;
          }
          epgSources = epg;
          liveClients = clientsInfo.clients || [];
          hostedApk = apkInfo;
          previewData = prev;
          await ensureGatewayStatus(true);
          if (seq === navSeq && page === 'overview' && !modal.open && drawerBackdrop.hidden) {
            render();
            notice('运行状态已刷新');
          }
        } finally { if (btn.isConnected) btn.disabled = false; }
      } else if (action === 'set-settings-tab') {
        settingsTab = value;
        try { sessionStorage.setItem('tvlab-settings-tab', value); } catch {}
        render();
      } else if (action === 'open-m3u-preview') {
        previewData = await api('/api/playlist/preview').catch(() => previewData);
        openM3uPreviewModal();
      } else if (action === 'refresh-pairing') {
        pairingInfo = await api('/api/pairing/create', { method: 'POST' });
        render();
        notice('已生成新配对码');
      } else if (action === 'open-adb-bootstrap') {
        openAdbBootstrapModal();
      } else if (action === 'device-add') {
        openDeviceDrawer(null);
      } else if (action === 'device-config') {
        const dev = (state.tvDevices || []).find(d => d.id === id);
        if (dev) openDeviceDrawer(dev);
      } else if (action === 'pull-repo-apk') {
        pullingRepoApk = true;
        render();
        try {
          hostedApk = await api('/api/apk/pull-repo', {
            method: 'POST', headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ repo: state.apkRepo || '' })
          });
          notice(`已从仓库拉取 APK v${hostedApk.apk?.version || ''}`);
        } finally {
          pullingRepoApk = false;
          if (page === 'devices' && !modal.open && drawerBackdrop.hidden) render();
        }
      } else if (action === 'reload-clients') {
        if ((await refreshDeviceState()) !== null) {
          render();
          notice('已刷新设备状态');
        }
      } else if (action === 'bind-client') {
        const c = liveClients.find(x => x.clientId === id);
        if (!c || state.tvDevices?.some(d => d.clientId === id)) return;
        const next = structuredClone(state);
        next.tvDevices = next.tvDevices || [];
        next.tvDevices.push({
          id: newId(),
          name: c.name || c.model || c.clientId,
          clientId: c.clientId,
          address: c.ip ? `${c.ip}:5555` : '',
          allowedGroups: []
        });
        await saveState(next, `已绑定设备 ${c.name || c.clientId}`);
        render();
      } else if (action === 'probe-channels') {
        const vis = filteredChannels();
        if (!vis.length) return;
        probingChannels = true;
        render();
        try {
          const res = await api('/api/channels/probe', {
            method: 'POST', headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ channelIds: vis.map(c => c.id) })
          });
          let okCnt = 0;
          for (const r of (res.results || [])) {
            probeResults.set(r.channelId, r);
            if (r.ok) okCnt++;
          }
          const total = (res.results || []).length;
          notice(`体检完成：${okCnt}/${total} 正常`, okCnt < total);
        } finally {
          probingChannels = false;
          if (page === 'channels' && !isEditingInMain() && !modal.open && drawerBackdrop.hidden) render();
        }
      } else if (action === 'delete-apk') {
        const ok = await openConfirm({ title: '移除托管 APK', desc: '移除后电视端将无法从内网 OTA 拉取安装包，确定继续？', okText: '确认移除', danger: true });
        if (!ok) return;
        await api('/api/apk', { method: 'DELETE' });
        hostedApk = { apk: null, downloadUrl: '' };
        notice('已移除托管 APK');
        render();
      } else if (action === 'adb-install-hosted') {
        const dev = (state.tvDevices || []).find(d => d.id === id);
        if (!dev?.address) return notice('请先填写设备 ADB 地址', true);
        tvStatus.set(id, { info: `正在向 ${dev.name || dev.address} 推装托管 APK v${hostedApk?.apk?.version || ''}…` });
        render();
        try {
          const res = await api('/api/adb/install-hosted-apk', {
            method: 'POST', headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ address: dev.address, launch: true })
          });
          tvStatus.set(id, { info: `已成功安装托管 APK v${res.version} 并启动` });
          notice('托管 APK 已推装到电视');
        } catch (err) {
          tvStatus.set(id, { error: err.message });
          notice(err.message, true);
        } finally { render(); }
      } else if (action === 'test-gateway' || action === 'test-gateway-form') {
        let baseUrl = state.gateway?.baseUrl || '';
        let token = state.gateway?.token || '';
        if (action === 'test-gateway-form') {
          const gf = document.querySelector('#gateway-form');
          if (gf) {
            baseUrl = gf.elements.gwBaseUrl.value.trim();
            token = gf.elements.gwToken.value.trim();
          }
        }
        gatewayTest = { ok: true, detail: '正在测试转发网关连通性…' };
        render();
        try {
          const res = await api('/api/gateway/test', {
            method: 'POST', headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ baseUrl, token })
          });
          gatewayTest = res;
          gatewayTestedAt = Date.now();
          notice(res.detail, !res.ok);
        } catch (err) {
          gatewayTest = { ok: false, detail: err.message };
          notice(err.message, true);
        }
        render();
      } else if (action === 'sync-logo-repo') {
        syncingLogoRepo = true;
        render();
        try {
          const rf = document.querySelector('#logo-repo-form');
          const repoUrl = rf ? rf.elements.logoRepoUrl.value.trim() : (state.logoRepoUrl || '');
          const res = await api('/api/logos/sync-repo', {
            method: 'POST', headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ repoUrl })
          });
          setBuiltinCatalog(res.catalog);
          const failCnt = res.result?.failed?.length || 0;
          notice(`台标仓库同步完成：共 ${res.result.total} 个，下载 ${res.result.downloaded} 个${failCnt ? `，失败 ${failCnt} 个` : ''}`, failCnt > 0);
        } finally {
          syncingLogoRepo = false;
          if (page === 'settings' && !isEditingInMain() && !modal.open && drawerBackdrop.hidden) render();
        }
      } else if (action === 'reset-logo-repo') {
        const res = await api('/api/logos/reset-repo', { method: 'POST' });
        setBuiltinCatalog(res.catalog);
        notice('已恢复为二进制内置台标库');
        render();
      } else if (action === 'new-ch') {
        epgSources = await api('/api/epg').catch(() => epgSources);
        openChannelDrawer(null);
      } else if (action === 'edit-ch') {
        epgSources = await api('/api/epg').catch(() => epgSources);
        openChannelDrawer(state.channels.find(c => c.id === id));
      } else if (action === 'open-import') {
        openImportModal();
      } else if (action === 'open-automatch') {
        epgSources = await api('/api/epg').catch(() => epgSources);
        openAutoMatchModal();
      } else if (action === 'open-groups') {
        openGroupsModal();
      } else if (action === 'toggle-select' || action === 'exit-select') {
        selectMode = action === 'toggle-select' ? !selectMode : false;
        if (!selectMode) selectedChannels.clear();
        render();
      } else if (action === 'bulk-toggle-all') {
        const vis = filteredChannels();
        const all = vis.every(c => selectedChannels.has(c.id));
        for (const c of vis) { if (all) selectedChannels.delete(c.id); else selectedChannels.add(c.id); }
        render();
      } else if (action === 'bulk-move') {
        openBulkMoveModal();
      } else if (action === 'bulk-delete') {
        const ok = await openConfirm({ title: `批量删除 ${selectedChannels.size} 个频道`, desc: '删除后无法恢复，确定继续？', okText: '确认删除', danger: true });
        if (!ok) return;
        const next = structuredClone(state);
        next.groups = groupNames(next);
        next.channels = next.channels.filter(c => !selectedChannels.has(c.id));
        await saveState(next, `已删除 ${selectedChannels.size} 个频道`);
        selectedChannels.clear();
        selectMode = false;
        render();
      } else if (action === 'preview-epg') {
        e.stopPropagation();
        const ch = state.channels.find(c => c.id === id);
        if (ch) await openProgramsModal(ch);
      } else if (action === 'logo-builtin') {
        openBuiltinLogoModal(async ref => {
          const next = structuredClone(state);
          next.channels.find(c => c.id === id).logo = ref;
          await saveState(next, '已切换为内置台标');
          render();
        });
      } else if (action === 'logo-url') {
        openLogoUrlModal(state.channels.find(c => c.id === id));
      } else if (action === 'logo-upload') {
        const picker = document.createElement('input');
        picker.type = 'file';
        picker.accept = 'image/png,image/jpeg,image/webp,image/gif';
        picker.onchange = async () => {
          if (!picker.files[0]) return;
          try {
            const ref = await uploadLogoFile(picker.files[0]);
            const next = structuredClone(state);
            next.channels.find(c => c.id === id).logo = ref;
            await saveState(next, '已上传台标');
            render();
          } catch (err) { notice(err.message, true); }
        };
        picker.click();
      } else if (action === 'convert-builtin') {
        const res = await api('/api/channels/auto-match', {
          method: 'POST', headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ matchLogos: true, matchEpg: false, overwrite: true })
        });
        if (!res.updates.length) return notice('所有可匹配频道都已使用内置台标');
        const ok = await openConfirm({
          title: `切换 ${res.logoCount} 个频道为内置台标`,
          desc: '切换后直接从本地秒开，不再依赖外部图床。',
          okText: '确认切换'
        });
        if (!ok) return;
        const next = structuredClone(state);
        const map = new Map(res.updates.map(u => [u.id, u.logo]));
        for (const c of next.channels) if (map.has(c.id)) c.logo = map.get(c.id);
        await saveState(next, `已切换 ${res.logoCount} 个内置台标`);
        render();
      } else if (action === 'refresh-logos') {
        refreshingLogos = true;
        render();
        try {
          const res = await api('/api/logos/refresh', { method: 'POST' });
          logoResults = new Map(res.results.map(r => [r.id, r]));
          const failed = res.results.filter(r => r.error).length;
          notice(`刷新完成：成功 ${res.results.length - failed}，失败 ${failed}`, failed > 0);
        } finally { refreshingLogos = false; render(); }
      } else if (action === 'reload-preview') {
        previewData = await api('/api/playlist/preview');
        render();
        notice('已更新预览');
      } else if (action === 'copy-text') {
        await navigator.clipboard.writeText(text);
        notice('已复制');
      } else if (action === 'load-epg-programs') {
        const sel = document.querySelector('#epg-preview-select');
        const ch = state.channels.find(c => c.id === sel?.value);
        const box = document.querySelector('#epg-preview-box');
        if (!ch || !box) return;
        box.innerHTML = '<p style="margin:0;color:var(--muted);">读取中…</p>';
        const res = await api(`/api/epg/programs?source=${encodeURIComponent(ch.epgSourceId)}&channel=${encodeURIComponent(ch.epgId)}`);
        box.innerHTML = renderProgramsList(res.programs || []);
        scrollCurrentProgram(box);
      } else if (action === 'source-add') {
        openEpgSourceModal(null);
      } else if (action === 'source-edit') {
        const src = state.epgSources.find(s => s.id === id);
        if (src) openEpgSourceModal(src);
      } else if (action === 'refresh-epg') {
        btn.disabled = true;
        try {
          const q = id ? `?source=${encodeURIComponent(id)}` : '';
          const res = await api('/api/epg/refresh' + q, { method: 'POST' });
          epgSources = res.sources;
          render();
          notice(res.errors.length ? res.errors.join('；') : '节目单已刷新', res.errors.length > 0);
        } finally { btn.disabled = false; }
      } else if (action === 'remove-source') {
        const src = state.epgSources.find(s => s.id === id);
        const ok = await openConfirm({ title: `删除「${src.name}」`, desc: '关联此源的频道将解除 EPG 绑定。', okText: '确认删除', danger: true });
        if (!ok) return;
        const next = structuredClone(state);
        next.epgSources = next.epgSources.filter(s => s.id !== id);
        for (const c of next.channels) if (c.epgSourceId === id) { c.epgSourceId = ''; c.epgId = ''; }
        await saveState(next, '已删除 EPG 源');
        editingSource = null;
        render();
      } else if (action === 'tv-add' || action === 'tv-edit' || action === 'tv-cancel') {
        editingTv = action === 'tv-cancel' ? null : (id ?? '');
        render();
      } else if (action === 'tv-delete') {
        const dev = (state.tvDevices || []).find(d => d.id === id);
        const ok = await openConfirm({ title: `删除「${dev?.name || dev?.address}」`, desc: '仅从管理台移除记录，不影响电视上的应用。', okText: '确认删除', danger: true });
        if (!ok) return;
        const next = structuredClone(state);
        next.tvDevices = (next.tvDevices || []).filter(d => d.id !== id);
        await saveState(next, '已删除电视设备');
        editingTv = null;
        render();
      } else if (action === 'adb-test') {
        const dev = (state.tvDevices || []).find(d => d.id === id);
        if (!dev) return;
        btn.disabled = true;
        tvStatus.set(id, { info: '正在连接电视（首次请在电视上点击允许调试）…' });
        render();
        try {
          const res = await api('/api/adb/test', {
            method: 'POST', headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ address: dev.address })
          });
          const label = `已连接：${res.model || res.address}${res.android ? ' (Android ' + res.android + ')' : ''}`;
          tvStatus.set(id, { info: label });
          notice(label);
        } catch (err) {
          tvStatus.set(id, { error: err.message });
          notice(err.message, true);
        } finally { render(); }
      } else if (action === 'adb-push-source') {
        const dev = (state.tvDevices || []).find(d => d.id === id);
        if (!dev) return;
        const url = (dev.playlistUrl || previewData?.m3uUrl || '').trim();
        if (!url) return notice('请先编辑设备填写要推送的 M3U 地址', true);
        btn.disabled = true;
        tvStatus.set(id, { info: '正在推送直播源到电视…' });
        render();
        try {
          await api('/api/adb/push-source', {
            method: 'POST', headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ address: dev.address, playlistUrl: url })
          });
          tvStatus.set(id, { info: `已推送并刷新：${url}` });
          notice('直播源已推送到电视');
        } catch (err) {
          tvStatus.set(id, { error: err.message });
          notice(err.message, true);
        } finally { render(); }
      } else if (action === 'adb-refresh') {
        const dev = (state.tvDevices || []).find(d => d.id === id);
        if (!dev) return;
        btn.disabled = true;
        try {
          await api('/api/adb/launch', {
            method: 'POST', headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ address: dev.address, refreshNow: true })
          });
          tvStatus.set(id, { info: '已远程唤醒 Tvplayer 并触发刷新' });
          notice('已通知电视刷新直播源');
        } catch (err) {
          tvStatus.set(id, { error: err.message });
          notice(err.message, true);
        } finally { render(); }
      } else if (action === 'adb-install-apk') {
        const dev = (state.tvDevices || []).find(d => d.id === id);
        if (!dev) return;
        const picker = document.createElement('input');
        picker.type = 'file';
        picker.accept = '.apk,application/vnd.android.package-archive';
        picker.onchange = async () => {
          const file = picker.files[0];
          if (!file) return;
          tvStatus.set(id, { info: `正在上传并安装 ${file.name}（约需 10–30 秒）…` });
          render();
          try {
            const fd = new FormData();
            fd.append('address', dev.address);
            fd.append('launch', 'true');
            fd.append('file', file);
            await api('/api/adb/install-apk', { method: 'POST', body: fd });
            tvStatus.set(id, { info: `已成功安装 ${file.name} 并启动 Tvplayer` });
            notice('APK 已安装到电视');
          } catch (err) {
            tvStatus.set(id, { error: err.message });
            notice(err.message, true);
          } finally { render(); }
        };
        picker.click();
      }
    } catch (err) {
      notice(err.message, true);
    }
    return;
  }

  // 点击频道行/卡片直接打开编辑抽屉（多选模式则切换勾选）
  const rowOrCard = e.target.closest('[data-ch-id], [data-ch-card]');
  if (rowOrCard && !e.target.closest('input, button') && state) {
    const chId = rowOrCard.dataset.chId || rowOrCard.dataset.chCard;
    if (selectMode) {
      if (selectedChannels.has(chId)) selectedChannels.delete(chId);
      else selectedChannels.add(chId);
      render();
    } else {
      epgSources = await api('/api/epg').catch(() => epgSources);
      openChannelDrawer(state.channels.find(c => c.id === chId));
    }
  }
});

main.addEventListener('compositionend', e => {
  if (e.target.matches('[name="channel-search"],[name="logo-catalog-search"]')) e.target.dispatchEvent(new Event('input', { bubbles: true }));
});
main.addEventListener('input', e => {
  if (e.isComposing) return;
  if (e.target.name === 'channel-search') {
    channelQuery = e.target.value;
    const pos = e.target.selectionStart;
    render();
    const input = main.querySelector('[name="channel-search"]');
    if (input) { input.focus(); input.setSelectionRange(pos, pos); }
  } else if (e.target.name === 'logo-catalog-search') {
    logoCatalogQuery = e.target.value;
    const pos = e.target.selectionStart;
    render();
    const input = main.querySelector('[name="logo-catalog-search"]');
    if (input) { input.focus(); input.setSelectionRange(pos, pos); }
  }
});

main.addEventListener('change', async e => {
  if (e.target.name === 'select-ch') {
    if (e.target.checked) selectedChannels.add(e.target.value);
    else selectedChannels.delete(e.target.value);
    render();
  } else if (e.target.id === 'apk-upload-input') {
    const file = e.target.files[0];
    if (!file) return;
    uploadingApk = true;
    render();
    try {
      const verInput = document.querySelector('#apk-upload-form [name="apkVersion"]');
      const fd = new FormData();
      fd.append('version', verInput ? verInput.value.trim() : '');
      fd.append('file', file);
      hostedApk = await api('/api/apk/upload', { method: 'POST', body: fd });
      notice(`已托管 APK v${hostedApk.apk?.version || ''}`);
    } catch (err) {
      notice(err.message, true);
    } finally {
      uploadingApk = false;
      if (page === 'devices' && !modal.open && drawerBackdrop.hidden) render();
    }
  } else if (e.target.id === 'restore-config-file') {
    const file = e.target.files[0];
    if (!file) return;
    try {
      const parsed = JSON.parse(await file.text());
      const recovered = restoreDeviceGroups(parsed);
      const ok = await openConfirm({
        title: '从备份恢复配置',
        desc: `将使用备份中的 ${parsed.channels.length} 个频道覆盖当前设置。` +
          (recovered ? `为保留电视可见范围，将补回 ${recovered} 个空分组，请在恢复后检查设备配置。` : ''),
        okText: '确认恢复',
        danger: true
      });
      if (!ok) return;
      await saveState(parsed, '已恢复配置');
      render();
    } catch (err) {
      notice('恢复失败：' + err.message, true);
    } finally { e.target.value = ''; }
  }
});

main.addEventListener('submit', async e => {
  e.preventDefault();
  const form = e.target;
  try {
    if (form.id === 'source-editor') {
      const id = form.dataset.source;
      const src = { id: id || newId(), name: form.elements['source-name'].value.trim(), url: form.elements['source-url'].value.trim() };
      const next = structuredClone(state);
      if (id) next.epgSources = next.epgSources.map(s => s.id === id ? src : s);
      else next.epgSources.push(src);
      await saveState(next, '已保存 EPG 来源');
      editingSource = null;
      epgSources = await api('/api/epg').catch(() => epgSources);
      render();
    } else if (form.id === 'epg-schedule') {
      const times = form.elements['refresh-times'].value.trim().split(/[、，,\s]+/).filter(Boolean).map(t => t.padStart(5, '0'));
      const next = structuredClone(state);
      next.epgRefreshTimes = times;
      await saveState(next, '已保存刷新时间');
      render();
    } else if (form.id === 'gateway-form') {
      const next = structuredClone(state);
      next.gateway = {
        baseUrl: form.elements.gwBaseUrl.value.trim().replace(/\/+$/, ''),
        token: form.elements.gwToken.value.trim()
      };
      await saveState(next, '已保存转发网关设置');
      gatewayTest = null;
      previewData = await api('/api/playlist/preview').catch(() => previewData);
      render();
    } else if (form.id === 'logo-repo-form') {
      const next = structuredClone(state);
      next.logoRepoUrl = form.elements.logoRepoUrl.value.trim().replace(/\/+$/, '');
      await saveState(next, '已保存台标仓库地址');
      render();
    } else if (form.id === 'fcc-form') {
      const next = structuredClone(state);
      next.fcc = form.elements.fcc.value.trim();
      next.fccType = form.elements.fccType.value;
      await saveState(next, '已保存默认 FCC');
      render();
    }
  } catch (err) {
    notice(err.message, true);
  }
});

// 列表拖拽排序
main.addEventListener('dragstart', e => {
  const row = e.target.closest('.ch-row[draggable="true"]');
  if (!row) return;
  dragSourceId = row.dataset.chId;
  row.classList.add('dragging');
  e.dataTransfer.effectAllowed = 'move';
});
main.addEventListener('dragend', e => {
  const row = e.target.closest('.ch-row');
  if (row) row.classList.remove('dragging');
  for (const el of main.querySelectorAll('.drag-over')) el.classList.remove('drag-over');
  dragSourceId = null;
});
main.addEventListener('dragover', e => {
  const row = e.target.closest('.ch-row');
  if (!row || !dragSourceId || row.dataset.chId === dragSourceId) return;
  e.preventDefault();
  for (const el of main.querySelectorAll('.drag-over')) el.classList.remove('drag-over');
  row.classList.add('drag-over');
});
main.addEventListener('drop', async e => {
  const row = e.target.closest('.ch-row');
  if (!row || !dragSourceId || row.dataset.chId === dragSourceId) return;
  e.preventDefault();
  const targetId = row.dataset.chId;
  const next = structuredClone(state);
  next.groups = groupNames(next);
  const fromIdx = next.channels.findIndex(c => c.id === dragSourceId);
  const toIdx = next.channels.findIndex(c => c.id === targetId);
  if (fromIdx < 0 || toIdx < 0) return;
  const [moved] = next.channels.splice(fromIdx, 1);
  moved.group = next.channels[toIdx >= fromIdx ? toIdx - 1 : toIdx]?.group ?? moved.group;
  next.channels.splice(toIdx, 0, moved);
  try {
    await saveState(next, '已保存排序');
    render();
  } catch (err) { notice(err.message, true); }
});

window.addEventListener('hashchange', () => {
  if (!state) return;
  const next = readHashPage();
  if (next !== page) {
    navSeq++;
    page = next;
    render();
    if (page === 'overview') {
      const seq = navSeq;
      ensureGatewayStatus(false).then(() => {
        if (seq === navSeq && page === 'overview' && !modal.open && drawerBackdrop.hidden) render();
      });
    }
  }
});

// 初始化
try {
  setPageHash(page);
  const [snap, epg, builtins, prev, apkInfo, clientsInfo, probesInfo, pairData] = await Promise.all([
    api('/api/state'),
    api('/api/epg').catch(() => []),
    api('/api/logos/builtin').catch(() => []),
    api('/api/playlist/preview').catch(() => null),
    api('/api/apk').catch(() => ({ apk: null, downloadUrl: '' })),
    api('/api/clients').catch(() => ({ clients: [] })),
    api('/api/channels/probe').catch(() => ({ results: [] })),
    api('/api/pairing').catch(() => ({ code: '', expiresAt: '' }))
  ]);
  state = snap.state;
  version = snap.version;
  runtime = snap.runtime || runtime;
  epgSources = epg;
  previewData = prev;
  hostedApk = apkInfo;
  liveClients = clientsInfo.clients || [];
  pairingInfo = pairData;
  for (const r of (probesInfo.results || [])) probeResults.set(r.channelId, r);
  setBuiltinCatalog(builtins);
  render();
  ensureGatewayStatus(false).then(() => {
    if (page === 'overview' && !modal.open && drawerBackdrop.hidden && !isEditingInMain()) render();
    else renderTopbar();
  });
} catch (err) {
  notice(err.message, true);
}
