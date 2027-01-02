/**
 * Living Atlas (伺服器活體拓荒圖誌) 資料載入、高清圖磚索引正規化與示範樣本模組。
 * 預設從 GitHub 獨立資料分支 `atlas-data` 讀取 `atlas-snapshot.json` 與 `tiles/<world>/<tx>_<tz>.png`（$0 免費）。
 */

export const DEFAULT_ATLAS_URL =
  'https://raw.githubusercontent.com/kubryan/Slimefun-4-26.3/atlas-data/atlas-snapshot.json';

const STORAGE_CUSTOM_URL_KEY = 'sfu-atlas-custom-url';

export function getSavedAtlasUrl() {
  try {
    const saved = localStorage.getItem(STORAGE_CUSTOM_URL_KEY);
    return saved && saved.trim() ? saved.trim() : '';
  } catch {
    return '';
  }
}

export function saveCustomAtlasUrl(url) {
  try {
    const clean = (url || '').trim();
    if (!clean) {
      localStorage.removeItem(STORAGE_CUSTOM_URL_KEY);
    } else {
      localStorage.setItem(STORAGE_CUSTOM_URL_KEY, clean);
    }
  } catch {}
}

export function resolveActiveAtlasUrl(overrideUrl = '') {
  if (overrideUrl && overrideUrl.trim()) return overrideUrl.trim();
  const saved = getSavedAtlasUrl();
  if (saved) return saved;
  return DEFAULT_ATLAS_URL;
}

export function deriveTilesBaseUrl(snapshotUrl, explicitBase = '') {
  if (snapshotUrl && snapshotUrl.trim()) {
    try {
      const u = new URL(snapshotUrl, window.location.href);
      const cleanPath = u.pathname.replace(/\/[^/]*$/, '');
      return `${u.origin}${cleanPath}/tiles`;
    } catch {}
  }
  if (explicitBase && explicitBase.trim()) {
    return explicitBase.trim().replace(/\/+$/, '');
  }
  return 'https://raw.githubusercontent.com/kubryan/Slimefun-4-26.3/atlas-data/tiles';
}

/**
 * 依生態域鍵回傳古地圖風格的清晰色票（供生態域格網與無圖磚區域使用）。
 */
export function biomeCartographicColor(biomeKey) {
  const b = String(biomeKey || '').toLowerCase();
  if (b.includes('ocean') || b.includes('river')) return '#3b7ea1';
  if (b.includes('cherry')) return '#d989a7';
  if (b.includes('desert') || b.includes('beach')) return '#d8c284';
  if (b.includes('badlands')) return '#b85c32';
  if (b.includes('snow') || b.includes('frozen') || b.includes('ice') || b.includes('grove')) return '#d8e4e8';
  if (b.includes('peak') || b.includes('stony') || b.includes('windswept')) return '#8e8a82';
  if (b.includes('savanna')) return '#b3a34a';
  if (b.includes('swamp') || b.includes('mangrove')) return '#556e45';
  if (b.includes('pale_garden')) return '#7f8780';
  if (b.includes('dark_forest')) return '#3e5e2e';
  if (b.includes('taiga')) return '#4b6e52';
  if (b.includes('jungle')) return '#3e9432';
  if (b.includes('crimson')) return '#8a2b34';
  if (b.includes('warped')) return '#2b7d75';
  if (b.includes('soul_sand')) return '#5c4638';
  if (b.includes('basalt')) return '#555359';
  if (b.includes('nether')) return '#733131';
  if (b.includes('end')) return '#cfc98f';
  if (b.includes('moon') || b.includes('mars') || b.includes('galactifun')) return '#9e8f84';
  return '#6e9c4c';
}

/**
 * 驗證並正規化快照結構（相容 schemaVersion 1 與 2），確保零 NaN / undefined。
 */
export function normalizeAtlasSnapshot(raw, sourceUrl = '') {
  if (!raw || typeof raw !== 'object' || !Array.isArray(raw.worlds)) {
    throw new Error('快照 JSON 缺少有效的 worlds 陣列');
  }
  const cellSize = Number(raw.cellSize) > 0 ? Number(raw.cellSize) : 64;
  const tileSize = Number(raw.tileSize) > 0 ? Number(raw.tileSize) : 256;
  const weeks = Array.isArray(raw.weeks) ? raw.weeks.map(String) : [];
  const tilesBaseUrl = deriveTilesBaseUrl(sourceUrl, raw.tilesBaseUrl);

  const worlds = raw.worlds.map((w) => {
    const cells = Array.isArray(w.cells)
      ? w.cells.map((c) => ({
          cx: Number(c.cx) || 0,
          cz: Number(c.cz) || 0,
          x: Number(c.x) || (Number(c.cx) || 0) * cellSize + cellSize / 2,
          z: Number(c.z) || (Number(c.cz) || 0) * cellSize + cellSize / 2,
          biome: String(c.biome || 'unknown'),
          biomeLabel: String(c.biomeLabel || c.biome || '未知生態域'),
          placed: Number(c.placed) || 0,
          broken: Number(c.broken) || 0,
          net: Number(c.net) || 0,
          activity: Number(c.activity) || 0,
          walk: Number(c.walk) || 0,
          vehicle: Number(c.vehicle) || 0,
          elytra: Number(c.elytra) || 0,
          travel: Number(c.travel) || 0,
        }))
      : [];

    const tiles = Array.isArray(w.tiles)
      ? w.tiles.map((t) => ({
          tx: Number(t.tx) || 0,
          tz: Number(t.tz) || 0,
          rev: Number(t.rev) || 1,
        }))
      : [];

    const trails = Array.isArray(w.trails)
      ? w.trails.map((tr) => ({
          ax: Number(tr.ax) || 0,
          az: Number(tr.az) || 0,
          bx: Number(tr.bx) || 0,
          bz: Number(tr.bz) || 0,
          weight: Number(tr.weight) || 1,
        }))
      : [];

    const weekly = Array.isArray(w.weekly)
      ? w.weekly.map((wk) => ({
          week: String(wk.week || ''),
          placed: Number(wk.placed) || 0,
          broken: Number(wk.broken) || 0,
          net: Number(wk.net) || 0,
          activity: Number(wk.activity) || 0,
          travel: Number(wk.travel) || 0,
          activeCells: Number(wk.activeCells) || 0,
          cells: Array.isArray(wk.cells)
            ? wk.cells.map((c) => ({
                cx: Number(c.cx) || 0,
                cz: Number(c.cz) || 0,
                placed: Number(c.placed) || 0,
                broken: Number(c.broken) || 0,
                net: Number(c.net) || 0,
                activity: Number(c.activity) || 0,
                travel: Number(c.travel) || 0,
              }))
            : [],
        }))
      : [];

    const biomes = w.biomes || {};
    const summary = w.summary || {};
    const worldKey = String(w.world || 'world');

    return {
      world: worldKey,
      tileFolder: String(w.tileFolder || worldKey.replace(/[^A-Za-z0-9._-]/g, '_')),
      displayName: String(w.displayName || worldKey || '主世界'),
      category: String(w.category || 'OVERWORLD'),
      summary: {
        exploredCells: Number(summary.exploredCells) || cells.length,
        tileCount: Number(summary.tileCount) || tiles.length,
        totalPlaced: Number(summary.totalPlaced) || 0,
        totalBroken: Number(summary.totalBroken) || 0,
        totalNet: Number(summary.totalNet) || 0,
        totalTravel: Number(summary.totalTravel) || 0,
        publicClaimCount: Number(summary.publicClaimCount) || (Array.isArray(w.publicClaims) ? w.publicClaims.length : 0),
        publicCablewayCount: Number(summary.publicCablewayCount) || (Array.isArray(w.publicCableways) ? w.publicCableways.length : 0),
        publicPortalCount: Number(summary.publicPortalCount) || (Array.isArray(w.publicPortals) ? w.publicPortals.length : 0),
        publicWarpCount: Number(summary.publicWarpCount) || (Array.isArray(w.publicWarps) ? w.publicWarps.length : 0),
      },
      biomes: {
        poolSize: Number(biomes.poolSize) || 0,
        discoveredCount: Number(biomes.discoveredCount) || 0,
        coveragePercent: typeof biomes.coveragePercent === 'number' ? biomes.coveragePercent : -1,
        discovered: Array.isArray(biomes.discovered) ? biomes.discovered : [],
        undiscovered: Array.isArray(biomes.undiscovered) ? biomes.undiscovered : [],
      },
      frontierHints: Array.isArray(w.frontierHints) ? w.frontierHints : [],
      tiles,
      trails,
      cells,
      weekly,
      publicClaims: Array.isArray(w.publicClaims) ? w.publicClaims : [],
      publicCableways: Array.isArray(w.publicCableways) ? w.publicCableways : [],
      publicPortals: Array.isArray(w.publicPortals) ? w.publicPortals : [],
      publicWarps: Array.isArray(w.publicWarps) ? w.publicWarps : [],
    };
  });

  return {
    schemaVersion: Number(raw.schemaVersion) || 1,
    generatedAt: String(raw.generatedAt || new Date().toISOString()),
    generatedAtMs: Number(raw.generatedAtMs) || Date.now(),
    cellSize,
    tileSize,
    tilesBaseUrl,
    minCellThreshold: Number(raw.minCellThreshold) || 3,
    historyWeeks: Number(raw.historyWeeks) || weeks.length || 12,
    weeks,
    portalsEnabled: Boolean(raw.portalsEnabled),
    worlds,
  };
}

/**
 * 若目標為 raw.githubusercontent.com/<owner>/<repo>/<branch>/<path>，
 * 先向 GitHub API 查詢最新 commit SHA 並以 SHA 網址讀取快照與圖磚，徹底避開 Fastly 5 分鐘舊版快取。
 */
async function resolveFreshGithubRawUrl(url) {
  const m = /^https:\/\/raw\.githubusercontent\.com\/([^/]+)\/([^/]+)\/([^/]+)\/(.+)$/.exec(url.split('?')[0]);
  if (!m) return url;
  const [, owner, repo, branch, filePath] = m;
  // 若本身已是 40 碼 commit SHA，直接沿用
  if (/^[0-9a-f]{40}$/i.test(branch)) return url;
  try {
    const refRes = await fetch(
      `https://api.github.com/repos/${owner}/${repo}/git/ref/heads/${encodeURIComponent(branch)}`,
      { cache: 'no-store', headers: { Accept: 'application/vnd.github+json' } }
    );
    if (refRes.ok) {
      const refData = await refRes.json();
      const sha = refData?.object?.sha;
      if (typeof sha === 'string' && /^[0-9a-f]{40}$/i.test(sha)) {
        return `https://raw.githubusercontent.com/${owner}/${repo}/${sha}/${filePath}`;
      }
    }
  } catch {}
  return url;
}

export async function fetchAtlasSnapshot(url) {
  const resolvedUrl = await resolveFreshGithubRawUrl(url);
  const sep = resolvedUrl.includes('?') ? '&' : '?';
  const cacheBustUrl = `${resolvedUrl}${sep}_t=${Date.now()}`;
  const res = await fetch(cacheBustUrl, { cache: 'no-store' });
  if (!res.ok) {
    throw new Error(`HTTP ${res.status}`);
  }
  const json = await res.json();
  return normalizeAtlasSnapshot(json, resolvedUrl);
}

/**
 * 為「示範預覽模式」即時在瀏覽器產生 1px=1格 的 Dynmap 風格銳利像素地形圖磚（含海岸線、河道、櫻花林、山脈陰影與小鎮屋頂），
 * 讓訪客在伺服器尚未首次推送前就能直觀體驗高清實景圖磚的銳利質感。
 */
export function buildDemoProceduralTile(worldKey, tx, tz, tileSize = 256) {
  const off = document.createElement('canvas');
  off.width = tileSize;
  off.height = tileSize;
  const ctx = off.getContext('2d');
  const img = ctx.createImageData(tileSize, tileSize);
  const data = img.data;

  const isNether = worldKey === 'world_nether';
  const isMoon = worldKey.includes('galactifun');

  function hash2(x, z) {
    let n = Math.imul(x, 374761393) + Math.imul(z, 668265263);
    n = Math.imul(n ^ (n >>> 13), 1274126177);
    return ((n ^ (n >>> 16)) >>> 0) / 4294967295;
  }

  function valueNoise(x, z, scale) {
    const gx = Math.floor(x / scale);
    const gz = Math.floor(z / scale);
    const fx = (x / scale) - gx;
    const fz = (z / scale) - gz;
    const sx = fx * fx * (3 - 2 * fx);
    const sz = fz * fz * (3 - 2 * fz);
    const v00 = hash2(gx, gz);
    const v10 = hash2(gx + 1, gz);
    const v01 = hash2(gx, gz + 1);
    const v11 = hash2(gx + 1, gz + 1);
    return (v00 * (1 - sx) + v10 * sx) * (1 - sz) + (v01 * (1 - sx) + v11 * sx) * sz;
  }

  function elevAt(wx, wz) {
    const n1 = valueNoise(wx, wz, 110) * 26;
    const n2 = valueNoise(wx + 317, wz - 193, 38) * 11;
    const n3 = valueNoise(wx - 91, wz + 521, 13) * 4;
    const dist = Math.hypot(wx - 24, wz - 16);
    const hubBias = Math.max(0, 14 - dist * 0.045);
    return Math.round(54 + n1 + n2 + n3 + hubBias);
  }

  for (let lz = 0; lz < tileSize; lz++) {
    for (let lx = 0; lx < tileSize; lx++) {
      const wx = tx * tileSize + lx;
      const wz = tz * tileSize + lz;

      // 模擬已探索邊界（外側保持透明）
      const distHome = Math.hypot(wx - 36, wz - 28);
      const edgeNoise = valueNoise(wx + 77, wz - 33, 64) * 130;
      const maxRadius = isNether ? 210 : (isMoon ? 160 : 390);
      if (distHome + edgeNoise > maxRadius) continue;

      const y = elevAt(wx, wz);
      const yW = elevAt(wx - 1, wz);
      const yN = elevAt(wx, wz - 1);

      let r, g, b;
      if (isNether) {
        if (y < 64) {
          r = 228; g = 98; b = 26; // 熔岩海
        } else if (wx > 70) {
          r = 136; g = 46; b = 52; // 緋紅森林
        } else if (wx > 140) {
          r = 44; g = 122; b = 114; // 扭曲森林
        } else {
          r = 110; g = 48; b = 46; // 地獄荒原
        }
      } else if (isMoon) {
        const crater = valueNoise(wx, wz, 22);
        const shade = crater < 0.28 ? 118 : 158;
        r = shade; g = shade - 3; b = shade + 4;
      } else {
        // 主世界：河道、海灣、櫻花谷、主城市集、紅樹林南港
        const riverCurve = Math.abs(wz - (68 + Math.sin(wx * 0.015) * 48));
        if (y < 63 || riverCurve < 9) {
          const depth = Math.max(1, Math.min(14, (64 - y) + (riverCurve < 9 ? 5 : 0)));
          const t = depth / 14;
          r = Math.round(64 * (1 - t) + 30 * t);
          g = Math.round(142 * (1 - t) + 70 * t);
          b = Math.round(196 * (1 - t) + 122 * t);
        } else if (wx >= -34 && wx <= 82 && wz >= -26 && wz <= 58) {
          // 中央市集：石磚廣場＋木屋屋頂
          const inRoad = Math.abs(wx - 22) <= 3 || Math.abs(wz - 14) <= 3;
          const roof = ((Math.floor(wx / 14) + Math.floor(wz / 14)) % 3 === 0) && !inRoad && (wx % 14 > 2 && wx % 14 < 12) && (wz % 14 > 2 && wz % 14 < 12);
          if (inRoad) { r = 176; g = 148; b = 98; }
          else if (roof) { r = 138; g = 86; b = 52; }
          else { r = 134; g = 176; b = 90; }
        } else if (wx > 165 && wz < -10) {
          // 櫻花樹林與裸岩山峰
          if (y > 88) { r = 136; g = 138; b = 136; }
          else if (hash2(wx >> 1, wz >> 1) > 0.52) { r = 231; g = 164; b = 190; }
          else { r = 138; g = 199; b = 106; }
        } else if (wx < -110 && wz > 120) {
          // 紅樹林沼澤
          r = 92; g = 122; b = 62;
        } else if (y > 86) {
          r = 234; g = 242; b = 244; // 雪峰
        } else if (y < 65) {
          r = 222; g = 211; b = 158; // 沙灘
        } else {
          const tree = hash2(wx >> 1, wz >> 1) > 0.68;
          r = tree ? 88 : 125;
          g = tree ? 140 : 176;
          b = tree ? 58 : 84;
        }
      }

      // 西北光照立體坡度陰影
      const slope = Math.max(-4, Math.min(4, (y - yW) + (y - yN)));
      const factor = slope > 0 ? (1 + slope * 0.05) : (slope < 0 ? (1 + slope * 0.06) : 1);
      const idx = (lz * tileSize + lx) * 4;
      data[idx] = Math.max(0, Math.min(255, Math.round(r * factor)));
      data[idx + 1] = Math.max(0, Math.min(255, Math.round(g * factor)));
      data[idx + 2] = Math.max(0, Math.min(255, Math.round(b * factor)));
      data[idx + 3] = 255;
    }
  }
  ctx.putImageData(img, 0, 0);
  return off;
}

/**
 * 內建示範預覽快照（含圖磚座標與點對點交通廊道線段）。
 */
export function buildDemoAtlasSnapshot() {
  const weeks = [
    '2026-W42', '2026-W43', '2026-W44', '2026-W45',
    '2026-W46', '2026-W47', '2026-W48', '2026-W49',
    '2026-W50', '2026-W51', '2026-W52', '2027-W01',
  ];

  const seedCells = [
    [0, 0, 'plains', '平原', 1840, 620, 420, 80, 95],
    [1, 0, 'plains', '平原', 1120, 340, 310, 95, 60],
    [-1, 0, 'forest', '森林', 680, 290, 220, 40, 35],
    [0, 1, 'river', '河流', 520, 210, 265, 55, 40],
    [0, -1, 'flower_forest', '繁花森林', 410, 150, 190, 20, 50],
    [2, 0, 'meadow', '草甸', 460, 130, 180, 75, 45],
    [3, -1, 'cherry_grove', '櫻花樹林', 950, 240, 240, 110, 80],
    [4, -1, 'cherry_grove', '櫻花樹林', 610, 180, 145, 70, 55],
    [4, -2, 'stony_peaks', '裸岩山峰', 220, 480, 95, 10, 85],
    [-1, 1, 'birch_forest', '樺木森林', 340, 120, 165, 25, 20],
    [-2, 2, 'swamp', '沼澤', 290, 140, 120, 18, 30],
    [-3, 3, 'mangrove_swamp', '紅樹林沼澤', 540, 190, 150, 30, 40],
    [-4, 3, 'warm_ocean', '溫暖海洋', 180, 40, 90, 85, 55],
    [1, 2, 'taiga', '針葉林', 380, 210, 130, 22, 18],
    [2, 3, 'old_growth_pine_taiga', '原始松木針葉林', 260, 90, 88, 12, 24],
    [5, 0, 'savanna', '莽原', 150, 60, 70, 15, 65],
    [6, 1, 'desert', '沙漠', 95, 260, 62, 10, 58],
    [-2, -2, 'dark_forest', '黑森林', 120, 80, 45, 5, 22],
    [0, -3, 'pale_garden', '蒼白花園', 85, 45, 38, 4, 28],
    [-3, -1, 'lush_caves', '繁茂洞穴', 310, 420, 72, 0, 12],
  ];

  const cells = seedCells.map(([cx, cz, biome, biomeLabel, placed, broken, walk, vehicle, elytra]) => ({
    cx, cz, x: cx * 64 + 32, z: cz * 64 + 32, biome, biomeLabel,
    placed, broken, net: placed - broken, activity: placed + broken,
    walk, vehicle, elytra, travel: walk + vehicle + elytra,
  }));

  const trails = [
    { ax: 32, az: 32, bx: 96, bz: 32, weight: 86 },
    { ax: 96, az: 32, bx: 160, bz: 32, weight: 64 },
    { ax: 160, az: 32, bx: 224, bz: -32, weight: 58 },
    { ax: 224, az: -32, bx: 288, bz: -32, weight: 32 },
    { ax: 32, az: 32, bx: 32, bz: 96, weight: 52 },
    { ax: 32, az: 96, bx: -32, bz: 96, weight: 40 },
    { ax: -32, az: 96, bx: -96, bz: 160, weight: 34 },
    { ax: -96, az: 160, bx: -160, bz: 224, weight: 29 },
    { ax: 32, az: 32, bx: -32, bz: 32, weight: 46 },
    { ax: 32, az: 32, bx: 32, bz: -32, weight: 28 },
  ];

  const weekly = weeks.map((week, idx) => {
    const progress = (idx + 1) / weeks.length;
    const activeCount = Math.max(4, Math.round(cells.length * progress));
    const slice = cells.slice(0, activeCount).map((c, ci) => {
      const factor = 0.06 + ((idx + ci) % 4) * 0.03;
      const p = Math.max(2, Math.round(c.placed * factor));
      const b = Math.max(1, Math.round(c.broken * factor));
      const t = Math.max(1, Math.round(c.travel * factor));
      return { cx: c.cx, cz: c.cz, placed: p, broken: b, net: p - b, activity: p + b, travel: t };
    });
    const placed = slice.reduce((s, c) => s + c.placed, 0);
    const broken = slice.reduce((s, c) => s + c.broken, 0);
    const travel = slice.reduce((s, c) => s + c.travel, 0);
    return { week, placed, broken, net: placed - broken, activity: placed + broken, travel, activeCells: slice.length, cells: slice };
  });

  const nowMs = Date.now();
  const discoveredBiomes = [
    { key: 'plains', label: '平原', cells: 8, sharePercent: 18.2, firstSeenAt: nowMs - 86400000 * 60 },
    { key: 'cherry_grove', label: '櫻花樹林', cells: 6, sharePercent: 13.6, firstSeenAt: nowMs - 86400000 * 48 },
    { key: 'forest', label: '森林', cells: 5, sharePercent: 11.4, firstSeenAt: nowMs - 86400000 * 58 },
    { key: 'mangrove_swamp', label: '紅樹林沼澤', cells: 5, sharePercent: 11.4, firstSeenAt: nowMs - 86400000 * 35 },
    { key: 'river', label: '河流', cells: 4, sharePercent: 9.1, firstSeenAt: nowMs - 86400000 * 55 },
    { key: 'meadow', label: '草甸', cells: 4, sharePercent: 9.1, firstSeenAt: nowMs - 86400000 * 49 },
    { key: 'taiga', label: '針葉林', cells: 3, sharePercent: 6.8, firstSeenAt: nowMs - 86400000 * 40 },
    { key: 'pale_garden', label: '蒼白花園', cells: 2, sharePercent: 4.5, firstSeenAt: nowMs - 86400000 * 14 },
  ];
  const undiscoveredBiomes = [
    { key: 'mushroom_fields', label: '蘑菇島' },
    { key: 'ice_spikes', label: '冰刺之地' },
    { key: 'deep_dark', label: '深淵' },
    { key: 'eroded_badlands', label: '風蝕惡地' },
    { key: 'bamboo_jungle', label: '竹林' },
    { key: 'jagged_peaks', label: '尖峭山峰' },
  ];

  const overworldTiles = [];
  for (let tx = -2; tx <= 1; tx++) {
    for (let tz = -2; tz <= 1; tz++) {
      overworldTiles.push({ tx, tz, rev: 1 });
    }
  }

  return normalizeAtlasSnapshot({
    schemaVersion: 2,
    generatedAt: new Date(nowMs).toISOString(),
    generatedAtMs: nowMs,
    cellSize: 64,
    tileSize: 256,
    minCellThreshold: 3,
    historyWeeks: 12,
    weeks,
    portalsEnabled: false,
    worlds: [
      {
        world: 'world',
        displayName: '主世界',
        category: 'OVERWORLD',
        summary: {
          exploredCells: cells.length,
          tileCount: overworldTiles.length,
          totalPlaced: cells.reduce((s, c) => s + c.placed, 0),
          totalBroken: cells.reduce((s, c) => s + c.broken, 0),
          totalNet: cells.reduce((s, c) => s + c.net, 0),
          totalTravel: cells.reduce((s, c) => s + c.travel, 0),
          publicClaimCount: 3,
          publicCablewayCount: 2,
          publicPortalCount: 0,
          publicWarpCount: 3,
        },
        tiles: overworldTiles,
        trails,
        biomes: {
          poolSize: 54,
          discoveredCount: discoveredBiomes.length,
          coveragePercent: Math.round((discoveredBiomes.length * 1000) / 54) / 10,
          discovered: discoveredBiomes,
          undiscovered: undiscoveredBiomes,
        },
        frontierHints: [
          { code: 'NW', label: '西北邊境', exploredCells: 2, sharePercent: 10.0, suggestedDistance: 512 },
          { code: 'NE', label: '東北邊境', exploredCells: 4, sharePercent: 20.0, suggestedDistance: 512 },
          { code: 'SW', label: '西南邊境', exploredCells: 5, sharePercent: 25.0, suggestedDistance: 512 },
          { code: 'SE', label: '東南邊境', exploredCells: 9, sharePercent: 45.0, suggestedDistance: 768 },
        ],
        cells,
        weekly,
        publicClaims: [
          { id: 'demo-hub', name: '胡桃木中央市集', owner: 'ServerGuild', description: '主城公共工作坊、交易廣場與空中纜車總站', minX: -48, maxX: 96, minZ: -40, maxZ: 72, area: 16128, visits: 342 },
          { id: 'demo-cherry', name: '櫻谷溫泉展望台', owner: 'SakuraBuilder', description: '櫻花山谷觀光車站與免費公共釣魚露台', minX: 185, maxX: 295, minZ: -115, maxZ: -25, area: 9900, visits: 189 },
          { id: 'demo-harbor', name: '紅樹林南港燈塔', owner: 'TideWatcher', description: '西南海路起點與遠洋船隻補給碼頭', minX: -240, maxX: -145, minZ: 165, maxZ: 245, area: 7600, visits: 124 },
        ],
        publicCableways: [
          {
            id: 'demo-cw-1', name: '櫻谷觀光線', owner: 'SakuraBuilder', loop: false, length: 286.4, rides: 215,
            nodes: [
              { x: 48, y: 74, z: 12, type: 'STATION', stationName: '中央總站' },
              { x: 145, y: 92, z: -20, type: 'PYLON', stationName: '草甸塔柱' },
              { x: 238, y: 108, z: -72, type: 'STATION', stationName: '櫻谷展望站' },
            ],
          },
          {
            id: 'demo-cw-2', name: '南港貨客快線', owner: 'TideWatcher', loop: false, length: 312.8, rides: 98,
            nodes: [
              { x: -18, y: 72, z: 45, type: 'STATION', stationName: '西門月台' },
              { x: -112, y: 84, z: 126, type: 'PYLON', stationName: '沼澤中繼塔' },
              { x: -195, y: 76, z: 205, type: 'STATION', stationName: '紅樹林南港站' },
            ],
          },
        ],
        publicPortals: [],
        publicWarps: [
          { name: 'spawn', owner: 'ServerGuild', x: 16, y: 70, z: 8, uses: 618 },
          { name: 'cherry', owner: 'SakuraBuilder', x: 232, y: 104, z: -68, uses: 244 },
          { name: 'harbor', owner: 'TideWatcher', x: -192, y: 66, z: 202, uses: 151 },
        ],
      },
      {
        world: 'world_nether',
        displayName: '地獄',
        category: 'NETHER',
        summary: { exploredCells: 3, tileCount: 4, totalPlaced: 920, totalBroken: 410, totalNet: 510, totalTravel: 410, publicClaimCount: 0, publicCablewayCount: 0, publicPortalCount: 0, publicWarpCount: 1 },
        tiles: [{ tx: -1, tz: -1, rev: 1 }, { tx: 0, tz: -1, rev: 1 }, { tx: -1, tz: 0, rev: 1 }, { tx: 0, tz: 0, rev: 1 }],
        trails: [{ ax: 32, az: 32, bx: 96, bz: 32, weight: 42 }, { ax: 96, az: 32, bx: 160, bz: 32, weight: 28 }],
        biomes: {
          poolSize: 5, discoveredCount: 3, coveragePercent: 60.0,
          discovered: [
            { key: 'nether_wastes', label: '地獄荒原', cells: 2, sharePercent: 50.0, firstSeenAt: nowMs - 86400000 * 42 },
            { key: 'crimson_forest', label: '緋紅森林', cells: 1, sharePercent: 25.0, firstSeenAt: nowMs - 86400000 * 30 },
            { key: 'warped_forest', label: '扭曲森林', cells: 1, sharePercent: 25.0, firstSeenAt: nowMs - 86400000 * 18 },
          ],
          undiscovered: [{ key: 'soul_sand_valley', label: '靈魂砂谷' }, { key: 'basalt_deltas', label: '玄武岩三角洲' }],
        },
        frontierHints: [{ code: 'SW', label: '西南邊境', exploredCells: 0, sharePercent: 0, suggestedDistance: 256 }],
        cells: [
          { cx: 0, cz: 0, x: 32, z: 32, biome: 'nether_wastes', biomeLabel: '地獄荒原', placed: 520, broken: 210, net: 310, activity: 730, walk: 180, vehicle: 40, elytra: 10, travel: 230 },
          { cx: 1, cz: 0, x: 96, z: 32, biome: 'crimson_forest', biomeLabel: '緋紅森林', placed: 240, broken: 120, net: 120, activity: 360, walk: 90, vehicle: 20, elytra: 5, travel: 115 },
          { cx: 2, cz: 0, x: 160, z: 32, biome: 'warped_forest', biomeLabel: '扭曲森林', placed: 160, broken: 80, net: 80, activity: 240, walk: 55, vehicle: 10, elytra: 0, travel: 65 },
        ],
        weekly: weeks.map((w, i) => ({
          week: w, placed: 40 + i * 8, broken: 20 + i * 3, net: 20 + i * 5, activity: 60 + i * 11, travel: 20 + i * 4,
          activeCells: Math.min(3, 1 + Math.floor(i / 4)),
          cells: [{ cx: 0, cz: 0, placed: 40 + i * 8, broken: 20 + i * 3, net: 20 + i * 5, activity: 60 + i * 11, travel: 20 + i * 4 }],
        })),
        publicClaims: [], publicCableways: [], publicPortals: [],
        publicWarps: [{ name: 'nether-hub', owner: 'ServerGuild', x: 16, y: 128, z: 16, uses: 192 }],
      },
      {
        world: 'world_galactifun_moon',
        displayName: '星際 · 月球（範例）',
        category: 'CUSTOM',
        summary: { exploredCells: 2, tileCount: 4, totalPlaced: 310, totalBroken: 95, totalNet: 215, totalTravel: 88, publicClaimCount: 0, publicCablewayCount: 0, publicPortalCount: 0, publicWarpCount: 0 },
        tiles: [{ tx: -1, tz: -1, rev: 1 }, { tx: 0, tz: -1, rev: 1 }, { tx: -1, tz: 0, rev: 1 }, { tx: 0, tz: 0, rev: 1 }],
        trails: [{ ax: 32, az: 32, bx: 96, bz: -32, weight: 16 }],
        biomes: {
          poolSize: 0, discoveredCount: 1, coveragePercent: -1,
          discovered: [{ key: 'galactifun:moon_plains', label: '月球環形山平原', cells: 2, sharePercent: 100.0, firstSeenAt: nowMs - 86400000 * 9 }],
          undiscovered: [],
        },
        frontierHints: [{ code: 'NE', label: '東北邊境', exploredCells: 0, sharePercent: 0, suggestedDistance: 256 }],
        cells: [
          { cx: 0, cz: 0, x: 32, z: 32, biome: 'galactifun:moon_plains', biomeLabel: '月球環形山平原', placed: 210, broken: 65, net: 145, activity: 275, walk: 56, vehicle: 0, elytra: 0, travel: 56 },
          { cx: 1, cz: -1, x: 96, z: -32, biome: 'galactifun:moon_plains', biomeLabel: '月球環形山平原', placed: 100, broken: 30, net: 70, activity: 130, walk: 32, vehicle: 0, elytra: 0, travel: 32 },
        ],
        weekly: weeks.map((w, i) => ({
          week: w, placed: i >= 9 ? 100 : 0, broken: i >= 9 ? 30 : 0, net: i >= 9 ? 70 : 0, activity: i >= 9 ? 130 : 0, travel: i >= 9 ? 28 : 0,
          activeCells: i >= 9 ? 2 : 0,
          cells: i >= 9 ? [{ cx: 0, cz: 0, placed: 100, broken: 30, net: 70, activity: 130, travel: 28 }] : [],
        })),
        publicClaims: [], publicCableways: [], publicPortals: [], publicWarps: [],
      },
    ],
  });
}
