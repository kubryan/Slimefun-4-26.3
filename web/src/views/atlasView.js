import {
  DEFAULT_ATLAS_URL,
  buildDemoAtlasSnapshot,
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

/**
 * 建立「伺服器活體拓荒圖誌與熱力地圖（Living Atlas）」古地圖視圖。
 * 採胡桃木＋黃銅＋羊皮紙古航海圖誌美學，支援互動 Canvas 縮放平移、6 大圖層與 12 週時間軸回放。
 */
export function createAtlasView(container, ctx) {
  let snapshot = null;
  let sourceKind = 'loading'; // 'live' | 'local' | 'demo' | 'loading'
  let sourceLabel = '連線讀取中...';
  let activeWorldKey = 'world';

  // 互動狀態
  let timelineMode = 'cumulative'; // 'cumulative' | 'weekly'
  let weekIndex = 11;
  let buildMetric = 'net'; // 'net' | 'activity'
  let playTimer = null;

  const layers = {
    explored: true,
    build: true,
    travel: true,
    cableways: true,
    landmarks: true,
    claims: true,
  };

  // Canvas 視角狀態（世界座標中心點與縮放比例 px / block）
  const camera = {
    cx: 0,
    cz: 0,
    scale: 0.55,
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
              <button type="button" class="atlas-pill is-on" data-layer="explored">探索覆蓋</button>
              <button type="button" class="atlas-pill is-on" data-layer="build">建築熱力</button>
              <button type="button" class="atlas-pill is-on" data-layer="travel">移動廊道</button>
              <button type="button" class="atlas-pill is-on" data-layer="cableways">公開纜車</button>
              <button type="button" class="atlas-pill is-on" data-layer="landmarks">地標與傳送門</button>
              <button type="button" class="atlas-pill is-on" data-layer="claims">開放領地</button>
            </div>
            <div class="atlas-metric-toggle" id="atlas-build-metric">
              <button type="button" class="atlas-mini-btn is-active" data-metric="net" title="放置減去破壞的淨建設量">淨建設</button>
              <button type="button" class="atlas-mini-btn" data-metric="activity" title="放置加上破壞的總施工量">總施工</button>
            </div>
          </div>

          <div class="atlas-canvas-wrap" id="atlas-canvas-wrap">
            <canvas id="atlas-canvas" aria-label="伺服器活體拓荒古地圖畫布"></canvas>
            <div class="atlas-canvas-controls">
              <button type="button" class="atlas-zoom-btn" id="atlas-zoom-in" title="放大">＋</button>
              <button type="button" class="atlas-zoom-btn" id="atlas-zoom-out" title="縮小">－</button>
              <button type="button" class="atlas-zoom-btn" id="atlas-zoom-fit" title="自動縮放至已探索區域">全圖</button>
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
            <span class="atlas-legend-item"><i class="swatch swatch-explored"></i>64×64 已探索格網</span>
            <span class="atlas-legend-item"><i class="swatch swatch-build"></i>建築淨建設熱度</span>
            <span class="atlas-legend-item"><i class="swatch swatch-travel"></i>交通移動廊道</span>
            <span class="atlas-legend-item"><i class="swatch swatch-cableway"></i>公開纜車路線</span>
            <span class="atlas-legend-item"><i class="swatch swatch-claim"></i>開放領地邊界</span>
            <span class="atlas-legend-item"><i class="swatch swatch-warp"></i>公開地標／傳送門</span>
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
          <p class="atlas-panel-note">僅統計設定為公開的領地（排除領地主人，每 30 分鐘去重一次）；點擊項目可直接飛至該領地。</p>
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

  // ==================== 資料載入 ====================
  async function loadLiveOrDemo(overrideUrl = '') {
    stopPlayback();
    const targetUrl = resolveActiveAtlasUrl(overrideUrl);
    sourceKind = 'loading';
    sourceLabel = `連線同步中：${targetUrl}`;
    renderSourceBar();

    try {
      const live = await fetchAtlasSnapshot(targetUrl);
      snapshot = live;
      sourceKind = 'live';
      const syncTime = new Date(live.generatedAtMs).toLocaleString('zh-TW');
      sourceLabel = `即時資料 · 同步於 ${syncTime} · 格網 ${live.cellSize}×${live.cellSize} 格`;
      onSnapshotLoaded(true);
    } catch (err) {
      snapshot = buildDemoAtlasSnapshot();
      sourceKind = 'demo';
      sourceLabel = `目前為示範樣本預覽（遠端尚未就緒：${err?.message || '無資料'}）· 伺服器啟用 github-push 後自動切換正式資料，亦可匯入本機 JSON`;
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

    // 1. 生態域探索圖誌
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
              <span class="atlas-bar-name">${esc(item.label || item.key)}</span>
              <span class="atlas-bar-val">${item.cells} 格 · ${item.sharePercent}%</span>
            </div>
            <div class="atlas-mini-track"><div class="atlas-mini-fill" style="width:${Math.min(100, Math.max(4, item.sharePercent))}%"></div></div>
          </li>
        `).join('')}</ul>`
      : `<p class="atlas-empty">此世界尚無已達隱私門檻的生態域紀錄。</p>`;

    const missingHtml = b.undiscovered.length
      ? `<div class="atlas-undiscovered">
           <div class="atlas-subhead">尚未踏足的空白生態域目標（${b.undiscovered.length} 種）</div>
           <div class="atlas-tag-cloud">${b.undiscovered.slice(0, 16).map((u) => `<span class="atlas-biome-tag">${esc(u.label || u.key)}</span>`).join('')}${b.undiscovered.length > 16 ? `<span class="atlas-biome-tag is-more">+${b.undiscovered.length - 16}</span>` : ''}</div>
         </div>`
      : (isStandardPool ? `<div class="atlas-complete-note">本維度所有標準生態域皆已全數點亮！</div>` : '');

    biomePanel.innerHTML = `${headSummary}${topBiomesHtml}${missingHtml}`;

    // 2. 未開發邊境建議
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

    // 3. 開放領地造訪誌
    if (world.publicClaims.length) {
      claimsList.innerHTML = `<ul class="atlas-entry-list">${world.publicClaims.map((c) => {
        const cx = Math.round((c.minX + c.maxX) / 2);
        const cz = Math.round((c.minZ + c.maxZ) / 2);
        return `
          <li>
            <button type="button" class="atlas-entry-btn" data-focus-x="${cx}" data-focus-z="${cz}" data-focus-scale="1.2">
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

    // 4. 熱門交通廊道誌（纜車 + 地標 + 傳送門）
    const transitItems = [];
    for (const cw of world.publicCableways) {
      const first = cw.nodes[0] || { x: 0, z: 0 };
      const stations = cw.nodes.filter((n) => n.type === 'STATION').length;
      transitItems.push(`
        <li>
          <button type="button" class="atlas-entry-btn" data-focus-x="${first.x}" data-focus-z="${first.z}" data-focus-scale="0.85">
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
          <button type="button" class="atlas-entry-btn" data-focus-x="${wp.x}" data-focus-z="${wp.z}" data-focus-scale="1.2">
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
          <button type="button" class="atlas-entry-btn" data-focus-x="${node.x}" data-focus-z="${node.z}" data-focus-scale="1.2">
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

    // 點擊領地或交通項目聚焦地圖
    container.querySelectorAll('.atlas-entry-btn[data-focus-x]').forEach((btn) => {
      btn.addEventListener('click', () => {
        camera.cx = Number(btn.dataset.focusX) || 0;
        camera.cz = Number(btn.dataset.focusZ) || 0;
        camera.scale = Math.max(camera.scale, Number(btn.dataset.focusScale) || 1.0);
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
      timelineStatus.textContent = `全期間累計 · 探索 ${fmtNum(s.exploredCells)} 格 · 建築淨變動 ${fmtSigned(s.totalNet)} 塊 · 移動熱度 ${fmtNum(s.totalTravel)}`;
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
    if (weekIndex >= world.weekly.length - 1) {
      weekIndex = 0;
    }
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

  // ==================== Canvas 古地圖繪製引擎 ====================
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

    let minX = Infinity, maxX = -Infinity, minZ = Infinity, maxZ = -Infinity;
    const includePoint = (x, z) => {
      if (x < minX) minX = x;
      if (x > maxX) maxX = x;
      if (z < minZ) minZ = z;
      if (z > maxZ) maxZ = z;
    };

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
      camera.scale = 0.55;
      return;
    }

    const spanX = Math.max(256, maxX - minX);
    const spanZ = Math.max(256, maxZ - minZ);
    camera.cx = (minX + maxX) / 2;
    camera.cz = (minZ + maxZ) / 2;
    const pad = 0.78;
    camera.scale = Math.max(0.06, Math.min(2.6, Math.min((width * pad) / spanX, (height * pad) / spanZ)));
  }

  function getActiveCellsForDisplay(world) {
    if (timelineMode === 'cumulative') {
      return world.cells;
    }
    const wk = world.weekly[weekIndex];
    if (!wk) return [];
    // 用累計格網的生態域名稱補齊單週資料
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

    // 1. 羊皮紙／燭光胡桃木古地圖底圖
    g.fillStyle = dark ? '#1f1711' : '#f4e9cf';
    g.fillRect(0, 0, width, height);

    // 邊角古地圖暗暈
    const vig = g.createRadialGradient(width / 2, height / 2, Math.min(width, height) * 0.25, width / 2, height / 2, Math.max(width, height) * 0.75);
    vig.addColorStop(0, 'rgba(0,0,0,0)');
    vig.addColorStop(1, dark ? 'rgba(0,0,0,0.42)' : 'rgba(107, 66, 38, 0.14)');
    g.fillStyle = vig;
    g.fillRect(0, 0, width, height);

    if (!world || !snapshot) return;
    const cs = snapshot.cellSize;

    // 2. 動態經緯格線（Graticule）
    drawGraticule(width, height, dark);

    const displayCells = getActiveCellsForDisplay(world);
    const maxBuild = Math.max(
      1,
      ...displayCells.map((c) => (buildMetric === 'net' ? Math.max(0, c.net) : c.activity))
    );
    const maxTravel = Math.max(1, ...displayCells.map((c) => c.travel));

    // 3. 圖層 1：64×64 探索覆蓋雲
    if (layers.explored) {
      for (const c of displayCells) {
        const p1 = worldToScreen(c.cx * cs, c.cz * cs, width, height);
        const sizePx = cs * camera.scale;
        if (p1.sx + sizePx < 0 || p1.sy + sizePx < 0 || p1.sx > width || p1.sy > height) continue;
        g.fillStyle = dark ? 'rgba(124, 158, 108, 0.18)' : 'rgba(90, 128, 72, 0.17)';
        g.fillRect(p1.sx, p1.sy, sizePx, sizePx);
        g.strokeStyle = dark ? 'rgba(201, 162, 75, 0.14)' : 'rgba(107, 66, 38, 0.12)';
        g.lineWidth = 0.75;
        g.strokeRect(p1.sx, p1.sy, sizePx, sizePx);
      }
    }

    // 4. 圖層 2：建築施工熱力（淨建設／總活躍）
    if (layers.build) {
      for (const c of displayCells) {
        const val = buildMetric === 'net' ? c.net : c.activity;
        if (val === 0) continue;
        const p = worldToScreen(c.x, c.z, width, height);
        const r = Math.max(8, cs * camera.scale * 0.72);
        if (p.sx + r < 0 || p.sy + r < 0 || p.sx - r > width || p.sy - r > height) continue;

        const ratio = Math.min(1, Math.log1p(Math.abs(val)) / Math.log1p(maxBuild));
        const rad = g.createRadialGradient(p.sx, p.sy, 1, p.sx, p.sy, r);
        if (buildMetric === 'net' && val < 0) {
          // 淨拆毀／開採區：柔和石板赭色
          rad.addColorStop(0, `rgba(130, 88, 66, ${0.18 + ratio * 0.42})`);
          rad.addColorStop(1, 'rgba(130, 88, 66, 0)');
        } else {
          // 淨建設／施工熱區：暖琥珀鎏金
          rad.addColorStop(0, `rgba(196, 86, 22, ${0.22 + ratio * 0.56})`);
          rad.addColorStop(0.55, `rgba(218, 148, 46, ${0.14 + ratio * 0.34})`);
          rad.addColorStop(1, 'rgba(218, 148, 46, 0)');
        }
        g.fillStyle = rad;
        g.beginPath();
        g.arc(p.sx, p.sy, r, 0, Math.PI * 2);
        g.fill();
      }
    }

    // 5. 圖層 3：低頻交通移動廊道熱度
    if (layers.travel) {
      for (const c of displayCells) {
        if (c.travel <= 0) continue;
        const p = worldToScreen(c.x, c.z, width, height);
        const r = Math.max(6, cs * camera.scale * 0.52);
        if (p.sx + r < 0 || p.sy + r < 0 || p.sx - r > width || p.sy - r > height) continue;
        const ratio = Math.min(1, Math.log1p(c.travel) / Math.log1p(maxTravel));
        const rad = g.createRadialGradient(p.sx, p.sy, 1, p.sx, p.sy, r);
        rad.addColorStop(0, dark ? `rgba(116, 179, 198, ${0.16 + ratio * 0.45})` : `rgba(38, 102, 122, ${0.14 + ratio * 0.42})`);
        rad.addColorStop(1, 'rgba(38, 102, 122, 0)');
        g.fillStyle = rad;
        g.beginPath();
        g.arc(p.sx, p.sy, r, 0, Math.PI * 2);
        g.fill();
      }
    }

    // 6. 圖層 4：開放領地邊界與羊皮紙銘牌
    if (layers.claims) {
      for (const cl of world.publicClaims) {
        const p1 = worldToScreen(cl.minX, cl.minZ, width, height);
        const p2 = worldToScreen(cl.maxX, cl.maxZ, width, height);
        const rw = Math.max(6, p2.sx - p1.sx);
        const rh = Math.max(6, p2.sy - p1.sy);
        if (p1.sx + rw < 0 || p1.sy + rh < 0 || p1.sx > width || p1.sy > height) continue;

        g.fillStyle = dark ? 'rgba(201, 162, 75, 0.16)' : 'rgba(138, 92, 34, 0.14)';
        g.fillRect(p1.sx, p1.sy, rw, rh);
        g.strokeStyle = dark ? '#e3c578' : '#7a4d19';
        g.lineWidth = 1.6;
        g.strokeRect(p1.sx, p1.sy, rw, rh);

        if (camera.scale >= 0.25) {
          drawMapLabel(cl.name, p1.sx + rw / 2, p1.sy - 6, dark, 'claim');
        }
      }
    }

    // 7. 圖層 5：公開纜車路線
    if (layers.cableways) {
      for (const cw of world.publicCableways) {
        if (!cw.nodes || cw.nodes.length < 2) continue;
        g.save();
        g.strokeStyle = dark ? '#f2c166' : '#8a4612';
        g.lineWidth = 2.4;
        g.setLineDash([7, 4]);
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
        g.stroke();
        g.restore();

        for (const n of cw.nodes) {
          const p = worldToScreen(n.x, n.z, width, height);
          const isStation = n.type === 'STATION';
          g.beginPath();
          g.arc(p.sx, p.sy, isStation ? 4.8 : 2.6, 0, Math.PI * 2);
          g.fillStyle = isStation ? (dark ? '#ffe082' : '#faf4e6') : (dark ? '#c9a24b' : '#8a4612');
          g.fill();
          g.strokeStyle = dark ? '#4a2e1b' : '#543018';
          g.lineWidth = 1.6;
          g.stroke();
        }
      }
    }

    // 8. 圖層 6：公開地標與公開傳送門
    if (layers.landmarks) {
      for (const wp of world.publicWarps) {
        const p = worldToScreen(wp.x, wp.z, width, height);
        if (p.sx < -20 || p.sy < -20 || p.sx > width + 20 || p.sy > height + 20) continue;
        drawDiamondPin(p.sx, p.sy, 5.5, dark ? '#f2a649' : '#943118', dark ? '#1c1510' : '#faf4e6');
        if (camera.scale >= 0.32) {
          drawMapLabel(wp.name, p.sx, p.sy + 15, dark, 'warp');
        }
      }
      for (const pt of world.publicPortals) {
        for (const n of pt.nodes) {
          if (n.world !== world.world) continue;
          const p = worldToScreen(n.x, n.z, width, height);
          drawDiamondPin(p.sx, p.sy, 6.2, dark ? '#9a84e8' : '#54388e', dark ? '#1c1510' : '#faf4e6');
          if (camera.scale >= 0.32) {
            drawMapLabel(pt.name, p.sx, p.sy + 15, dark, 'portal');
          }
        }
      }
    }

    // 9. 古地圖飾框、羅盤玫瑰與比例尺
    drawCompassRose(width - 42, 46, dark);
    drawScaleBar(16, height - 18, dark);
  }

  function drawGraticule(width, height, dark) {
    const rawStep = 120 / camera.scale;
    const steps = [64, 128, 256, 512, 1024, 2048, 4096];
    const step = steps.find((s) => s >= rawStep) || 4096;

    const topLeft = screenToWorld(0, 0, width, height);
    const botRight = screenToWorld(width, height, width, height);
    const startX = Math.floor(topLeft.wx / step) * step;
    const startZ = Math.floor(topLeft.wz / step) * step;

    g.strokeStyle = dark ? 'rgba(201, 162, 75, 0.12)' : 'rgba(107, 66, 38, 0.12)';
    g.lineWidth = 1;
    g.font = '500 10px "JetBrains Mono", monospace';
    g.fillStyle = dark ? 'rgba(212, 196, 171, 0.55)' : 'rgba(89, 70, 53, 0.65)';

    for (let x = startX; x <= botRight.wx; x += step) {
      const p = worldToScreen(x, 0, width, height);
      g.beginPath();
      g.moveTo(p.sx, 0);
      g.lineTo(p.sx, height);
      g.stroke();
      g.fillText(`${x}`, p.sx + 4, 14);
    }
    for (let z = startZ; z <= botRight.wz; z += step) {
      const p = worldToScreen(0, z, width, height);
      g.beginPath();
      g.moveTo(0, p.sy);
      g.lineTo(width, p.sy);
      g.stroke();
      g.fillText(`${z}`, 6, p.sy - 4);
    }

    // 原點十字準星
    const origin = worldToScreen(0, 0, width, height);
    g.strokeStyle = dark ? 'rgba(227, 197, 120, 0.45)' : 'rgba(107, 66, 38, 0.45)';
    g.lineWidth = 1.2;
    g.beginPath();
    g.moveTo(origin.sx - 8, origin.sy);
    g.lineTo(origin.sx + 8, origin.sy);
    g.moveTo(origin.sx, origin.sy - 8);
    g.lineTo(origin.sx, origin.sy + 8);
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
    g.lineWidth = 1.5;
    g.stroke();
    g.restore();
  }

  function drawMapLabel(text, x, y, dark, kind) {
    g.save();
    g.font = '600 11px "Noto Sans TC", sans-serif';
    const w = g.measureText(text).width + 10;
    const h = 17;
    g.fillStyle = dark ? 'rgba(28, 21, 16, 0.85)' : 'rgba(250, 244, 230, 0.9)';
    g.strokeStyle = kind === 'claim'
      ? (dark ? '#c9a24b' : '#8c5a35')
      : (dark ? '#6e523a' : '#ad8a4e');
    g.lineWidth = 1;
    g.beginPath();
    g.roundRect(x - w / 2, y - h / 2, w, h, 4);
    g.fill();
    g.stroke();
    g.fillStyle = dark ? '#f2e8d4' : '#2c1e14';
    g.textAlign = 'center';
    g.textBaseline = 'middle';
    g.fillText(text, x, y + 0.5);
    g.restore();
  }

  function drawCompassRose(cx, cy, dark) {
    g.save();
    g.translate(cx, cy);
    g.strokeStyle = dark ? 'rgba(227, 197, 120, 0.65)' : 'rgba(107, 66, 38, 0.6)';
    g.lineWidth = 1.2;
    g.beginPath();
    g.arc(0, 0, 18, 0, Math.PI * 2);
    g.stroke();

    // 北指針（實心黃銅／胡桃木）
    g.fillStyle = dark ? '#e3c578' : '#6b4226';
    g.beginPath();
    g.moveTo(0, -16);
    g.lineTo(4.5, 0);
    g.lineTo(-4.5, 0);
    g.closePath();
    g.fill();

    // 南指針
    g.fillStyle = dark ? 'rgba(212, 196, 171, 0.35)' : 'rgba(140, 90, 53, 0.3)';
    g.beginPath();
    g.moveTo(0, 16);
    g.lineTo(4.5, 0);
    g.lineTo(-4.5, 0);
    g.closePath();
    g.fill();

    g.font = '700 10px "Noto Serif TC", serif';
    g.fillStyle = dark ? '#e3c578' : '#4a2e1b';
    g.textAlign = 'center';
    g.fillText('北', 0, -21);
    g.restore();
  }

  function drawScaleBar(x, y, dark) {
    const blocks = [64, 128, 256, 512, 1024].find((b) => b * camera.scale >= 56) || 1024;
    const px = Math.min(160, Math.round(blocks * camera.scale));
    g.save();
    g.strokeStyle = dark ? '#e3c578' : '#543018';
    g.lineWidth = 2;
    g.beginPath();
    g.moveTo(x, y - 5);
    g.lineTo(x, y);
    g.lineTo(x + px, y);
    g.lineTo(x + px, y - 5);
    g.stroke();
    g.font = '600 10px "JetBrains Mono", monospace';
    g.fillStyle = dark ? '#f2e8d4' : '#3b2b1e';
    g.fillText(`${blocks} 格`, x + px / 2 - 14, y - 8);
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
          `中心約 (${hit.x}, ${hit.z})｜粗粒度 ${cs}×${cs} 格`,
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
    coordsEl.textContent = `X: ${Math.round(wx)} · Z: ${Math.round(wz)}`;

    hoveredFeature = hitTestFeature(sx, sy, rect.width, rect.height);
    if (hoveredFeature) {
      tooltipEl.innerHTML = `
        <div class="atlas-tip-title">${esc(hoveredFeature.title)}</div>
        ${hoveredFeature.lines.map((l) => `<div class="atlas-tip-line">${esc(l)}</div>`).join('')}
      `;
      tooltipEl.hidden = false;
      const left = Math.min(rect.width - 230, sx + 14);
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
    const factor = e.deltaY < 0 ? 1.18 : 1 / 1.18;
    camera.scale = Math.max(0.05, Math.min(4.0, camera.scale * factor));
    const after = screenToWorld(sx, sy, rect.width, rect.height);
    camera.cx += before.wx - after.wx;
    camera.cz += before.wz - after.wz;
    drawMap();
  }, { passive: false });

  // 控制鈕事件
  container.querySelector('#atlas-zoom-in').addEventListener('click', () => {
    camera.scale = Math.min(4.0, camera.scale * 1.28);
    drawMap();
  });
  container.querySelector('#atlas-zoom-out').addEventListener('click', () => {
    camera.scale = Math.max(0.05, camera.scale / 1.28);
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

  // 資料來源按鈕
  container.querySelector('#atlas-btn-refresh').addEventListener('click', () => loadLiveOrDemo());

  container.querySelector('#atlas-file-input').addEventListener('change', async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    try {
      const text = await file.text();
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
          <p class="atlas-source-help">若你改採自架 HTTPS 反代或 Cloudflare Tunnel 指向插件內建 HTTP 端點，可於下方填入自訂快照網址；留空即恢復預設 GitHub Raw 位址。</p>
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

  // 視窗尺寸與明暗主題切換重繪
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

  // 初始載入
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
