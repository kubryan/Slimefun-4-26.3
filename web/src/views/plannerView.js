import {
  RECIPE_TYPE_LABELS,
  attachImeSafeEnter,
  cleanDisplayName,
  escapeHtml,
  formatNumber,
  formatStacks,
  renderItemSlotHtml,
} from '../lib/format.js';
import { MAX_SAVED_PLANS, computeImportPlanDiff } from '../lib/plannerBridge.js';
import { MAX_TARGET_AMOUNT, MIN_TARGET_AMOUNT, makeKey, parseKey } from '../lib/recipeCalculator.js';

const STORAGE_KEY_PLANS = 'sfu_saved_plans_v1';
const STORAGE_KEY_INV = 'sfu_virtual_inventory_v1';

const QUICK_PICKS = [
  'SFU_WIRELESS_CRAFTING_TERMINAL',
  'SFU_CHUNK_DESTROYER_T5',
  'SFU_MM_BLAST_FURNACE_CONTROLLER',
  'SFU_CRUSHING_MILL_CORE',
  'SFU_SOUL_FORGE_CORE',
  'SFU_FISHING_ROD_T1',
  'SFU_FLUX_CONTROLLER',
  'SFU_CABLEWAY_STATION',
];

function renderResearchBadge(status, { compact = false } = {}) {
  if (status === 'UNLOCKED') {
    return `<span class="badge badge-ok" title="玩家於遊戲內已解鎖此 Slimefun 研究">${compact ? '✔ 已解鎖' : '✔ 已解鎖研究'}</span>`;
  }
  if (status === 'LOCKED') {
    return `<span class="badge badge-locked" title="玩家於遊戲內尚未解鎖此 Slimefun 研究，需先累積經驗解鎖">${compact ? '✖ 未解鎖' : '✖ 未解鎖研究'}</span>`;
  }
  if (status === 'NONE' && !compact) {
    return `<span class="badge" title="此物品無研究需求">無研究需求</span>`;
  }
  return '';
}

function formatSyncTime(ms) {
  if (!ms || Number.isNaN(Number(ms))) return '';
  try {
    return new Date(ms).toLocaleString('zh-TW', {
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
    });
  } catch {
    return '';
  }
}

export function createPlannerView(container, ctx) {
  const { catalog, engine, openItemDialog, openCustomDialog, showToast, onSavedPlansChanged } = ctx;

  const craftableItems = engine.getCraftableItems();

  const loadJson = (key, fallback) => {
    try {
      const raw = localStorage.getItem(key);
      return raw ? JSON.parse(raw) : fallback;
    } catch {
      return fallback;
    }
  };

  const saveJson = (key, val) => {
    try {
      localStorage.setItem(key, JSON.stringify(val));
    } catch {}
  };

  const state = {
    targetId: craftableItems.some((i) => i.id === 'SFU_WIRELESS_CRAFTING_TERMINAL')
      ? 'SFU_WIRELESS_CRAFTING_TERMINAL'
      : craftableItems[0]?.id || '',
    amount: 1,
    mode: 'BASE', // 'BASE' | 'DIRECT'
    useEquivalence: true,
    resultTab: 'list', // 'list' | 'tree' | 'deductions'
    pickerQuery: '',
    invSearchQuery: '',
    inventory: loadJson(STORAGE_KEY_INV, {}),
    savedPlans: loadJson(STORAGE_KEY_PLANS, []),
    activePlanId: null,
    activeGameMeta: null,
    importError: null,
  };

  onSavedPlansChanged?.(state.savedPlans.length);

  container.innerHTML = `
    <div class="planner-layout">
      <aside style="display:flex; flex-direction:column; gap:14px;">
        <div class="panel-card">
          <h2 class="panel-title">
            <span>規劃目標設定</span>
            <span class="panel-title-meta">${craftableItems.length} 項可拆解</span>
          </h2>

          <div class="field-group">
            <label class="field-label" for="planner-picker-search">搜尋目標物品</label>
            <input type="search" id="planner-picker-search" class="input" placeholder="輸入物品名稱或 ID...">
            <div class="picker-dropdown" id="planner-picker-list" role="listbox" aria-label="可規劃物品清單"></div>
          </div>

          <div class="field-group">
            <span class="field-label">常用終局快速選取</span>
            <div class="chip-bar" id="planner-quick-picks" style="margin-bottom:0;"></div>
          </div>

          <div class="field-group">
            <label class="field-label" for="planner-qty">
              <span>製作目標數量</span>
              <span class="mono" style="font-size:0.75rem; color:var(--ink-muted);">1 ～ 10,000</span>
            </label>
            <div class="qty-controls">
              <input type="number" id="planner-qty" class="input qty-input" min="${MIN_TARGET_AMOUNT}" max="${MAX_TARGET_AMOUNT}" value="${state.amount}">
              <button type="button" class="btn btn-sm" data-qty-delta="1">+1</button>
              <button type="button" class="btn btn-sm" data-qty-delta="8">+8</button>
              <button type="button" class="btn btn-sm" data-qty-delta="16">+16</button>
              <button type="button" class="btn btn-sm" data-qty-delta="64">+64</button>
              <button type="button" class="btn btn-sm" data-qty-mul="2">×2</button>
              <button type="button" class="btn btn-sm btn-link" data-qty-set="1">歸 1</button>
            </div>
          </div>

          <div class="field-group">
            <span class="field-label">拆解計算模式</span>
            <div class="mode-switch" id="planner-mode-switch">
              <button type="button" class="mode-option ${state.mode === 'BASE' ? 'is-active' : ''}" data-mode="BASE">
                <strong>基礎材料 (BASE)</strong>
                <span>波次遞迴拆解至基礎原料，智慧扣除已有中間產物</span>
              </button>
              <button type="button" class="mode-option ${state.mode === 'DIRECT' ? 'is-active' : ''}" data-mode="DIRECT">
                <strong>直接材料 (DIRECT)</strong>
                <span>僅顯示第一層合成格所需材料</span>
              </button>
            </div>
          </div>

          <label class="check-label check-label-block">
            <input type="checkbox" id="planner-equiv-toggle" ${state.useEquivalence ? 'checked' : ''}>
            <span>啟用<strong>原版 ↔ 黏液等價材料折抵</strong>（如原版銅錠 ⇄ 黏液銅錠、料理食材群組）</span>
          </label>
        </div>

        <div class="panel-card">
          <div class="panel-title">
            <span>模擬背包／儲物網路庫存</span>
            <button type="button" class="btn btn-sm btn-link" id="planner-clear-inv">清空庫存</button>
          </div>
          <p style="margin:0 0 10px; font-size:0.8rem; color:var(--ink-secondary);">
            可新增您已持有的<strong>中間產物</strong>（例：T3 區塊破壞核心、強化合金錠）或原版材料，引擎將依波次<strong>單次扣除</strong>並省略其子配方。
          </p>
          <div class="field-group" style="margin-bottom:8px;">
            <label class="visually-hidden" for="planner-inv-search">新增已有中間產物或材料</label>
            <input type="search" id="planner-inv-search" class="input" placeholder="新增背包已有材料...">
            <div class="picker-dropdown" id="planner-inv-suggestions" hidden></div>
          </div>
          <div id="planner-inv-list" style="display:flex; flex-direction:column; gap:6px;"></div>
        </div>

        <div class="panel-card">
          <div class="panel-title">
            <span>已儲存規劃（${MAX_SAVED_PLANS} 筆上限）</span>
            <button type="button" class="btn btn-sm btn-primary" id="planner-save-plan">＋ 儲存目前規劃</button>
          </div>
          <div id="planner-saved-list" style="display:flex; flex-direction:column; gap:6px;"></div>
        </div>
      </aside>

      <div id="planner-workspace" style="display:flex; flex-direction:column; gap:14px;"></div>
    </div>
  `;

  const pickerSearch = container.querySelector('#planner-picker-search');
  const pickerList = container.querySelector('#planner-picker-list');
  const quickPicksEl = container.querySelector('#planner-quick-picks');
  const qtyInput = container.querySelector('#planner-qty');
  const modeSwitch = container.querySelector('#planner-mode-switch');
  const equivToggle = container.querySelector('#planner-equiv-toggle');
  const invSearch = container.querySelector('#planner-inv-search');
  const invSuggestions = container.querySelector('#planner-inv-suggestions');
  const invList = container.querySelector('#planner-inv-list');
  const savedList = container.querySelector('#planner-saved-list');
  const workspace = container.querySelector('#planner-workspace');

  // Build searchable pool for inventory simulator (all SF items + all known Vanilla items)
  const invPool = [
    ...catalog.items.map((i) => ({
      token: makeKey('SF', i.id),
      name: i.name,
      sub: `SF:${i.id}`,
    })),
    ...Object.entries(catalog.vanillaZh || {}).map(([id, name]) => ({
      token: makeKey('VANILLA', id),
      name: `${name}（原版）`,
      sub: `VANILLA:${id}`,
    })),
  ];

  function isSnapshotOnlyActive() {
    return !engine.getItem(state.targetId) && Boolean(state.activeGameMeta?.snapshot);
  }

  function resolvePlanDisplayName(plan) {
    const item = engine.getItem(plan.targetId);
    return cleanDisplayName(item?.name || plan.targetName || plan.targetId);
  }

  function loadSavedPlan(plan) {
    if (!plan) return;
    state.targetId = plan.targetId;
    state.amount = Math.max(
      MIN_TARGET_AMOUNT,
      Math.min(MAX_TARGET_AMOUNT, Math.floor(Number(plan.targetAmount) || 1))
    );
    state.mode = plan.mode === 'DIRECT' ? 'DIRECT' : 'BASE';
    state.activePlanId = plan.planId;
    state.activeGameMeta =
      plan.source === 'game'
        ? {
            playerName: plan.playerName || 'Player',
            exportedAtMs: plan.savedAtMs || Date.now(),
            researchStatus: plan.researchStatus || 'NONE',
            materialResearch: plan.materialResearch || {},
            targetName: plan.targetName ? cleanDisplayName(plan.targetName) : null,
            targetMaterial: plan.targetMaterial || null,
            snapshot: plan.snapshot || null,
          }
        : null;
    if (!engine.getItem(state.targetId)) {
      state.resultTab = 'list';
    }
    renderAll();
  }

  function clearGameBinding() {
    state.activePlanId = null;
    state.activeGameMeta = null;
  }

  function renderQuickPicks() {
    quickPicksEl.innerHTML = QUICK_PICKS.map((id) => engine.getItem(id))
      .filter(Boolean)
      .map(
        (it) => `<button type="button" class="chip ${it.id === state.targetId ? 'is-active' : ''}" data-pick-id="${escapeHtml(it.id)}">${escapeHtml(
          cleanDisplayName(it.name).slice(0, 12)
        )}</button>`
      )
      .join('');
  }

  function renderPickerList() {
    const q = state.pickerQuery.trim().toLowerCase();
    const matches = craftableItems
      .filter((i) => !q || `${i.name} ${i.id}`.toLowerCase().includes(q))
      .slice(0, 40);

    if (matches.length === 0) {
      pickerList.innerHTML = `<div style="padding:12px; text-align:center; color:var(--ink-muted); font-size:0.82rem;">無符合的可合成物品</div>`;
      return;
    }

    pickerList.innerHTML = matches
      .map(
        (i) => `<button type="button" class="picker-row ${i.id === state.targetId ? 'is-selected' : ''}" data-pick-id="${escapeHtml(i.id)}">
          <span class="picker-row-name">${escapeHtml(i.name)}</span>
          ${i.source === 'SLIMEFUN_CORE' ? `<span class="picker-row-origin">基礎</span>` : ''}
        </button>`
      )
      .join('');
  }

  function renderInventoryList() {
    const entries = Object.entries(state.inventory).filter(([, qty]) => Number(qty) > 0);
    if (entries.length === 0) {
      invList.innerHTML = `<div style="font-size:0.8rem; color:var(--ink-muted); text-align:center; padding:8px 0;">目前尚未設定背包已有物品（也可直接於右側材料表輸入「已有」）</div>`;
      return;
    }
    invList.innerHTML = entries
      .map(([token, qty]) => {
        const desc = engine.describeToken(token);
        return `
          <div style="display:flex; align-items:center; justify-content:space-between; gap:8px; padding:6px 8px; background:var(--bg-surface-2); border-radius:6px; font-size:0.83rem;">
            <span style="min-width:0; overflow:hidden; text-overflow:ellipsis; white-space:nowrap;" title="${escapeHtml(token)}">${escapeHtml(desc.name)}</span>
            <div style="display:flex; align-items:center; gap:5px;">
              <input type="number" class="owned-input" min="0" max="999999" value="${qty}" data-inv-token="${escapeHtml(token)}" aria-label="${escapeHtml(desc.name)} 庫存數量">
              <button type="button" class="btn btn-sm btn-link" data-inv-del="${escapeHtml(token)}" aria-label="移除 ${escapeHtml(desc.name)}" style="padding:0 6px;">✕</button>
            </div>
          </div>`;
      })
      .join('');
  }

  function renderSavedPlans() {
    onSavedPlansChanged?.(state.savedPlans.length);
    if (state.savedPlans.length === 0) {
      savedList.innerHTML = `<div style="font-size:0.8rem; color:var(--ink-muted); text-align:center; padding:8px 0;">尚未儲存任何規劃（也可從遊戲內購物車產生連結匯入）</div>`;
      return;
    }
    savedList.innerHTML = state.savedPlans
      .map((p) => {
        const inCatalog = Boolean(engine.getItem(p.targetId));
        const name = resolvePlanDisplayName(p);
        const isActive = p.planId === state.activePlanId;
        const isGame = p.source === 'game';
        const rsBadge = isGame ? renderResearchBadge(p.researchStatus, { compact: true }) : '';
        return `
          <div class="saved-plan-row ${isActive ? 'is-active' : ''}">
            <button type="button" class="saved-plan-load" data-load-plan="${escapeHtml(p.planId)}">
              <div style="font-weight:600; overflow:hidden; text-overflow:ellipsis; white-space:nowrap;">${escapeHtml(name)}</div>
              <div style="display:flex; align-items:center; gap:5px; flex-wrap:wrap; margin-top:3px;">
                <span class="mono" style="font-size:0.73rem; color:var(--ink-secondary);">×${formatNumber(p.targetAmount)} · ${p.mode === 'BASE' ? '基礎材料' : '直接材料'}</span>
                ${isGame ? `<span class="badge badge-gold">遊戲：${escapeHtml(p.playerName || '玩家')}</span>` : ''}
                ${rsBadge}
                ${!inCatalog ? `<span class="badge badge-snapshot">擴充快照</span>` : ''}
              </div>
            </button>
            <button type="button" class="btn btn-sm btn-link" data-del-plan="${escapeHtml(p.planId)}" aria-label="刪除規劃 ${escapeHtml(name)}" style="padding:0 6px;">✕</button>
          </div>`;
      })
      .join('');
  }

  function renderTreeNodes(node, isRoot = false) {
    const rLabel = node.recipeType && node.recipeType !== 'VANILLA' ? RECIPE_TYPE_LABELS[node.recipeType] || node.recipeType : '';
    const hasKids = node.children && node.children.length > 0;
    const nodeKindClass = isRoot ? 'is-root' : hasKids ? 'is-branch' : 'is-leaf';
    return `
      <li class="tree-node ${isRoot ? 'is-root-node' : ''}">
        <div class="tree-row ${nodeKindClass}">
          <div class="tree-row-main">
            ${renderItemSlotHtml({
              texture: node.texture,
              material: node.material,
              name: node.name,
              slotClass: 'item-slot item-slot-sm',
            })}
            <div class="tree-row-text">
              <div class="tree-row-title">
                <span>${escapeHtml(cleanDisplayName(node.name))}</span>
                <span class="tree-row-qty num">×${formatNumber(node.amount)}</span>
              </div>
              <div class="tree-row-meta">
                ${
                  hasKids
                    ? `${escapeHtml(rLabel)} · ${formatNumber(node.batches)} 批${node.surplus > 0 ? `（餘 +${node.surplus}）` : ''}`
                    : escapeHtml(node.leafReason || '原版基礎原料')
                }
              </div>
            </div>
          </div>
          ${
            node.kind === 'SF' && engine.getItem(node.id)
              ? `<button type="button" class="btn btn-sm btn-link tree-row-action" data-inspect-sf="${escapeHtml(node.id)}">配方</button>`
              : ''
          }
        </div>
        ${
          hasKids
            ? `<ul class="tree-children">${node.children.map((c) => renderTreeNodes(c, false)).join('')}</ul>`
            : ''
        }
      </li>
    `;
  }

  function buildMarkdownChecklist(result, gameMeta) {
    const lines = [
      `# SFUtilityBridge 配方規劃：${cleanDisplayName(result.targetName)} ×${result.targetAmount}`,
      `- 模式：${result.mode === 'BASE' ? '基礎材料（遞迴拆解）' : '直接材料（第一層）'}`,
    ];
    if (gameMeta?.playerName) {
      const rsText =
        gameMeta.researchStatus === 'UNLOCKED'
          ? '已解鎖研究'
          : gameMeta.researchStatus === 'LOCKED'
            ? '未解鎖研究'
            : '無研究需求';
      lines.push(`- 玩家：${gameMeta.playerName}（研究狀態：${rsText}）`);
    }
    if (result.isSnapshot) {
      lines.push('- 來源：伺服器第三方擴充即時拆解快照');
    } else {
      lines.push(`- 需製作批次：${result.rootBatches} 批（單批產出 ×${result.outputAmount}）`);
    }
    lines.push(
      '',
      '## 材料採購清單',
      ...result.materials.map((m) => {
        const rsNote = m.researchStatus === 'LOCKED' ? ' **[未解鎖研究]**' : '';
        return `- [${m.missing === 0 ? 'x' : ' '}] **${cleanDisplayName(m.name)}** (\`${m.token}\`)：需求 ${m.required} / 已有 ${m.owned} / 尚缺 **${m.missing}**（${formatStacks(m.missing)}）${rsNote}${
          m.unresolvable ? ` _[${m.unresolvableReason}]_` : ''
        }`;
      })
    );
    if (result.deductedIntermediates?.length) {
      lines.push('', '## 已智慧扣除中間產物');
      for (const d of result.deductedIntermediates) {
        lines.push(`- ${cleanDisplayName(d.name)} ×${d.amount}`);
      }
    }
    return lines.join('\n');
  }

  function computeSnapshotOwned(token) {
    const eqTokens = engine.getEquivalentTokens(token, state.useEquivalence);
    let owned = 0;
    for (const tok of eqTokens) {
      owned += Math.max(0, Math.floor(Number(state.inventory[tok]) || 0));
    }
    return owned;
  }

  function buildSnapshotResult(meta) {
    const snap = meta.snapshot;
    const materials = (snap?.materials || []).map((row) => {
      const { kind, id } = parseKey(row.token);
      const desc = engine.describeToken(row.token);
      const owned = computeSnapshotOwned(row.token);
      const missing = Math.max(0, row.required - owned);
      return {
        token: row.token,
        kind,
        id,
        name: cleanDisplayName(desc.kind === 'SF' && engine.getItem(id) ? desc.name : row.name || desc.name),
        material: desc.material || (kind === 'VANILLA' ? id : null),
        texture: desc.texture || null,
        required: row.required,
        owned,
        missing,
        unresolvable: Boolean(row.unresolvable),
        unresolvableReason: row.unresolvableReason || '',
        researchStatus: row.researchStatus || 'NONE',
        equivalents: [],
      };
    });

    return {
      isSnapshot: true,
      targetId: state.targetId,
      targetName: cleanDisplayName(meta.targetName || state.targetId),
      targetAmount: state.amount,
      mode: state.mode,
      targetUnresolvable: Boolean(snap?.unresolvableReason) && materials.length === 0,
      targetUnresolvableReason: snap?.unresolvableReason || '',
      truncated: Boolean(snap?.truncated),
      materials,
      deductedIntermediates: [],
      surplusOutputs: [],
    };
  }

  function renderImportErrorBanner() {
    if (!state.importError) return '';
    return `
      <div class="import-error-banner" role="alert">
        <div>
          <strong>無法匯入遊戲規劃連結：</strong>${escapeHtml(state.importError)}
          <span style="color:var(--ink-secondary);">（原有儲存清單未受影響；請確認連結未遭截斷，或減少擴充品項後重新產生）</span>
        </div>
        <button type="button" class="btn btn-sm btn-link" id="planner-dismiss-import-err" aria-label="關閉錯誤訊息">✕</button>
      </div>
    `;
  }

  function renderGameMetaBar(meta, { isSnapshot = false } = {}) {
    if (!meta) return '';
    const syncTime = formatSyncTime(meta.exportedAtMs);
    return `
      <div class="game-meta-bar">
        <div style="display:flex; align-items:center; gap:7px; flex-wrap:wrap;">
          <span>來自遊戲玩家：<strong>${escapeHtml(meta.playerName)}</strong></span>
          ${syncTime ? `<span class="mono" style="font-size:0.75rem; color:var(--ink-secondary);">同步於 ${escapeHtml(syncTime)}</span>` : ''}
          ${isSnapshot ? `<span class="badge badge-snapshot">第三方擴充快照</span>` : ''}
        </div>
        <div style="display:flex; align-items:center; gap:6px; flex-wrap:wrap;">
          ${renderResearchBadge(meta.researchStatus)}
        </div>
      </div>
    `;
  }

  function renderWorkspace() {
    const target = engine.getItem(state.targetId);
    const meta = state.activeGameMeta;
    const snapshotMode = !target && Boolean(meta?.snapshot);

    const result = snapshotMode
      ? buildSnapshotResult(meta)
      : engine.calculate(state.targetId, state.amount, state.mode, state.inventory, {
          useEquivalence: state.useEquivalence,
        });

    const errBanner = renderImportErrorBanner();

    if (result.targetUnresolvable) {
      workspace.innerHTML = `
        ${errBanner}
        ${renderGameMetaBar(meta, { isSnapshot: snapshotMode })}
        <div class="empty-state">${escapeHtml(result.targetUnresolvableReason)}</div>
      `;
      workspace.querySelector('#planner-dismiss-import-err')?.addEventListener('click', () => {
        state.importError = null;
        renderWorkspace();
      });
      return;
    }

    const totalRequiredUnits = result.materials.reduce((sum, m) => sum + m.required, 0);
    const totalOwnedUnits = result.materials.reduce((sum, m) => sum + Math.min(m.required, m.owned), 0);
    const totalMissingUnits = result.materials.reduce((sum, m) => sum + m.missing, 0);
    const pct = totalRequiredUnits > 0 ? Math.round((totalOwnedUnits / totalRequiredUnits) * 100) : 100;
    const unresolvableCount = result.materials.filter((m) => m.unresolvable).length;

    const getMaterialResearchStatus = (m) => {
      if (snapshotMode) return m.researchStatus || 'NONE';
      if (!meta?.materialResearch) return 'NONE';
      return meta.materialResearch[m.token] || 'NONE';
    };

    const effectiveTab = snapshotMode ? 'list' : state.resultTab;
    let tabBodyHtml = '';

    if (effectiveTab === 'list') {
      if (result.materials.length === 0) {
        tabBodyHtml = `
          <div class="empty-state">
            ${
              result.truncated
                ? '此第三方擴充快照因網址長度上限已精簡省略材料明細，僅保留目標名稱、數量與研究狀態；建議減少單次購物車內的擴充品項數量後重新產生連結。'
                : '無額外需求材料（或已全部由背包滿足）。'
            }
          </div>
        `;
      } else {
        tabBodyHtml = `
          <div class="data-table-wrap">
            <table class="data-table">
              <thead>
                <tr>
                  <th>材料名稱</th>
                  <th style="text-align:right;">需求量</th>
                  <th style="text-align:right;">背包已有</th>
                  <th style="text-align:right;">尚缺數量</th>
                  <th>換算組數</th>
                  <th>狀態／備註</th>
                </tr>
              </thead>
              <tbody>
                ${result.materials
                  .map((m) => {
                    const directOwned = Number(state.inventory[m.token] || 0);
                    const isDone = m.missing === 0;
                    const canInspect = m.kind === 'SF' && Boolean(engine.getItem(m.id));
                    const mResearch = getMaterialResearchStatus(m);
                    const cleanName = cleanDisplayName(m.name);

                    const statusPills = [];
                    if (isDone) statusPills.push(`<span class="badge badge-ok">✔ 已備妥</span>`);
                    const rBadge = renderResearchBadge(mResearch, { compact: true });
                    if (rBadge) statusPills.push(rBadge);
                    if (m.unresolvable) {
                      statusPills.push(
                        `<span class="badge badge-ochre" title="${escapeHtml(m.unresolvableReason)}">${escapeHtml(m.unresolvableReason)}</span>`
                      );
                    }
                    if (m.equivalents?.length) {
                      statusPills.push(
                        `<span class="badge badge-gold" title="等價可折抵：${escapeHtml(m.equivalents.map((e) => e.name).join('、'))}">⇄ 等價互通</span>`
                      );
                    }

                    return `
                      <tr class="${isDone ? 'is-done' : ''}">
                        <td>
                          <div style="display:flex; align-items:center; gap:9px;" title="${escapeHtml(m.token)}">
                            ${renderItemSlotHtml({
                              texture: m.texture,
                              material: m.material,
                              name: cleanName,
                              slotClass: 'item-slot',
                            })}
                            <div style="font-weight:600; min-width:0;">
                              ${
                                canInspect
                                  ? `<button type="button" class="table-item-link" data-inspect-sf="${escapeHtml(m.id)}">${escapeHtml(cleanName)}</button>`
                                  : `<span>${escapeHtml(cleanName)}</span>`
                              }
                            </div>
                          </div>
                        </td>
                        <td class="mono" style="text-align:right; font-weight:600;">${formatNumber(m.required)}</td>
                        <td style="text-align:right;">
                          <div style="display:inline-flex; align-items:center; gap:4px;">
                            <input type="number" class="owned-input" min="0" max="999999" value="${directOwned}" data-row-inv="${escapeHtml(m.token)}" aria-label="${escapeHtml(cleanName)} 已有數量">
                            <button type="button" class="btn btn-sm btn-link" data-row-fill="${escapeHtml(m.token)}" data-row-req="${m.required}" title="${isDone ? '重設為 0' : '標記為已全數備妥'}" style="padding:0 6px;">${isDone ? '↺' : '✓'}</button>
                          </div>
                        </td>
                        <td class="mono" style="text-align:right; font-weight:700; color:${isDone ? 'var(--accent-ok)' : 'var(--accent-ochre)'};">
                          ${isDone ? '0' : formatNumber(m.missing)}
                        </td>
                        <td class="mono" style="font-size:0.8rem; color:var(--ink-secondary); white-space:nowrap;">
                          ${isDone ? '—' : formatStacks(m.missing)}
                        </td>
                        <td>
                          ${
                            statusPills.length
                              ? `<div style="display:flex; gap:4px; flex-wrap:wrap;">${statusPills.join('')}</div>`
                              : `<span style="color:var(--ink-muted); font-size:0.8rem;">—</span>`
                          }
                        </td>
                      </tr>`;
                  })
                  .join('')}
              </tbody>
            </table>
          </div>
        `;
      }
    } else if (effectiveTab === 'tree') {
      const tree = engine.buildRecipeTree(state.targetId, state.amount, 5);
      tabBodyHtml = `
        <p style="margin:0 0 12px; font-size:0.82rem; color:var(--ink-secondary);">
          顯示完整階層拆解樹（最多展開 5 層；批次與單批產出餘數皆同步自專案配方）。
        </p>
        <div class="recipe-tree-wrap">
          <ul class="recipe-tree">${renderTreeNodes(tree, true)}</ul>
        </div>
      `;
    } else {
      tabBodyHtml = `
        <div style="display:grid; gap:14px;">
          <div>
            <h3 style="margin:0 0 8px; font-size:0.95rem;">智慧單次扣除之中間產物</h3>
            ${
              result.deductedIntermediates.length
                ? `<div style="display:flex; gap:8px; flex-wrap:wrap;">
                    ${result.deductedIntermediates
                      .map((d) => `<span class="badge badge-ok">${escapeHtml(cleanDisplayName(d.name))} ×${formatNumber(d.amount)}</span>`)
                      .join('')}
                  </div>`
                : `<p style="margin:0; font-size:0.84rem; color:var(--ink-secondary);">本次計算未觸發中間產物扣除。試著在左側「模擬背包庫存」新增一個中階零件（例如強化合金錠或低階核心）即可觀察即時波次折抵效果。</p>`
            }
          </div>

          <div>
            <h3 style="margin:0 0 8px; font-size:0.95rem;">多產出批次餘數</h3>
            ${
              result.surplusOutputs.length
                ? `<div style="display:flex; gap:8px; flex-wrap:wrap;">
                    ${result.surplusOutputs
                      .map((s) => `<span class="badge badge-cat">${escapeHtml(cleanDisplayName(s.name))} 多產出 +${formatNumber(s.amount)}</span>`)
                      .join('')}
                  </div>`
                : `<p style="margin:0; font-size:0.84rem; color:var(--ink-secondary);">本次配方批次剛好整除，無額外剩餘產出。</p>`
            }
          </div>

          <div>
            <h3 style="margin:0 0 8px; font-size:0.95rem;">啟用中之等價材料群組</h3>
            <div style="display:flex; gap:6px; flex-wrap:wrap;">
              ${catalog.equivalenceGroups
                .map(
                  (g) => `<span class="badge ${state.useEquivalence ? 'badge-gold' : ''}">${escapeHtml(
                    g.tokens.map((t) => engine.describeToken(t).name).join(' ⇄ ')
                  )}</span>`
                )
                .join('')}
            </div>
          </div>
        </div>
      `;
    }

    const snapshotNoticeHtml = snapshotMode
      ? `
        <div class="snapshot-notice">
          <div>
            <strong>第三方擴充物品快照</strong>：此物品未收錄於靜態圖鑑核心清單中，目前顯示由遊戲伺服器端 <code>RecipeCalculator</code> 預先拆解的結果。您仍可在下表輸入模擬「背包已有」與複製採購清單；若要修改目標數量或拆解模式，請回遊戲內調整後重新產生連結。
            ${result.truncated ? '<br/><strong style="color:var(--accent-ochre);">注意：此快照因網址長度保護已經過精簡裁切。</strong>' : ''}
          </div>
        </div>
      `
      : '';

    const cleanTargetName = cleanDisplayName(result.targetName);

    workspace.innerHTML = `
      ${errBanner}
      <div class="panel-card">
        ${renderGameMetaBar(meta, { isSnapshot: snapshotMode })}
        ${snapshotNoticeHtml}

        <div style="display:flex; align-items:flex-start; justify-content:space-between; gap:14px; flex-wrap:wrap; margin-bottom:14px;">
          <div style="display:flex; align-items:center; gap:12px;">
            ${renderItemSlotHtml({
              texture: target?.texture || null,
              material: target?.material || meta?.targetMaterial || null,
              name: cleanTargetName,
              amount: result.targetAmount,
              slotClass: 'fish-slot',
            })}
            <div>
              <div style="display:flex; align-items:center; gap:7px; flex-wrap:wrap;">
                <h2 style="margin:0; font-size:1.25rem; font-family:var(--font-serif);">${escapeHtml(cleanTargetName)}</h2>
                <span class="badge badge-cat mono">×${formatNumber(result.targetAmount)}</span>
                <span class="badge">${result.mode === 'BASE' ? '基礎材料模式' : '直接材料模式'}</span>
              </div>
              <div style="font-size:0.82rem; color:var(--ink-secondary); margin-top:4px;">
                ${
                  snapshotMode
                    ? '伺服器即時拆解快照'
                    : `需製作 <strong>${formatNumber(result.rootBatches)}</strong> 批（單批 ×${result.outputAmount}）· 共展開 ${result.wavesExecuted} 波次`
                }
              </div>
            </div>
          </div>

          <div style="display:flex; gap:8px; flex-wrap:wrap;">
            ${target ? `<button type="button" class="btn btn-sm" id="planner-open-recipe">查看 3×3 配方</button>` : ''}
            <button type="button" class="btn btn-sm btn-primary" id="planner-copy-md">複製採購清單</button>
          </div>
        </div>

        <div class="planner-summary-strip">
          <div class="summary-box">
            <div class="summary-box-val num">${result.materials.length}</div>
            <div class="summary-box-lbl">材料種類數</div>
          </div>
          <div class="summary-box">
            <div class="summary-box-val num" style="color:var(--accent-ochre);">${formatNumber(totalMissingUnits)}</div>
            <div class="summary-box-lbl">尚缺總件數（共需 ${formatNumber(totalRequiredUnits)}）</div>
          </div>
          <div class="summary-box">
            <div class="summary-box-val num" style="color:var(--accent-primary);">${pct}%</div>
            <div class="summary-box-lbl">備料完成進度</div>
          </div>
          <div class="summary-box">
            <div class="summary-box-val num">${result.deductedIntermediates.length} / ${unresolvableCount}</div>
            <div class="summary-box-lbl">折抵中間產物 / 基礎終點</div>
          </div>
        </div>

        <div class="progress-track" aria-label="備料進度 ${pct}%">
          <div class="progress-fill" style="width:${pct}%;"></div>
        </div>
      </div>

      <div class="panel-card">
        <div style="display:flex; justify-content:space-between; align-items:center; flex-wrap:wrap; gap:10px; margin-bottom:14px;">
          <div class="sub-tabs" style="margin:0;" id="planner-result-tabs">
            <button type="button" class="sub-tab ${effectiveTab === 'list' ? 'is-active' : ''}" data-rtab="list">材料總表（${result.materials.length}）</button>
            ${
              snapshotMode
                ? ''
                : `
                  <button type="button" class="sub-tab ${effectiveTab === 'tree' ? 'is-active' : ''}" data-rtab="tree">配方拆解樹</button>
                  <button type="button" class="sub-tab ${effectiveTab === 'deductions' ? 'is-active' : ''}" data-rtab="deductions">智慧折抵與餘數（${result.deductedIntermediates.length + result.surplusOutputs.length}）</button>
                `
            }
          </div>
        </div>

        ${tabBodyHtml}
      </div>
    `;

    // Wire workspace events
    workspace.querySelector('#planner-dismiss-import-err')?.addEventListener('click', () => {
      state.importError = null;
      renderWorkspace();
    });

    workspace.querySelector('#planner-open-recipe')?.addEventListener('click', () => openItemDialog(state.targetId));
    workspace.querySelector('#planner-copy-md')?.addEventListener('click', async () => {
      const enriched = {
        ...result,
        materials: result.materials.map((m) => ({ ...m, researchStatus: getMaterialResearchStatus(m) })),
      };
      const md = buildMarkdownChecklist(enriched, meta);
      try {
        await navigator.clipboard.writeText(md);
        showToast('已複製 Markdown 採購清單至剪貼簿！');
      } catch {
        showToast('剪貼簿權限受限，無法自動複製');
      }
    });

    workspace.querySelectorAll('#planner-result-tabs .sub-tab').forEach((btn) => {
      btn.addEventListener('click', () => {
        state.resultTab = btn.dataset.rtab;
        renderWorkspace();
      });
    });

    workspace.querySelectorAll('[data-inspect-sf]').forEach((btn) => {
      btn.addEventListener('click', () => openItemDialog(btn.dataset.inspectSf));
    });

    workspace.querySelectorAll('[data-row-inv]').forEach((input) => {
      input.addEventListener('change', () => {
        const tok = input.dataset.rowInv;
        const val = Math.max(0, Math.floor(Number(input.value) || 0));
        if (val > 0) state.inventory[tok] = val;
        else delete state.inventory[tok];
        saveJson(STORAGE_KEY_INV, state.inventory);
        renderInventoryList();
        renderWorkspace();
      });
    });

    workspace.querySelectorAll('[data-row-fill]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const tok = btn.dataset.rowFill;
        const req = Number(btn.dataset.rowReq) || 0;
        const cur = Number(state.inventory[tok] || 0);
        if (cur >= req) delete state.inventory[tok];
        else state.inventory[tok] = req;
        saveJson(STORAGE_KEY_INV, state.inventory);
        renderInventoryList();
        renderWorkspace();
      });
    });
  }

  function renderAll() {
    const snapLocked = isSnapshotOnlyActive();
    qtyInput.value = String(state.amount);
    qtyInput.disabled = snapLocked;
    container.querySelectorAll('[data-qty-delta], [data-qty-mul], [data-qty-set]').forEach((b) => {
      b.disabled = snapLocked;
    });
    modeSwitch.querySelectorAll('.mode-option').forEach((b) => {
      b.classList.toggle('is-active', b.dataset.mode === state.mode);
      b.disabled = snapLocked;
    });
    equivToggle.checked = state.useEquivalence;
    renderQuickPicks();
    renderPickerList();
    renderInventoryList();
    renderSavedPlans();
    renderWorkspace();
  }

  function handleGameImport(decoded) {
    state.importError = null;
    const diff = computeImportPlanDiff(state.savedPlans, decoded, MAX_SAVED_PLANS);

    // 若原本無任何已儲存規劃 → 不跳確認窗直接匯入並顯示第 1 項
    if (state.savedPlans.length === 0) {
      state.savedPlans = diff.replacedPlans;
      saveJson(STORAGE_KEY_PLANS, state.savedPlans);
      loadSavedPlan(state.savedPlans[0]);
      showToast(`已匯入來自 ${decoded.playerName} 的 ${diff.importedCount} 項遊戲規劃`);
      return;
    }

    // 若已有儲存規劃 → 彈出原生 <dialog> 讓玩家選「合併加入」或「覆蓋取代」（含超限 16 筆淘汰明細預警）
    const previewRowsHtml = diff.incomingEntries
      .map((entry) => {
        const inCatalog = Boolean(engine.getItem(entry.targetId));
        const name = resolvePlanDisplayName(entry);
        return `
          <div class="import-preview-row">
            <div style="font-weight:600; min-width:0; overflow:hidden; text-overflow:ellipsis; white-space:nowrap;">
              ${escapeHtml(name)}
              <span class="mono" style="color:var(--accent-primary);">×${formatNumber(entry.targetAmount)}</span>
            </div>
            <div style="display:flex; align-items:center; gap:5px; flex-wrap:wrap;">
              <span class="badge">${entry.mode === 'BASE' ? '基礎材料' : '直接材料'}</span>
              ${renderResearchBadge(entry.researchStatus, { compact: true })}
              ${!inCatalog ? `<span class="badge badge-snapshot">擴充快照</span>` : ''}
            </div>
          </div>
        `;
      })
      .join('');

    const overflowWarningHtml =
      diff.overflowCount > 0
        ? `
          <div class="import-warning-box" role="alert">
            <strong>合併後將超過 ${MAX_SAVED_PLANS} 筆上限（共 ${diff.mergedPlans.length + diff.overflowCount} 筆）</strong>：
            若選擇「合併加入」，本次匯入的 ${diff.importedCount} 項會完整保留於最上方，並自動移除最舊的 <strong>${diff.overflowCount}</strong> 筆舊紀錄：
            <ul>
              ${diff.evictedPlans
                .map(
                  (ev) =>
                    `<li>${escapeHtml(resolvePlanDisplayName(ev))} <span class="mono">×${formatNumber(ev.targetAmount)}</span>（${ev.mode === 'BASE' ? '基礎材料' : '直接材料'}）</li>`
                )
                .join('')}
            </ul>
          </div>
        `
        : '';

    const syncTime = formatSyncTime(decoded.exportedAtMs);

    openCustomDialog?.({
      iconHtml: `<div class="inner-slot" aria-hidden="true"><svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M6 2 3 6v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V6l-3-4Z"/><path d="M3 6h18"/><path d="M16 10a4 4 0 0 1-8 0"/></svg></div>`,
      title: `匯入遊戲配方規劃（共 ${diff.importedCount} 項）`,
      subHtml: `來自遊戲玩家 <strong>${escapeHtml(decoded.playerName)}</strong>${syncTime ? ` · 同步於 ${escapeHtml(syncTime)}` : ''} · 網頁目前已有 ${state.savedPlans.length} 筆紀錄`,
      bodyHtml: `
        <p style="margin:0 0 10px; font-size:0.86rem; color:var(--ink-secondary);">
          您目前在瀏覽器左側已有 <strong>${state.savedPlans.length}</strong> 筆已儲存規劃。請選擇如何處理這批來自遊戲的規劃項目：
        </p>
        <div class="import-preview-list" aria-label="本次匯入品項預覽">
          ${previewRowsHtml}
        </div>
        ${overflowWarningHtml}
        <div class="import-dialog-actions">
          <button type="button" class="btn btn-link" id="import-cancel-btn">取消</button>
          <button type="button" class="btn" id="import-replace-btn">覆蓋取代（僅保留本次 ${diff.importedCount} 項）</button>
          <button type="button" class="btn btn-primary" id="import-merge-btn">合併加入（新增 ${diff.addedCount}・更新 ${diff.updatedCount}）</button>
        </div>
      `,
      wire(bodyEl, close) {
        bodyEl.querySelector('#import-cancel-btn')?.addEventListener('click', () => {
          close();
          showToast('已取消匯入，保留原有規劃清單');
        });
        bodyEl.querySelector('#import-replace-btn')?.addEventListener('click', () => {
          state.savedPlans = diff.replacedPlans;
          saveJson(STORAGE_KEY_PLANS, state.savedPlans);
          close();
          loadSavedPlan(state.savedPlans[0]);
          showToast(`已以 ${decoded.playerName} 的 ${diff.importedCount} 項規劃覆蓋取代原有清單`);
        });
        bodyEl.querySelector('#import-merge-btn')?.addEventListener('click', () => {
          state.savedPlans = diff.mergedPlans;
          saveJson(STORAGE_KEY_PLANS, state.savedPlans);
          close();
          loadSavedPlan(diff.incomingEntries[0] || state.savedPlans[0]);
          if (diff.overflowCount > 0) {
            showToast(
              `已合併匯入 ${diff.importedCount} 項規劃（超過 ${MAX_SAVED_PLANS} 筆上限，已移除最舊的 ${diff.overflowCount} 筆舊紀錄）`
            );
          } else {
            showToast(
              `已合併匯入來自 ${decoded.playerName} 的 ${diff.importedCount} 項規劃（新增 ${diff.addedCount}、更新 ${diff.updatedCount}）`
            );
          }
        });
      },
    });
  }

  // Bind control events
  pickerSearch.addEventListener('input', () => {
    state.pickerQuery = pickerSearch.value;
    renderPickerList();
  });
  attachImeSafeEnter(pickerSearch, () => {
    const first = pickerList.querySelector('[data-pick-id]');
    if (first) {
      clearGameBinding();
      state.targetId = first.dataset.pickId;
      renderAll();
    }
  });

  pickerList.addEventListener('click', (e) => {
    const btn = e.target.closest('[data-pick-id]');
    if (!btn) return;
    clearGameBinding();
    state.targetId = btn.dataset.pickId;
    renderAll();
  });

  quickPicksEl.addEventListener('click', (e) => {
    const btn = e.target.closest('[data-pick-id]');
    if (!btn) return;
    clearGameBinding();
    state.targetId = btn.dataset.pickId;
    renderAll();
  });

  qtyInput.addEventListener('input', () => {
    if (isSnapshotOnlyActive()) return;
    const n = Math.max(MIN_TARGET_AMOUNT, Math.min(MAX_TARGET_AMOUNT, Math.floor(Number(qtyInput.value) || 1)));
    state.amount = n;
    renderWorkspace();
  });

  container.querySelectorAll('[data-qty-delta]').forEach((b) =>
    b.addEventListener('click', () => {
      if (isSnapshotOnlyActive()) return;
      state.amount = Math.min(MAX_TARGET_AMOUNT, state.amount + Number(b.dataset.qtyDelta));
      qtyInput.value = String(state.amount);
      renderWorkspace();
    })
  );
  container.querySelectorAll('[data-qty-mul]').forEach((b) =>
    b.addEventListener('click', () => {
      if (isSnapshotOnlyActive()) return;
      state.amount = Math.min(MAX_TARGET_AMOUNT, state.amount * Number(b.dataset.qtyMul));
      qtyInput.value = String(state.amount);
      renderWorkspace();
    })
  );
  container.querySelectorAll('[data-qty-set]').forEach((b) =>
    b.addEventListener('click', () => {
      if (isSnapshotOnlyActive()) return;
      state.amount = Number(b.dataset.qtySet);
      qtyInput.value = String(state.amount);
      renderWorkspace();
    })
  );

  modeSwitch.addEventListener('click', (e) => {
    if (isSnapshotOnlyActive()) return;
    const btn = e.target.closest('.mode-option');
    if (!btn) return;
    state.mode = btn.dataset.mode;
    renderAll();
  });

  equivToggle.addEventListener('change', () => {
    state.useEquivalence = equivToggle.checked;
    renderWorkspace();
  });

  // Inventory simulator search & add
  invSearch.addEventListener('input', () => {
    const q = invSearch.value.trim().toLowerCase();
    if (!q) {
      invSuggestions.hidden = true;
      return;
    }
    const hits = invPool.filter((x) => `${x.name} ${x.sub}`.toLowerCase().includes(q)).slice(0, 12);
    if (!hits.length) {
      invSuggestions.innerHTML = `<div style="padding:8px; font-size:0.8rem; color:var(--ink-muted);">找不到對應材料</div>`;
    } else {
      invSuggestions.innerHTML = hits
        .map(
          (h) => `<button type="button" class="picker-row" data-add-inv="${escapeHtml(h.token)}">
            <span>${escapeHtml(h.name)}</span>
            <span class="mono" style="font-size:0.7rem; color:var(--ink-secondary);">＋加入</span>
          </button>`
        )
        .join('');
    }
    invSuggestions.hidden = false;
  });
  attachImeSafeEnter(invSearch, () => {
    const first = invSuggestions.querySelector('[data-add-inv]');
    if (first) first.click();
  });

  invSuggestions.addEventListener('click', (e) => {
    const btn = e.target.closest('[data-add-inv]');
    if (!btn) return;
    const tok = btn.dataset.addInv;
    state.inventory[tok] = (Number(state.inventory[tok]) || 0) + 1;
    saveJson(STORAGE_KEY_INV, state.inventory);
    invSearch.value = '';
    invSuggestions.hidden = true;
    renderInventoryList();
    renderWorkspace();
  });

  invList.addEventListener('change', (e) => {
    const input = e.target.closest('[data-inv-token]');
    if (!input) return;
    const tok = input.dataset.invToken;
    const v = Math.max(0, Math.floor(Number(input.value) || 0));
    if (v > 0) state.inventory[tok] = v;
    else delete state.inventory[tok];
    saveJson(STORAGE_KEY_INV, state.inventory);
    renderInventoryList();
    renderWorkspace();
  });

  invList.addEventListener('click', (e) => {
    const btn = e.target.closest('[data-inv-del]');
    if (!btn) return;
    delete state.inventory[btn.dataset.invDel];
    saveJson(STORAGE_KEY_INV, state.inventory);
    renderInventoryList();
    renderWorkspace();
  });

  container.querySelector('#planner-clear-inv').addEventListener('click', () => {
    state.inventory = {};
    saveJson(STORAGE_KEY_INV, state.inventory);
    renderInventoryList();
    renderWorkspace();
    showToast('已清空模擬背包庫存');
  });

  container.querySelector('#planner-save-plan').addEventListener('click', () => {
    const plan = {
      planId: `plan_${Date.now()}`,
      targetId: state.targetId,
      targetName: state.activeGameMeta?.targetName || null,
      targetMaterial: state.activeGameMeta?.targetMaterial || null,
      targetAmount: state.amount,
      mode: state.mode,
      savedAtMs: Date.now(),
      ...(state.activeGameMeta
        ? {
            source: 'game',
            playerName: state.activeGameMeta.playerName,
            researchStatus: state.activeGameMeta.researchStatus,
            materialResearch: state.activeGameMeta.materialResearch,
            snapshot: state.activeGameMeta.snapshot,
          }
        : {}),
    };
    state.savedPlans = [plan, ...state.savedPlans].slice(0, MAX_SAVED_PLANS);
    state.activePlanId = plan.planId;
    saveJson(STORAGE_KEY_PLANS, state.savedPlans);
    renderSavedPlans();
    showToast('已儲存至個人規劃清單');
  });

  savedList.addEventListener('click', (e) => {
    const loadBtn = e.target.closest('[data-load-plan]');
    if (loadBtn) {
      const p = state.savedPlans.find((x) => x.planId === loadBtn.dataset.loadPlan);
      if (p) {
        loadSavedPlan(p);
        showToast('已載入儲存的規劃');
      }
      return;
    }
    const delBtn = e.target.closest('[data-del-plan]');
    if (delBtn) {
      const delId = delBtn.dataset.delPlan;
      state.savedPlans = state.savedPlans.filter((x) => x.planId !== delId);
      if (state.activePlanId === delId) {
        clearGameBinding();
      }
      saveJson(STORAGE_KEY_PLANS, state.savedPlans);
      renderSavedPlans();
      renderWorkspace();
    }
  });

  renderAll();

  return {
    selectTarget(itemId, amount = 1) {
      if (!engine.getItem(itemId)) return;
      clearGameBinding();
      state.targetId = itemId;
      state.amount = Math.max(MIN_TARGET_AMOUNT, Math.min(MAX_TARGET_AMOUNT, Math.floor(amount || 1)));
      renderAll();
    },
    handleGameImport,
    showImportError(message) {
      state.importError = message;
      renderWorkspace();
    },
  };
}
