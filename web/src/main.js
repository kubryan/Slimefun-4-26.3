import catalog from './data/catalog.json';
import { decodePlannerPayload } from './lib/plannerBridge.js';
import { RecipePlannerEngine } from './lib/recipeCalculator.js';
import { createItemsView, renderItemDetailContent } from './views/itemsView.js';
import { createPlannerView } from './views/plannerView.js';
import { createFishingView, renderTextureDetailContent } from './views/fishingView.js';
import { createStructuresView } from './views/structuresView.js';
import { createAtlasView } from './views/atlasView.js';

const engine = new RecipePlannerEngine(catalog);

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
  }, 2800);
}

// ==================== Vintage Parchment (Default) / Dark Walnut Toggle ====================
const colorSchemeMeta = document.querySelector('meta[name="color-scheme"]');
const themeToggleBtn = document.getElementById('theme-toggle');

function getRenderedScheme() {
  return colorSchemeMeta.content === 'dark' ? 'dark' : 'light';
}

themeToggleBtn?.addEventListener('click', () => {
  const next = getRenderedScheme() === 'dark' ? 'light' : 'dark';
  colorSchemeMeta.content = next;
  try {
    localStorage.setItem('sfu-theme', next);
  } catch {}
});

window.addEventListener('storage', (e) => {
  if (e.key === 'sfu-theme' && (e.newValue === 'light' || e.newValue === 'dark')) {
    colorSchemeMeta.content = e.newValue;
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
    subtitle: `收錄 ${catalog.stats.sfuItems} 項 SFUtilityBridge 自訂物品與 ${catalog.stats.coreItems} 項 Slimefun4 基礎材料，點任一卡片可查 3×3 配方、用途或直接送入規劃器。`,
  },
  planner: {
    heading: '製作材料規劃器（RecipeCalculator）',
    subtitle: '與伺服器內指令共用同一套拆解規則：支援基礎／直接模式、批次餘數重用、等價材料互通、遊戲購物車連結匯入與研究解鎖標記。',
  },
  fishing: {
    heading: '生態釣魚圖鑑與資源包材質庫',
    subtitle: `查詢全 ${catalog.stats.fishSpecies} 種生態魚的水域與天氣條件、T1～T5 釣竿升階成本、12 種模組與 ${catalog.stats.textures} 張資源包 PNG 像素材質。`,
  },
  structures: {
    heading: '結構藍圖與野外遺跡',
    subtitle: `收錄 ${catalog.stats.structures} 座結構：涵蓋大型模塊化機器、風車與水車、區塊破壞器、Slimefun4 基礎多方塊與野外遺跡。`,
  },
  atlas: {
    heading: '伺服器活體拓荒圖誌（Living Atlas）',
    subtitle: '以 64×64 粗格網去識別化呈現全服生態域探索進度、12 週建築施工熱度、交通廊道與開放領地造訪誌，守護私人倉庫隱私。',
  },
};

const navTabs = [...document.querySelectorAll('.nav-tab')];
const panels = {
  items: document.getElementById('view-items'),
  planner: document.getElementById('view-planner'),
  fishing: document.getElementById('view-fishing'),
  structures: document.getElementById('view-structures'),
  atlas: document.getElementById('view-atlas'),
};
const headingEl = document.getElementById('page-heading');
const subtitleEl = document.getElementById('page-subtitle');

let activeView = 'items';
let itemsCtrl, plannerCtrl, fishingCtrl, structuresCtrl, atlasCtrl;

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

  if (viewName === 'atlas' && atlasCtrl) {
    atlasCtrl.onActivated();
  }

  if (updateHash) {
    history.replaceState(null, '', `#${viewName}`);
  }
}

// ==================== Shared Context for Views ====================
const sharedCtx = {
  catalog,
  engine,
  showToast,
  openCustomDialog(spec) {
    showDetailDialog(spec);
  },
  switchView(viewName) {
    switchView(viewName);
    window.scrollTo({ top: 0, behavior: 'smooth' });
  },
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

// ==================== Populate Header Counts & Banner Metrics (Single Source of Truth) ====================
const plannableCount = engine.getCraftableItems().length;
document.getElementById('count-items').textContent = String(catalog.stats.totalItems);
document.getElementById('count-fishing').textContent = String(catalog.stats.fishSpecies + catalog.stats.textures);
document.getElementById('count-structures').textContent = String(catalog.stats.structures);

document.getElementById('banner-metrics').innerHTML = `
  <span class="nameplate-entry">自訂物品 <strong class="num">${catalog.stats.sfuItems}</strong> 項</span>
  <span class="nameplate-sep" aria-hidden="true">·</span>
  <span class="nameplate-entry">可拆解配方 <strong class="num">${plannableCount}</strong> 組</span>
  <span class="nameplate-sep" aria-hidden="true">·</span>
  <span class="nameplate-entry">專屬貼圖 <strong class="num">${catalog.stats.textures}</strong> 張</span>
  <span class="nameplate-sep" aria-hidden="true">·</span>
  <span class="nameplate-entry">結構藍圖 <strong class="num">${catalog.stats.structures}</strong> 座</span>
`;

const genDate = new Date(catalog.generatedAt).toLocaleDateString('zh-TW');
document.getElementById('footer-meta').textContent = `${catalog.project.mcVersion} · ${catalog.project.slimefunVersion} · 資料同步於 ${genDate}`;

// ==================== Mount All Views ====================
itemsCtrl = createItemsView(panels.items, sharedCtx);
plannerCtrl = createPlannerView(panels.planner, sharedCtx);
fishingCtrl = createFishingView(panels.fishing, sharedCtx);
structuresCtrl = createStructuresView(panels.structures, sharedCtx);
atlasCtrl = createAtlasView(panels.atlas, sharedCtx);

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

// Initial route from URL hash (supports #planner?p=... game cart bridge & #planner?item=...&qty=...)
async function applyHashRoute() {
  const raw = window.location.hash.replace(/^#/, '');
  const [view, qs] = raw.split('?');
  const params = new URLSearchParams(qs || '');

  if (view === 'planner' && params.get('p')) {
    const encoded = params.get('p');
    switchView('planner', false);
    // 立刻清理 Hash 參數，避免重整（F5）時重複跳出匯入確認視窗
    history.replaceState(null, '', '#planner');
    try {
      const decoded = await decodePlannerPayload(encoded);
      plannerCtrl.handleGameImport(decoded);
    } catch (err) {
      const msg = err?.message || '連結格式損毀或瀏覽器無法解壓此連結';
      plannerCtrl.showImportError(msg);
      showToast(`無法匯入遊戲連結：${msg}`);
    }
    return;
  }

  if (view === 'planner' && params.get('item')) {
    plannerCtrl.selectTarget(params.get('item'), Number(params.get('qty')) || 1);
  }
  if (view === 'atlas' && params.get('url')) {
    switchView('atlas', false);
    atlasCtrl.onActivated(params.get('url'));
    return;
  }
  switchView(panels[view] ? view : 'items', false);
}

window.addEventListener('hashchange', applyHashRoute);
applyHashRoute();
