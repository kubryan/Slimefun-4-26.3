/**
 * Living Atlas (伺服器活體拓荒圖誌) 資料載入、正規化與示範樣本模組。
 * 預設從 GitHub 獨立資料分支 `atlas-data` 讀取 `atlas-snapshot.json`（$0 免費、無 CORS 問題），
 * 並支援自訂來源網址（如選用 HTTP 端點）、本機 JSON 匯入檢視與離線示範預覽。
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

/**
 * 驗證並正規化快照結構，確保任何缺漏欄位都不會產生 NaN 或 undefined。
 */
export function normalizeAtlasSnapshot(raw) {
  if (!raw || typeof raw !== 'object' || !Array.isArray(raw.worlds)) {
    throw new Error('快照 JSON 缺少有效的 worlds 陣列');
  }
  const cellSize = Number(raw.cellSize) > 0 ? Number(raw.cellSize) : 64;
  const weeks = Array.isArray(raw.weeks) ? raw.weeks.map(String) : [];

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

    return {
      world: String(w.world || 'world'),
      displayName: String(w.displayName || w.world || '主世界'),
      category: String(w.category || 'OVERWORLD'),
      summary: {
        exploredCells: Number(summary.exploredCells) || cells.length,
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
    minCellThreshold: Number(raw.minCellThreshold) || 3,
    historyWeeks: Number(raw.historyWeeks) || weeks.length || 12,
    weeks,
    portalsEnabled: Boolean(raw.portalsEnabled),
    worlds,
  };
}

export async function fetchAtlasSnapshot(url) {
  const sep = url.includes('?') ? '&' : '?';
  const cacheBustUrl = `${url}${sep}_t=${Math.floor(Date.now() / 60000)}`;
  const res = await fetch(cacheBustUrl, { cache: 'no-store' });
  if (!res.ok) {
    throw new Error(`HTTP ${res.status}`);
  }
  const json = await res.json();
  return normalizeAtlasSnapshot(json);
}

/**
 * 內建示範預覽快照：當伺服器尚未推送第一筆 `atlas-data` 時呈現完整互動體驗，
 * 頁面頂部會明確標示為「示範預覽樣本」，不會誤導玩家當成真實數據。
 */
export function buildDemoAtlasSnapshot() {
  const weeks = [
    '2026-W42', '2026-W43', '2026-W44', '2026-W45',
    '2026-W46', '2026-W47', '2026-W48', '2026-W49',
    '2026-W50', '2026-W51', '2026-W52', '2027-W01',
  ];

  // 主世界示範 64×64 格網（模擬主城核心、向東櫻花山谷纜車廊道與西南河口聚落，保留東北與西北大片空白邊境）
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
    cx,
    cz,
    x: cx * 64 + 32,
    z: cz * 64 + 32,
    biome,
    biomeLabel,
    placed,
    broken,
    net: placed - broken,
    activity: placed + broken,
    walk,
    vehicle,
    elytra,
    travel: walk + vehicle + elytra,
  }));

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
    return {
      week,
      placed,
      broken,
      net: placed - broken,
      activity: placed + broken,
      travel,
      activeCells: slice.length,
      cells: slice,
    };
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
    { key: 'lush_caves', label: '繁茂洞穴', cells: 2, sharePercent: 4.5, firstSeenAt: nowMs - 86400000 * 21 },
    { key: 'desert', label: '沙漠', cells: 2, sharePercent: 4.5, firstSeenAt: nowMs - 86400000 * 19 },
    { key: 'warm_ocean', label: '溫暖海洋', cells: 2, sharePercent: 4.5, firstSeenAt: nowMs - 86400000 * 26 },
    { key: 'stony_peaks', label: '裸岩山峰', cells: 1, sharePercent: 2.3, firstSeenAt: nowMs - 86400000 * 12 },
  ];

  const undiscoveredBiomes = [
    { key: 'mushroom_fields', label: '蘑菇島' },
    { key: 'ice_spikes', label: '冰刺之地' },
    { key: 'deep_dark', label: '深淵' },
    { key: 'eroded_badlands', label: '風蝕惡地' },
    { key: 'bamboo_jungle', label: '竹林' },
    { key: 'jagged_peaks', label: '尖峭山峰' },
    { key: 'frozen_peaks', label: '冰凍山峰' },
    { key: 'dripstone_caves', label: '鐘乳石洞穴' },
  ];

  return normalizeAtlasSnapshot({
    schemaVersion: 1,
    generatedAt: new Date(nowMs).toISOString(),
    generatedAtMs: nowMs,
    cellSize: 64,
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
          totalPlaced: cells.reduce((s, c) => s + c.placed, 0),
          totalBroken: cells.reduce((s, c) => s + c.broken, 0),
          totalNet: cells.reduce((s, c) => s + c.net, 0),
          totalTravel: cells.reduce((s, c) => s + c.travel, 0),
          publicClaimCount: 3,
          publicCablewayCount: 2,
          publicPortalCount: 0,
          publicWarpCount: 3,
        },
        biomes: {
          poolSize: 53,
          discoveredCount: discoveredBiomes.length,
          coveragePercent: Math.round((discoveredBiomes.length * 1000) / 53) / 10,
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
          {
            id: 'demo-hub',
            name: '胡桃木中央市集',
            owner: 'ServerGuild',
            description: '主城公共工作坊、交易廣場與空中纜車總站',
            minX: -48, maxX: 96, minZ: -40, maxZ: 72, area: 16128, visits: 342,
          },
          {
            id: 'demo-cherry',
            name: '櫻谷溫泉展望台',
            owner: 'SakuraBuilder',
            description: '櫻花山谷觀光車站與免費公共釣魚露台',
            minX: 185, maxX: 295, minZ: -115, maxZ: -25, area: 9900, visits: 189,
          },
          {
            id: 'demo-harbor',
            name: '紅樹林南港燈塔',
            owner: 'TideWatcher',
            description: '西南海路起點與遠洋船隻補給碼頭',
            minX: -240, maxX: -145, minZ: 165, maxZ: 245, area: 7600, visits: 124,
          },
        ],
        publicCableways: [
          {
            id: 'demo-cw-1',
            name: '櫻谷觀光線',
            owner: 'SakuraBuilder',
            loop: false,
            length: 286.4,
            rides: 215,
            nodes: [
              { x: 48, y: 74, z: 12, type: 'STATION', stationName: '中央總站' },
              { x: 145, y: 92, z: -20, type: 'PYLON', stationName: '草甸塔柱' },
              { x: 238, y: 108, z: -72, type: 'STATION', stationName: '櫻谷展望站' },
            ],
          },
          {
            id: 'demo-cw-2',
            name: '南港貨客快線',
            owner: 'TideWatcher',
            loop: false,
            length: 312.8,
            rides: 98,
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
        summary: {
          exploredCells: 4,
          totalPlaced: 920,
          totalBroken: 410,
          totalNet: 510,
          totalTravel: 410,
          publicClaimCount: 0,
          publicCablewayCount: 0,
          publicPortalCount: 0,
          publicWarpCount: 1,
        },
        biomes: {
          poolSize: 5,
          discoveredCount: 3,
          coveragePercent: 60.0,
          discovered: [
            { key: 'nether_wastes', label: '地獄荒原', cells: 2, sharePercent: 50.0, firstSeenAt: nowMs - 86400000 * 42 },
            { key: 'crimson_forest', label: '緋紅森林', cells: 1, sharePercent: 25.0, firstSeenAt: nowMs - 86400000 * 30 },
            { key: 'warped_forest', label: '扭曲森林', cells: 1, sharePercent: 25.0, firstSeenAt: nowMs - 86400000 * 18 },
          ],
          undiscovered: [
            { key: 'soul_sand_valley', label: '靈魂砂谷' },
            { key: 'basalt_deltas', label: '玄武岩三角洲' },
          ],
        },
        frontierHints: [
          { code: 'SW', label: '西南邊境', exploredCells: 0, sharePercent: 0, suggestedDistance: 256 },
          { code: 'NW', label: '西北邊境', exploredCells: 1, sharePercent: 25, suggestedDistance: 256 },
        ],
        cells: [
          { cx: 0, cz: 0, x: 32, z: 32, biome: 'nether_wastes', biomeLabel: '地獄荒原', placed: 520, broken: 210, net: 310, activity: 730, walk: 180, vehicle: 40, elytra: 10, travel: 230 },
          { cx: 1, cz: 0, x: 96, z: 32, biome: 'crimson_forest', biomeLabel: '緋紅森林', placed: 240, broken: 120, net: 120, activity: 360, walk: 90, vehicle: 20, elytra: 5, travel: 115 },
          { cx: 2, cz: 0, x: 160, z: 32, biome: 'warped_forest', biomeLabel: '扭曲森林', placed: 160, broken: 80, net: 80, activity: 240, walk: 55, vehicle: 10, elytra: 0, travel: 65 },
        ],
        weekly: weeks.map((w, i) => ({
          week: w,
          placed: 40 + i * 8,
          broken: 20 + i * 3,
          net: 20 + i * 5,
          activity: 60 + i * 11,
          travel: 20 + i * 4,
          activeCells: Math.min(3, 1 + Math.floor(i / 4)),
          cells: [{ cx: 0, cz: 0, placed: 40 + i * 8, broken: 20 + i * 3, net: 20 + i * 5, activity: 60 + i * 11, travel: 20 + i * 4 }],
        })),
        publicClaims: [],
        publicCableways: [],
        publicPortals: [],
        publicWarps: [{ name: 'nether-hub', owner: 'ServerGuild', x: 16, y: 128, z: 16, uses: 192 }],
      },
      {
        world: 'world_galactifun_moon',
        displayName: '星際 · 月球（範例）',
        category: 'CUSTOM',
        summary: {
          exploredCells: 2,
          totalPlaced: 310,
          totalBroken: 95,
          totalNet: 215,
          totalTravel: 88,
          publicClaimCount: 0,
          publicCablewayCount: 0,
          publicPortalCount: 0,
          publicWarpCount: 0,
        },
        biomes: {
          poolSize: 0,
          discoveredCount: 1,
          coveragePercent: -1,
          discovered: [
            { key: 'galactifun:moon_plains', label: '月球環形山平原', cells: 2, sharePercent: 100.0, firstSeenAt: nowMs - 86400000 * 9 },
          ],
          undiscovered: [],
        },
        frontierHints: [
          { code: 'NE', label: '東北邊境', exploredCells: 0, sharePercent: 0, suggestedDistance: 256 },
          { code: 'SW', label: '西南邊境', exploredCells: 0, sharePercent: 0, suggestedDistance: 256 },
        ],
        cells: [
          { cx: 0, cz: 0, x: 32, z: 32, biome: 'galactifun:moon_plains', biomeLabel: '月球環形山平原', placed: 210, broken: 65, net: 145, activity: 275, walk: 56, vehicle: 0, elytra: 0, travel: 56 },
          { cx: 1, cz: -1, x: 96, z: -32, biome: 'galactifun:moon_plains', biomeLabel: '月球環形山平原', placed: 100, broken: 30, net: 70, activity: 130, walk: 32, vehicle: 0, elytra: 0, travel: 32 },
        ],
        weekly: weeks.map((w, i) => ({
          week: w,
          placed: i >= 9 ? 100 : 0,
          broken: i >= 9 ? 30 : 0,
          net: i >= 9 ? 70 : 0,
          activity: i >= 9 ? 130 : 0,
          travel: i >= 9 ? 28 : 0,
          activeCells: i >= 9 ? 2 : 0,
          cells: i >= 9 ? [{ cx: 0, cz: 0, placed: 100, broken: 30, net: 70, activity: 130, travel: 28 }] : [],
        })),
        publicClaims: [],
        publicCableways: [],
        publicPortals: [],
        publicWarps: [],
      },
    ],
  });
}
