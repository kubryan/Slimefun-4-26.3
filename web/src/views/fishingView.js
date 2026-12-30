import { attachImeSafeEnter, escapeHtml, renderItemSlotHtml, resolveTextureSrc } from '../lib/format.js';

export function createFishingView(container, ctx) {
  const { catalog, openItemDialog, openInPlanner, openTextureDialog, showToast } = ctx;
  const { species, modules, rodTiers, config } = catalog.fishing;

  const state = {
    subTab: 'species', // 'species' | 'rods' | 'textures'
    fishQuery: '',
    biome: 'ALL',
    rarity: 'ALL',
    condition: 'ALL',
    texQuery: '',
    texGroup: 'ALL',
    // Simulator state
    simRodTier: 3,
    simBait: false,
    simBiome: 'OCEAN',
    simNight: false,
    simRain: false,
    simDeep: false,
    simModNight: false,
    simModRain: false,
    simModDeep: false,
    simModBiome: false,
  };

  const biomes = [...new Map(species.map((s) => [s.pool, s.poolLabel])).entries()];
  const conditions = [...new Map(species.map((s) => [s.condition, s.conditionLabel])).entries()];
  const texGroups = [...new Map(catalog.textures.map((t) => [t.group, t.groupLabel])).entries()];

  container.innerHTML = `
    <div class="sub-tabs" id="fishing-sub-tabs" role="tablist" aria-label="釣魚與材質子分頁">
      <button type="button" class="sub-tab is-active" data-sub="species">生態魚種圖鑑（${species.length}）</button>
      <button type="button" class="sub-tab" data-sub="rods">五階釣竿與模組（${rodTiers.length} + ${modules.length}）</button>
      <button type="button" class="sub-tab" data-sub="textures">資源包材質庫（${catalog.textures.length}）</button>
    </div>
    <div id="fishing-stage"></div>
  `;

  const subTabBar = container.querySelector('#fishing-sub-tabs');
  const stage = container.querySelector('#fishing-stage');

  function conditionMatches(cond) {
    switch (cond) {
      case 'ANY':
        return true;
      case 'NIGHT':
        return state.simNight || state.simModNight;
      case 'RAIN':
      case 'SNOWING':
        return state.simRain || state.simModRain;
      case 'DEEP_WATER':
        return state.simDeep || state.simModDeep;
      case 'DEEP_NIGHT':
        return (state.simDeep || state.simModDeep) && (state.simNight || state.simModNight);
      case 'RAIN_NIGHT':
        return (state.simRain || state.simModRain) && (state.simNight || state.simModNight);
      case 'LAVA':
        return false;
      default:
        return true;
    }
  }

  function computeSimResults() {
    const triggerKey = state.simRodTier === 0 ? 'vanilla' : `tier${state.simRodTier}`;
    const trigger = config.triggerChance[triggerKey] ?? 0.35;
    const canEpicLeg = state.simRodTier >= 1;

    const w = { ...config.rarityWeights };
    if (!canEpicLeg) {
      w.epic = 0;
      w.legendary = 0;
    } else {
      if (state.simBait) {
        w.rare *= 1.45;
        w.epic *= 1.85;
        w.legendary *= 2.4;
      }
      if (state.simModBiome) {
        w.rare *= 1.2;
        w.epic *= 1.3;
        w.legendary *= 1.35;
      }
    }

    const eligible = species.filter(
      (f) => f.active && f.pool === state.simBiome && conditionMatches(f.condition) && (canEpicLeg || (f.rarity !== 'EPIC' && f.rarity !== 'LEGENDARY'))
    );
    const hasRarity = new Set(eligible.map((f) => f.rarity));
    if (!hasRarity.has('COMMON')) w.common = 0;
    if (!hasRarity.has('RARE')) w.rare = 0;
    if (!hasRarity.has('EPIC')) w.epic = 0;
    if (!hasRarity.has('LEGENDARY')) w.legendary = 0;

    const totalW = w.common + w.rare + w.epic + w.legendary;
    const real = { common: 0, rare: 0, epic: 0, legendary: 0 };
    if (totalW > 0) {
      real.common = trigger * (w.common / totalW);
      real.rare = trigger * (w.rare / totalW);
      real.epic = trigger * (w.epic / totalW);
      real.legendary = Math.min(config.maxLegendaryRealChance, trigger * (w.legendary / totalW));
    }

    return { trigger, real, eligible };
  }

  function renderSpeciesTab() {
    const sim = computeSimResults();
    const q = state.fishQuery.trim().toLowerCase();
    const filtered = species.filter((f) => {
      if (state.biome !== 'ALL' && f.pool !== state.biome) return false;
      if (state.rarity !== 'ALL' && f.rarity !== state.rarity) return false;
      if (state.condition !== 'ALL' && f.condition !== state.condition) return false;
      if (q && !`${f.name} ${f.id} ${f.poolLabel} ${f.conditionLabel} ${f.rarityLabel}`.toLowerCase().includes(q)) {
        return false;
      }
      return true;
    });

    stage.innerHTML = `
      <details class="sim-panel" open>
        <summary style="cursor:pointer; font-weight:700; font-size:0.98rem; margin-bottom:12px;">
          互動釣獲率與魚池試算器（同步 gameplay/fishing.yml 參數）
        </summary>
        <div class="sim-grid">
          <div class="field-group" style="margin:0;">
            <label class="field-label" for="sim-rod">釣竿階級</label>
            <select id="sim-rod" class="select" style="width:100%;">
              <option value="0" ${state.simRodTier === 0 ? 'selected' : ''}>原版釣竿 (35% · 無史詩/傳說)</option>
              ${rodTiers
                .map(
                  (r) => `<option value="${r.tier}" ${state.simRodTier === r.tier ? 'selected' : ''}>${r.name} (${Math.round(
                    r.triggerChance * 100
                  )}% · ${r.moduleSlots} 槽)</option>`
                )
                .join('')}
            </select>
          </div>
          <div class="field-group" style="margin:0;">
            <label class="field-label" for="sim-biome">水域生態域</label>
            <select id="sim-biome" class="select" style="width:100%;">
              ${biomes
                .map(([k, lbl]) => `<option value="${k}" ${state.simBiome === k ? 'selected' : ''}>${escapeHtml(lbl)}</option>`)
                .join('')}
            </select>
          </div>
          <div class="field-group" style="margin:0;">
            <span class="field-label">環境條件</span>
            <div style="display:flex; gap:8px; flex-wrap:wrap; padding-top:4px; font-size:0.84rem;">
              <label><input type="checkbox" id="sim-night" ${state.simNight ? 'checked' : ''}> 夜間</label>
              <label><input type="checkbox" id="sim-rain" ${state.simRain ? 'checked' : ''}> 雨／雪</label>
              <label><input type="checkbox" id="sim-deep" ${state.simDeep ? 'checked' : ''}> 深水≥6格</label>
            </div>
          </div>
          <div class="field-group" style="margin:0;">
            <span class="field-label">魚餌與模組覆寫</span>
            <div style="display:flex; gap:8px; flex-wrap:wrap; padding-top:4px; font-size:0.84rem;">
              <label><input type="checkbox" id="sim-bait" ${state.simBait ? 'checked' : ''}> 秘境魚餌</label>
              <label><input type="checkbox" id="sim-mod-night" ${state.simModNight ? 'checked' : ''}> 夜釣</label>
              <label><input type="checkbox" id="sim-mod-rain" ${state.simModRain ? 'checked' : ''}> 雨天</label>
              <label><input type="checkbox" id="sim-mod-deep" ${state.simModDeep ? 'checked' : ''}> 深水</label>
              <label><input type="checkbox" id="sim-mod-biome" ${state.simModBiome ? 'checked' : ''}> 生態</label>
            </div>
          </div>
        </div>
        <div class="planner-summary-strip" style="margin-bottom:10px;">
          <div class="summary-box">
            <div class="summary-box-val num">${(sim.trigger * 100).toFixed(0)}%</div>
            <div class="summary-box-lbl">收集魚觸發率</div>
          </div>
          <div class="summary-box">
            <div class="summary-box-val num rarity-COMMON">${(sim.real.common * 100).toFixed(1)}%</div>
            <div class="summary-box-lbl">普通實得率</div>
          </div>
          <div class="summary-box">
            <div class="summary-box-val num rarity-RARE">${(sim.real.rare * 100).toFixed(1)}%</div>
            <div class="summary-box-lbl">稀有實得率</div>
          </div>
          <div class="summary-box">
            <div class="summary-box-val num rarity-EPIC">${(sim.real.epic * 100).toFixed(2)}%</div>
            <div class="summary-box-lbl">史詩實得率</div>
          </div>
          <div class="summary-box">
            <div class="summary-box-val num rarity-LEGENDARY">${(sim.real.legendary * 100).toFixed(2)}%</div>
            <div class="summary-box-lbl">傳說實得率（封頂 ${(config.maxLegendaryRealChance * 100).toFixed(2)}%）</div>
          </div>
        </div>
        <div style="font-size:0.83rem; color:var(--ink-secondary); display:flex; gap:6px; flex-wrap:wrap; align-items:center;">
          <strong>目前條件可釣獲（${sim.eligible.length} 種）：</strong>
          ${
            sim.eligible.length
              ? sim.eligible
                  .map(
                    (f) => `<span class="badge"><span class="rarity-${f.rarity}">${escapeHtml(f.name)}</span></span>`
                  )
                  .join('')
              : '<span>此生態域／條件目前無啟用魚種（地獄熔岩魚預留於 Phase 3）。</span>'
          }
        </div>
      </details>

      <div class="toolbar">
        <div class="search-box">
          <svg class="search-icon" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><circle cx="11" cy="11" r="8"/><path d="m21 21-4.3-4.3"/></svg>
          <label for="fish-search" class="visually-hidden">搜尋魚種名稱或條件</label>
          <input type="search" id="fish-search" class="input" value="${escapeHtml(state.fishQuery)}" placeholder="搜尋魚種名稱、英文 ID、生態域或條件...">
        </div>
        <select id="fish-biome-filter" class="select" aria-label="生態域篩選">
          <option value="ALL">全部生態域</option>
          ${biomes
            .map(([k, lbl]) => `<option value="${k}" ${state.biome === k ? 'selected' : ''}>${escapeHtml(lbl)}</option>`)
            .join('')}
        </select>
        <select id="fish-rarity-filter" class="select" aria-label="稀有度篩選">
          <option value="ALL">全部稀有度</option>
          <option value="COMMON" ${state.rarity === 'COMMON' ? 'selected' : ''}>普通</option>
          <option value="RARE" ${state.rarity === 'RARE' ? 'selected' : ''}>稀有</option>
          <option value="EPIC" ${state.rarity === 'EPIC' ? 'selected' : ''}>史詩</option>
          <option value="LEGENDARY" ${state.rarity === 'LEGENDARY' ? 'selected' : ''}>傳說</option>
        </select>
        <select id="fish-cond-filter" class="select" aria-label="釣獲條件篩選">
          <option value="ALL">全部條件</option>
          ${conditions
            .map(([k, lbl]) => `<option value="${k}" ${state.condition === k ? 'selected' : ''}>${escapeHtml(lbl)}</option>`)
            .join('')}
        </select>
      </div>

      <div class="result-bar">
        <span>顯示 ${filtered.length} / ${species.length} 種生態收集魚（32×32 原生材質）</span>
        <span>點擊魚種卡片放大檢視像素材質</span>
      </div>

      <div class="fish-grid">
        ${filtered
          .map(
            (f) => `
          <article class="fish-card" data-fish-tex="${escapeHtml(f.texture || '')}" data-fish-id="${escapeHtml(f.id)}" style="cursor:pointer;">
            <div class="fish-head">
              <div class="fish-slot">
                ${
                  f.texture
                    ? `<img src="${escapeHtml(resolveTextureSrc(f.texture))}" alt="${escapeHtml(f.name)}" class="pixel-art">`
                    : `<span class="mono">#${f.index}</span>`
                }
              </div>
              <div style="min-width:0; flex:1;">
                <div style="display:flex; align-items:center; gap:6px; flex-wrap:wrap;">
                  <strong class="rarity-${f.rarity}" style="font-size:0.98rem;">${escapeHtml(f.name)}</strong>
                  ${!f.active ? `<span class="badge badge-copper">Phase 3 預留</span>` : ''}
                </div>
                <div class="mono" style="font-size:0.72rem; color:var(--ink-muted);">#${String(f.index).padStart(2, '0')} · ${escapeHtml(f.id)}</div>
              </div>
            </div>
            <div style="display:flex; gap:5px; flex-wrap:wrap;">
              <span class="badge"><span class="rarity-${f.rarity}">${escapeHtml(f.rarityLabel)}</span></span>
              <span class="badge badge-teal">${escapeHtml(f.poolLabel)}</span>
              <span class="badge">${escapeHtml(f.conditionLabel)}</span>
            </div>
            <div style="display:flex; justify-content:space-between; font-size:0.8rem; color:var(--ink-secondary); padding-top:6px; border-top:1px solid var(--border-subtle);">
              <span>體長範圍</span>
              <span class="mono">${f.minCm} ～ ${f.maxCm} cm</span>
            </div>
          </article>`
          )
          .join('')}
      </div>
    `;

    // Bind simulator events
    stage.querySelector('#sim-rod').addEventListener('change', (e) => {
      state.simRodTier = Number(e.target.value);
      renderSpeciesTab();
    });
    stage.querySelector('#sim-biome').addEventListener('change', (e) => {
      state.simBiome = e.target.value;
      renderSpeciesTab();
    });
    const bindChk = (id, key) => {
      stage.querySelector(id).addEventListener('change', (e) => {
        state[key] = e.target.checked;
        renderSpeciesTab();
      });
    };
    bindChk('#sim-night', 'simNight');
    bindChk('#sim-rain', 'simRain');
    bindChk('#sim-deep', 'simDeep');
    bindChk('#sim-bait', 'simBait');
    bindChk('#sim-mod-night', 'simModNight');
    bindChk('#sim-mod-rain', 'simModRain');
    bindChk('#sim-mod-deep', 'simModDeep');
    bindChk('#sim-mod-biome', 'simModBiome');

    // Bind filter events
    const fishSearch = stage.querySelector('#fish-search');
    fishSearch.addEventListener('input', () => {
      state.fishQuery = fishSearch.value;
      renderSpeciesTab();
      const el = stage.querySelector('#fish-search');
      el.focus();
      el.setSelectionRange(el.value.length, el.value.length);
    });
    attachImeSafeEnter(fishSearch, () => {});
    stage.querySelector('#fish-biome-filter').addEventListener('change', (e) => {
      state.biome = e.target.value;
      renderSpeciesTab();
    });
    stage.querySelector('#fish-rarity-filter').addEventListener('change', (e) => {
      state.rarity = e.target.value;
      renderSpeciesTab();
    });
    stage.querySelector('#fish-cond-filter').addEventListener('change', (e) => {
      state.condition = e.target.value;
      renderSpeciesTab();
    });

    stage.querySelectorAll('.fish-card').forEach((card) => {
      card.addEventListener('click', () => {
        const tex = catalog.textures.find((t) => t.path === card.dataset.fishTex);
        if (tex) openTextureDialog(tex);
      });
    });
  }

  function renderRodsTab() {
    stage.innerHTML = `
      <h2 style="font-size:1.05rem; margin:0 0 12px;">五階生態釣竿升階階梯（保留所有附魔與已裝模組）</h2>
      <div class="rod-ladder">
        ${rodTiers
          .map(
            (r) => `
          <div class="panel-card" style="display:flex; flex-direction:column; gap:10px;">
            <div style="display:flex; align-items:center; gap:12px;">
              ${renderItemSlotHtml({ texture: r.texture, material: 'FISHING_ROD', name: r.name, slotClass: 'fish-slot' })}
              <div>
                <div style="font-weight:700;">${escapeHtml(r.name)}</div>
                <div class="mono" style="font-size:0.74rem; color:var(--ink-muted);">${escapeHtml(r.id)}</div>
              </div>
            </div>
            <div style="display:flex; gap:6px; flex-wrap:wrap;">
              <span class="badge badge-teal">觸發率 ${Math.round(r.triggerChance * 100)}%</span>
              <span class="badge badge-copper">模組槽 ${r.moduleSlots} 格</span>
            </div>
            <div style="font-size:0.82rem; color:var(--ink-secondary); border-top:1px solid var(--border-subtle); padding-top:8px;">
              ${
                r.upgradeFromPrev
                  ? `於釣魚工作台自 T${r.tier - 1} 升階：<br>魚鱗 <strong>×${r.upgradeFromPrev.scales}</strong> ＋ 精煉魚油 <strong>×${r.upgradeFromPrev.fishOil}</strong> ＋ <strong>${r.upgradeFromPrev.expLevels} 級經驗</strong>`
                  : `於強化工作台直接合成（可於下方點選規劃）`
              }
            </div>
            ${
              r.tier === 1
                ? `<div style="display:flex; gap:6px; margin-top:auto;">
                    <button type="button" class="btn btn-sm" data-view-sf="SFU_FISHING_ROD_T1">看配方</button>
                    <button type="button" class="btn btn-sm btn-primary" data-plan-sf="SFU_FISHING_ROD_T1">規劃 T1</button>
                  </div>`
                : `<div style="display:flex; gap:6px; margin-top:auto;">
                    <button type="button" class="btn btn-sm" data-view-sf="SFU_FISHING_WORKBENCH">釣魚工作台配方</button>
                  </div>`
            }
          </div>`
          )
          .join('')}
      </div>

      <h2 style="font-size:1.05rem; margin:6px 0 12px;">12 種釣竿功能模組（Phase 2A 核心 8 種 + Phase 2B 便利 4 種）</h2>
      <div class="item-grid">
        ${modules
          .map(
            (m) => `
          <div class="item-card">
            <div style="display:flex; justify-content:space-between; align-items:flex-start; gap:8px;">
              <div>
                <h3 class="item-card-name">${escapeHtml(m.name)}</h3>
                <div class="item-card-id">${escapeHtml(m.slimefunId)}</div>
              </div>
              <span class="badge ${m.coreModule ? 'badge-teal' : 'badge-copper'}">${m.coreModule ? '核心模組' : '便利模組'}</span>
            </div>
            <p class="item-card-lore" style="-webkit-line-clamp:3;">${escapeHtml(m.description)}</p>
            <div class="item-card-footer">
              <button type="button" class="btn btn-sm btn-ghost" data-view-sf="${escapeHtml(m.slimefunId)}">查看配方</button>
              <button type="button" class="btn btn-sm btn-primary" data-plan-sf="${escapeHtml(m.slimefunId)}">加入規劃器</button>
            </div>
          </div>`
          )
          .join('')}
      </div>
    `;

    stage.querySelectorAll('[data-view-sf]').forEach((b) =>
      b.addEventListener('click', () => openItemDialog(b.dataset.viewSf))
    );
    stage.querySelectorAll('[data-plan-sf]').forEach((b) =>
      b.addEventListener('click', () => openInPlanner(b.dataset.planSf))
    );
  }

  function renderTexturesTab() {
    const q = state.texQuery.trim().toLowerCase();
    const filtered = catalog.textures.filter((t) => {
      if (state.texGroup !== 'ALL' && t.group !== state.texGroup) return false;
      if (q && !`${t.name} ${t.id} ${t.fileName} ${t.groupLabel}`.toLowerCase().includes(q)) return false;
      return true;
    });

    stage.innerHTML = `
      <div class="toolbar">
        <div class="search-box">
          <svg class="search-icon" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><circle cx="11" cy="11" r="8"/><path d="m21 21-4.3-4.3"/></svg>
          <label for="tex-search" class="visually-hidden">搜尋資源包材質</label>
          <input type="search" id="tex-search" class="input" value="${escapeHtml(state.texQuery)}" placeholder="搜尋材質名稱、檔名（例：controller、rod、flux、dragonfish）...">
        </div>
      </div>

      <div class="chip-bar" id="tex-group-chips">
        <button type="button" class="chip ${state.texGroup === 'ALL' ? 'is-active' : ''}" data-grp="ALL">
          全部材質 <span class="chip-count">${catalog.textures.length}</span>
        </button>
        ${texGroups
          .map(([g, lbl]) => {
            const cnt = catalog.textures.filter((t) => t.group === g).length;
            return `<button type="button" class="chip ${state.texGroup === g ? 'is-active' : ''}" data-grp="${escapeHtml(g)}">
              ${escapeHtml(lbl)} <span class="chip-count">${cnt}</span>
            </button>`;
          })
          .join('')}
      </div>

      <div class="result-bar">
        <span>顯示 ${filtered.length} / ${catalog.textures.length} 張專案 PNG 像素材質</span>
        <span>點擊材質開啟像素倍率放大檢視與路徑複製</span>
      </div>

      <div class="texture-grid">
        ${filtered
          .map(
            (t) => `
          <button type="button" class="texture-card" data-tex-id="${escapeHtml(t.id)}" title="${escapeHtml(t.fileName)}">
            <span class="texture-preview-box">
              <img src="${escapeHtml(resolveTextureSrc(t.path))}" alt="${escapeHtml(t.name)}" class="pixel-art">
            </span>
            <strong style="font-size:0.86rem; line-height:1.25;">${escapeHtml(t.name)}</strong>
            <span class="badge">${escapeHtml(t.groupLabel)}</span>
            <span class="texture-filename">${escapeHtml(t.fileName)}</span>
          </button>`
          )
          .join('')}
      </div>
    `;

    const texInput = stage.querySelector('#tex-search');
    texInput.addEventListener('input', () => {
      state.texQuery = texInput.value;
      renderTexturesTab();
      const el = stage.querySelector('#tex-search');
      el.focus();
      el.setSelectionRange(el.value.length, el.value.length);
    });

    stage.querySelectorAll('#tex-group-chips .chip').forEach((btn) => {
      btn.addEventListener('click', () => {
        state.texGroup = btn.dataset.grp;
        renderTexturesTab();
      });
    });

    stage.querySelectorAll('.texture-card').forEach((card) => {
      card.addEventListener('click', () => {
        const tex = catalog.textures.find((t) => t.id === card.dataset.texId);
        if (tex) openTextureDialog(tex);
      });
    });
  }

  function render() {
    subTabBar.querySelectorAll('.sub-tab').forEach((b) =>
      b.classList.toggle('is-active', b.dataset.sub === state.subTab)
    );
    if (state.subTab === 'species') renderSpeciesTab();
    else if (state.subTab === 'rods') renderRodsTab();
    else renderTexturesTab();
  }

  subTabBar.addEventListener('click', (e) => {
    const btn = e.target.closest('.sub-tab');
    if (!btn) return;
    state.subTab = btn.dataset.sub;
    render();
  });

  render();

  return {
    switchSubTab(sub) {
      state.subTab = sub;
      render();
    },
  };
}

export function renderTextureDetailContent(tex, showToast) {
  const src = resolveTextureSrc(tex.path);
  return {
    iconHtml: `<img src="${escapeHtml(src)}" alt="${escapeHtml(tex.name)}" class="pixel-art">`,
    title: tex.name,
    subHtml: `<span class="badge badge-teal">${escapeHtml(tex.groupLabel)}</span><span class="mono">${escapeHtml(tex.fileName)}</span>`,
    bodyHtml: `
      <div style="display:flex; flex-direction:column; align-items:center; gap:14px; padding:18px; background:var(--bg-surface-2); border-radius:var(--radius-md); border:1px solid var(--border-subtle);">
        <div id="tex-zoom-stage" style="width:200px; height:200px; display:grid; place-items:center; background:var(--bg-slot); border-radius:var(--radius-md); border:1px solid var(--border-strong);">
          <img id="tex-zoom-img" src="${escapeHtml(src)}" alt="${escapeHtml(tex.name)}" class="pixel-art" style="width:128px; height:128px;">
        </div>
        <div style="display:flex; gap:6px; flex-wrap:wrap;" id="tex-zoom-controls">
          <button type="button" class="btn btn-sm" data-size="32">1× (32px)</button>
          <button type="button" class="btn btn-sm" data-size="64">2× (64px)</button>
          <button type="button" class="btn btn-sm btn-primary" data-size="128">4× (128px)</button>
          <button type="button" class="btn btn-sm" data-size="192">6× (192px)</button>
        </div>
      </div>
      <div style="display:flex; flex-direction:column; gap:8px; font-size:0.86rem;">
        <div><strong>資源包路徑：</strong> <span class="code-inline">${escapeHtml(tex.resourcepackPath)}</span></div>
        <div><strong>Item Model Key：</strong> <span class="code-inline">sfutilitybridge:${escapeHtml(tex.id)}</span></div>
        <div style="display:flex; gap:8px; padding-top:4px;">
          <button type="button" class="btn btn-sm btn-primary" id="copy-tex-path">複製資源包路徑</button>
          <a class="btn btn-sm" href="${escapeHtml(src)}" download="${escapeHtml(tex.fileName)}" style="text-decoration:none;">下載 PNG 原圖</a>
        </div>
      </div>
    `,
    wire(bodyEl) {
      const img = bodyEl.querySelector('#tex-zoom-img');
      bodyEl.querySelectorAll('#tex-zoom-controls button').forEach((btn) => {
        btn.addEventListener('click', () => {
          const sz = Number(btn.dataset.size);
          img.style.width = `${sz}px`;
          img.style.height = `${sz}px`;
          bodyEl.querySelectorAll('#tex-zoom-controls button').forEach((b) =>
            b.classList.toggle('btn-primary', b === btn)
          );
        });
      });
      bodyEl.querySelector('#copy-tex-path')?.addEventListener('click', async () => {
        try {
          await navigator.clipboard.writeText(tex.resourcepackPath);
          showToast('已複製材質路徑至剪貼簿');
        } catch {
          showToast('請手動選取路徑複製');
        }
      });
    },
  };
}
