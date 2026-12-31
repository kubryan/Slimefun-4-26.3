import {
  cleanDisplayName,
  escapeHtml,
  isSfuFramedTexture,
  materialColor,
  renderItemSlotHtml,
  resolveBlockTextureInfo,
} from '../lib/format.js';

export function createStructuresView(container, ctx) {
  const { catalog, engine, openItemDialog, openInPlanner, showToast } = ctx;

  const state = {
    query: '',
    category: 'ALL',
    selectedId: catalog.structures.find((s) => s.category === 'SFU_MULTIBLOCK')?.id || catalog.structures[0]?.id,
    viewMode: 'layer', // 'layer' | 'iso'
    activeLayer: 0,
    highlightSymbol: null,
  };

  const counts = {
    ALL: catalog.structures.length,
    SFU_MULTIBLOCK: catalog.structures.filter((s) => s.category === 'SFU_MULTIBLOCK').length,
    SLIMEFUN_CORE: catalog.structures.filter((s) => s.category === 'SLIMEFUN_CORE').length,
    WILD_STRUCTURE: catalog.structures.filter((s) => s.category === 'WILD_STRUCTURE').length,
  };

  container.innerHTML = `
    <div class="toolbar">
      <div class="search-box">
        <svg class="search-icon" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><circle cx="11" cy="11" r="8"/><path d="m21 21-4.3-4.3"/></svg>
        <label for="struct-search" class="visually-hidden">搜尋多方塊或野外結構</label>
        <input type="search" id="struct-search" class="input" placeholder="搜尋結構名稱或方塊材料...">
      </div>
    </div>

    <div class="chip-bar" id="struct-cat-chips">
      <button type="button" class="chip is-active" data-cat="ALL">全部結構 <span class="chip-count">${counts.ALL}</span></button>
      <button type="button" class="chip" data-cat="SFU_MULTIBLOCK">SFU 大型多方塊 <span class="chip-count">${counts.SFU_MULTIBLOCK}</span></button>
      <button type="button" class="chip" data-cat="SLIMEFUN_CORE">Slimefun4 基礎多方塊 <span class="chip-count">${counts.SLIMEFUN_CORE}</span></button>
      <button type="button" class="chip" data-cat="WILD_STRUCTURE">野外遺跡 <span class="chip-count">${counts.WILD_STRUCTURE}</span></button>
    </div>

    <div class="structures-layout">
      <aside class="panel-card" style="padding:12px;">
        <div class="panel-title" style="margin-bottom:8px;">
          <span>結構清單</span>
          <span class="mono" id="struct-count-label" style="font-size:0.78rem; color:var(--ink-secondary);"></span>
        </div>
        <div class="structure-list" id="struct-list"></div>
      </aside>

      <div class="blueprint-stage" id="struct-detail"></div>
    </div>
  `;

  const searchInput = container.querySelector('#struct-search');
  const chipBar = container.querySelector('#struct-cat-chips');
  const listEl = container.querySelector('#struct-list');
  const countEl = container.querySelector('#struct-count-label');
  const detailEl = container.querySelector('#struct-detail');

  function getFiltered() {
    const q = state.query.trim().toLowerCase();
    return catalog.structures.filter((s) => {
      if (state.category !== 'ALL' && s.category !== state.category) return false;
      if (q) {
        const mats = (s.blueprint?.materialsSummary || []).map((m) => `${m.label} ${m.material}`).join(' ');
        const hay = `${s.name} ${s.id} ${s.description} ${s.categoryLabel} ${mats}`.toLowerCase();
        if (!hay.includes(q)) return false;
      }
      return true;
    });
  }

  function renderList() {
    const filtered = getFiltered();
    countEl.textContent = `${filtered.length} 座`;

    if (!filtered.some((s) => s.id === state.selectedId) && filtered.length) {
      state.selectedId = filtered[0].id;
      state.activeLayer = 0;
      state.highlightSymbol = null;
    }

    if (filtered.length === 0) {
      listEl.innerHTML = `<div class="empty-state" style="padding:20px;">找不到符合條件的結構</div>`;
      detailEl.innerHTML = '';
      return;
    }

    listEl.innerHTML = filtered
      .map((s) => {
        const dim = s.blueprint
          ? `${s.blueprint.dimensions.width}×${s.blueprint.dimensions.depth}×${s.blueprint.dimensions.height}`
          : s.wildInfo?.sizeHint || '野外結構';
        return `
          <button type="button" class="structure-list-item ${s.id === state.selectedId ? 'is-active' : ''}" data-sid="${escapeHtml(s.id)}">
            ${renderItemSlotHtml({
              texture: s.texture,
              material: s.iconMaterial,
              name: s.name,
              slotClass: 'item-slot',
            })}
            <div style="min-width:0; flex:1;">
              <div style="font-weight:600; font-size:0.89rem; line-height:1.25;">${escapeHtml(s.name)}</div>
              <div style="display:flex; gap:5px; margin-top:4px; flex-wrap:wrap;">
                <span class="badge ${s.category === 'SFU_MULTIBLOCK' ? 'badge-cat' : s.category === 'WILD_STRUCTURE' ? 'badge-ochre' : ''}">${escapeHtml(dim)}</span>
                ${s.blueprint ? `<span class="badge">${s.blueprint.totalBlocks} 格</span>` : `<span class="badge">Datapack</span>`}
              </div>
            </div>
          </button>`;
      })
      .join('');
  }

  function renderDetail() {
    const s = catalog.structures.find((x) => x.id === state.selectedId);
    if (!s) {
      detailEl.innerHTML = `<div class="empty-state">請從左側選擇一座結構</div>`;
      return;
    }

    if (s.wildInfo) {
      const w = s.wildInfo;
      detailEl.innerHTML = `
        <div class="panel-card">
          <div style="display:flex; align-items:flex-start; justify-content:space-between; gap:12px; flex-wrap:wrap; margin-bottom:12px;">
            <div>
              <span class="badge badge-ochre" style="margin-bottom:6px;">${escapeHtml(s.categoryLabel)}</span>
              <h2 style="margin:0 0 6px; font-size:1.3rem; font-family:var(--font-serif);">${escapeHtml(s.name)}</h2>
              <p style="margin:0; color:var(--ink-secondary); font-size:0.9rem;">${escapeHtml(s.description)}</p>
            </div>
            <button type="button" class="btn btn-primary" id="copy-locate-cmd">複製 /locate 指令</button>
          </div>

          <div class="planner-summary-strip">
            <div class="summary-box">
              <div class="summary-box-val" style="font-size:0.95rem;">${escapeHtml(w.biomeZh)}</div>
              <div class="summary-box-lbl">生成生態域</div>
            </div>
            <div class="summary-box">
              <div class="summary-box-val num">${escapeHtml(w.sizeHint || 'Jigsaw')}</div>
              <div class="summary-box-lbl">建議結構體積</div>
            </div>
            <div class="summary-box">
              <div class="summary-box-val num">${w.placement ? `${w.placement.spacing} / ${w.placement.separation}` : '-'}</div>
              <div class="summary-box-lbl">區塊間距 Spacing / Separation</div>
            </div>
            <div class="summary-box">
              <div class="summary-box-val num">權重 ${w.weight}</div>
              <div class="summary-box-lbl">Structure Set 權重（Salt ${w.placement?.salt || '-'}）</div>
            </div>
          </div>

          <div style="display:flex; flex-direction:column; gap:10px; font-size:0.88rem;">
            <div><strong>搜尋指令：</strong> <span class="code-inline">${escapeHtml(w.locateCommand)}</span></div>
            <div><strong>地形貼合：</strong> <span class="code-inline">${escapeHtml(w.terrainAdaptation)}</span> · 生成階段 <span class="code-inline">${escapeHtml(w.step)}</span></div>
            <div><strong>守衛喚醒標記：</strong> <span class="code-inline">${escapeHtml(w.markerTag)}</span></div>
          </div>
        </div>

        <div class="panel-card">
          <h3 class="panel-title">寶箱戰利品表預覽</h3>
          <div class="data-table-wrap">
            <table class="data-table">
              <thead><tr><th>物品名稱</th><th>原版 ID</th><th>掉落數量</th></tr></thead>
              <tbody>
                ${w.lootItems
                  .map(
                    (li) => `<tr>
                      <td><strong>${escapeHtml(li.name)}</strong></td>
                      <td class="mono">${escapeHtml(li.id)}</td>
                      <td class="mono">${li.min} ～ ${li.max}</td>
                    </tr>`
                  )
                  .join('')}
              </tbody>
            </table>
          </div>
          <details class="dev-meta-disclosure" style="margin-top:12px;">
            <summary>開發者資訊</summary>
            <div class="dev-meta-grid">
              <span>結構 ID</span><span class="mono">${escapeHtml(w.structureId)}</span>
              <span>戰利品箱表</span><span class="mono">${escapeHtml(w.lootTableId || '')}</span>
              <span>來源檔案</span><span class="mono">${escapeHtml(s.sourceFile)}</span>
            </div>
          </details>
        </div>
      `;

      detailEl.querySelector('#copy-locate-cmd')?.addEventListener('click', async () => {
        try {
          await navigator.clipboard.writeText(w.locateCommand);
          showToast(`已複製：${w.locateCommand}`);
        } catch {
          showToast('請手動複製指令');
        }
      });
      return;
    }

    // Multiblock blueprint rendering
    const bp = s.blueprint;
    const totalLayers = bp.layers.length;
    if (state.activeLayer >= totalLayers) state.activeLayer = 0;

    const currentLayerRows = bp.layers[state.activeLayer] || [];
    const maxCols = Math.max(1, ...currentLayerRows.map((r) => r.length));

    const highlightedInfo =
      state.highlightSymbol && bp.legend[state.highlightSymbol]
        ? bp.legend[state.highlightSymbol]
        : null;

    const renderBlockBgImg = (info, sfItem, cls = 'bp-cell-tex') => {
      const texInfo = resolveBlockTextureInfo({
        texture: sfItem?.texture || null,
        material: info.material || sfItem?.material || 'STONE',
      });
      const onErr = texInfo.backup
        ? `if(!this.dataset.fb){this.dataset.fb='1';this.src='${escapeHtml(texInfo.backup)}';}else{this.onerror=null;this.src='${texInfo.fallbackSvg}';}`
        : `this.onerror=null;this.src='${texInfo.fallbackSvg}'`;
      return `<img src="${escapeHtml(texInfo.primary)}" alt="" class="${cls} pixel-art" loading="lazy" onerror="${onErr}">`;
    };

    const compactBlockLabel = (raw) => {
      const clean = cleanDisplayName(raw || '');
      return clean.replace(/（[^）]*）/g, '').replace(/\([^)]*\)/g, '').trim() || clean;
    };

    const maxIsoCols = Math.max(1, ...bp.layers.flatMap((rows) => rows.map((r) => r.length)));
    const maxIsoRows = Math.max(1, ...bp.layers.map((rows) => rows.length));
    const isoTilePx = maxIsoCols >= 5 || maxIsoRows >= 5 ? 36 : 46;

    const canvasInner =
      state.viewMode === 'layer'
        ? `
          <div class="bp-layer-controls">
            <button type="button" class="btn btn-sm" id="bp-prev-layer" ${state.activeLayer <= 0 ? 'disabled' : ''}>◀ 下一層 (Y-1)</button>
            <span class="badge badge-cat mono" style="font-size:0.84rem; padding:5px 12px;">第 ${state.activeLayer + 1} / ${totalLayers} 層（Y+${state.activeLayer}）</span>
            <button type="button" class="btn btn-sm" id="bp-next-layer" ${state.activeLayer >= totalLayers - 1 ? 'disabled' : ''}>上一層 (Y+1) ▶</button>
          </div>
          <div class="layer-grid" style="--bp-cols:${maxCols};" role="grid" aria-label="第 ${state.activeLayer + 1} 層藍圖">
            ${currentLayerRows
              .map((row) =>
                row
                  .padEnd(maxCols, ' ')
                  .split('')
                  .map((ch) => {
                    if (ch === ' ' || ch === '_') {
                      return `<div class="bp-cell is-empty" title="空氣／留空" aria-label="空氣"><span class="bp-empty-dot" aria-hidden="true"></span></div>`;
                    }
                    const info = bp.legend[ch] || { label: ch, material: 'STONE' };
                    const sfItem = info.sfId ? engine.getItem(info.sfId) : null;
                    const bg = materialColor(info.material);
                    const isTrig = ch === bp.triggerKey;
                    const dimmed = state.highlightSymbol && state.highlightSymbol !== ch;
                    const isSelected = state.highlightSymbol === ch;
                    const framed = Boolean(sfItem?.texture && isSfuFramedTexture(sfItem.texture));
                    const shortLabel = compactBlockLabel(info.label);
                    return `<button type="button" class="bp-cell is-block ${isTrig ? 'is-trigger' : ''} ${isSelected ? 'is-selected' : ''}"
                      data-sym="${escapeHtml(ch)}"
                      style="${dimmed ? 'opacity:0.3;' : ''}"
                      title="[${escapeHtml(ch)}] ${escapeHtml(info.label)}${isTrig ? '（右鍵觸發核心）' : ''}">
                      <span class="bp-cell-stage ${framed ? 'is-sfu-framed' : ''}" style="--block-bg:${bg};">
                        ${renderBlockBgImg(info, sfItem)}
                      </span>
                      <span class="bp-cell-caption">
                        <span class="bp-cell-key">${escapeHtml(ch)}</span>
                        <span class="bp-cell-name">${escapeHtml(shortLabel)}</span>
                      </span>
                    </button>`;
                  })
                  .join('')
              )
              .join('')}
          </div>
          <div class="bp-hint-line">
            ${
              highlightedInfo
                ? `已選取 <strong>[${escapeHtml(state.highlightSymbol)}] ${escapeHtml(highlightedInfo.label)}</strong>（基底：<span class="mono">${escapeHtml(highlightedInfo.material)}</span>${highlightedInfo.facing ? ` · 朝向 ${escapeHtml(highlightedInfo.facing)}` : ''}）`
                : '點擊任一方塊高亮同類方塊；黃銅雙框標記為右鍵觸發核心。'
            }
          </div>
        `
        : `
          <div class="bp-hint-line">
            等角立體示意（共 ${totalLayers} 層，由底至頂立體堆疊；點任一層可切回該層平面圖）
          </div>
          <div class="iso-scene" style="--iso-tile:${isoTilePx}px; --iso-cols:${maxIsoCols}; --iso-rows:${maxIsoRows};">
            <div class="iso-ground-plate" aria-hidden="true"></div>
            <div class="iso-stack">
              ${bp.layers
                .map((rows, lIdx) => {
                  const cols = Math.max(1, ...rows.map((r) => r.length));
                  const isFocused = lIdx === state.activeLayer;
                  return `<div class="iso-layer-wrap" style="--layer-idx:${lIdx};">
                    <button type="button" class="iso-layer-tag ${isFocused ? 'is-active' : ''}" data-iso-jump="${lIdx}" title="切回第 ${lIdx + 1} 層平面圖">Y+${lIdx}</button>
                    <div class="iso-layer ${isFocused ? 'is-focused' : ''}" style="grid-template-columns:repeat(${cols}, var(--iso-tile));" data-iso-jump="${lIdx}" title="第 ${lIdx + 1} 層 (Y+${lIdx})">
                      ${rows
                        .map((row) =>
                          row
                            .padEnd(cols, ' ')
                            .split('')
                            .map((ch) => {
                              if (ch === ' ' || ch === '_') return `<div class="iso-cell is-empty"></div>`;
                              const info = bp.legend[ch] || { label: ch, material: 'STONE' };
                              const sfItem = info.sfId ? engine.getItem(info.sfId) : null;
                              const bg = materialColor(info.material);
                              const isTrig = ch === bp.triggerKey;
                              return `<div class="iso-cell is-solid ${isTrig ? 'is-trigger' : ''}" style="--block-color:${bg};" title="Y+${lIdx} · [${escapeHtml(ch)}] ${escapeHtml(info.label)}">
                                <span class="iso-face-top">${renderBlockBgImg(info, sfItem, 'iso-cell-tex')}</span>
                                <span class="iso-face-left" aria-hidden="true"></span>
                                <span class="iso-face-right" aria-hidden="true"></span>
                              </div>`;
                            })
                            .join('')
                        )
                        .join('')}
                    </div>
                  </div>`;
                })
                .join('')}
            </div>
          </div>
        `;

    detailEl.innerHTML = `
      <div class="panel-card">
        <div style="display:flex; justify-content:space-between; align-items:flex-start; gap:12px; flex-wrap:wrap; margin-bottom:14px;">
          <div>
            <div style="display:flex; gap:6px; flex-wrap:wrap; margin-bottom:6px;">
              <span class="badge badge-cat">${escapeHtml(s.categoryLabel)}</span>
              <span class="badge mono">${bp.dimensions.width} × ${bp.dimensions.depth} × ${bp.dimensions.height}</span>
              <span class="badge">總計 ${bp.totalBlocks} 格方塊</span>
            </div>
            <h2 style="margin:0 0 6px; font-size:1.3rem; font-family:var(--font-serif);">${escapeHtml(s.name)}</h2>
            <p style="margin:0; color:var(--ink-secondary); font-size:0.89rem;">${escapeHtml(s.description)}</p>
          </div>
          <div class="sub-tabs" style="margin:0;">
            <button type="button" class="sub-tab ${state.viewMode === 'layer' ? 'is-active' : ''}" data-bp-mode="layer">逐層平面圖</button>
            <button type="button" class="sub-tab ${state.viewMode === 'iso' ? 'is-active' : ''}" data-bp-mode="iso">等角立體示意</button>
          </div>
        </div>

        <div class="blueprint-canvas-wrap">
          ${canvasInner}
        </div>
      </div>

      <div class="panel-card">
        <div class="panel-title">
          <span>結構材料總表與圖例</span>
          ${
            state.highlightSymbol
              ? `<button type="button" class="btn btn-sm btn-link" id="bp-clear-hl">清除高亮</button>`
              : `<span style="font-size:0.78rem; color:var(--ink-secondary);">點擊核心或倉室可直接看配方或規劃</span>`
          }
        </div>
        <div class="legend-grid">
          ${bp.materialsSummary
            .map((m) => {
              const bg = materialColor(m.material);
              const sfItem = m.sfId ? engine.getItem(m.sfId) : null;
              const canPlan = sfItem && engine.parseRecipe(sfItem).valid;
              const framed = Boolean(sfItem?.texture && isSfuFramedTexture(sfItem.texture));
              return `
                <div class="legend-item ${state.highlightSymbol === m.symbol ? 'is-highlighted' : ''}" data-legend-sym="${escapeHtml(m.symbol)}">
                  <span class="legend-swatch ${framed ? 'is-sfu-framed' : ''}" style="background:${bg}; ${m.isTrigger ? 'outline:2px solid var(--brass-base); outline-offset:1px;' : ''}">
                    ${renderBlockBgImg(m, sfItem)}
                  </span>
                  <div style="min-width:0; flex:1;">
                    <div style="font-weight:600; line-height:1.28; display:flex; align-items:center; gap:5px; flex-wrap:wrap;">
                      <span class="legend-key-pill">${escapeHtml(m.symbol)}</span>
                      <span>${escapeHtml(m.label)}</span>
                    </div>
                    <div style="display:flex; gap:6px; align-items:center; margin-top:4px; flex-wrap:wrap;">
                      <span class="mono" style="font-size:0.78rem; color:var(--accent-primary); font-weight:700;">×${m.count}</span>
                      ${m.isTrigger ? `<span class="badge badge-gold">觸發核心</span>` : ''}
                      ${
                        sfItem
                          ? `<button type="button" class="btn btn-sm btn-link" style="height:24px; padding:0 5px; font-size:0.74rem;" data-open-sf="${escapeHtml(sfItem.id)}">看配方</button>`
                          : ''
                      }
                      ${
                        canPlan
                          ? `<button type="button" class="btn btn-sm btn-primary" style="height:24px; padding:0 8px; font-size:0.74rem;" data-plan-sf="${escapeHtml(sfItem.id)}" data-plan-qty="${m.count}">規劃 ×${m.count}</button>`
                          : ''
                      }
                    </div>
                  </div>
                </div>`;
            })
            .join('')}
        </div>
        <details class="dev-meta-disclosure" style="margin-top:12px;">
          <summary>開發者資訊</summary>
          <div class="dev-meta-grid">
            <span>結構 ID</span><span class="mono">${escapeHtml(s.id)}</span>
            <span>來源檔案</span><span class="mono">${escapeHtml(s.sourceFile)}</span>
          </div>
        </details>
      </div>
    `;

    // Wire blueprint controls
    detailEl.querySelectorAll('[data-bp-mode]').forEach((b) => {
      b.addEventListener('click', () => {
        state.viewMode = b.dataset.bpMode;
        renderDetail();
      });
    });
    detailEl.querySelector('#bp-prev-layer')?.addEventListener('click', () => {
      state.activeLayer = Math.max(0, state.activeLayer - 1);
      renderDetail();
    });
    detailEl.querySelector('#bp-next-layer')?.addEventListener('click', () => {
      state.activeLayer = Math.min(totalLayers - 1, state.activeLayer + 1);
      renderDetail();
    });
    detailEl.querySelector('#bp-clear-hl')?.addEventListener('click', () => {
      state.highlightSymbol = null;
      renderDetail();
    });
    detailEl.querySelectorAll('.bp-cell[data-sym]').forEach((cell) => {
      cell.addEventListener('click', () => {
        const sym = cell.dataset.sym;
        state.highlightSymbol = state.highlightSymbol === sym ? null : sym;
        renderDetail();
      });
    });
    detailEl.querySelectorAll('[data-iso-jump]').forEach((el) => {
      el.addEventListener('click', () => {
        state.activeLayer = Number(el.dataset.isoJump) || 0;
        state.viewMode = 'layer';
        renderDetail();
      });
    });
    detailEl.querySelectorAll('[data-open-sf]').forEach((b) => {
      b.addEventListener('click', (e) => {
        e.stopPropagation();
        openItemDialog(b.dataset.openSf);
      });
    });
    detailEl.querySelectorAll('[data-plan-sf]').forEach((b) => {
      b.addEventListener('click', (e) => {
        e.stopPropagation();
        openInPlanner(b.dataset.planSf, Number(b.dataset.planQty) || 1);
      });
    });
  }

  searchInput.addEventListener('input', () => {
    state.query = searchInput.value;
    renderList();
    renderDetail();
  });

  chipBar.addEventListener('click', (e) => {
    const btn = e.target.closest('.chip');
    if (!btn) return;
    state.category = btn.dataset.cat;
    chipBar.querySelectorAll('.chip').forEach((c) => c.classList.toggle('is-active', c === btn));
    renderList();
    renderDetail();
  });

  listEl.addEventListener('click', (e) => {
    const item = e.target.closest('.structure-list-item');
    if (!item) return;
    state.selectedId = item.dataset.sid;
    state.activeLayer = 0;
    state.highlightSymbol = null;
    renderList();
    renderDetail();
  });

  renderList();
  renderDetail();

  return {
    selectStructure(id) {
      if (!catalog.structures.some((s) => s.id === id)) return;
      state.category = 'ALL';
      state.query = '';
      searchInput.value = '';
      chipBar.querySelectorAll('.chip').forEach((c) => c.classList.toggle('is-active', c.dataset.cat === 'ALL'));
      state.selectedId = id;
      state.activeLayer = 0;
      state.highlightSymbol = null;
      renderList();
      renderDetail();
    },
  };
}
