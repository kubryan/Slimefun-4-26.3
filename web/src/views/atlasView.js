import {
  DEFAULT_ATLAS_URL,
  biomeCartographicColor,
  buildDemoAtlasSnapshot,
  buildDemoProceduralTile,
  fetchAtlasSnapshot,
  getSavedAtlasUrl,
  normalizeAtlasSnapshot,
  resolveActiveAtlasUrl,
  saveCustomAtlasUrl,
} from '../lib/atlasData.js';

function esc(str) {
  return String(str ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function fmtNum(n) {
  return Number(n || 0).toLocaleString('zh-TW');
}

function fmtSigned(n) {
  const v = Number(n || 0);
  if (v > 0) return `+${v.toLocaleString('zh-TW')}`;
  return v.toLocaleString('zh-TW');
}

function fmtCompactSigned(n) {
  const v = Number(n || 0);
  const abs = Math.abs(v);
  const sign = v > 0 ? '+' : (v < 0 ? '-' : '');
  if (abs >= 1000) return `${sign}${(abs / 1000).toFixed(1)}k`;
  return `${sign}${abs}`;
}

/**
 * 建立「伺服器活體拓荒圖誌與熱力地圖（Living Atlas）」Dynmap 級高清實景古地圖視圖：
 * - 1 像素 = 1 方塊銳利 PNG 圖磚（imageSmoothingEnabled=false），含水深漸層、生態域草木染色與立體坡度陰影
 * - 預設呈現乾淨實景地圖＋開放領地＋公開纜車＋地標／傳送門；建築熱力（銳利分級格框）與移動廊道（點對點真實路徑線）一鍵開關
 */
export function createAtlasView(container, ctx) {
  let snapshot = null;
  let sourceKind = 'loading'; // 'live' | 'local' | 'demo' | 'loading'
  let sourceLabel = '連線讀取中...';
  let activeWorldKey = 'world';

  let timelineMode = 'cumulative'; // 'cumulative' | 'weekly'
  let weekIndex = 11;
  let buildMetric = 'net'; // 'net' | 'activity'
  let playTimer = null;

  // 預設先呈現乾淨清晰的 Dynmap 實景＋公開設施；熱力與生態域格網採銳利風格可一鍵開關
  const layers = {
    tiles: true,
    claims: true,
    cableways: true,
    landmarks: true,
    build: false,
    trails: false,
    explored: false,
  };

  // 圖磚圖片快取：key -> { status: 'loading'|'ready'|'error', img: HTMLImageElement|HTMLCanvasElement }
  const tileCache = new Map();

  const camera = {
    cx: 0,
    cz: 0,
    scale: 1.0,
    dragging: false,
    lastX: 0,
    lastY: 0,
  };

  let hoveredFeature = null;

  container.innerHTML = `
    <div class="atlas-shell">
      <div class="atlas-source-bar" id="atlas-source-bar">
        <div class="atlas-source-info">
          <span class="atlas-source-badge" id="atlas-source-badge">載入中</span>
          <span class="atlas-source-text" id="atlas-source-text">正在連線讀取伺服器活體拓荒快照...</span>
        </div>
        <div class="atlas-source-actions">
          <button type="button" class="atlas-btn" id="atlas-btn-refresh">重新同步</button>
          <label class="atlas-btn atlas-file-btn">
            匯入本機 JSON
            <input type="file" id="atlas-file-input" accept=".json,application/json" hidden>
          </label>
          <button type="button" class="atlas-btn" id="atlas-btn-source">資料來源設定</button>
        </div>
      </div>

      <div class="atlas-world-bar" id="atlas-world-bar" role="tablist" aria-label="世界切換"></div>

      <div class="atlas-stage-grid">
        <div class="atlas-map-card">
          <div class="atlas-map-toolbar">
            <div class="atlas-layer-pills" id="atlas-layer-pills">
              <button type="button" class="atlas-pill is-on" data-layer="tiles">實景圖磚</button>
              <button type="button" class="atlas-pill is-on" data-layer="claims">開放領地</button>
              <button type="button" class="atlas-pill is-on" data-layer="cableways">公開纜車</button>
              <button type="button" class="atlas-pill is-on" data-layer="landmarks">地標與傳送門</button>
              <button type="button" class="atlas-pill" data-layer="build">建築熱力</button>
              <button type="button" class="atlas-pill" data-layer="trails">移動廊道</button>
              <button type="button" class="atlas-pill" data-layer="explored">生態域格網</button>
            </div>
            <div class="atlas-metric-toggle" id="atlas-build-metric">
              <button type="button" class="atlas-mini-btn is-active" data-metric="net" title="放置減去破壞的淨建設量">淨建設</button>
              <button type="button" class="atlas-mini-btn" data-metric="activity" title="放置加上破壞的總施工量">總施工</button>
            </div>
          </div>

          <div class="atlas-canvas-wrap" id="atlas-canvas-wrap">
            <canvas id="atlas-canvas" aria-label="伺服器活體拓荒高清古地圖畫布"></canvas>
            <div class="atlas-canvas-controls">
              <button type="button" class="atlas-zoom-btn" id="atlas-zoom-in" title="放大">＋</button>
              <button type="button" class="atlas-zoom-btn" id="atlas-zoom-out" title="縮小">－</button>
              <button type="button" class="atlas-zoom-btn" id="atlas-zoom-1x" title="1:1 原生方塊像素">1:1</button>
              <button type="button" class="atlas-zoom-btn" id="atlas-zoom-fit" title="自動縮放至全圖範圍">全圖</button>
              <button type="button" class="atlas-zoom-btn" id="atlas-zoom-origin" title="移至世界原點 (0, 0)">原點</button>
            </div>
            <div class="atlas-coords-readout" id="atlas-coords-readout">X: 0 · Z: 0</div>
            <div class="atlas-tooltip" id="atlas-tooltip" hidden></div>
          </div>

          <div class="atlas-timeline-bar">
            <div class="atlas-timeline-head">
              <div class="atlas-timeline-modes">
                <button type="button" class="atlas-mini-btn is-active" id="atlas-mode-cum">累計總覽</button>
                <button type="button" class="atlas-mini-btn" id="atlas-mode-week">12 週時間軸</button>
                <button type="button" class="atlas-mini-btn" id="atlas-btn-play" hidden>播放回放</button>
              </div>
              <div class="atlas-timeline-status" id="atlas-timeline-status">全期間累計</div>
            </div>
            <div class="atlas-slider-row" id="atlas-slider-row" hidden>
              <input type="range" id="atlas-week-slider" min="0" max="11" value="11" aria-label="選擇拓荒歷史週次">
              <div class="atlas-sparkline" id="atlas-sparkline" aria-label="每週施工活躍曲線"></div>
            </div>
          </div>

          <div class="atlas-legend-strip">
            <span class="atlas-legend-item"><i class="swatch swatch-explored"></i>1px=1格 高清實景圖磚</span>
            <span class="atlas-legend-item"><i class="swatch swatch-claim"></i>開放領地邊界</span>
            <span class="atlas-legend-item"><i class="swatch swatch-cableway"></i>公開纜車路線</span>
            <span class="atlas-legend-item"><i class="swatch swatch-warp"></i>公開地標／傳送門</span>
            <span class="atlas-legend-item"><i class="swatch swatch-build"></i>建築熱力格框</span>
            <span class="atlas-legend-item"><i class="swatch swatch-travel"></i>點對點移動廊道</span>
          </div>
        </div>

        <aside class="atlas-sidebar">
          <section class="atlas-panel">
            <h3 class="atlas-panel-title">生態域探索圖誌</h3>
            <div id="atlas-biome-panel"></div>
          </section>

          <section class="atlas-panel">
            <h3 class="atlas-panel-title">未開發邊境羅盤建議</h3>
            <div id="atlas-frontier-panel"></div>
          </section>
        </aside>
      </div>

      <div class="atlas-chronicle-grid">
        <section class="atlas-panel">
          <h3 class="atlas-panel-title">開放領地累計造訪誌</h3>
          <p class="atlas-panel-note">僅統計設定為公開的領地（排除領地主人，每 30 分鐘去重一次）；點擊項目可直接聚焦地圖。</p>
          <div id="atlas-claims-list"></div>
        </section>

        <section class="atlas-panel">
          <h3 class="atlas-panel-title">熱門交通廊道誌（纜車 · 地標 · 傳送門）</h3>
          <p class="atlas-panel-note">匯聚全服公開纜車搭乘人次、公開地標與傳送門熱度；點擊項目可於地圖聚焦。</p>
          <div id="atlas-transit-list"></div>
        </section>
      </div>
    </div>
  `;

  const sourceBadge = container.querySelector('#atlas-source-badge');
  const sourceText = container.querySelector('#atlas-source-text');
  const worldBar = container.querySelector('#atlas-world-bar');
  const canvasWrap = container.querySelector('#atlas-canvas-wrap');
  const canvas = container.querySelector('#atlas-canvas');
  const g = canvas.getContext('2d');
  const coordsEl = container.querySelector('#atlas-coords-readout');
  const tooltipEl = container.querySelector('#atlas-tooltip');

  const modeCumBtn = container.querySelector('#atlas-mode-cum');
  const modeWeekBtn = container.querySelector('#atlas-mode-week');
  const playBtn = container.querySelector('#atlas-btn-play');
  const sliderRow = container.querySelector('#atlas-slider-row');
  const weekSlider = container.querySelector('#atlas-week-slider');
  const timelineStatus = container.querySelector('#atlas-timeline-status');
  const sparklineEl = container.querySelector('#atlas-sparkline');

  const biomePanel = container.querySelector('#atlas-biome-panel');
  const frontierPanel = container.querySelector('#atlas-frontier-panel');
  const claimsList = container.querySelector('#atlas-claims-list');
  const transitList = container.querySelector('#atlas-transit-list');

  function getActiveWorld() {
    if (!snapshot || !snapshot.worlds.length) return null;
    return snapshot.worlds.find((w) => w.world === activeWorldKey) || snapshot.worlds[0];
  }

  function isDarkTheme() {
    return document.querySelector('meta[name="color-scheme"]')?.content === 'dark';
  }

  function syncLayerPills() {
    container.querySelectorAll('.atlas-pill[data-layer]').forEach((btn) => {
      btn.classList.toggle('is-on', Boolean(layers[btn.dataset.layer]));
    });
  }

  // ==================== 圖磚載入與快取 ====================
  function getTileDrawable(world, tile) {
    const cacheKey = `${sourceKind}|${world.world}|${tile.tx}_${tile.tz}|${tile.rev}`;
    const existing = tileCache.get(cacheKey);
    if (existing) {
      return existing.status === 'ready' ? existing.img : null;
    }

    if (sourceKind === 'demo') {
      const demoCanvas = buildDemoProceduralTile(world.world, tile.tx, tile.tz, snapshot.tileSize);
      tileCache.set(cacheKey, { status: 'ready', img: demoCanvas });
      return demoCanvas;
    }

    if (sourceKind === 'local' || !snapshot.tilesBaseUrl) {
      tileCache.set(cacheKey, { status: 'error', img: null });
      return null;
    }

    const img = new Image();
    img.crossOrigin = 'anonymous';
    const entry = { status: 'loading', img };
    tileCache.set(cacheKey, entry);

    img.onload = () => {
      entry.status = 'ready';
      drawMap();
    };
    img.onerror = () => {
      entry.status = 'error';
    };
    const folder = encodeURIComponent(world.tileFolder || world.world);
    img.src = `${snapshot.tilesBaseUrl}/${folder}/${tile.tx}_${tile.tz}.png?v=${tile.rev}`;
    return null;
  }

  // ==================== 資料載入 ====================
  async function loadLiveOrDemo(overrideUrl = '') {
    stopPlayback();
    tileCache.clear();
    const targetUrl = resolveActiveAtlasUrl(overrideUrl);
    sourceKind = 'loading';
    sourceLabel = `連線同步中：${targetUrl}`;
    renderSourceBar();

    try {
      const live = await fetchAtlasSnapshot(targetUrl);
      snapshot = live;
      sourceKind = 'live';
      const syncTime = new Date(live.generatedAtMs).toLocaleString('zh-TW');
      const totalTiles = live.worlds.reduce((s, w) => s + w.tiles.length, 0);
      sourceLabel = `伺服器即時 · 同步於 ${syncTime} · 高清圖磚 ${totalTiles} 張（1px = 1格）`;
      onSnapshotLoaded(true);
    } catch (err) {
      snapshot = buildDemoAtlasSnapshot();
      sourceKind = 'demo';
      sourceLabel = `示範預覽（遠端尚未就緒：${err?.message || '無資料'}）· 伺服器執行 /sfbridge atlas render 與 /sfbridge atlas push 後即顯示實景圖磚`;
      onSnapshotLoaded(true);
    }
  }

  function onSnapshotLoaded(autoFit) {
    if (!snapshot || !snapshot.worlds.length) return;
    if (!snapshot.worlds.some((w) => w.world === activeWorldKey)) {
      activeWorldKey = snapshot.worlds[0].world;
    }
    const maxW = Math.max(0, (snapshot.weeks.length || 1) - 1);
    weekSlider.max = String(maxW);
    weekIndex = maxW;
    weekSlider.value = String(weekIndex);

    // 若正式服尚無圖磚則自動打開生態域格網；一旦載入高清實景圖磚即關閉綠格網讓實景清晰顯示
    const activeW = getActiveWorld();
    if (activeW) {
      if (activeW.tiles.length === 0 && activeW.cells.length > 0 && !layers.explored) {
        layers.explored = true;
        syncLayerPills();
      } else if (activeW.tiles.length > 0 && layers.explored) {
        layers.explored = false;
        syncLayerPills();
      }
    }

    renderSourceBar();
    renderWorldTabs();
    renderSidebarAndChronicles();
    renderTimelineMeta();
    updateNavBadge();
    if (autoFit) fitWorldToCanvas();
    drawMap();
  }

  function updateNavBadge() {
    const badge = document.getElementById('count-atlas');
    if (badge && snapshot) {
      badge.textContent = String(snapshot.worlds.length);
    }
  }

  function renderSourceBar() {
    const mapBadge = {
      loading: ['同步中', 'is-loading'],
      live: ['伺服器即時', 'is-live'],
      local: ['本機匯入', 'is-local'],
      demo: ['示範預覽', 'is-demo'],
    };
    const [text, cls] = mapBadge[sourceKind] || ['未知', ''];
    sourceBadge.textContent = text;
    sourceBadge.className = `atlas-source-badge ${cls}`;
    sourceText.textContent = sourceLabel;
  }

  function renderWorldTabs() {
    if (!snapshot) return;
    const core = snapshot.worlds.filter((w) => w.category !== 'CUSTOM');
    const custom = snapshot.worlds.filter((w) => w.category === 'CUSTOM');

    const renderBtn = (w) => {
      const active = w.world === activeWorldKey;
      const pct = w.biomes.coveragePercent >= 0
        ? `${w.biomes.coveragePercent}%`
        : `${w.biomes.discoveredCount} 域`;
      return `
        <button type="button" class="atlas-world-tab ${active ? 'is-active' : ''}" data-world="${esc(w.world)}" role="tab" aria-selected="${active}">
          <span>${esc(w.displayName)}</span>
          <span class="atlas-world-meta">${esc(pct)}</span>
        </button>
      `;
    };

    let html = `<div class="atlas-world-group"><span class="atlas-world-group-label">核心維度</span>${core.map(renderBtn).join('')}</div>`;
    if (custom.length) {
      html += `<div class="atlas-world-group"><span class="atlas-world-group-label">星際與擴充世界</span>${custom.map(renderBtn).join('')}</div>`;
    }
    worldBar.innerHTML = html;

    worldBar.querySelectorAll('.atlas-world-tab').forEach((btn) => {
      btn.addEventListener('click', () => {
        activeWorldKey = btn.dataset.world;
        renderWorldTabs();
        renderSidebarAndChronicles();
        renderTimelineMeta();
        fitWorldToCanvas();
        drawMap();
      });
    });
  }

  // ==================== 側欄與拓荒誌面板 ====================
  function renderSidebarAndChronicles() {
    const world = getActiveWorld();
    if (!world) return;

    const b = world.biomes;
    const isStandardPool = b.poolSize > 0 && b.coveragePercent >= 0;
    const pctNum = isStandardPool ? Math.min(100, Math.max(0, b.coveragePercent)) : 100;
    const headSummary = isStandardPool
      ? `<div class="atlas-biome-headline"><span>已探索生態域 <strong>${b.discoveredCount}</strong> / ${b.poolSize} 種</span><strong class="atlas-pct">${b.coveragePercent}%</strong></div>
         <div class="atlas-progress-track"><div class="atlas-progress-fill" style="width:${pctNum}%"></div></div>`
      : `<div class="atlas-biome-headline"><span>自訂星際世界 · 已踏足 <strong>${b.discoveredCount}</strong> 種生態域</span><span class="atlas-muted">${world.summary.exploredCells} 格</span></div>`;

    const topBiomesHtml = b.discovered.length
      ? `<ul class="atlas-bar-list">${b.discovered.slice(0, 8).map((item) => `
          <li>
            <div class="atlas-bar-row">
              <span class="atlas-bar-name"><i class="atlas-biome-dot" style="background:${biomeCartographicColor(item.key)}"></i>${esc(item.label || item.key)}</span>
              <span class="atlas-bar-val">${item.cells} 格 · ${item.sharePercent}%</span>
            </div>
            <div class="atlas-mini-track"><div class="atlas-mini-fill" style="width:${Math.min(100, Math.max(4, item.sharePercent))}%"></div></div>
          </li>
        `).join('')}</ul>`
      : `<p class="atlas-empty">此世界尚無生態域探索紀錄。</p>`;

    const missingHtml = b.undiscovered.length
      ? `<div class="atlas-undiscovered">
           <div class="atlas-subhead">尚未踏足的空白生態域目標（${b.undiscovered.length} 種）</div>
           <div class="atlas-tag-cloud">${b.undiscovered.slice(0, 16).map((u) => `<span class="atlas-biome-tag">${esc(u.label || u.key)}</span>`).join('')}${b.undiscovered.length > 16 ? `<span class="atlas-biome-tag is-more">+${b.undiscovered.length - 16}</span>` : ''}</div>
         </div>`
      : (isStandardPool ? `<div class="atlas-complete-note">本維度所有標準生態域皆已全數點亮！</div>` : '');

    biomePanel.innerHTML = `${headSummary}${topBiomesHtml}${missingHtml}`;

    if (world.frontierHints.length) {
      frontierPanel.innerHTML = `
        <div class="atlas-frontier-list">
          ${world.frontierHints.map((fh, idx) => `
            <div class="atlas-frontier-item ${idx === 0 ? 'is-prime' : ''}">
              <div class="atlas-frontier-dir">${esc(fh.label)} <span class="atlas-dir-code">${esc(fh.code)}</span></div>
              <div class="atlas-frontier-detail">
                <span>僅佔已探索區 ${fh.sharePercent}%（${fh.exploredCells} 格）</span>
                <span>建議自距原點 <strong>${fmtNum(fh.suggestedDistance)} 格</strong>外展開拓荒</span>
              </div>
            </div>
          `).join('')}
        </div>
      `;
    } else {
      frontierPanel.innerHTML = `<p class="atlas-empty">尚無足夠探索資料推算空白邊境。</p>`;
    }

    if (world.publicClaims.length) {
      claimsList.innerHTML = `<ul class="atlas-entry-list">${world.publicClaims.map((c) => {
        const cx = Math.round((c.minX + c.maxX) / 2);
        const cz = Math.round((c.minZ + c.maxZ) / 2);
        return `
          <li>
            <button type="button" class="atlas-entry-btn" data-focus-x="${cx}" data-focus-z="${cz}" data-focus-scale="1.5">
              <div class="atlas-entry-top">
                <strong>${esc(c.name)}</strong>
                <span class="atlas-entry-count">累計造訪 ${fmtNum(c.visits)} 人次</span>
              </div>
              <div class="atlas-entry-meta">
                ${c.owner ? `<span>領主：${esc(c.owner)}</span> · ` : ''}
                <span>座標 (${cx}, ${cz})</span> · <span>面積 ${fmtNum(c.area)} 格²</span>
              </div>
              ${c.description ? `<div class="atlas-entry-desc">${esc(c.description)}</div>` : ''}
            </button>
          </li>
        `;
      }).join('')}</ul>`;
    } else {
      claimsList.innerHTML = `<p class="atlas-empty">此世界目前沒有設為公開的領地（使用 /land public 開啟公開領地後會自動收錄）。</p>`;
    }

    const transitItems = [];
    for (const cw of world.publicCableways) {
      const first = cw.nodes[0] || { x: 0, z: 0 };
      const stations = cw.nodes.filter((n) => n.type === 'STATION').length;
      transitItems.push(`
        <li>
          <button type="button" class="atlas-entry-btn" data-focus-x="${first.x}" data-focus-z="${first.z}" data-focus-scale="1.0">
            <div class="atlas-entry-top">
              <strong>[纜車] ${esc(cw.name)}</strong>
              <span class="atlas-entry-count">搭乘 ${fmtNum(cw.rides)} 人次</span>
            </div>
            <div class="atlas-entry-meta">
              ${cw.owner ? `<span>建造者：${esc(cw.owner)}</span> · ` : ''}
              <span>${stations} 站 · 全長 ${cw.length} 格${cw.loop ? '（環線）' : ''}</span>
            </div>
          </button>
        </li>
      `);
    }
    for (const wp of world.publicWarps) {
      transitItems.push(`
        <li>
          <button type="button" class="atlas-entry-btn" data-focus-x="${wp.x}" data-focus-z="${wp.z}" data-focus-scale="1.5">
            <div class="atlas-entry-top">
              <strong>[地標] ${esc(wp.name)}</strong>
              <span class="atlas-entry-count">傳送 ${fmtNum(wp.uses)} 次</span>
            </div>
            <div class="atlas-entry-meta">
              ${wp.owner ? `<span>建立者：${esc(wp.owner)}</span> · ` : ''}
              <span>座標 (${wp.x}, ${wp.y}, ${wp.z})</span>
            </div>
          </button>
        </li>
      `);
    }
    for (const p of world.publicPortals) {
      const node = p.nodes.find((n) => n.world === world.world) || p.nodes[0];
      if (!node) continue;
      transitItems.push(`
        <li>
          <button type="button" class="atlas-entry-btn" data-focus-x="${node.x}" data-focus-z="${node.z}" data-focus-scale="1.5">
            <div class="atlas-entry-top">
              <strong>[傳送門] ${esc(p.name)}</strong>
              <span class="atlas-entry-count">穿越 ${fmtNum(p.uses)} 次</span>
            </div>
            <div class="atlas-entry-meta">
              ${p.owner ? `<span>建立者：${esc(p.owner)}</span> · ` : ''}
              <span>座標 (${node.x}, ${node.y}, ${node.z})</span>
            </div>
          </button>
        </li>
      `);
    }

    transitList.innerHTML = transitItems.length
      ? `<ul class="atlas-entry-list">${transitItems.join('')}</ul>`
      : `<p class="atlas-empty">此世界尚無公開纜車、公開地標或公開傳送門。</p>`;

    container.querySelectorAll('.atlas-entry-btn[data-focus-x]').forEach((btn) => {
      btn.addEventListener('click', () => {
        camera.cx = Number(btn.dataset.focusX) || 0;
        camera.cz = Number(btn.dataset.focusZ) || 0;
        camera.scale = Math.max(camera.scale, Number(btn.dataset.focusScale) || 1.2);
        drawMap();
        canvasWrap.scrollIntoView({ behavior: 'smooth', block: 'center' });
      });
    });
  }

  // ==================== 時間軸與火花柱狀圖 ====================
  function renderTimelineMeta() {
    const world = getActiveWorld();
    if (!world) return;

    const isWeekly = timelineMode === 'weekly';
    modeCumBtn.classList.toggle('is-active', !isWeekly);
    modeWeekBtn.classList.toggle('is-active', isWeekly);
    sliderRow.hidden = !isWeekly;
    playBtn.hidden = !isWeekly;

    if (!isWeekly) {
      const s = world.summary;
      timelineStatus.textContent = `全期間累計 · 高清圖磚 ${fmtNum(s.tileCount)} 張 · 建築淨變動 ${fmtSigned(s.totalNet)} 塊 · 移動熱度 ${fmtNum(s.totalTravel)}`;
      return;
    }

    const wk = world.weekly[weekIndex];
    if (wk) {
      timelineStatus.textContent = `週次 ${wk.week} · 活躍 ${wk.activeCells} 格 · 放 ${fmtNum(wk.placed)} / 拆 ${fmtNum(wk.broken)}（淨 ${fmtSigned(wk.net)}）· 移動 ${fmtNum(wk.travel)}`;
    } else {
      timelineStatus.textContent = '無週次資料';
    }

    const maxAct = Math.max(1, ...world.weekly.map((w) => w.activity + w.travel));
    sparklineEl.innerHTML = world.weekly.map((w, idx) => {
      const h = Math.max(12, Math.round(((w.activity + w.travel) / maxAct) * 100));
      return `<button type="button" class="atlas-spark-bar ${idx === weekIndex ? 'is-current' : ''}" data-widx="${idx}" style="height:${h}%" title="${esc(w.week)} · 建築淨變動 ${fmtSigned(w.net)} · 移動 ${fmtNum(w.travel)}"></button>`;
    }).join('');

    sparklineEl.querySelectorAll('.atlas-spark-bar').forEach((bar) => {
      bar.addEventListener('click', () => {
        weekIndex = Number(bar.dataset.widx) || 0;
        weekSlider.value = String(weekIndex);
        renderTimelineMeta();
        drawMap();
      });
    });
  }

  function stopPlayback() {
    if (playTimer) {
      clearInterval(playTimer);
      playTimer = null;
      playBtn.textContent = '播放回放';
    }
  }

  function togglePlayback() {
    if (playTimer) {
      stopPlayback();
      return;
    }
    const world = getActiveWorld();
    if (!world || world.weekly.length <= 1) return;
    if (weekIndex >= world.weekly.length - 1) weekIndex = 0;
    playBtn.textContent = '暫停回放';
    playTimer = setInterval(() => {
      const w = getActiveWorld();
      if (!w || !w.weekly.length) {
        stopPlayback();
        return;
      }
      weekIndex = (weekIndex + 1) % w.weekly.length;
      weekSlider.value = String(weekIndex);
      renderTimelineMeta();
      drawMap();
    }, 850);
  }

  // ==================== Canvas 高清像素繪製引擎 ====================
  function resizeCanvas() {
    const rect = canvasWrap.getBoundingClientRect();
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    const width = Math.max(320, Math.floor(rect.width));
    const height = Math.max(360, Math.floor(rect.height));
    if (canvas.width !== Math.floor(width * dpr) || canvas.height !== Math.floor(height * dpr)) {
      canvas.width = Math.floor(width * dpr);
      canvas.height = Math.floor(height * dpr);
    }
    g.setTransform(dpr, 0, 0, dpr, 0, 0);
    return { width, height };
  }

  function worldToScreen(wx, wz, width, height) {
    return {
      sx: width / 2 + (wx - camera.cx) * camera.scale,
      sy: height / 2 + (wz - camera.cz) * camera.scale,
    };
  }

  function screenToWorld(sx, sy, width, height) {
    return {
      wx: camera.cx + (sx - width / 2) / camera.scale,
      wz: camera.cz + (sy - height / 2) / camera.scale,
    };
  }

  function fitWorldToCanvas() {
    const world = getActiveWorld();
    if (!world || !snapshot) return;
    const { width, height } = resizeCanvas();
    const cs = snapshot.cellSize;
    const ts = snapshot.tileSize;

    let minX = Infinity, maxX = -Infinity, minZ = Infinity, maxZ = -Infinity;
    const includePoint = (x, z) => {
      if (x < minX) minX = x;
      if (x > maxX) maxX = x;
      if (z < minZ) minZ = z;
      if (z > maxZ) maxZ = z;
    };

    for (const t of world.tiles) {
      includePoint(t.tx * ts, t.tz * ts);
      includePoint((t.tx + 1) * ts, (t.tz + 1) * ts);
    }
    for (const c of world.cells) {
      includePoint(c.cx * cs, c.cz * cs);
      includePoint((c.cx + 1) * cs, (c.cz + 1) * cs);
    }
    for (const cl of world.publicClaims) {
      includePoint(cl.minX, cl.minZ);
      includePoint(cl.maxX, cl.maxZ);
    }
    for (const cw of world.publicCableways) {
      for (const n of cw.nodes) includePoint(n.x, n.z);
    }
    for (const wp of world.publicWarps) includePoint(wp.x, wp.z);

    if (!Number.isFinite(minX)) {
      camera.cx = 0;
      camera.cz = 0;
      camera.scale = 0.8;
      return;
    }

    const spanX = Math.max(256, maxX - minX);
    const spanZ = Math.max(256, maxZ - minZ);
    camera.cx = (minX + maxX) / 2;
    camera.cz = (minZ + maxZ) / 2;
    const pad = 0.86;
    camera.scale = Math.max(0.12, Math.min(3.5, Math.min((width * pad) / spanX, (height * pad) / spanZ)));
  }

  function getActiveCellsForDisplay(world) {
    if (timelineMode === 'cumulative') return world.cells;
    const wk = world.weekly[weekIndex];
    if (!wk) return [];
    const biomeLookup = new Map();
    for (const c of world.cells) {
      biomeLookup.set(`${c.cx},${c.cz}`, { biome: c.biome, biomeLabel: c.biomeLabel });
    }
    const cs = snapshot.cellSize;
    return wk.cells.map((c) => {
      const info = biomeLookup.get(`${c.cx},${c.cz}`) || { biome: 'unknown', biomeLabel: '已探索區域' };
      return {
        ...c,
        x: c.cx * cs + cs / 2,
        z: c.cz * cs + cs / 2,
        biome: info.biome,
        biomeLabel: info.biomeLabel,
      };
    });
  }

  function drawMap() {
    const world = getActiveWorld();
    const { width, height } = resizeCanvas();
    const dark = isDarkTheme();

    // 1. 乾淨羊皮紙／深胡桃木底板
    g.fillStyle = dark ? '#1a140f' : '#efe4ca';
    g.fillRect(0, 0, width, height);

    if (!world || !snapshot) return;
    const cs = snapshot.cellSize;
    const ts = snapshot.tileSize;

    // 2. 圖層 1：Dynmap 風格 1px=1格 高清實景 PNG 圖磚（放大時關閉雙線性插值，呈現刀切銳利像素！）
    if (layers.tiles && world.tiles.length > 0) {
      g.save();
      g.imageSmoothingEnabled = camera.scale < 0.75;
      for (const tile of world.tiles) {
        const p1 = worldToScreen(tile.tx * ts, tile.tz * ts, width, height);
        const p2 = worldToScreen((tile.tx + 1) * ts, (tile.tz + 1) * ts, width, height);
        const sx = Math.floor(p1.sx);
        const sy = Math.floor(p1.sy);
        const sw = Math.ceil(p2.sx) - sx;
        const sh = Math.ceil(p2.sy) - sy;
        if (sx + sw < 0 || sy + sh < 0 || sx > width || sy > height) continue;

        const drawable = getTileDrawable(world, tile);
        if (drawable) {
          g.drawImage(drawable, sx, sy, sw, sh);
        }
      }
      g.restore();
    }

    // 3. 銳利座標格線（Pixel-snapped +0.5）
    drawGraticule(width, height, dark);

    const displayCells = getActiveCellsForDisplay(world);

    // 4. 圖層 2（可選）：生態域彩色格網（依各生態域真實色票著色，無模糊）
    if (layers.explored) {
      for (const c of displayCells) {
        const p1 = worldToScreen(c.cx * cs, c.cz * cs, width, height);
        const p2 = worldToScreen((c.cx + 1) * cs, (c.cz + 1) * cs, width, height);
        const sx = Math.round(p1.sx);
        const sy = Math.round(p1.sy);
        const sw = Math.round(p2.sx) - sx;
        const sh = Math.round(p2.sy) - sy;
        if (sx + sw < 0 || sy + sh < 0 || sx > width || sy > height) continue;

        g.save();
        g.globalAlpha = layers.tiles && world.tiles.length > 0 ? 0.30 : 0.62;
        g.fillStyle = biomeCartographicColor(c.biome);
        g.fillRect(sx, sy, sw, sh);
        g.globalAlpha = 0.55;
        g.strokeStyle = dark ? '#c9a24b' : '#543018';
        g.lineWidth = 1;
        g.strokeRect(sx + 0.5, sy + 0.5, Math.max(1, sw - 1), Math.max(1, sh - 1));
        g.restore();
      }
    }

    // 5. 圖層 3（可選）：銳利建築施工熱力格框＋數值角標（徹底告別霧狀圓暈）
    if (layers.build && displayCells.length > 0) {
      const maxBuild = Math.max(1, ...displayCells.map((c) => Math.abs(buildMetric === 'net' ? c.net : c.activity)));
      for (const c of displayCells) {
        const val = buildMetric === 'net' ? c.net : c.activity;
        if (val === 0) continue;
        const p1 = worldToScreen(c.cx * cs, c.cz * cs, width, height);
        const p2 = worldToScreen((c.cx + 1) * cs, (c.cz + 1) * cs, width, height);
        const sx = Math.round(p1.sx) + 1;
        const sy = Math.round(p1.sy) + 1;
        const sw = Math.max(2, Math.round(p2.sx) - sx - 1);
        const sh = Math.max(2, Math.round(p2.sy) - sy - 1);
        if (sx + sw < 0 || sy + sh < 0 || sx > width || sy > height) continue;

        const ratio = Math.min(1, Math.log1p(Math.abs(val)) / Math.log1p(maxBuild));
        const isNeg = buildMetric === 'net' && val < 0;
        // 分級離散色階（4 階清楚邊界）
        const alpha = ratio > 0.72 ? 0.44 : (ratio > 0.45 ? 0.32 : (ratio > 0.2 ? 0.22 : 0.14));
        g.fillStyle = isNeg ? `rgba(116, 72, 56, ${alpha})` : `rgba(214, 92, 24, ${alpha})`;
        g.fillRect(sx, sy, sw, sh);

        g.strokeStyle = isNeg ? 'rgba(138, 86, 68, 0.85)' : (ratio > 0.55 ? '#f2a649' : 'rgba(196, 86, 22, 0.78)');
        g.lineWidth = ratio > 0.55 ? 2 : 1.2;
        g.strokeRect(sx + 0.5, sy + 0.5, Math.max(1, sw - 1), Math.max(1, sh - 1));

        // 放大時在格內右上角印出清晰數值角標
        if (sw >= 34 && sh >= 24) {
          g.save();
          g.font = '700 10px "JetBrains Mono", monospace';
          const tag = buildMetric === 'net' ? fmtCompactSigned(val) : fmtNum(val);
          const tw = g.measureText(tag).width + 6;
          g.fillStyle = dark ? 'rgba(24, 18, 13, 0.84)' : 'rgba(250, 244, 230, 0.88)';
          g.fillRect(sx + sw - tw - 2, sy + 2, tw, 13);
          g.fillStyle = isNeg ? (dark ? '#e69b86' : '#803421') : (dark ? '#ffd17a' : '#8a360d');
          g.textAlign = 'right';
          g.textBaseline = 'top';
          g.fillText(tag, sx + sw - 5, sy + 3);
          g.restore();
        }
      }
    }

    // 6. 圖層 4（可選）：點對點銳利交通移動廊道線段（Trails）
    if (layers.trails && world.trails.length > 0) {
      const maxW = Math.max(1, ...world.trails.map((t) => t.weight));
      g.save();
      g.lineCap = 'round';
      for (const tr of world.trails) {
        const pa = worldToScreen(tr.ax, tr.az, width, height);
        const pb = worldToScreen(tr.bx, tr.bz, width, height);
        if (Math.max(pa.sx, pb.sx) < -10 || Math.min(pa.sx, pb.sx) > width + 10) continue;
        if (Math.max(pa.sy, pb.sy) < -10 || Math.min(pa.sy, pb.sy) > height + 10) continue;

        const ratio = Math.min(1, Math.log1p(tr.weight) / Math.log1p(maxW));
        const lw = 1.6 + ratio * 3.8;

        // 外側深色描邊確保在亮色雪地與草地上都清晰銳利
        g.strokeStyle = dark ? 'rgba(18, 14, 10, 0.75)' : 'rgba(250, 244, 230, 0.82)';
        g.lineWidth = lw + 2;
        g.beginPath();
        g.moveTo(pa.sx, pa.sy);
        g.lineTo(pb.sx, pb.sy);
        g.stroke();

        // 內側古地圖青銅航線實線
        g.strokeStyle = dark
          ? `rgba(112, 198, 214, ${0.55 + ratio * 0.4})`
          : `rgba(26, 102, 124, ${0.60 + ratio * 0.35})`;
        g.lineWidth = lw;
        g.beginPath();
        g.moveTo(pa.sx, pa.sy);
        g.lineTo(pb.sx, pb.sy);
        g.stroke();
      }
      g.restore();
    }

    // 7. 圖層 5：開放領地邊界與銳利羊皮紙銘牌
    if (layers.claims) {
      for (const cl of world.publicClaims) {
        const p1 = worldToScreen(cl.minX, cl.minZ, width, height);
        const p2 = worldToScreen(cl.maxX, cl.maxZ, width, height);
        const sx = Math.round(p1.sx);
        const sy = Math.round(p1.sy);
        const rw = Math.max(6, Math.round(p2.sx) - sx);
        const rh = Math.max(6, Math.round(p2.sy) - sy);
        if (sx + rw < 0 || sy + rh < 0 || sx > width || sy > height) continue;

        g.fillStyle = dark ? 'rgba(227, 197, 120, 0.14)' : 'rgba(201, 162, 75, 0.18)';
        g.fillRect(sx, sy, rw, rh);
        // 雙層銳利邊框（深色外框＋黃銅內框，在任何地形上都超高對比）
        g.strokeStyle = 'rgba(28, 18, 10, 0.78)';
        g.lineWidth = 3;
        g.strokeRect(sx + 0.5, sy + 0.5, rw, rh);
        g.strokeStyle = '#f0cc75';
        g.lineWidth = 1.5;
        g.strokeRect(sx + 0.5, sy + 0.5, rw, rh);

        if (camera.scale >= 0.25) {
          drawMapLabel(cl.name, sx + rw / 2, sy - 9, dark, 'claim');
        }
      }
    }

    // 8. 圖層 6：公開纜車路線（高對比雙層鐵道線）
    if (layers.cableways) {
      for (const cw of world.publicCableways) {
        if (!cw.nodes || cw.nodes.length < 2) continue;
        g.save();
        const tracePath = () => {
          g.beginPath();
          cw.nodes.forEach((n, i) => {
            const p = worldToScreen(n.x, n.z, width, height);
            if (i === 0) g.moveTo(p.sx, p.sy);
            else g.lineTo(p.sx, p.sy);
          });
          if (cw.loop) {
            const first = worldToScreen(cw.nodes[0].x, cw.nodes[0].z, width, height);
            g.lineTo(first.sx, first.sy);
          }
        };
        g.strokeStyle = 'rgba(30, 18, 10, 0.85)';
        g.lineWidth = 4.2;
        tracePath();
        g.stroke();

        g.strokeStyle = '#f4c86a';
        g.lineWidth = 2.2;
        g.setLineDash([7, 4]);
        tracePath();
        g.stroke();
        g.restore();

        for (const n of cw.nodes) {
          const p = worldToScreen(n.x, n.z, width, height);
          const isStation = n.type === 'STATION';
          g.beginPath();
          g.arc(p.sx, p.sy, isStation ? 5 : 2.8, 0, Math.PI * 2);
          g.fillStyle = isStation ? '#faf4e6' : '#f4c86a';
          g.fill();
          g.strokeStyle = '#3b2314';
          g.lineWidth = 1.8;
          g.stroke();
        }
      }
    }

    // 9. 圖層 7：公開地標與公開傳送門
    if (layers.landmarks) {
      for (const wp of world.publicWarps) {
        const p = worldToScreen(wp.x, wp.z, width, height);
        if (p.sx < -20 || p.sy < -20 || p.sx > width + 20 || p.sy > height + 20) continue;
        drawDiamondPin(p.sx, p.sy, 6, '#d95426', '#faf4e6');
        if (camera.scale >= 0.3) {
          drawMapLabel(wp.name, p.sx, p.sy + 16, dark, 'warp');
        }
      }
      for (const pt of world.publicPortals) {
        for (const n of pt.nodes) {
          if (n.world !== world.world) continue;
          const p = worldToScreen(n.x, n.z, width, height);
          drawDiamondPin(p.sx, p.sy, 6.5, '#7e5be0', '#faf4e6');
          if (camera.scale >= 0.3) {
            drawMapLabel(pt.name, p.sx, p.sy + 16, dark, 'portal');
          }
        }
      }
    }

    // 10. 羅盤玫瑰與比例尺
    drawCompassRose(width - 42, 46, dark);
    drawScaleBar(16, height - 18, dark);
  }

  function drawGraticule(width, height, dark) {
    const rawStep = 128 / camera.scale;
    const steps = [64, 128, 256, 512, 1024, 2048, 4096];
    const step = steps.find((s) => s >= rawStep) || 4096;

    const topLeft = screenToWorld(0, 0, width, height);
    const botRight = screenToWorld(width, height, width, height);
    const startX = Math.floor(topLeft.wx / step) * step;
    const startZ = Math.floor(topLeft.wz / step) * step;

    g.strokeStyle = dark ? 'rgba(227, 197, 120, 0.14)' : 'rgba(59, 43, 30, 0.16)';
    g.lineWidth = 1;
    g.font = '600 10px "JetBrains Mono", monospace';
    g.fillStyle = dark ? 'rgba(242, 232, 212, 0.72)' : 'rgba(59, 43, 30, 0.78)';

    for (let x = startX; x <= botRight.wx; x += step) {
      const p = worldToScreen(x, 0, width, height);
      const sx = Math.round(p.sx) + 0.5;
      g.beginPath();
      g.moveTo(sx, 0);
      g.lineTo(sx, height);
      g.stroke();
      g.fillText(`${x}`, sx + 4, 14);
    }
    for (let z = startZ; z <= botRight.wz; z += step) {
      const p = worldToScreen(0, z, width, height);
      const sy = Math.round(p.sy) + 0.5;
      g.beginPath();
      g.moveTo(0, sy);
      g.lineTo(width, sy);
      g.stroke();
      g.fillText(`${z}`, 6, sy - 4);
    }

    // 原點十字準星
    const origin = worldToScreen(0, 0, width, height);
    const ox = Math.round(origin.sx) + 0.5;
    const oy = Math.round(origin.sy) + 0.5;
    g.strokeStyle = '#f0cc75';
    g.lineWidth = 1.5;
    g.beginPath();
    g.moveTo(ox - 8, oy);
    g.lineTo(ox + 8, oy);
    g.moveTo(ox, oy - 8);
    g.lineTo(ox, oy + 8);
    g.stroke();
  }

  function drawDiamondPin(sx, sy, r, fill, stroke) {
    g.save();
    g.beginPath();
    g.moveTo(sx, sy - r);
    g.lineTo(sx + r, sy);
    g.lineTo(sx, sy + r);
    g.lineTo(sx - r, sy);
    g.closePath();
    g.fillStyle = fill;
    g.fill();
    g.strokeStyle = stroke;
    g.lineWidth = 1.8;
    g.stroke();
    g.restore();
  }

  function drawMapLabel(text, x, y, dark, kind) {
    g.save();
    g.font = '600 11px "Noto Sans TC", sans-serif';
    const w = Math.ceil(g.measureText(text).width) + 12;
    const h = 18;
    const bx = Math.round(x - w / 2) + 0.5;
    const by = Math.round(y - h / 2) + 0.5;
    g.fillStyle = dark ? 'rgba(24, 18, 13, 0.90)' : 'rgba(250, 244, 230, 0.94)';
    g.strokeStyle = kind === 'claim' ? '#c9a24b' : '#8c5a35';
    g.lineWidth = 1.2;
    g.beginPath();
    g.roundRect(bx, by, w, h, 4);
    g.fill();
    g.stroke();
    g.fillStyle = dark ? '#faf4e6' : '#1e1611';
    g.textAlign = 'center';
    g.textBaseline = 'middle';
    g.fillText(text, Math.round(x), Math.round(y) + 0.5);
    g.restore();
  }

  function drawCompassRose(cx, cy, dark) {
    g.save();
    g.translate(cx, cy);
    g.fillStyle = dark ? 'rgba(24, 18, 13, 0.72)' : 'rgba(250, 244, 230, 0.78)';
    g.beginPath();
    g.arc(0, 0, 20, 0, Math.PI * 2);
    g.fill();
    g.strokeStyle = dark ? '#e3c578' : '#6b4226';
    g.lineWidth = 1.3;
    g.stroke();

    g.fillStyle = dark ? '#e3c578' : '#6b4226';
    g.beginPath();
    g.moveTo(0, -15);
    g.lineTo(4.5, 0);
    g.lineTo(-4.5, 0);
    g.closePath();
    g.fill();

    g.fillStyle = dark ? 'rgba(212, 196, 171, 0.35)' : 'rgba(140, 90, 53, 0.3)';
    g.beginPath();
    g.moveTo(0, 15);
    g.lineTo(4.5, 0);
    g.lineTo(-4.5, 0);
    g.closePath();
    g.fill();

    g.font = '700 10px "Noto Serif TC", serif';
    g.fillStyle = dark ? '#e3c578' : '#4a2e1b';
    g.textAlign = 'center';
    g.fillText('北', 0, -23);
    g.restore();
  }

  function drawScaleBar(x, y, dark) {
    const blocks = [32, 64, 128, 256, 512, 1024].find((b) => b * camera.scale >= 56) || 1024;
    const px = Math.min(160, Math.round(blocks * camera.scale));
    g.save();
    g.fillStyle = dark ? 'rgba(24, 18, 13, 0.78)' : 'rgba(250, 244, 230, 0.84)';
    g.fillRect(x - 6, y - 22, px + 12, 26);
    g.strokeStyle = dark ? '#e3c578' : '#4a2e1b';
    g.lineWidth = 2;
    g.beginPath();
    g.moveTo(x, y - 6);
    g.lineTo(x, y);
    g.lineTo(x + px, y);
    g.lineTo(x + px, y - 6);
    g.stroke();
    g.font = '700 10px "JetBrains Mono", monospace';
    g.fillStyle = dark ? '#faf4e6' : '#2c1e14';
    g.textAlign = 'center';
    g.fillText(`${blocks} 格`, x + px / 2, y - 9);
    g.restore();
  }

  // ==================== 滑鼠／觸控互動與懸停資訊 ====================
  function hitTestFeature(sx, sy, width, height) {
    const world = getActiveWorld();
    if (!world || !snapshot) return null;

    if (layers.landmarks) {
      for (const wp of world.publicWarps) {
        const p = worldToScreen(wp.x, wp.z, width, height);
        if (Math.hypot(sx - p.sx, sy - p.sy) <= 10) {
          return {
            title: `公開地標 · ${wp.name}`,
            lines: [
              wp.owner ? `建立者：${wp.owner}` : null,
              `座標：(${wp.x}, ${wp.y}, ${wp.z})`,
              `累計傳送：${fmtNum(wp.uses)} 次`,
            ].filter(Boolean),
          };
        }
      }
      for (const pt of world.publicPortals) {
        for (const n of pt.nodes) {
          if (n.world !== world.world) continue;
          const p = worldToScreen(n.x, n.z, width, height);
          if (Math.hypot(sx - p.sx, sy - p.sy) <= 10) {
            return {
              title: `公開傳送門 · ${pt.name}`,
              lines: [
                pt.owner ? `建立者：${pt.owner}` : null,
                `座標：(${n.x}, ${n.y}, ${n.z})`,
                `累計穿越：${fmtNum(pt.uses)} 次`,
              ].filter(Boolean),
            };
          }
        }
      }
    }

    if (layers.claims) {
      const { wx, wz } = screenToWorld(sx, sy, width, height);
      for (const cl of world.publicClaims) {
        if (wx >= cl.minX && wx <= cl.maxX && wz >= cl.minZ && wz <= cl.maxZ) {
          return {
            title: `開放領地 · ${cl.name}`,
            lines: [
              cl.owner ? `領主：${cl.owner}` : null,
              cl.description || null,
              `累計造訪：${fmtNum(cl.visits)} 人次 · 面積 ${fmtNum(cl.area)} 格²`,
            ].filter(Boolean),
          };
        }
      }
    }

    const { wx, wz } = screenToWorld(sx, sy, width, height);
    const cs = snapshot.cellSize;
    const cx = Math.floor(wx / cs);
    const cz = Math.floor(wz / cs);
    const cells = getActiveCellsForDisplay(world);
    const hit = cells.find((c) => c.cx === cx && c.cz === cz);
    if (hit) {
      return {
        title: `區域格 (${hit.cx}, ${hit.cz}) · ${hit.biomeLabel}`,
        lines: [
          `中心約 (${hit.x}, ${hit.z})｜統計粒度 ${cs}×${cs} 格`,
          `建築放 ${fmtNum(hit.placed)} / 拆 ${fmtNum(hit.broken)}（淨 ${fmtSigned(hit.net)}）`,
          `移動熱度：${fmtNum(hit.travel)}`,
        ],
      };
    }
    return null;
  }

  canvas.addEventListener('pointerdown', (e) => {
    camera.dragging = true;
    camera.lastX = e.clientX;
    camera.lastY = e.clientY;
    canvas.setPointerCapture(e.pointerId);
    canvas.style.cursor = 'grabbing';
  });

  canvas.addEventListener('pointermove', (e) => {
    const rect = canvasWrap.getBoundingClientRect();
    const sx = e.clientX - rect.left;
    const sy = e.clientY - rect.top;

    if (camera.dragging) {
      const dx = e.clientX - camera.lastX;
      const dy = e.clientY - camera.lastY;
      camera.lastX = e.clientX;
      camera.lastY = e.clientY;
      camera.cx -= dx / camera.scale;
      camera.cz -= dy / camera.scale;
      tooltipEl.hidden = true;
      drawMap();
      return;
    }

    const { wx, wz } = screenToWorld(sx, sy, rect.width, rect.height);
    coordsEl.textContent = `X: ${Math.round(wx)} · Z: ${Math.round(wz)} · ${camera.scale.toFixed(2)}x`;

    hoveredFeature = hitTestFeature(sx, sy, rect.width, rect.height);
    if (hoveredFeature) {
      tooltipEl.innerHTML = `
        <div class="atlas-tip-title">${esc(hoveredFeature.title)}</div>
        ${hoveredFeature.lines.map((l) => `<div class="atlas-tip-line">${esc(l)}</div>`).join('')}
      `;
      tooltipEl.hidden = false;
      const left = Math.min(rect.width - 235, sx + 14);
      const top = Math.min(rect.height - 96, sy + 14);
      tooltipEl.style.left = `${Math.max(8, left)}px`;
      tooltipEl.style.top = `${Math.max(8, top)}px`;
    } else {
      tooltipEl.hidden = true;
    }
  });

  canvas.addEventListener('pointerup', (e) => {
    camera.dragging = false;
    try { canvas.releasePointerCapture(e.pointerId); } catch {}
    canvas.style.cursor = 'grab';
  });

  canvas.addEventListener('pointerleave', () => {
    camera.dragging = false;
    tooltipEl.hidden = true;
    canvas.style.cursor = 'grab';
  });

  canvas.addEventListener('wheel', (e) => {
    e.preventDefault();
    const rect = canvasWrap.getBoundingClientRect();
    const sx = e.clientX - rect.left;
    const sy = e.clientY - rect.top;
    const before = screenToWorld(sx, sy, rect.width, rect.height);
    const factor = e.deltaY < 0 ? 1.2 : 1 / 1.2;
    camera.scale = Math.max(0.08, Math.min(6.0, camera.scale * factor));
    const after = screenToWorld(sx, sy, rect.width, rect.height);
    camera.cx += before.wx - after.wx;
    camera.cz += before.wz - after.wz;
    drawMap();
  }, { passive: false });

  // 控制鈕事件
  container.querySelector('#atlas-zoom-in').addEventListener('click', () => {
    camera.scale = Math.min(6.0, camera.scale * 1.3);
    drawMap();
  });
  container.querySelector('#atlas-zoom-out').addEventListener('click', () => {
    camera.scale = Math.max(0.08, camera.scale / 1.3);
    drawMap();
  });
  container.querySelector('#atlas-zoom-1x').addEventListener('click', () => {
    camera.scale = 1.0;
    drawMap();
  });
  container.querySelector('#atlas-zoom-fit').addEventListener('click', () => {
    fitWorldToCanvas();
    drawMap();
  });
  container.querySelector('#atlas-zoom-origin').addEventListener('click', () => {
    camera.cx = 0;
    camera.cz = 0;
    drawMap();
  });

  container.querySelectorAll('.atlas-pill[data-layer]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const key = btn.dataset.layer;
      layers[key] = !layers[key];
      btn.classList.toggle('is-on', layers[key]);
      drawMap();
    });
  });

  container.querySelectorAll('#atlas-build-metric .atlas-mini-btn').forEach((btn) => {
    btn.addEventListener('click', () => {
      buildMetric = btn.dataset.metric;
      container.querySelectorAll('#atlas-build-metric .atlas-mini-btn').forEach((b) =>
        b.classList.toggle('is-active', b === btn)
      );
      if (!layers.build) {
        layers.build = true;
        syncLayerPills();
      }
      drawMap();
    });
  });

  modeCumBtn.addEventListener('click', () => {
    stopPlayback();
    timelineMode = 'cumulative';
    renderTimelineMeta();
    drawMap();
  });
  modeWeekBtn.addEventListener('click', () => {
    timelineMode = 'weekly';
    if (!layers.build) {
      layers.build = true;
      syncLayerPills();
    }
    renderTimelineMeta();
    drawMap();
  });
  playBtn.addEventListener('click', togglePlayback);
  weekSlider.addEventListener('input', () => {
    stopPlayback();
    weekIndex = Number(weekSlider.value) || 0;
    renderTimelineMeta();
    drawMap();
  });

  container.querySelector('#atlas-btn-refresh').addEventListener('click', () => loadLiveOrDemo());

  container.querySelector('#atlas-file-input').addEventListener('change', async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    try {
      const text = await file.text();
      tileCache.clear();
      snapshot = normalizeAtlasSnapshot(JSON.parse(text));
      sourceKind = 'local';
      sourceLabel = `本機檔案預覽：${file.name} · 同步於 ${new Date(snapshot.generatedAtMs).toLocaleString('zh-TW')}`;
      onSnapshotLoaded(true);
      ctx.showToast(`已載入本機快照：${file.name}`);
    } catch (err) {
      ctx.showToast(`無法解析 JSON 檔案：${err?.message || '格式錯誤'}`);
    } finally {
      e.target.value = '';
    }
  });

  container.querySelector('#atlas-btn-source').addEventListener('click', () => {
    const currentSaved = getSavedAtlasUrl();
    ctx.openCustomDialog({
      iconHtml: `<span class="atlas-dialog-glyph">圖</span>`,
      title: '活體拓荒圖誌資料來源設定',
      subHtml: '預設讀取 GitHub 獨立資料分支 <code>atlas-data</code>（完全免費、免開對外 port）',
      bodyHtml: `
        <div class="atlas-source-form">
          <p class="atlas-source-help">若你改採自架 HTTPS 反代或 Cloudflare Tunnel 指向插件內建 HTTP 端點，可於下方填入自訂快照網址；圖磚會自動對應該網址同目錄下的 <code>/tiles/</code>。</p>
          <label class="atlas-input-label" for="atlas-custom-url-input">自訂快照 JSON 網址（選填）</label>
          <input type="url" id="atlas-custom-url-input" class="atlas-text-input" value="${esc(currentSaved)}" placeholder="${esc(DEFAULT_ATLAS_URL)}">
          <div class="atlas-source-form-actions">
            <button type="button" class="atlas-btn atlas-btn-primary" id="atlas-save-source-btn">儲存並重新同步</button>
            <button type="button" class="atlas-btn" id="atlas-reset-source-btn">恢復預設 GitHub 來源</button>
          </div>
        </div>
      `,
      wire(body, close) {
        const input = body.querySelector('#atlas-custom-url-input');
        body.querySelector('#atlas-save-source-btn').addEventListener('click', () => {
          saveCustomAtlasUrl(input.value);
          close();
          loadLiveOrDemo();
        });
        body.querySelector('#atlas-reset-source-btn').addEventListener('click', () => {
          saveCustomAtlasUrl('');
          close();
          loadLiveOrDemo();
        });
      },
    });
  });

  const resizeObs = new ResizeObserver(() => {
    if (!container.hidden) drawMap();
  });
  resizeObs.observe(canvasWrap);

  const metaEl = document.querySelector('meta[name="color-scheme"]');
  if (metaEl) {
    new MutationObserver(() => {
      if (!container.hidden) drawMap();
    }).observe(metaEl, { attributes: true, attributeFilter: ['content'] });
  }

  loadLiveOrDemo();

  return {
    onActivated(overrideUrl = '') {
      if (overrideUrl) {
        loadLiveOrDemo(overrideUrl);
      } else {
        requestAnimationFrame(() => {
          fitWorldToCanvas();
          drawMap();
        });
      }
    },
    reload: loadLiveOrDemo,
  };
}
