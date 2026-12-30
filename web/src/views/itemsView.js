import {
  RECIPE_TYPE_LABELS,
  attachImeSafeEnter,
  escapeHtml,
  renderItemSlotHtml,
  renderMcText,
} from '../lib/format.js';
import { makeKey } from '../lib/recipeCalculator.js';

export function createItemsView(container, ctx) {
  const { catalog, engine, openItemDialog, openInPlanner, switchView } = ctx;

  const state = {
    query: '',
    category: 'ALL',
    source: 'ALL',
    recipeType: 'ALL',
  };

  // Precompute category counts
  const catCounts = {};
  for (const it of catalog.items) {
    catCounts[it.category] = (catCounts[it.category] || 0) + 1;
  }

  const recipeTypes = [...new Set(catalog.items.map((i) => i.recipeType).filter(Boolean))].sort();

  container.innerHTML = `
    <details class="onboarding-card" id="home-onboarding" open>
      <summary class="onboarding-head" style="cursor:pointer; list-style:none;">
        <h2 class="onboarding-title">新手三步驟：怎麼查物品、算材料、看蓋法？</h2>
        <span class="badge badge-gold">展開／收合導覽</span>
      </summary>
      <div class="onboarding-steps">
        <div class="onboarding-step">
          <div class="step-num"><span class="step-badge">1</span><span>先找想做的東西</span></div>
          <p class="step-desc">用下方分類或搜尋框輸入關鍵字（例如「終端」「高爐」「釣竿」），點卡片即可看 3×3 合成表與反查用途。</p>
          <div class="step-action">
            <button type="button" class="btn btn-sm" id="guide-try-search">試搜「終端」</button>
          </div>
        </div>
        <div class="onboarding-step">
          <div class="step-num"><span class="step-badge">2</span><span>丟進配方規劃器算總料</span></div>
          <p class="step-desc">點卡片上的「加入規劃器」會自動把所有前置合金、電路板一路拆到底層原料，也能輸入背包已有零件自動扣除。</p>
          <div class="step-action">
            <button type="button" class="btn btn-sm btn-primary" id="guide-try-planner">試算無線合成終端</button>
          </div>
        </div>
        <div class="onboarding-step">
          <div class="step-num"><span class="step-badge">3</span><span>查多方塊蓋法與釣魚條件</span></div>
          <p class="step-desc">要蓋高爐、風車或區塊破壞器，進「結構藍圖」一層一層照著擺；釣魚玩家到「釣魚與材質」查水域條件與機率。</p>
          <div class="step-action" style="display:flex; gap:6px; flex-wrap:wrap;">
            <button type="button" class="btn btn-sm" id="guide-go-structures">看結構藍圖</button>
            <button type="button" class="btn btn-sm" id="guide-go-fishing">看釣魚圖鑑</button>
          </div>
        </div>
      </div>
    </details>

    <div class="toolbar">
      <div class="search-box">
        <svg class="search-icon" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><circle cx="11" cy="11" r="8"/><path d="m21 21-4.3-4.3"/></svg>
        <label for="items-search" class="visually-hidden">搜尋 Slimefun 物品、配方或說明</label>
        <input type="search" id="items-search" class="input input-has-clear" placeholder="搜尋物品名稱、ID 或原料..." autocomplete="off">
        <button type="button" id="items-search-clear" class="search-clear" aria-label="清除搜尋" hidden>✕</button>
      </div>

      <label for="items-source-filter" class="visually-hidden">來源篩選</label>
      <select id="items-source-filter" class="select">
        <option value="ALL">全部來源（${catalog.items.length}）</option>
        <option value="SFU">SFUtilityBridge 自訂（${catalog.stats.sfuItems}）</option>
        <option value="SLIMEFUN_CORE">Slimefun4 基礎材料（${catalog.stats.coreItems}）</option>
      </select>

      <label for="items-rtype-filter" class="visually-hidden">配方類型篩選</label>
      <select id="items-rtype-filter" class="select">
        <option value="ALL">全部合成方式</option>
        ${recipeTypes
          .map((rt) => `<option value="${escapeHtml(rt)}">${escapeHtml(RECIPE_TYPE_LABELS[rt] || rt)}</option>`)
          .join('')}
      </select>
    </div>

    <div class="chip-bar" id="items-cat-chips" role="group" aria-label="指南子分類篩選">
      <button type="button" class="chip is-active" data-cat="ALL">
        全部分類 <span class="chip-count">${catalog.items.length}</span>
      </button>
      ${catalog.categories
        .filter((c) => (catCounts[c.id] || 0) > 0)
        .map(
          (c) => `
          <button type="button" class="chip" data-cat="${escapeHtml(c.id)}">
            ${escapeHtml(c.name)} <span class="chip-count">${catCounts[c.id]}</span>
          </button>`
        )
        .join('')}
    </div>

    <div class="result-bar">
      <span id="items-result-summary"></span>
      <span>圖示整合：SFU 資源包 ＋ Slimefun 材質包 ＋ 原版 Minecraft 貼圖</span>
    </div>

    <div class="item-grid" id="items-grid"></div>
  `;

  const searchInput = container.querySelector('#items-search');
  const clearBtn = container.querySelector('#items-search-clear');
  const sourceSelect = container.querySelector('#items-source-filter');
  const rtypeSelect = container.querySelector('#items-rtype-filter');
  const chipBar = container.querySelector('#items-cat-chips');
  const summaryEl = container.querySelector('#items-result-summary');
  const gridEl = container.querySelector('#items-grid');

  container.querySelector('#guide-try-search')?.addEventListener('click', () => {
    state.query = '終端';
    searchInput.value = '終端';
    render();
    searchInput.focus();
  });
  container.querySelector('#guide-try-planner')?.addEventListener('click', () => {
    openInPlanner('SFU_WIRELESS_CRAFTING_TERMINAL', 1);
  });
  container.querySelector('#guide-go-structures')?.addEventListener('click', () => switchView('structures'));
  container.querySelector('#guide-go-fishing')?.addEventListener('click', () => switchView('fishing'));

  const categoryNameById = Object.fromEntries(catalog.categories.map((c) => [c.id, c.name]));

  // Precompute searchable string per item (including ingredient names!)
  const searchIndex = new Map();
  for (const item of catalog.items) {
    const ingNames = [];
    if (item.recipe) {
      for (const s of item.recipe) {
        if (!s) continue;
        ingNames.push(engine.describeToken(makeKey(s.kind, s.id)).name, s.id);
      }
    }
    searchIndex.set(
      item.id,
      [item.name, item.id, categoryNameById[item.category] || '', ...(item.lorePlain || []), ...ingNames]
        .join(' ')
        .toLowerCase()
    );
  }

  function render() {
    const q = state.query.trim().toLowerCase();
    const tokens = q ? q.split(/\s+/).filter(Boolean) : [];

    const filtered = catalog.items.filter((item) => {
      if (state.category !== 'ALL' && item.category !== state.category) return false;
      if (state.source !== 'ALL' && item.source !== state.source) return false;
      if (state.recipeType !== 'ALL' && item.recipeType !== state.recipeType) return false;
      if (tokens.length) {
        const hay = searchIndex.get(item.id) || '';
        for (const t of tokens) {
          if (!hay.includes(t)) return false;
        }
      }
      return true;
    });

    clearBtn.hidden = !state.query;
    summaryEl.textContent = `顯示 ${filtered.length} / ${catalog.items.length} 項物品`;

    if (filtered.length === 0) {
      gridEl.innerHTML = `
        <div class="empty-state" style="grid-column: 1 / -1;">
          找不到符合「${escapeHtml(state.query)}」的物品或配方，試試清除篩選條件或換個關鍵字。
        </div>`;
      return;
    }

    gridEl.innerHTML = filtered
      .map((item) => {
        const hasRecipe = Boolean(item.recipe && item.recipe.some(Boolean));
        const catLabel = categoryNameById[item.category] || item.category;
        const loreLines = (item.lorePlain || []).filter(Boolean);
        const lorePreview = loreLines.length ? loreLines.slice(0, 2).join(' · ') : '（尚未撰寫遊戲內說明）';
        const rtypeLabel = RECIPE_TYPE_LABELS[item.recipeType] || item.recipeType;
        const canPlan = engine.parseRecipe(item).valid;
        const texBadge =
          item.textureSource === 'sfu'
            ? `<span class="badge badge-gold">SFU 貼圖</span>`
            : item.textureSource === 'slimefun-pack'
              ? `<span class="badge badge-ok">Slimefun 材質</span>`
              : `<span class="badge" title="原版外觀基底：${escapeHtml(item.material)}">原版外觀</span>`;

        return `
          <article class="item-card" data-item-id="${escapeHtml(item.id)}">
            <div class="item-card-top" data-action="inspect" role="button" tabindex="0" aria-label="檢視 ${escapeHtml(item.name)} 配方詳情">
              ${renderItemSlotHtml({
                texture: item.texture,
                material: item.material,
                category: item.category,
                name: item.name,
                amount: item.outputAmount || 1,
              })}
              <div class="item-card-info">
                <h3 class="item-card-name">${escapeHtml(item.name)}</h3>
                <div class="item-card-id" title="${escapeHtml(item.id)}">${escapeHtml(item.id)}</div>
              </div>
            </div>
            <p class="item-card-lore">${escapeHtml(lorePreview)}</p>
            <div style="display:flex; gap:5px; flex-wrap:wrap;">
              <span class="badge ${item.source === 'SFU' ? 'badge-teal' : ''}">${escapeHtml(catLabel)}</span>
              <span class="badge">${escapeHtml(rtypeLabel)}</span>
              ${texBadge}
              ${hasRecipe && item.outputAmount > 1 ? `<span class="badge badge-copper">產出 ×${item.outputAmount}</span>` : ''}
            </div>
            <div class="item-card-footer">
              <button type="button" class="btn btn-sm btn-ghost" data-action="inspect">查看配方</button>
              ${
                canPlan
                  ? `<button type="button" class="btn btn-sm btn-primary" data-action="plan">加入規劃器</button>`
                  : `<span class="badge">基礎／藍圖</span>`
              }
            </div>
          </article>
        `;
      })
      .join('');
  }

  searchInput.addEventListener('input', () => {
    state.query = searchInput.value;
    render();
  });
  attachImeSafeEnter(searchInput, () => {
    const first = gridEl.querySelector('.item-card');
    if (first) openItemDialog(first.dataset.itemId);
  });

  clearBtn.addEventListener('click', () => {
    state.query = '';
    searchInput.value = '';
    searchInput.focus();
    render();
  });

  sourceSelect.addEventListener('change', () => {
    state.source = sourceSelect.value;
    render();
  });

  rtypeSelect.addEventListener('change', () => {
    state.recipeType = rtypeSelect.value;
    render();
  });

  chipBar.addEventListener('click', (e) => {
    const btn = e.target.closest('.chip');
    if (!btn) return;
    state.category = btn.dataset.cat;
    chipBar.querySelectorAll('.chip').forEach((c) => c.classList.toggle('is-active', c === btn));
    render();
  });

  gridEl.addEventListener('click', (e) => {
    const card = e.target.closest('.item-card');
    if (!card) return;
    const actionEl = e.target.closest('[data-action]');
    const action = actionEl?.dataset.action || 'inspect';
    if (action === 'plan') {
      openInPlanner(card.dataset.itemId);
    } else {
      openItemDialog(card.dataset.itemId);
    }
  });

  gridEl.addEventListener('keydown', (e) => {
    if (e.key === 'Enter' || e.key === ' ') {
      const top = e.target.closest('.item-card-top');
      if (top) {
        e.preventDefault();
        const card = top.closest('.item-card');
        if (card) openItemDialog(card.dataset.itemId);
      }
    }
  });

  render();

  return {
    focusSearch(q) {
      if (typeof q === 'string') {
        state.query = q;
        searchInput.value = q;
        render();
      }
      searchInput.focus();
    },
  };
}

/**
 * 渲染物品詳情對話框（3×3 合成表、Lore 色碼、等價材料群組、反查用途）
 */
export function renderItemDetailContent(item, ctx) {
  const { engine, catalog, openItemDialog, openInPlanner, openStructureBySfId } = ctx;
  const catName = catalog.categories.find((c) => c.id === item.category)?.name || item.category;
  const rtypeLabel = RECIPE_TYPE_LABELS[item.recipeType] || item.recipeType;
  const parsed = engine.parseRecipe(item);
  const usedIn = engine.getUsedIn('SF', item.id);
  const equivTokens = engine
    .getEquivalentTokens(makeKey('SF', item.id), true)
    .filter((t) => t !== makeKey('SF', item.id));
  const matchingStruct = catalog.structures.find(
    (s) => s.sfId && s.sfId.toUpperCase() === item.id.toUpperCase()
  );

  // Aggregate ingredients for summary pills
  const ingSummary = [];
  if (item.recipe) {
    const counts = new Map();
    for (const s of item.recipe) {
      if (!s) continue;
      const k = makeKey(s.kind, s.id);
      counts.set(k, (counts.get(k) || 0) + (s.amount || 1));
    }
    for (const [k, qty] of counts.entries()) {
      ingSummary.push({ ...engine.describeToken(k), qty });
    }
  }

  const recipeHtml =
    item.recipe && item.recipe.some(Boolean)
      ? `
        <div>
          <div style="display:flex; justify-content:space-between; align-items:center; margin-bottom:8px;">
            <strong>合成配方（${escapeHtml(rtypeLabel)}）</strong>
            <span class="badge badge-teal">單次產出 ×${item.outputAmount || 1}</span>
          </div>
          <div class="crafting-stage">
            <div class="crafting-grid" role="grid" aria-label="3×3 合成配方格">
              ${item.recipe
                .map((slot) => {
                  if (!slot) return `<div class="craft-cell" aria-hidden="true"></div>`;
                  const desc = engine.describeToken(makeKey(slot.kind, slot.id));
                  const clickable = slot.kind === 'SF' && Boolean(engine.getItem(slot.id));
                  const inner = renderItemSlotHtml({
                    texture: desc.texture,
                    material: desc.material,
                    name: desc.name,
                    amount: slot.amount || 1,
                    slotClass: 'inner-slot',
                    showLabelIfUntextured: true,
                  });
                  return `<button type="button" class="craft-cell ${clickable ? 'is-clickable' : ''}"
                    ${clickable ? `data-jump-sf="${escapeHtml(slot.id)}"` : 'disabled'}
                    title="${escapeHtml(desc.name)} (${escapeHtml(slot.kind)}:${escapeHtml(slot.id)})">
                    ${inner}
                  </button>`;
                })
                .join('')}
            </div>

            <div class="craft-arrow">
              <span style="font-size:1.4rem;">→</span>
              <span>${escapeHtml(rtypeLabel)}</span>
            </div>

            <div class="craft-result-cell" title="${escapeHtml(item.name)}">
              ${renderItemSlotHtml({
                texture: item.texture,
                material: item.material,
                name: item.name,
                amount: item.outputAmount || 1,
                slotClass: 'inner-slot',
                showLabelIfUntextured: true,
              })}
            </div>

            <div class="ingredient-list">
              ${ingSummary
                .map((ing) => {
                  const clickable = ing.kind === 'SF' && Boolean(engine.getItem(ing.id));
                  return `<button type="button" class="ingredient-pill" ${
                    clickable ? `data-jump-sf="${escapeHtml(ing.id)}"` : 'disabled'
                  }>
                    <span>${escapeHtml(ing.name)}</span>
                    <span class="mono" style="color:var(--accent-teal);font-weight:600;">×${ing.qty}</span>
                  </button>`;
                })
                .join('')}
            </div>
          </div>
        </div>
      `
      : `
        <div class="empty-state" style="padding:18px;">
          ${escapeHtml(parsed.reason || '此項目為多方塊藍圖或基礎材料，無 3×3 合成格。')}
        </div>
      `;

  const equivHtml = equivTokens.length
    ? `
      <div>
        <strong style="display:block; margin-bottom:6px;">等價材料互換（RecipeEquivalenceManager）</strong>
        <div style="display:flex; gap:6px; flex-wrap:wrap;">
          ${equivTokens
            .map((t) => {
              const d = engine.describeToken(t);
              return `<span class="badge badge-gold">⇄ ${escapeHtml(d.name)} (${escapeHtml(t)})</span>`;
            })
            .join('')}
        </div>
      </div>
    `
    : '';

  const usedInHtml = usedIn.length
    ? `
      <div>
        <strong style="display:block; margin-bottom:8px;">可用於合成（被 ${usedIn.length} 個配方使用）</strong>
        <div style="display:flex; gap:6px; flex-wrap:wrap;">
          ${usedIn
            .map(
              (u) => `
              <button type="button" class="btn btn-sm" data-jump-sf="${escapeHtml(u.id)}">
                ${escapeHtml(u.name)}
              </button>`
            )
            .join('')}
        </div>
      </div>
    `
    : '';

  const loreHtml = item.lore?.length
    ? `
      <div>
        <strong style="display:block; margin-bottom:6px;">遊戲內物品說明（Lore）</strong>
        <div class="lore-box">
          ${item.lore.map((line) => `<div>${renderMcText(line)}</div>`).join('')}
        </div>
      </div>
    `
    : '';

  const actionsHtml = `
    <div style="display:flex; gap:8px; flex-wrap:wrap; align-items:center; padding-top:4px;">
      ${
        parsed.valid
          ? `<button type="button" class="btn btn-primary" data-dialog-plan="${escapeHtml(item.id)}">在配方規劃器中拆解此物品</button>`
          : ''
      }
      ${
        matchingStruct
          ? `<button type="button" class="btn btn-copper" data-dialog-struct="${escapeHtml(matchingStruct.id)}">開啟多方塊逐層藍圖</button>`
          : ''
      }
      <span class="code-inline" style="margin-left:auto;">${escapeHtml(item.sourceFile || '')}</span>
    </div>
  `;

  return {
    iconHtml: renderItemSlotHtml({
      texture: item.texture,
      material: item.material,
      name: item.name,
      amount: 1,
      slotClass: 'inner-slot',
    }),
    title: item.name,
    subHtml: `
      <span class="mono">${escapeHtml(item.id)}</span>
      <span class="badge badge-teal">${escapeHtml(catName)}</span>
      <span class="badge">基底：${escapeHtml(item.material)}</span>
    `,
    bodyHtml: `${recipeHtml}${loreHtml}${equivHtml}${usedInHtml}${actionsHtml}`,
    wire(bodyEl, closeDialog) {
      bodyEl.querySelectorAll('[data-jump-sf]').forEach((btn) => {
        btn.addEventListener('click', () => openItemDialog(btn.dataset.jumpSf));
      });
      bodyEl.querySelector('[data-dialog-plan]')?.addEventListener('click', (e) => {
        const id = e.currentTarget.dataset.dialogPlan;
        closeDialog();
        openInPlanner(id);
      });
      bodyEl.querySelector('[data-dialog-struct]')?.addEventListener('click', (e) => {
        const sid = e.currentTarget.dataset.dialogStruct;
        closeDialog();
        openStructureBySfId(sid);
      });
    },
  };
}
