import catalog from './data/catalog.json';
import { resolveTextureSrc } from './lib/format.js';
import { RecipePlannerEngine } from './lib/recipeCalculator.js';
import { createItemsView, renderItemDetailContent } from './views/itemsView.js';
import { createPlannerView } from './views/plannerView.js';
import { createFishingView, renderTextureDetailContent } from './views/fishingView.js';
import { createStructuresView } from './views/structuresView.js';

const engine = new RecipePlannerEngine(catalog);

const brandImg = document.querySelector('.brand-icon-slot img');
if (brandImg) brandImg.src = resolveTextureSrc('textures/bridge_terminal.png');

// ==================== Toast Helper ====================
const toastRegion = document.getElementById('toast-region');
function showToast(message) {
  const el = document.createElement('div');
  el.className = 'toast';
  el.textContent = message;
  toastRegion.appendChild(el);
  setTimeout(() => {
    el.style.opacity = '0';
    el.style.transition = 'opacity 180ms ease';
    setTimeout(() => el.remove(), 200);
  }, 2400);
}

// ==================== Dark Mode Two-State Toggle (Modern Web Guidance) ====================
const colorSchemeMeta = document.querySelector('meta[name="color-scheme"]');
const themeToggleBtn = document.getElementById('theme-toggle');

function getSystemScheme() {
  return window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light';
}

function getRenderedScheme() {
  const cur = colorSchemeMeta.content;
  if (cur === 'dark' || cur === 'light') return cur;
  return getSystemScheme();
}

themeToggleBtn?.addEventListener('click', () => {
  const target = getRenderedScheme() === 'dark' ? 'light' : 'dark';
  const system = getSystemScheme();
  try {
    if (target === system) {
      localStorage.removeItem('color-scheme');
      colorSchemeMeta.content = 'light dark';
    } else {
      localStorage.setItem('color-scheme', target);
      colorSchemeMeta.content = target;
    }
  } catch {
    colorSchemeMeta.content = target === system ? 'light dark' : target;
  }
});

window.addEventListener('storage', (e) => {
  if (e.key === 'color-scheme') {
    colorSchemeMeta.content = e.newValue === 'light' || e.newValue === 'dark' ? e.newValue : 'light dark';
  }
});

// ==================== Native Modal Dialog + Light-Dismiss Fallback ====================
const detailDialog = document.getElementById('detail-dialog');
const dialogIcon = document.getElementById('detail-dialog-icon');
const dialogTitle = document.getElementById('detail-dialog-title');
const dialogSub = document.getElementById('detail-dialog-sub');
const dialogBody = document.getElementById('detail-dialog-body');
const dialogCloseBtn = document.getElementById('detail-dialog-close');

dialogCloseBtn?.addEventListener('click', () => detailDialog.close());

// Mandatory fallback for browsers without <dialog closedby="any"> support (e.g. Safari)
if (detailDialog && !('closedBy' in HTMLDialogElement.prototype)) {
  detailDialog.addEventListener('click', (event) => {
    if (event.target !== detailDialog) return;
    const rect = detailDialog.getBoundingClientRect();
    const inside =
      rect.top <= event.clientY &&
      event.clientY <= rect.top + rect.height &&
      rect.left <= event.clientX &&
      event.clientX <= rect.left + rect.width;
    if (!inside) detailDialog.close();
  });
}

function showDetailDialog({ iconHtml, title, subHtml, bodyHtml, wire }) {
  dialogIcon.innerHTML = iconHtml || '';
  dialogTitle.textContent = title || '';
  dialogSub.innerHTML = subHtml || '';
  dialogBody.innerHTML = bodyHtml || '';
  wire?.(dialogBody, () => detailDialog.close());
  if (!detailDialog.open) detailDialog.showModal();
}

// ==================== Navigation & View Switching ====================
const VIEW_META = {
  items: {
    heading: 'Slimefun 物品與配方圖鑑',
    subtitle: `收錄 ${catalog.stats.sfuItems} 項 SFUtilityBridge 自訂方塊／道具與 ${catalog.stats.coreItems} 項 Slimefun4 核心前置材料，支援多關鍵字搜尋、3×3 互動配方與反查用途。`,
  },
  planner: {
    heading: '製作材料規劃器（RecipeCalculator）',
    subtitle: '完整還原專案波次彙總引擎：支援基礎／直接材料模式、批次餘數重用、原版↔黏液等價折抵與模擬背包中間產物單次扣除。',
  },
  fishing: {
    heading: '生態釣魚圖鑑與資源包材質庫',
    subtitle: `瀏覽全 ${catalog.stats.fishSpecies} 種生態收集魚、T1～T5 釣竿升階階梯、12 種功能模組、即時釣獲率試算，以及 ${catalog.stats.textures} 張專案 PNG 像素材質。`,
  },
  structures: {
    heading: '多方塊結構藍圖與野外遺跡',
    subtitle: `內建 ${catalog.stats.structures} 座結構：涵蓋 SFU 重工實景工廠、動能風車／水車、區塊破壞機、Slimefun4 核心多方塊與 Phase 1 野外遺跡 Datapack。`,
  },
};

const navTabs = [...document.querySelectorAll('.nav-tab')];
const panels = {
  items: document.getElementById('view-items'),
  planner: document.getElementById('view-planner'),
  fishing: document.getElementById('view-fishing'),
  structures: document.getElementById('view-structures'),
};
const headingEl = document.getElementById('page-heading');
const subtitleEl = document.getElementById('page-subtitle');

let activeView = 'items';
let itemsCtrl, plannerCtrl, fishingCtrl, structuresCtrl;

function switchView(viewName, updateHash = true) {
  if (!panels[viewName]) viewName = 'items';
  activeView = viewName;

  for (const tab of navTabs) {
    const selected = tab.dataset.view === viewName;
    tab.setAttribute('aria-selected', String(selected));
  }
  for (const [k, el] of Object.entries(panels)) {
    el.hidden = k !== viewName;
  }

  headingEl.textContent = VIEW_META[viewName].heading;
  subtitleEl.textContent = VIEW_META[viewName].subtitle;

  if (updateHash) {
    history.replaceState(null, '', `#${viewName}`);
  }
}

// ==================== Shared Context for Views ====================
const sharedCtx = {
  catalog,
  engine,
  showToast,
  openItemDialog(sfId) {
    const item = engine.getItem(sfId);
    if (!item) {
      showToast(`找不到物品：${sfId}`);
      return;
    }
    showDetailDialog(renderItemDetailContent(item, sharedCtx));
  },
  openTextureDialog(tex) {
    showDetailDialog(renderTextureDetailContent(tex, showToast));
  },
  openInPlanner(sfId, amount = 1) {
    plannerCtrl.selectTarget(sfId, amount);
    switchView('planner');
    window.scrollTo({ top: 0, behavior: 'smooth' });
  },
  openStructureBySfId(structId) {
    structuresCtrl.selectStructure(structId);
    switchView('structures');
    window.scrollTo({ top: 0, behavior: 'smooth' });
  },
  onSavedPlansChanged(count) {
    const badge = document.getElementById('count-plans');
    if (badge) badge.textContent = String(count);
  },
};

// ==================== Populate Header Counts & Banner Metrics ====================
document.getElementById('count-items').textContent = String(catalog.stats.totalItems);
document.getElementById('count-fishing').textContent = String(catalog.stats.fishSpecies + catalog.stats.textures);
document.getElementById('count-structures').textContent = String(catalog.stats.structures);

document.getElementById('banner-metrics').innerHTML = `
  <div class="metric-chip"><span class="metric-val">${catalog.stats.sfuItems}</span><span class="metric-lbl">SFU 自訂物品</span></div>
  <div class="metric-chip"><span class="metric-val">${catalog.stats.craftableItems}</span><span class="metric-lbl">可拆解配方</span></div>
  <div class="metric-chip"><span class="metric-val">${catalog.stats.textures}</span><span class="metric-lbl">像素材質 PNG</span></div>
  <div class="metric-chip"><span class="metric-val">${catalog.stats.structures}</span><span class="metric-lbl">多方塊／遺跡</span></div>
`;

const genDate = new Date(catalog.generatedAt).toLocaleDateString('zh-TW');
document.getElementById('footer-meta').textContent = `${catalog.project.mcVersion} · ${catalog.project.slimefunVersion} · 資料同步於 ${genDate}`;

// ==================== Mount All Views ====================
itemsCtrl = createItemsView(panels.items, sharedCtx);
plannerCtrl = createPlannerView(panels.planner, sharedCtx);
fishingCtrl = createFishingView(panels.fishing, sharedCtx);
structuresCtrl = createStructuresView(panels.structures, sharedCtx);

// Navigation clicks & keyboard arrow support for tablist
navTabs.forEach((tab, idx) => {
  tab.addEventListener('click', () => switchView(tab.dataset.view));
  tab.addEventListener('keydown', (e) => {
    if (e.key === 'ArrowRight' || e.key === 'ArrowLeft') {
      e.preventDefault();
      const next = navTabs[(idx + (e.key === 'ArrowRight' ? 1 : -1) + navTabs.length) % navTabs.length];
      next.focus();
      switchView(next.dataset.view);
    }
  });
});

document.getElementById('brand-home')?.addEventListener('click', (e) => {
  e.preventDefault();
  switchView('items');
});

// Initial route from URL hash
function applyHashRoute() {
  const raw = window.location.hash.replace(/^#/, '');
  const [view, qs] = raw.split('?');
  const params = new URLSearchParams(qs || '');
  if (view === 'planner' && params.get('item')) {
    plannerCtrl.selectTarget(params.get('item'), Number(params.get('qty')) || 1);
  }
  switchView(panels[view] ? view : 'items', false);
}

window.addEventListener('hashchange', applyHashRoute);
applyHashRoute();
