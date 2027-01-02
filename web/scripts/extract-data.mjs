import fs from 'node:fs';
import path from 'node:path';
import zlib from 'node:zlib';
import { fileURLToPath } from 'node:url';
import { SLIMEFUN_CORE_ITEMS, VANILLA_ZH } from './slimefun-core-data.mjs';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const WEB_ROOT = path.resolve(__dirname, '..');
const REPO_ROOT = path.resolve(WEB_ROOT, '..');
const JAVA_ROOT = path.join(REPO_ROOT, 'src/main/java/com/kubryan/sfutilitybridge');
const RESOURCES_ROOT = path.join(REPO_ROOT, 'src/main/resources');
const RP_TEXTURES_ROOT = path.join(REPO_ROOT, 'resourcepack/java/assets/sfutilitybridge/textures');
const FISHING_TEXTURES_ROOT = path.join(REPO_ROOT, 'fishing-textures');
const DATAPACK_ROOT = path.join(REPO_ROOT, 'sfu_structures_datapack_phase1');

const OUT_DATA_FILE = path.join(WEB_ROOT, 'src/data/catalog.json');
const OUT_TEXTURES_DIR = path.join(WEB_ROOT, 'public/textures');

function walkFiles(dir, extFilter = null) {
  const out = [];
  if (!fs.existsSync(dir)) return out;
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      out.push(...walkFiles(full, extFilter));
    } else if (!extFilter || full.endsWith(extFilter)) {
      out.push(full);
    }
  }
  return out;
}

function stripMcColors(str) {
  if (!str) return '';
  return str.replace(/[&§][0-9a-fk-orA-FK-OR]/g, '').trim();
}

function stripDisplayEmoji(str) {
  if (!str) return '';
  return String(str)
    .replace(/[\p{Extended_Pictographic}\u2600-\u27BF\uFE0F\u200D]/gu, '')
    .replace(/\s{2,}/g, ' ')
    .trim();
}

function analyzePngScale(buf) {
  try {
    if (!buf || buf.length < 33 || buf.readUInt32BE(0) !== 0x89504e47) {
      return { fullSquare: false, scale: 1 };
    }
    let w = 0, h = 0, bitDepth = 0, colorType = 0, trns = null;
    const idats = [];
    let off = 8;
    while (off + 8 <= buf.length) {
      const len = buf.readUInt32BE(off);
      const type = buf.toString('ascii', off + 4, off + 8);
      const data = buf.subarray(off + 8, off + 8 + len);
      if (type === 'IHDR') {
        w = data.readUInt32BE(0);
        h = data.readUInt32BE(4);
        bitDepth = data[8];
        colorType = data[9];
      } else if (type === 'IDAT') {
        idats.push(data);
      } else if (type === 'tRNS') {
        trns = data;
      } else if (type === 'IEND') {
        break;
      }
      off += 12 + len;
    }
    if (!w || !h || bitDepth !== 8 || ![2, 3, 4, 6].includes(colorType)) {
      return { fullSquare: false, scale: 1 };
    }
    const raw = zlib.inflateSync(Buffer.concat(idats));
    const bpp = colorType === 6 ? 4 : colorType === 2 ? 3 : colorType === 4 ? 2 : 1;
    const stride = w * bpp;
    const recon = Buffer.alloc(h * stride);
    const paeth = (a, b, c) => {
      const p = a + b - c;
      const pa = Math.abs(p - a);
      const pb = Math.abs(p - b);
      const pc = Math.abs(p - c);
      return pa <= pb && pa <= pc ? a : pb <= pc ? b : c;
    };
    for (let y = 0; y < h; y++) {
      const f = raw[y * (stride + 1)];
      const rowIn = raw.subarray(y * (stride + 1) + 1, (y + 1) * (stride + 1));
      const rowOut = recon.subarray(y * stride, (y + 1) * stride);
      const prev = y > 0 ? recon.subarray((y - 1) * stride, y * stride) : null;
      for (let x = 0; x < stride; x++) {
        const a = x >= bpp ? rowOut[x - bpp] : 0;
        const b = prev ? prev[x] : 0;
        const c = x >= bpp && prev ? prev[x - bpp] : 0;
        let v = rowIn[x];
        if (f === 1) v = (v + a) & 255;
        else if (f === 2) v = (v + b) & 255;
        else if (f === 3) v = (v + ((a + b) >> 1)) & 255;
        else if (f === 4) v = (v + paeth(a, b, c)) & 255;
        rowOut[x] = v;
      }
    }
    let minX = w, minY = h, maxX = -1, maxY = -1, opaque = 0;
    for (let y = 0; y < h; y++) {
      for (let x = 0; x < w; x++) {
        const idx = y * stride + x * bpp;
        let alpha = 255;
        if (colorType === 6) alpha = recon[idx + 3];
        else if (colorType === 4) alpha = recon[idx + 1];
        else if (colorType === 3 && trns) {
          const pi = recon[idx];
          alpha = pi < trns.length ? trns[pi] : 255;
        }
        if (alpha > 16) {
          opaque++;
          if (x < minX) minX = x;
          if (y < minY) minY = y;
          if (x > maxX) maxX = x;
          if (y > maxY) maxY = y;
        }
      }
    }
    if (maxX < minX) return { fullSquare: false, scale: 1 };
    const bw = maxX - minX + 1;
    const bh = maxY - minY + 1;
    const spanRatio = Math.max(bw / w, bh / h);
    const fillDensity = opaque / (w * h);
    if (spanRatio >= 0.94 && fillDensity >= 0.78) {
      return { fullSquare: true, scale: 1 };
    }
    // Safe non-clipping scale around center to bring small sprites up toward ~0.88 span
    const maxDistX = Math.max(Math.abs(minX - w / 2), Math.abs(maxX + 1 - w / 2)) / (w / 2);
    const maxDistY = Math.max(Math.abs(minY - h / 2), Math.abs(maxY + 1 - h / 2)) / (h / 2);
    const maxSafe = 0.96 / Math.max(maxDistX, maxDistY, 0.25);
    const desired = 0.88 / Math.max(spanRatio, 0.35);
    const scale = Math.max(0.95, Math.min(1.42, desired, maxSafe));
    return { fullSquare: false, scale: Number(scale.toFixed(2)) };
  } catch {
    return { fullSquare: false, scale: 1 };
  }
}

function readJava(relPath) {
  return fs.readFileSync(path.join(JAVA_ROOT, relPath), 'utf8').replace(/\r\n/g, '\n');
}

function unescapeJavaString(raw) {
  return raw
    .replace(/\\"/g, '"')
    .replace(/\\n/g, '\n')
    .replace(/\\t/g, '\t')
    .replace(/\\\\/g, '\\');
}

/**
 * 將 Java 括號表達式自 startIdx 起切至成對的結束括號
 */
function extractBalanced(src, startIdx, openCh = '(', closeCh = ')') {
  let depth = 0;
  let inStr = false;
  let inChar = false;
  let escaped = false;
  let i = startIdx;
  while (i < src.length) {
    const ch = src[i];
    if (escaped) {
      escaped = false;
      i++;
      continue;
    }
    if (ch === '\\' && (inStr || inChar)) {
      escaped = true;
      i++;
      continue;
    }
    if (!inChar && ch === '"') {
      inStr = !inStr;
    } else if (!inStr && ch === "'") {
      inChar = !inChar;
    } else if (!inStr && !inChar) {
      if (ch === openCh) depth++;
      else if (ch === closeCh) {
        depth--;
        if (depth === 0) return { content: src.slice(startIdx + 1, i), endIdx: i };
      }
    }
    i++;
  }
  return null;
}

function splitTopLevelArgs(argStr) {
  const args = [];
  let cur = '';
  let depthParen = 0;
  let depthBrace = 0;
  let depthBracket = 0;
  let inStr = false;
  let inChar = false;
  let escaped = false;
  for (let i = 0; i < argStr.length; i++) {
    const ch = argStr[i];
    if (escaped) {
      cur += ch;
      escaped = false;
      continue;
    }
    if (ch === '\\' && (inStr || inChar)) {
      cur += ch;
      escaped = true;
      continue;
    }
    if (!inChar && ch === '"') inStr = !inStr;
    else if (!inStr && ch === "'") inChar = !inChar;
    else if (!inStr && !inChar) {
      if (ch === '(') depthParen++;
      else if (ch === ')') depthParen--;
      else if (ch === '{') depthBrace++;
      else if (ch === '}') depthBrace--;
      else if (ch === '[') depthBracket++;
      else if (ch === ']') depthBracket--;
      else if (ch === ',' && depthParen === 0 && depthBrace === 0 && depthBracket === 0) {
        args.push(cur.trim());
        cur = '';
        continue;
      }
    }
    cur += ch;
  }
  if (cur.trim()) args.push(cur.trim());
  return args;
}

function parseJavaStringExpr(expr, constMap = {}) {
  if (!expr) return '';
  // Strip single-line comments
  const cleaned = expr.replace(/\/\/[^\n]*/g, '').trim();
  const parts = [];
  let cur = '';
  let inStr = false;
  let escaped = false;
  for (let i = 0; i < cleaned.length; i++) {
    const ch = cleaned[i];
    if (escaped) {
      cur += ch;
      escaped = false;
      continue;
    }
    if (ch === '\\' && inStr) {
      cur += ch;
      escaped = true;
      continue;
    }
    if (ch === '"') {
      inStr = !inStr;
      cur += ch;
    } else if (!inStr && ch === '+') {
      parts.push(cur.trim());
      cur = '';
    } else {
      cur += ch;
    }
  }
  if (cur.trim()) parts.push(cur.trim());

  return parts
    .map((p) => {
      if (p.startsWith('"') && p.endsWith('"')) {
        return unescapeJavaString(p.slice(1, -1));
      }
      if (constMap[p] !== undefined) return String(constMap[p]);
      const shortKey = p.includes('.') ? p.split('.').pop() : p;
      if (constMap[shortKey] !== undefined) return String(constMap[shortKey]);
      // Dynamic runtime placeholder cleanup
      if (p.includes('maxRateLabel')) return '64,000 J/s';
      if (p.includes('bufLabel')) return '1,000,000 J';
      if (p.includes('totalEnergy')) return '4,000';
      if (p.includes('durationSec')) return '5';
      if (p.includes('getMaxOutputPerSec') && p.includes('WINDMILL')) return '1,024';
      if (p.includes('getMaxOutputPerSec') && p.includes('WATERWHEEL')) return '1,280';
      return '';
    })
    .join('');
}

// ==================== 1. 掃描全域常數表 ====================
function collectJavaStringConstants() {
  const consts = {};
  for (const file of walkFiles(JAVA_ROOT, '.java')) {
    const txt = fs.readFileSync(file, 'utf8');
    const clsName = path.basename(file, '.java');
    const re = /(?:public|private|protected)?\s*static\s+final\s+String\s+([A-Z0-9_]+)\s*=\s*"([^"]+)"\s*;/g;
    let m;
    while ((m = re.exec(txt)) !== null) {
      consts[`${clsName}.${m[1]}`] = m[2];
      if (!consts[m[1]]) consts[m[1]] = m[2];
    }
  }
  return consts;
}

// ==================== 2. 抽取 13 個 SfuSubCategory ====================
function extractCategories() {
  const src = readJava('slimefun/SfuGuideCategoryRegistry.java');
  const categories = [];
  const enumStart = src.indexOf('public enum SfuSubCategory {');
  const enumEnd = src.indexOf('private final String keyName;', enumStart);
  const body = src.slice(enumStart, enumEnd);

  const PLAIN_CATEGORY_NAMES = {
    STORAGE: '免電力儲物網路',
    FLUX_ENERGY: '無線電力網路',
    LOGISTICS: '漏斗過濾與搬家箱',
    DIMENSION: '區塊加載與傳送門',
    SOUL_FORGE: '盔甲鑄魂銘刻',
    TOOLS: '建築與探索工具',
    FARMING: '自動農牧機器',
    FISHING: '生態釣魚裝備',
    FISHING_FOOD: '鮮魚增益料理',
    HEAVY_MINING: '區塊自動採礦',
    SKY_TRANSIT: '空中纜車系統',
    KINETIC_ENERGY: '風車與水車發電',
    HEAVY_INDUSTRY: '大型模塊化機器',
    FURNITURE: '傢俱裝潢工坊',
  };

  const re = /([A-Z_]+)\s*\(/g;
  let m;
  while ((m = re.exec(body)) !== null) {
    const id = m[1];
    if (['List', 'Material', 'SfuSubCategory'].includes(id)) continue;
    const parenIdx = m.index + m[0].length - 1;
    const bal = extractBalanced(body, parenIdx);
    if (!bal) continue;
    const args = splitTopLevelArgs(bal.content);
    if (args.length < 6) continue;
    const keyName = parseJavaStringExpr(args[0]);
    const tier = parseInt(args[1], 10);
    const iconMat = args[2].replace('Material.', '').trim();
    const modelPath = args[3] === 'null' ? null : parseJavaStringExpr(args[3]);
    const rawName = parseJavaStringExpr(args[4]);
    const loreStrings = [...args[5].matchAll(/"((?:\\.|[^"\\])*)"/g)].map((lm) =>
      unescapeJavaString(lm[1])
    );
    const originalName = stripMcColors(rawName);
    categories.push({
      id,
      keyName,
      tier,
      iconMaterial: iconMat,
      modelPath,
      rawName,
      originalName,
      name: PLAIN_CATEGORY_NAMES[id] || originalName,
      lore: loreStrings,
      lorePlain: loreStrings.map(stripMcColors).filter(Boolean),
    });
    re.lastIndex = bal.endIdx + 1;
  }

  categories.push({
    id: 'SLIMEFUN_CORE',
    keyName: 'slimefun_core',
    tier: 99,
    iconMaterial: 'SLIME_BALL',
    modelPath: null,
    rawName: '&a&lSlimefun4 基礎材料',
    originalName: 'Slimefun4 核心材料',
    name: 'Slimefun4 基礎材料',
    lore: ['&7Slimefun4 RC-37 標準基礎礦粉、合金、電路板、電容與前置機器'],
    lorePlain: ['Slimefun4 RC-37 標準基礎礦粉、合金、電路板、電容與前置機器'],
  });

  return categories.sort((a, b) => a.tier - b.tier);
}

// ==================== 3. 複製資源包與釣魚材質並建立索引 ====================
function copyAndIndexTextures() {
  fs.rmSync(OUT_TEXTURES_DIR, { recursive: true, force: true });
  fs.mkdirSync(OUT_TEXTURES_DIR, { recursive: true });

  const textures = [];
  const modelToTexture = {};

  const groupLabels = {
    fish: '生態收集魚',
    rod: '生態釣竿',
    accessory: '裝飾與配件',
    gem: '寶石與結晶',
    modular: '模塊化重工機械',
    storage: '簡易儲物終端',
    cableway: '空中纜車',
    elevator: '平滑實體電梯',
    root: '核心裝置與能源',
  };

  const textureZhHints = {
    bridge_terminal: '實用橋接終端',
    flux_controller: '通量總控制台',
    flux_plug: '通量輸入點',
    flux_point: '通量輸出點',
    soul_forge_core: '鑄魂銘刻核心',
    soul_inscription_forge: '鑄魂銘刻台',
    'rod/rod_t1': 'T1 生態釣竿',
    'rod/rod_t2': 'T2 生態釣竿',
    'rod/rod_t3': 'T3 生態釣竿',
    'rod/rod_t4': 'T4 生態釣竿',
    'rod/rod_t5': 'T5 生態釣竿',
    'storage/storage_terminal': '儲存終端',
    'storage/crafting_terminal': '合成終端',
    'storage/wireless_storage_terminal': '無線儲存終端',
    'storage/wireless_crafting_terminal': '無線合成終端',
    'storage/storage_terminal_casing': '儲物終端機殼',
    'modular/casing': '工業機械外殼',
    'modular/glass': '強化工業觀察玻璃',
    'modular/controller_assembly': '自動組裝線控制器',
    'modular/controller_alchemy': '工業煉金發酵槽控制器',
    'modular/controller_blast_furnace': '工業電弧高爐控制器',
    'modular/controller_crusher': '雙齒輪粉碎磨坊控制器',
    'modular/controller_greenhouse': '無塵水培溫室控制器',
    'modular/controller_soul_simulator': '電磁靈魂模擬塔控制器',
    'modular/controller_washer': '工業離心洗礦廠控制器',
    'modular/frame_beam': '工業骨架橫樑',
    'modular/frame_pillar': '工業骨架立柱',
    'modular/hatch_energy': '能源輸入倉',
    'modular/hatch_fluid': '流體／觸媒倉',
    'modular/hatch_input': '物品輸入倉',
    'modular/hatch_output': '物品輸出倉',
    'modular/hatch_parallel': '並行控制倉',
    'modular/hatch_me_input': 'ME 輸入倉',
    'modular/hatch_me_output': 'ME 輸出倉',
    'modular/hatch_me_pattern': 'ME 樣板聯動倉',
    'modular/status_idle': '狀態燈：待機',
    'modular/status_running': '狀態燈：運轉中',
    'modular/status_boost': '狀態燈：超頻加速',
    'modular/status_error': '狀態燈：異常警示',
    'accessory/feather_cloak': '羽翼披風',
    'accessory/magma_heart': '熔岩之心',
    'accessory/mithril_ring': '秘銀戒指',
    'accessory/night_goggles': '夜視護目鏡',
    'accessory/obsidian_necklace': '黑曜石項鍊',
    'accessory/restock_bracelet': '補貨手環',
    'accessory/strider_anklet': '熾足腳環',
    'accessory/tidal_shell': '潮汐貝殼',
    'accessory/xp_bracelet': '經驗手環',
    'gem/gem_amethyst_gem': '紫晶寶石',
    'gem/gem_dust': '寶石粉塵',
    'gem/gem_ruby': '紅寶石',
    'gem/gem_sapphire': '藍寶石',
    'gem/gem_topaz': '黃玉寶石',
    'elevator/pulley': '電梯捲揚機主機',
    'elevator/call_panel': '樓層呼叫面板',
    'elevator/cabin_kit': '轎廂主題套件',
    'elevator/wrench': '電梯調校扳手',
    'elevator/cabin_walnut_brass': '胡桃木黃銅古典梯 3D 轎廂',
    'elevator/cabin_panorama_glass': '全景玻璃現代觀光梯 3D 轎廂',
    'elevator/cabin_copper_freight': '切製銅工業貨梯 3D 轎廂',
    'elevator/pulley_drum': '電梯動態旋轉捲揚滾筒',
  };

  const itemTexDir = path.join(RP_TEXTURES_ROOT, 'item');
  const textureDataMap = {};
  const textureScaleMap = {};

  const recordDataUri = (relPath, fullPath) => {
    const buf = fs.readFileSync(fullPath);
    const key = `textures/${relPath}`;
    textureDataMap[key] = `data:image/png;base64,${buf.toString('base64')}`;
    textureScaleMap[key] = analyzePngScale(buf);
  };

  for (const full of walkFiles(itemTexDir, '.png')) {
    const rel = path.relative(itemTexDir, full).replace(/\\/g, '/');
    const dest = path.join(OUT_TEXTURES_DIR, rel);
    fs.mkdirSync(path.dirname(dest), { recursive: true });
    fs.copyFileSync(full, dest);
    recordDataUri(rel, full);

    const key = rel.replace(/\.png$/, '');
    const segs = key.split('/');
    const group = segs.length > 1 ? segs[0] : 'root';
    const baseName = segs[segs.length - 1];

    modelToTexture[key] = `textures/${rel}`;
    if (group === 'rod' && /^rod_t(\d)$/.test(baseName)) {
      const tier = baseName.slice(-1);
      modelToTexture[`rod/tier${tier}`] = `textures/${rel}`;
    }

    textures.push({
      id: key,
      name: textureZhHints[key] || baseName.replace(/_/g, ' '),
      fileName: path.basename(rel),
      group,
      groupLabel: groupLabels[group] || group,
      path: `textures/${rel}`,
      resourcepackPath: `assets/sfutilitybridge/textures/item/${rel}`,
    });
  }

  // Also check if fishing-textures has any PNG not already copied
  for (const full of walkFiles(FISHING_TEXTURES_ROOT, '.png')) {
    const base = path.basename(full).replace(/^\d+_/, '');
    const relDir = path.relative(FISHING_TEXTURES_ROOT, path.dirname(full));
    const targetSub = relDir === 'rods' ? 'rod' : relDir === 'accessories' ? 'accessory' : relDir === 'gems' ? 'gem' : 'fish';
    const expectedKey = `${targetSub}/${base.replace(/\.png$/, '')}`;
    if (!modelToTexture[expectedKey]) {
      const rel = `${expectedKey}.png`;
      const dest = path.join(OUT_TEXTURES_DIR, rel);
      fs.mkdirSync(path.dirname(dest), { recursive: true });
      fs.copyFileSync(full, dest);
      recordDataUri(rel, full);
      modelToTexture[expectedKey] = `textures/${rel}`;
    }
  }

  // Bundle Slimefun4 core textures extracted from user's Slimefun-PC-26.3-v5.zip release
  const sfPackDir = path.join(WEB_ROOT, 'assets/slimefun-textures');
  const sfPackTextureById = {};
  if (fs.existsSync(sfPackDir)) {
    for (const full of walkFiles(sfPackDir, '.png')) {
      const file = path.basename(full);
      const idUpper = file.replace(/\.png$/i, '').toUpperCase();
      const relKey = `textures/slimefun/${file}`;
      const buf = fs.readFileSync(full);
      textureDataMap[relKey] = `data:image/png;base64,${buf.toString('base64')}`;
      textureScaleMap[relKey] = analyzePngScale(buf);
      sfPackTextureById[idUpper] = relKey;
    }
  }

  const outTexMapPath = path.join(WEB_ROOT, 'src/data/textureMap.json');
  fs.mkdirSync(path.dirname(outTexMapPath), { recursive: true });
  fs.writeFileSync(outTexMapPath, JSON.stringify(textureDataMap), 'utf8');

  return { textures, modelToTexture, sfPackTextureById, textureScaleMap };
}

// ==================== 4. 抽取生態釣魚（36魚 + 12模組 + fishing.yml + T1~T5升階） ====================
function extractFishingData(modelToTexture) {
  const speciesSrc = readJava('fishing/FishSpecies.java');
  const poolSrc = readJava('fishing/FishBiomePool.java');
  const raritySrc = readJava('fishing/FishRarity.java');
  const modSrc = readJava('fishing/FishingRodModule.java');
  const ymlSrc = fs.readFileSync(path.join(RESOURCES_ROOT, 'gameplay/fishing.yml'), 'utf8');

  const poolNames = {};
  for (const m of poolSrc.matchAll(/([A-Z_]+)\s*\(\s*"([^"]+)"\s*,\s*"([^"]+)"/g)) {
    poolNames[m[1]] = { id: m[2], name: m[3] };
  }
  const rarityInfo = {};
  for (const m of raritySrc.matchAll(/([A-Z_]+)\s*\(\s*"([^"]+)"\s*,\s*"([^"]+)"/g)) {
    rarityInfo[m[1]] = { name: m[2], colorCode: m[3] };
  }
  const condHints = {};
  for (const m of speciesSrc.matchAll(/^\s+([A-Z_]+)\s*\("([^"]+)"\)/gm)) {
    condHints[m[1]] = m[2];
  }

  const species = [];
  const spRe =
    /^\s+([A-Z0-9_]+)\s*\(\s*"([^"]+)"\s*,\s*"([^"]+)"\s*,\s*FishRarity\.([A-Z]+)\s*,\s*FishBiomePool\.([A-Z]+)\s*,\s*Condition\.([A-Z_]+)\s*,\s*(\d+)\s*,\s*(\d+)\s*,\s*(true|false)\s*\)/gm;
  let idx = 1;
  for (const m of speciesSrc.matchAll(spRe)) {
    const id = m[2];
    const rarity = m[4];
    const pool = m[5];
    const condition = m[6];
    species.push({
      index: idx++,
      enumName: m[1],
      id,
      name: m[3],
      rarity,
      rarityLabel: rarityInfo[rarity]?.name || rarity,
      pool,
      poolLabel: poolNames[pool]?.name || pool,
      condition,
      conditionLabel: condHints[condition] || condition,
      minCm: Number(m[7]),
      maxCm: Number(m[8]),
      active: m[9] === 'true',
      texture: modelToTexture[`fish/${id}`] || null,
    });
  }

  const modules = [];
  const modRe =
    /^\s+([A-Z0-9_]+)\s*\(\s*"([^"]+)"\s*,\s*"([^"]+)"\s*,\s*"([^"]+)"\s*,\s*(true|false)\s*\)/gm;
  for (const m of modSrc.matchAll(modRe)) {
    modules.push({
      enumName: m[1],
      id: m[2],
      slimefunId: `SFU_ROD_MODULE_${m[1]}`,
      name: m[3],
      description: m[4],
      coreModule: m[5] === 'true',
    });
  }

  // Parse fishing.yml numbers
  const numVal = (key, fallback) => {
    const mm = ymlSrc.match(new RegExp(`${key}:\\s*([0-9.]+)`));
    return mm ? Number(mm[1]) : fallback;
  };

  const config = {
    triggerChance: {
      vanilla: numVal('vanilla', 0.35),
      tier1: numVal('tier1', 0.4),
      tier2: numVal('tier2', 0.45),
      tier3: numVal('tier3', 0.5),
      tier4: numVal('tier4', 0.55),
      tier5: numVal('tier5', 0.6),
    },
    rarityWeights: {
      common: numVal('common', 65.0),
      rare: numVal('rare', 26.0),
      epic: numVal('epic', 8.75),
      legendary: numVal('legendary', 0.25),
    },
    maxLegendaryRealChance: numVal('max-legendary-real-chance', 0.008),
    afkSameSpotCasts: numVal('same-spot-casts', 150),
    afkWindowMinutes: numVal('legendary-window-minutes', 30),
  };

  const rodTiers = [1, 2, 3, 4, 5].map((tier) => ({
    tier,
    id: `SFU_FISHING_ROD_T${tier}`,
    name: `T${tier} 生態釣竿`,
    triggerChance: config.triggerChance[`tier${tier}`],
    moduleSlots: tier <= 2 ? 1 : tier <= 4 ? 2 : 3,
    texture: modelToTexture[`rod/rod_t${tier}`] || null,
    upgradeFromPrev:
      tier === 1
        ? null
        : {
            scales: tier * 4,
            fishOil: tier * 2,
            expLevels: tier * 5,
          },
  }));

  return { species, modules, rodTiers, config };
}

// ==================== 5. 抽取等價材料群組 ====================
function extractEquivalenceGroups() {
  const src = readJava('slimefun/RecipeEquivalenceManager.java');
  const groups = [];
  const seen = new Set();

  const addGroup = (name, tokens, category) => {
    if (seen.has(name) || tokens.length < 2) return;
    seen.add(name);
    groups.push({ id: name, category, tokens });
  };

  addGroup('copper_ingot', ['VANILLA:COPPER_INGOT', 'SF:COPPER_INGOT'], 'core');

  const re = /Map\.entry\(\s*"([^"]+)"\s*,\s*List\.of\(([^)]+)\)\s*\)/g;
  for (const m of src.matchAll(re)) {
    const tokens = [...m[2].matchAll(/"([^"]+)"/g)].map((t) => t[1]);
    addGroup(m[1], tokens, 'culinary');
  }

  return groups;
}

// ==================== 6. 抽取全部 SFUtilityBridge 自訂物品與配方 ====================
function parseIngredientToken(rawToken, localVarMap, constMap) {
  const t = rawToken.replace(/\/\/[^\n]*/g, '').trim();
  if (!t || t === 'null') return null;

  // new ItemStack(Material.XXX, amount?) or new ItemStack(chainMat)
  let m = t.match(/new\s+ItemStack\s*\(\s*Material\.([A-Z0-9_]+)(?:\s*,\s*(\d+))?\s*\)/);
  if (m) return { kind: 'VANILLA', id: m[1], amount: m[2] ? Number(m[2]) : 1 };

  if (/new\s+ItemStack\s*\(\s*chainMat\s*\)/.test(t)) {
    return { kind: 'VANILLA', id: 'IRON_CHAIN', amount: 1 };
  }

  // new SlimefunItemStack(varRef, amount)
  m = t.match(/new\s+SlimefunItemStack\s*\(\s*([a-zA-Z0-9_]+)\s*,\s*(\d+)\s*\)/);
  if (m && localVarMap[m[1]]) {
    return { kind: 'SF', id: localVarMap[m[1]], amount: Number(m[2]) };
  }

  // SlimefunItems.XXX
  m = t.match(/^SlimefunItems\.([A-Z0-9_]+)$/);
  if (m) return { kind: 'SF', id: m[1], amount: 1 };

  // coreStacks.get(ChunkDestroyerTier.T1)
  m = t.match(/coreStacks\.get\(\s*ChunkDestroyerTier\.(T\d)\s*\)/);
  if (m) return { kind: 'SF', id: `SFU_CHUNK_DESTROYER_${m[1]}`, amount: 1 };

  // Local variable referencing another SlimefunItemStack
  if (localVarMap[t]) {
    return { kind: 'SF', id: localVarMap[t], amount: 1 };
  }
  const bare = t.replace(/^this\./, '');
  if (localVarMap[bare]) {
    return { kind: 'SF', id: localVarMap[bare], amount: 1 };
  }

  // Method calls or helper expressions returning vanilla ItemStack
  if (t.includes('Material.')) {
    const mm = t.match(/Material\.([A-Z0-9_]+)/);
    if (mm) return { kind: 'VANILLA', id: mm[1], amount: 1 };
  }

  // Constant SF ID
  if (constMap[t]) return { kind: 'SF', id: constMap[t], amount: 1 };

  const slimeAeFallbacks = {
    meInterface: 'CARGO_MANAGER',
    meImport: 'CARGO_INPUT_NODE',
    meExport: 'CARGO_OUTPUT_NODE_2',
    mePattern: 'CARGO_MANAGER',
    allocator: 'CARGO_MOTOR',
  };
  if (slimeAeFallbacks[t]) return { kind: 'SF', id: slimeAeFallbacks[t], amount: 1 };

  return { kind: 'UNKNOWN', id: t, amount: 1 };
}

function parseRecipeArray(arrayBraceContent, localVarMap, constMap) {
  const parts = splitTopLevelArgs(arrayBraceContent);
  const grid = parts.slice(0, 9).map((p) => parseIngredientToken(p, localVarMap, constMap));
  while (grid.length < 9) grid.push(null);
  return grid;
}

function extractAllSfuItems(constMap, modelToTexture, fishingData) {
  const itemsById = new Map();

  const putItem = (item) => {
    if (!item || !item.id) return;
    const prev = itemsById.get(item.id);
    // Avoid overwriting a real recipe item with a bare reference stack (like inBusT1Ref)
    if (prev && prev.recipe && !item.recipe) return;
    itemsById.set(item.id, {
      ...prev,
      ...item,
      lore: item.lore?.length ? item.lore : prev?.lore || [],
      lorePlain: (item.lore?.length ? item.lore : prev?.lore || []).map(stripMcColors).filter(Boolean),
    });
  };

  const resolveModelTex = (modelPath) => {
    if (!modelPath) return null;
    if (modelToTexture[modelPath]) return modelToTexture[modelPath];
    return null;
  };

  // Helper to scan a standard Java registry file
  function parseRegistryFile(relPath, defaultCategory) {
    const src = readJava(relPath);

    // 1. Detect category references per variable/file
    const catMatch = src.match(/SfuSubCategory\.([A-Z_]+)/);
    const fileCategory = defaultCategory || (catMatch ? catMatch[1] : 'TOOLS');

    // 2. Map variable -> SlimefunItemStack metadata
    const varStacks = {};
    const localVarToId = {};
    const stackRe =
      /(?:(?:this\.)?([a-zA-Z0-9_]+)\s*=\s*)?new\s+SlimefunItemStack\s*\(/g;
    let m;
    while ((m = stackRe.exec(src)) !== null) {
      const varName = m[1] || null;
      const openIdx = m.index + m[0].length - 1;
      const bal = extractBalanced(src, openIdx);
      if (!bal) continue;
      const args = splitTopLevelArgs(bal.content);
      // Skip output-clone form: new SlimefunItemStack(baseVar, 8)
      if (args.length === 2 && /^\d+$/.test(args[1])) continue;
      if (args.length < 3) continue;

      let idExpr = args[0].trim();
      let itemId = parseJavaStringExpr(idExpr, constMap);
      if (!itemId && constMap[idExpr]) itemId = constMap[idExpr];
      if (!itemId) continue; // skip loop-based dynamic constructors handled explicitly below

      let matExpr = args[1].trim();
      let material = 'PAPER';
      const matM = matExpr.match(/Material\.([A-Z0-9_]+)/);
      if (matM) material = matM[1];
      else if (matExpr.includes('chainMat')) material = 'IRON_CHAIN';
      else if (matExpr.includes('WINDMILL')) material = 'WAXED_COPPER_BULB';
      else if (matExpr.includes('WATERWHEEL')) material = 'WAXED_COPPER_GRATE';
      else if (matExpr.includes('getControllerMaterial')) material = 'SCULK_CATALYST';
      else if (matExpr.includes('getPlugMaterial')) material = 'REDSTONE_BLOCK';
      else if (matExpr.includes('getPointMaterial')) material = 'END_PORTAL_FRAME';
      else if (matExpr.includes('getFrameMaterial')) material = 'DEEPSLATE_BRICKS';
      else if (matExpr.includes('getCoreMaterial')) material = 'LODESTONE';

      const rawName = parseJavaStringExpr(args[2], constMap);
      const lore = args
        .slice(3)
        .map((a) => parseJavaStringExpr(a, constMap))
        .filter((s) => s !== null && s !== undefined);

      // Ignore Ref-only stacks (like inBusT1Ref)
      if (varName && varName.endsWith('Ref')) {
        localVarToId[varName] = itemId;
        continue;
      }

      const meta = {
        id: itemId,
        rawName,
        name: stripMcColors(rawName) || itemId,
        material,
        lore,
        category: fileCategory,
        source: 'SFU',
        sourceFile: `src/main/java/com/kubryan/sfutilitybridge/${relPath}`,
        recipeType: 'ENHANCED_CRAFTING_TABLE',
        outputAmount: 1,
        recipe: null,
        texture: null,
      };
      if (varName) {
        varStacks[varName] = meta;
        localVarToId[varName] = itemId;
      }
      putItem(meta);
    }

    // 3. Detect model assignments: applyItemModel(var, "path") or Class.CONST
    for (const mm of src.matchAll(
      /(?:applyOptionalItemModel|applyItemModel)\s*\(\s*(?:this\.)?([a-zA-Z0-9_]+)\s*,\s*(?:"([^"]+)"|([A-Za-z0-9_]+)\.([A-Z0-9_]+))\s*\)/g
    )) {
      const v = mm[1];
      let modelPath = mm[2];
      if (!modelPath && mm[3] && mm[4]) {
        const storageModelMap = {
          MODEL_STORAGE_TERMINAL: 'storage/storage_terminal',
          MODEL_CRAFTING_TERMINAL: 'storage/crafting_terminal',
          MODEL_WIRELESS_STORAGE: 'storage/wireless_storage_terminal',
          MODEL_WIRELESS_CRAFTING: 'storage/wireless_crafting_terminal',
        };
        modelPath = storageModelMap[mm[4]] || constMap[`${mm[3]}.${mm[4]}`] || constMap[mm[4]];
      }
      if (varStacks[v] && modelPath) {
        varStacks[v].texture = resolveModelTex(modelPath);
        putItem(varStacks[v]);
      }
    }

    // 4. Named ItemStack[] recipe variables
    const recipeVars = {};
    const rvRe = /ItemStack\[\]\s+([a-zA-Z0-9_]+)\s*=\s*(?:new\s+ItemStack\[\]\s*)?\{/g;
    while ((m = rvRe.exec(src)) !== null) {
      const rName = m[1];
      const braceIdx = m.index + m[0].length - 1;
      const bal = extractBalanced(src, braceIdx, '{', '}');
      if (bal) {
        recipeVars[rName] = parseRecipeArray(bal.content, localVarToId, constMap);
      }
    }

    // 5. Match registrations: new Something(group, itemVar, RecipeType.XXX, recipeExpr, optionalOutput)
    const regRe = /new\s+([A-Za-z0-9_<>.\s]+?)\s*\(/g;
    while ((m = regRe.exec(src)) !== null) {
      const cls = m[1].trim();
      if (
        cls === 'SlimefunItemStack' ||
        cls === 'ItemStack' ||
        cls === 'NamespacedKey' ||
        cls === 'PotionEffect' ||
        cls === 'ArrayList' ||
        cls === 'HashMap' ||
        cls === 'LinkedHashMap'
      ) {
        continue;
      }
      const openIdx = m.index + m[0].length - 1;
      const bal = extractBalanced(src, openIdx);
      if (!bal) continue;
      // Check if followed by .register( or assigned then registered
      const args = splitTopLevelArgs(bal.content);
      if (args.length < 4) continue;

      // Find which arg is a known stack var
      const stackArgIdx = args.findIndex((a) => {
        const clean = a.replace(/^this\./, '').trim();
        return Boolean(varStacks[clean]);
      });
      if (stackArgIdx === -1) continue;
      const stackVar = args[stackArgIdx].replace(/^this\./, '').trim();
      const targetMeta = varStacks[stackVar];

      // Find RecipeType arg
      const rtArg = args.find((a) => a.includes('RecipeType.'));
      if (rtArg) {
        const rtm = rtArg.match(/RecipeType\.([A-Z0-9_]+)/);
        if (rtm) targetMeta.recipeType = rtm[1];
      } else if (cls.includes('Multiblock') || cls.includes('Rig')) {
        targetMeta.recipeType = 'MULTIBLOCK';
        targetMeta.isMultiblockBlueprint = true;
      }

      // Find recipe array arg
      const recipeArg = args.find((a) => a.includes('new ItemStack[]') || recipeVars[a.trim()]);
      if (recipeArg) {
        const cleanR = recipeArg.trim();
        if (recipeVars[cleanR]) {
          targetMeta.recipe = recipeVars[cleanR];
        } else {
          const bIdx = cleanR.indexOf('{');
          if (bIdx !== -1) {
            const rBal = extractBalanced(cleanR, bIdx, '{', '}');
            if (rBal) targetMeta.recipe = parseRecipeArray(rBal.content, localVarToId, constMap);
          }
        }
      }

      // Check output amount (e.g. new SlimefunItemStack(var, 8) or cableOutput or frameOutput)
      for (const a of args.slice(stackArgIdx + 1)) {
        const outM = a.match(/new\s+SlimefunItemStack\s*\(\s*[a-zA-Z0-9_]+\s*,\s*(\d+)\s*\)/);
        if (outM) {
          targetMeta.outputAmount = Number(outM[1]);
        } else if (a.includes('cableOutput')) {
          targetMeta.outputAmount = 8;
        } else if (a.includes('frameOutput')) {
          targetMeta.outputAmount = 6;
        }
      }

      putItem(targetMeta);
    }
  }

  // Run standard parser over all 20 SFU registry files
  parseRegistryFile('storage/StorageSlimefunRegistry.java', 'STORAGE');
  parseRegistryFile('flux/FluxSlimefunRegistry.java', 'FLUX_ENERGY');
  parseRegistryFile('logistics/HopperCounterManager.java', 'LOGISTICS');
  parseRegistryFile('logistics/HopperFilterManager.java', 'LOGISTICS');
  parseRegistryFile('cardboard/CardboardBoxModule.java', 'LOGISTICS');
  parseRegistryFile('conveyor/ConveyorSlimefunRegistry.java', 'LOGISTICS');
  parseRegistryFile('chunkloader/ChunkLoaderSlimefunRegistry.java', 'DIMENSION');
  parseRegistryFile('portal/PortalSlimefunRegistry.java', 'DIMENSION');
  parseRegistryFile('inscription/SoulInscriptionSlimefunRegistry.java', 'SOUL_FORGE');
  parseRegistryFile('multiblock/MultiblockWrenchItem.java', 'TOOLS');
  parseRegistryFile('debugstick/DebugStickManager.java', 'TOOLS');
  parseRegistryFile('decor/DecorToolManager.java', 'TOOLS');
  parseRegistryFile('lightblock/LightBlockManager.java', 'TOOLS');
  parseRegistryFile('compass/BiomeCompassManager.java', 'TOOLS');
  parseRegistryFile('farm/FarmManagerService.java', 'FARMING');
  parseRegistryFile('fishing/FishingSlimefunRegistry.java', 'FISHING');
  parseRegistryFile('cableway/CablewaySlimefunRegistry.java', 'SKY_TRANSIT');
  parseRegistryFile('elevator/ElevatorSlimefunRegistry.java', 'SKY_TRANSIT');
  parseRegistryFile('kinetic/KineticSlimefunRegistry.java', 'KINETIC_ENERGY');
  parseRegistryFile('crusher/CrushingMillSlimefunRegistry.java', 'HEAVY_INDUSTRY');
  parseRegistryFile('modular/ModularSlimefunRegistry.java', 'HEAVY_INDUSTRY');

  // ===== Dynamic/Helper items that standard constructor scanning doesn't expand =====

  // A. Fishing: T1 Rod texture, 12 Rod Modules, and 8 Fish Dishes
  const rodT1 = itemsById.get('SFU_FISHING_ROD_T1');
  if (rodT1) {
    rodT1.texture = resolveModelTex('rod/tier1');
    putItem(rodT1);
  }
  const fishRegSrc = readJava('fishing/FishingSlimefunRegistry.java');
  const modCoreMap = {};
  for (const m of fishRegSrc.matchAll(/case\s+([A-Z_]+)\s*->\s*new\s+ItemStack\(Material\.([A-Z0-9_]+)\)/g)) {
    modCoreMap[m[1]] = m[2];
  }
  for (const mod of fishingData.modules) {
    const coreMat = modCoreMap[mod.enumName] || 'PRISMARINE_CRYSTALS';
    putItem({
      id: mod.slimefunId,
      rawName: `&b&l${mod.name}`,
      name: mod.name,
      material: mod.coreModule ? 'PRISMARINE_CRYSTALS' : 'AMETHYST_SHARD',
      lore: [`&7${mod.description}`, '&8▸ 於 SFU 釣魚工作台安裝至生態釣竿'],
      category: 'FISHING',
      source: 'SFU',
      sourceFile: 'src/main/java/com/kubryan/sfutilitybridge/fishing/FishingSlimefunRegistry.java',
      recipeType: 'ENHANCED_CRAFTING_TABLE',
      outputAmount: 1,
      texture: null,
      recipe: [
        { kind: 'SF', id: 'SFU_FISH_SCALES', amount: 1 },
        { kind: 'SF', id: 'REINFORCED_ALLOY_INGOT', amount: 1 },
        { kind: 'SF', id: 'SFU_FISH_SCALES', amount: 1 },
        { kind: 'SF', id: 'SFU_REFINED_FISH_OIL', amount: 1 },
        { kind: 'VANILLA', id: coreMat, amount: 1 },
        { kind: 'SF', id: 'SFU_REFINED_FISH_OIL', amount: 1 },
        { kind: 'SF', id: 'MAGIC_LUMP_3', amount: 1 },
        { kind: 'SF', id: 'ENDER_LUMP_2', amount: 1 },
        { kind: 'SF', id: 'MAGIC_LUMP_3', amount: 1 },
      ],
    });
  }

  // 8 Fish Dishes via registerDish(...)
  const dishRe = /registerDish\s*\(/g;
  let dm;
  while ((dm = dishRe.exec(fishRegSrc)) !== null) {
    const bal = extractBalanced(fishRegSrc, dm.index + dm[0].length - 1);
    if (!bal) continue;
    const args = splitTopLevelArgs(bal.content);
    if (args.length < 7) continue;
    const id = parseJavaStringExpr(args[1]);
    if (!id || !id.startsWith('SFU_')) continue;
    const mat = args[2].replace('Material.', '').trim();
    const rawName = parseJavaStringExpr(args[3]);
    const nutrition = Number(args[4]);
    const saturation = parseFloat(args[5]);
    const bIdx = args[6].indexOf('{');
    const rBal = bIdx !== -1 ? extractBalanced(args[6], bIdx, '{', '}') : null;
    const recipe = rBal
      ? parseRecipeArray(rBal.content, { scalesItem: 'SFU_FISH_SCALES', oilItem: 'SFU_REFINED_FISH_OIL' }, constMap)
      : null;
    const effects = [...(args[7] || '').matchAll(/PotionEffectType\.([A-Z_]+)/g)].map((e) => e[1]);
    const clearsPoison = args[8]?.trim() === 'true';
    const lore = [
      `&7飽食度：&6+${nutrition} &8| &7飽和度：&e+${saturation}`,
      ...(effects.length ? [`&a增益效果：&f${effects.join('、')}`] : []),
      ...(clearsPoison ? ['&a特殊效果：&f解除中毒與凋零負面狀態'] : []),
    ];
    putItem({
      id,
      rawName,
      name: stripMcColors(rawName),
      material: mat,
      lore,
      category: 'FISHING_FOOD',
      source: 'SFU',
      sourceFile: 'src/main/java/com/kubryan/sfutilitybridge/fishing/FishingSlimefunRegistry.java',
      recipeType: 'ENHANCED_CRAFTING_TABLE',
      outputAmount: 1,
      texture: null,
      recipe,
    });
  }

  // B. Agro Machines (5 machines from AgroMachineType + AgroMachineService.registerMachine)
  const agroTypeSrc = readJava('farm/AgroMachineType.java');
  const agroSrvSrc = readJava('farm/AgroMachineService.java');
  const agroTypes = {};
  for (const m of agroTypeSrc.matchAll(
    /([A-Z_]+)\s*\(\s*"(SFU_[A-Z_]+)"\s*,\s*"([^"]+)"\s*,\s*Material\.([A-Z0-9_]+)/g
  )) {
    agroTypes[m[1]] = { id: m[2], rawName: m[3], material: m[4] };
  }
  const agroRegRe = /registerMachine\s*\(/g;
  let am;
  while ((am = agroRegRe.exec(agroSrvSrc)) !== null) {
    const bal = extractBalanced(agroSrvSrc, am.index + am[0].length - 1);
    if (!bal) continue;
    const args = splitTopLevelArgs(bal.content);
    if (args.length < 5) continue;
    const typeM = args[1].match(/AgroMachineType\.([A-Z_]+)/);
    if (!typeM || !agroTypes[typeM[1]]) continue;
    const info = agroTypes[typeM[1]];
    const rawName = parseJavaStringExpr(args[2], constMap) || info.rawName;
    const loreBraceIdx = args[3].indexOf('{');
    const loreBal = loreBraceIdx !== -1 ? extractBalanced(args[3], loreBraceIdx, '{', '}') : null;
    const lore = loreBal
      ? splitTopLevelArgs(loreBal.content)
          .map((expr) =>
            parseJavaStringExpr(expr.replace(/\bforestrySize\b/g, '"21"'), constMap)
          )
          .filter((s) => s !== null && s !== undefined)
      : [];
    const recBraceIdx = args[4].indexOf('{');
    const recBal = recBraceIdx !== -1 ? extractBalanced(args[4], recBraceIdx, '{', '}') : null;
    const recipe = recBal ? parseRecipeArray(recBal.content, {}, constMap) : null;

    putItem({
      id: info.id,
      rawName,
      name: stripMcColors(rawName),
      material: info.material,
      lore,
      category: 'FARMING',
      source: 'SFU',
      sourceFile: 'src/main/java/com/kubryan/sfutilitybridge/farm/AgroMachineService.java',
      recipeType: 'ENHANCED_CRAFTING_TABLE',
      outputAmount: 1,
      texture: null,
      recipe,
    });
  }

  // C. Chunk Destroyer T1..T5 Cores & Rigs
  const cdTierSrc = readJava('chunkdestroyer/ChunkDestroyerTier.java');
  const cdRegSrc = readJava('chunkdestroyer/ChunkDestroyerSlimefunRegistry.java');
  const cdTiers = [];
  const cdEnumRe = /(T\d)\s*\(/g;
  let cm;
  const parseJavaInt = (raw) => {
    const cleaned = String(raw || '')
      .replace(/\/\/[^\n]*/g, '')
      .replace(/\/\*[\s\S]*?\*\//g, '')
      .replace(/_/g, '')
      .trim();
    const m = cleaned.match(/-?\d+/);
    return m ? Number(m[0]) : 0;
  };

  while ((cm = cdEnumRe.exec(cdTierSrc)) !== null) {
    const tierKey = cm[1];
    const bal = extractBalanced(cdTierSrc, cm.index + cm[0].length - 1);
    if (!bal) continue;
    const args = splitTopLevelArgs(bal.content);
    if (args.length < 18) continue;
    cdTiers.push({
      tierKey,
      level: parseJavaInt(args[0]),
      coreId: parseJavaStringExpr(args[1]),
      rigId: parseJavaStringExpr(args[2]),
      coreRawName: parseJavaStringExpr(args[3]),
      rigRawName: parseJavaStringExpr(args[4]),
      coreMat: args[5].replace('Material.', '').trim(),
      pillarMat: args[6].replace('Material.', '').trim(),
      pillarLabel: parseJavaStringExpr(args[7]),
      frameMat: args[8].replace('Material.', '').trim(),
      frameLabel: parseJavaStringExpr(args[9]),
      trussMat: args[10].replace('Material.', '').trim(),
      trussLabel: parseJavaStringExpr(args[11]),
      capMat: args[12].replace('Material.', '').trim(),
      capLabel: parseJavaStringExpr(args[13]),
      blocksPerCycle: parseJavaInt(args[14]),
      energyPerBlock: parseJavaInt(args[15]),
      capacity: parseJavaInt(args[16]),
      unlockSummary: parseJavaStringExpr(args[18]),
    });
    cdEnumRe.lastIndex = bal.endIdx + 1;
  }

  const cdRecipes = {};
  const cdCaseRe = /case\s+(T\d)\s*->\s*new\s+ItemStack\[\]\s*\{/g;
  while ((cm = cdCaseRe.exec(cdRegSrc)) !== null) {
    const bal = extractBalanced(cdRegSrc, cm.index + cm[0].length - 1, '{', '}');
    if (bal) cdRecipes[cm[1]] = parseRecipeArray(bal.content, {}, constMap);
  }
  for (const t of cdTiers) {
    putItem({
      id: t.coreId,
      rawName: t.coreRawName,
      name: stripMcColors(t.coreRawName),
      material: t.coreMat,
      lore: [
        `&75×5×4 區塊破壞龍門鑽井架中央核心（${t.tierKey}，每 0.5 秒挖 ${t.blocksPerCycle} 格）`,
        `&7單格耗電：&b${t.energyPerBlock} J &8| &7內建電容：&e${t.capacity.toLocaleString('en-US')} J`,
        `&7結構主材：&f${t.pillarLabel} &7／ &f${t.frameLabel}`,
        ...(t.unlockSummary ? [`&a解鎖功能：&f${t.unlockSummary}`] : []),
      ],
      category: 'HEAVY_MINING',
      source: 'SFU',
      sourceFile: 'src/main/java/com/kubryan/sfutilitybridge/chunkdestroyer/ChunkDestroyerSlimefunRegistry.java',
      recipeType: 'ENHANCED_CRAFTING_TABLE',
      outputAmount: 1,
      texture: null,
      recipe: cdRecipes[t.tierKey] || null,
    });
    putItem({
      id: t.rigId,
      rawName: t.rigRawName,
      name: stripMcColors(t.rigRawName),
      material: t.pillarMat,
      lore: [
        `&75×5×4 區塊破壞器多方塊結構藍圖（${t.tierKey}）`,
        '&b▸ 可於「結構藍圖」分頁查看完整逐層建造圖',
      ],
      category: 'HEAVY_MINING',
      source: 'SFU',
      sourceFile: 'src/main/java/com/kubryan/sfutilitybridge/chunkdestroyer/ChunkDestroyerSlimefunRegistry.java',
      recipeType: 'MULTIBLOCK',
      isMultiblockBlueprint: true,
      outputAmount: 1,
      texture: null,
      recipe: null,
    });
  }

  // D. Modular Machinery Helper Hatches (registerBusHatch / registerEnergyHatch / registerParallelHatch / registerFluidHatch)
  const modSrc = readJava('modular/ModularSlimefunRegistry.java');
  const modLocalVars = {
    casingStack: 'SFU_MM_CASING',
    glassStack: 'SFU_MM_GLASS',
    inBusT1Ref: 'SFU_MM_INPUT_BUS_T1',
    inBusT2Ref: 'SFU_MM_INPUT_BUS_T2',
    outBusT1Ref: 'SFU_MM_OUTPUT_BUS_T1',
    outBusT2Ref: 'SFU_MM_OUTPUT_BUS_T2',
    enT1Ref: 'SFU_MM_ENERGY_HATCH_T1',
    enT2Ref: 'SFU_MM_ENERGY_HATCH_T2',
    parT1Ref: 'SFU_MM_PARALLEL_HATCH_T1',
    parT2Ref: 'SFU_MM_PARALLEL_HATCH_T2',
    flT1Ref: 'SFU_MM_FLUID_HATCH_T1',
    flT2Ref: 'SFU_MM_FLUID_HATCH_T2',
    meInterface: 'CARGO_MANAGER',
    meImport: 'CARGO_INPUT_NODE',
    meExport: 'CARGO_OUTPUT_NODE_2',
    mePattern: 'CARGO_MANAGER',
    allocator: 'CARGO_MOTOR',
  };
  const validHatchKinds = new Set(['INPUT_BUS', 'OUTPUT_BUS', 'ENERGY_HATCH', 'PARALLEL_HATCH', 'FLUID_HATCH']);
  const validHatchTiers = new Set(['T1', 'T2', 'T3']);
  const modHelperRe = /(registerBusHatch|registerEnergyHatch|registerParallelHatch|registerFluidHatch)\s*\(/g;
  let mm;
  while ((mm = modHelperRe.exec(modSrc)) !== null) {
    const fn = mm[1];
    const bal = extractBalanced(modSrc, mm.index + mm[0].length - 1);
    if (!bal) continue;
    const args = splitTopLevelArgs(bal.content);
    let kind, tier, matArg, modelArg, nameArg, loreArg, recipeArg;
    if (fn === 'registerBusHatch') {
      if (args.length < 8) continue;
      kind = args[1].replace('HatchKind.', '').trim();
      tier = args[2].replace('HatchTier.', '').trim();
      matArg = args[3];
      modelArg = args[4];
      nameArg = args[5];
      loreArg = args[6];
      recipeArg = args[7];
    } else {
      if (args.length < 7) continue;
      kind =
        fn === 'registerEnergyHatch'
          ? 'ENERGY_HATCH'
          : fn === 'registerParallelHatch'
            ? 'PARALLEL_HATCH'
            : 'FLUID_HATCH';
      tier = args[1].replace('HatchTier.', '').trim();
      matArg = args[2];
      modelArg = args[3];
      nameArg = args[4];
      loreArg = args[5];
      recipeArg = args[6];
    }
    if (!validHatchKinds.has(kind) || !validHatchTiers.has(tier)) continue;
    const id = `SFU_MM_${kind}_${tier}`;
    const mat = matArg.replace('Material.', '').trim();
    const modelPath = parseJavaStringExpr(modelArg);
    const rawName = parseJavaStringExpr(nameArg);
    const lore = [...loreArg.matchAll(/"((?:\\.|[^"\\])*)"/g)].map((l) => unescapeJavaString(l[1]));
    const bIdx = recipeArg.indexOf('{');
    const rBal = bIdx !== -1 ? extractBalanced(recipeArg, bIdx, '{', '}') : null;
    const recipe = rBal ? parseRecipeArray(rBal.content, modLocalVars, constMap) : null;
    putItem({
      id,
      rawName,
      name: stripMcColors(rawName),
      material: mat,
      lore,
      category: 'HEAVY_INDUSTRY',
      source: 'SFU',
      sourceFile: 'src/main/java/com/kubryan/sfutilitybridge/modular/ModularSlimefunRegistry.java',
      recipeType: 'ENHANCED_CRAFTING_TABLE',
      outputAmount: 1,
      texture: resolveModelTex(modelPath),
      recipe,
    });
  }

  // E. Kinetic Rig Blueprints (Windmill + Waterwheel)
  putItem({
    id: 'SFU_WINDMILL_RIG',
    rawName: '&b&l風力發電機 &8(3×3×3 機座藍圖)',
    name: '風力發電機 (3×3×3 機座藍圖)',
    material: 'WAXED_COPPER_BULB',
    lore: ['&73×3×3 大型旋轉風車工業軸承機座多方塊結構', '&b▸ 前方掛載 1～8 枚模組化風帆葉片（直徑 5m → 15m）'],
    category: 'KINETIC_ENERGY',
    source: 'SFU',
    sourceFile: 'src/main/java/com/kubryan/sfutilitybridge/kinetic/KineticSlimefunRegistry.java',
    recipeType: 'MULTIBLOCK',
    isMultiblockBlueprint: true,
    outputAmount: 1,
    texture: null,
    recipe: null,
  });
  putItem({
    id: 'SFU_WATERWHEEL_RIG',
    rawName: '&3&l水力發電機 &8(3×3×3 機座藍圖)',
    name: '水力發電機 (3×3×3 機座藍圖)',
    material: 'WAXED_COPPER_GRATE',
    lore: ['&73×3×3 大型旋轉水車河岸石基多方塊結構', '&b▸ 前方掛載 1～8 枚模組化水車斗組（直徑 4m → 10m）'],
    category: 'KINETIC_ENERGY',
    source: 'SFU',
    sourceFile: 'src/main/java/com/kubryan/sfutilitybridge/kinetic/KineticSlimefunRegistry.java',
    recipeType: 'MULTIBLOCK',
    isMultiblockBlueprint: true,
    outputAmount: 1,
    texture: null,
    recipe: null,
  });

  // F. Fix special constructors: ControllerBlock, MEInput/Output/PatternHatchBlock, and CardboardBoxModule
  const modCtrlRe = /new\s+ControllerBlock\s*\(\s*group\s*,\s*([a-zA-Z0-9_]+)\s*,\s*MachineType\.[A-Z_]+\s*,\s*new\s+ItemStack\[\]\s*\{/g;
  const modCtrlIdMap = {
    assemblyCtrl: 'SFU_MM_ASSEMBLY_CONTROLLER',
    alchemyCtrl: 'SFU_MM_ALCHEMY_CONTROLLER',
    blastCtrl: 'SFU_MM_BLAST_FURNACE_CONTROLLER',
    washerCtrl: 'SFU_MM_WASHER_CONTROLLER',
    greenhouseCtrl: 'SFU_MM_GREENHOUSE_CONTROLLER',
    soulCtrl: 'SFU_MM_SOUL_SIMULATOR_CONTROLLER',
  };
  while ((mm = modCtrlRe.exec(modSrc)) !== null) {
    const id = modCtrlIdMap[mm[1]];
    const bal = extractBalanced(modSrc, mm.index + mm[0].length - 1, '{', '}');
    if (id && bal && itemsById.has(id)) {
      const existing = itemsById.get(id);
      existing.recipe = parseRecipeArray(bal.content, modLocalVars, constMap);
      existing.recipeType = 'ENHANCED_CRAFTING_TABLE';
    }
  }

  const meBlockRe = /new\s+ME[A-Za-z0-9_]*HatchBlock\s*\(\s*group\s*,\s*([a-zA-Z0-9_]+)[^\{]*new\s+ItemStack\[\]\s*\{/g;
  const meIdMap = {
    meInStack: 'SFU_MM_ME_INPUT_HATCH',
    meOutStack: 'SFU_MM_ME_OUTPUT_HATCH',
    mePatStack: 'SFU_MM_ME_PATTERN_HATCH',
  };
  while ((mm = meBlockRe.exec(modSrc)) !== null) {
    const id = meIdMap[mm[1]];
    const bal = extractBalanced(modSrc, mm.index + mm[0].length - 1, '{', '}');
    if (id && bal && itemsById.has(id)) {
      const existing = itemsById.get(id);
      existing.recipe = parseRecipeArray(bal.content, modLocalVars, constMap);
      existing.recipeType = 'ENHANCED_CRAFTING_TABLE';
    }
  }

  const cbSrc = readJava('cardboard/CardboardBoxModule.java');
  const cbMatch = cbSrc.match(/ItemStack\[\]\s+recipe\s*=\s*\{/);
  if (cbMatch && itemsById.has('SFU_CARDBOARD_BOX')) {
    const bal = extractBalanced(cbSrc, cbMatch.index + cbMatch[0].length - 1, '{', '}');
    if (bal) {
      const cb = itemsById.get('SFU_CARDBOARD_BOX');
      cb.recipe = parseRecipeArray(bal.content, {}, constMap);
      cb.recipeType = 'ENHANCED_CRAFTING_TABLE';
    }
  }

  // G. Extract dynamic-helper lore directly from HopperFilterData.java & DecorToolManager.java
  const clip = itemsById.get('SFU_HOPPER_FILTER_CLIPBOARD');
  if (clip && (!clip.lorePlain || clip.lorePlain.length === 0)) {
    const hfDataSrc = readJava('logistics/HopperFilterData.java');
    const idx = hfDataSrc.indexOf('if (kind == null)');
    if (idx !== -1) {
      const listStart = hfDataSrc.indexOf('List.of(', idx);
      const bal = listStart !== -1 ? extractBalanced(hfDataSrc, listStart + 7) : null;
      if (bal) {
        const lines = [...bal.content.matchAll(/"((?:\\.|[^"\\])*)"/g)].map((m) => unescapeJavaString(m[1]));
        if (lines.length) {
          clip.lore = lines;
          clip.lorePlain = lines.map(stripMcColors).filter(Boolean);
        }
      }
    }
  }

  const decor = itemsById.get('SFU_DECOR_TOOL');
  if (decor && (!decor.lorePlain || decor.lorePlain.length === 0)) {
    const decorSrc = readJava('decor/DecorToolManager.java');
    const idx = decorSrc.indexOf('public static List<String> buildLoreLines(');
    if (idx !== -1) {
      const listStart = decorSrc.indexOf('List.of(', idx);
      const bal = listStart !== -1 ? extractBalanced(decorSrc, listStart + 7) : null;
      if (bal) {
        const args = splitTopLevelArgs(bal.content);
        const lines = args
          .map((a) =>
            a
              .replace(/effective\.coloredLabel\(\)/g, '"&c&l🔒 鎖定／塗蠟"')
              .replace(/effective\.summary\(\)/g, '"展示框鎖定、盔甲座鎖裝備、告示牌塗蠟防編輯"')
          )
          .map((a) => parseJavaStringExpr(a, constMap))
          .filter((s) => s !== null && s !== undefined);
        if (lines.length) {
          decor.lore = lines;
          decor.lorePlain = lines.map(stripMcColors).filter(Boolean);
        }
      }
    }
  }

  // G2. Furniture System (Workbench, Wrench + 22 builtin catalog pieces)
  try {
    const furnSrc = readJava('furniture/FurnitureBuiltinDefinitions.java');
    putItem({
      id: 'SFU_FURNITURE_WORKBENCH',
      rawName: '&6&l木工傢俱工作台',
      name: '木工傢俱工作台',
      material: 'CRAFTING_TABLE',
      lore: [
        '&7放置後點擊開啟雙端分類傢俱製作介面',
        '&7支援原版與 Slimefun 材料一鍵打造 22+ 款精選傢俱',
        '&8• 也可輸入 /furniture 隨時遠端瀏覽圖鑑',
      ],
      category: 'FURNITURE',
      source: 'SFU',
      sourceFile: 'src/main/java/com/kubryan/sfutilitybridge/furniture/FurnitureSlimefunRegistry.java',
      recipeType: 'ENHANCED_CRAFTING_TABLE',
      outputAmount: 1,
      texture: 'furniture/furniture_workbench',
      recipe: [
        { kind: 'VANILLA', id: 'OAK_PLANKS', amount: 1 },
        { kind: 'VANILLA', id: 'IRON_AXE', amount: 1 },
        { kind: 'VANILLA', id: 'OAK_PLANKS', amount: 1 },
        { kind: 'VANILLA', id: 'CRAFTING_TABLE', amount: 1 },
        { kind: 'SF', id: 'STEEL_INGOT', amount: 1 },
        { kind: 'VANILLA', id: 'CRAFTING_TABLE', amount: 1 },
        { kind: 'VANILLA', id: 'OAK_LOG', amount: 1 },
        { kind: 'VANILLA', id: 'OAK_PLANKS', amount: 1 },
        { kind: 'VANILLA', id: 'OAK_LOG', amount: 1 },
      ],
    });
    putItem({
      id: 'SFU_FURNITURE_WRENCH',
      rawName: '&e&l傢俱調整扳手',
      name: '傢俱調整扳手',
      material: 'BLAZE_ROD',
      lore: [
        '&7手持點擊任意已放置傢俱直開編輯面板',
        '&7支援旋轉 ±15°/±90°、三軸微調、換木種／換色與收回',
        '&8• 點擊空氣可快速切換「佈置模式」',
      ],
      category: 'FURNITURE',
      source: 'SFU',
      sourceFile: 'src/main/java/com/kubryan/sfutilitybridge/furniture/FurnitureSlimefunRegistry.java',
      recipeType: 'ENHANCED_CRAFTING_TABLE',
      outputAmount: 1,
      texture: 'furniture/furniture_wrench',
      recipe: [
        null,
        { kind: 'VANILLA', id: 'GOLD_INGOT', amount: 1 },
        { kind: 'VANILLA', id: 'IRON_INGOT', amount: 1 },
        null,
        { kind: 'VANILLA', id: 'STICK', amount: 1 },
        { kind: 'VANILLA', id: 'GOLD_INGOT', amount: 1 },
        { kind: 'VANILLA', id: 'STICK', amount: 1 },
        null,
        null,
      ],
    });

    const defRe = /new\s+FurnitureDefinition\s*\(/g;
    let fm;
    while ((fm = defRe.exec(furnSrc)) !== null) {
      const bal = extractBalanced(furnSrc, fm.index + fm[0].length - 1);
      if (!bal) continue;
      const args = splitTopLevelArgs(bal.content);
      if (args.length < 26) continue;
      const defId = parseJavaStringExpr(args[0], constMap);
      const sfId = parseJavaStringExpr(args[1], constMap);
      if (!sfId || sfId === 'SFU_FURNITURE_WORKBENCH') continue;
      const displayName = parseJavaStringExpr(args[2], constMap) || sfId;
      const iconMaterial = parseJavaStringExpr(args[4], constMap) || 'OAK_STAIRS';
      const desc = parseJavaStringExpr(args[5], constMap) || '';
      const recipeArg = args[25] || '';
      const grid = [];
      for (const im of recipeArg.matchAll(/RecipeIngredient\.(vanilla|slimefun)\s*\(\s*"([^"]+)"\s*,\s*"([^"]+)"\s*,\s*(\d+)\s*\)/g)) {
        if (grid.length >= 9) break;
        grid.push({
          kind: im[1] === 'slimefun' ? 'SF' : 'VANILLA',
          id: im[2],
          amount: parseInt(im[4], 10) || 1,
        });
      }
      while (grid.length < 9) grid.push(null);

      putItem({
        id: sfId,
        rawName: `&6${displayName}`,
        name: displayName,
        material: iconMaterial,
        lore: desc ? [`&7${desc}`, '&8• 於木工傢俱工作台製作'] : ['&8• 於木工傢俱工作台製作'],
        category: 'FURNITURE',
        source: 'SFU',
        sourceFile: 'src/main/java/com/kubryan/sfutilitybridge/furniture/FurnitureBuiltinDefinitions.java',
        recipeType: 'SFU_FURNITURE_WORKBENCH',
        outputAmount: 1,
        texture: defId ? `furniture/${defId}` : null,
        recipe: grid,
      });
    }
  } catch (err) {
    console.warn('[extract-data] Failed to extract furniture definitions:', err.message);
  }

  // H. Add Slimefun4 RC-37 core items (only if not already present)
  for (const core of SLIMEFUN_CORE_ITEMS) {
    if (!itemsById.has(core.id)) {
      putItem({
        id: core.id,
        rawName: core.name,
        name: core.name,
        material: core.material,
        lore: core.lore,
        category: 'SLIMEFUN_CORE',
        source: 'SLIMEFUN_CORE',
        sourceFile: 'Slimefun4 RC-37',
        recipeType: core.recipeType,
        outputAmount: core.outputAmount || 1,
        texture: null,
        recipe: core.recipe,
      });
    }
  }

  return { items: [...itemsById.values()], cdTiers };
}

// ==================== 7. 抽取結構與多方塊藍圖 ====================
function parseMultiblockBuilder(codeChunk, matcherVarMap = {}) {
  const layers = [];
  const layerRe = /\.layer\s*\(/g;
  let lm;
  while ((lm = layerRe.exec(codeChunk)) !== null) {
    const bal = extractBalanced(codeChunk, lm.index + lm[0].length - 1);
    if (!bal) continue;
    const rows = splitTopLevelArgs(bal.content).map((rowExpr) => {
      // Handle "FFA_F".replace("A_F", "FAF") or "SCS".replace("SCS", "S_S")
      const repM = rowExpr.match(/"([^"]+)"\.replace\(\s*"([^"]+)"\s*,\s*"([^"]+)"\s*\)/);
      if (repM) return repM[1].replace(repM[2], repM[3]);
      return parseJavaStringExpr(rowExpr);
    });
    layers.push(rows);
  }

  const legend = {};
  const keyRe = /\.key\s*\(\s*'(.)'\s*,/g;
  let km;
  while ((km = keyRe.exec(codeChunk)) !== null) {
    const ch = km[1];
    const openIdx = codeChunk.lastIndexOf('(', km.index + 6);
    const bal = extractBalanced(codeChunk, openIdx);
    if (!bal) continue;
    const args = splitTopLevelArgs(bal.content);
    const matcherExpr = args[1]?.trim() || '';
    if (matcherVarMap[matcherExpr]) {
      legend[ch] = matcherVarMap[matcherExpr];
    } else {
      const parsed = parseInlineMatcher(matcherExpr);
      legend[ch] = parsed;
    }
  }

  const trigM = codeChunk.match(/\.trigger\s*\(\s*'(.)'\s*\)/);
  const triggerKey = trigM ? trigM[1] : null;

  // Compute block counts & dimensions
  const height = layers.length;
  const depth = layers.reduce((acc, l) => Math.max(acc, l.length), 0);
  const width = layers.reduce(
    (acc, l) => Math.max(acc, ...l.map((r) => r.length)),
    0
  );
  const counts = {};
  for (const l of layers) {
    for (const row of l) {
      for (const ch of row) {
        if (ch === ' ' || ch === '_') continue;
        counts[ch] = (counts[ch] || 0) + 1;
      }
    }
  }
  const materialsSummary = Object.entries(counts).map(([symbol, count]) => ({
    symbol,
    count,
    ...(legend[symbol] || { label: symbol, material: 'STONE', kind: 'VANILLA' }),
    isTrigger: symbol === triggerKey,
  }));

  return {
    dimensions: { width, height, depth },
    layers,
    legend,
    triggerKey,
    totalBlocks: Object.values(counts).reduce((a, b) => a + b, 0),
    materialsSummary,
  };
}

function parseInlineMatcher(expr) {
  // BlockMatcher.slimefun(id, "label", Material.XXX)
  let m = expr.match(/BlockMatcher\.slimefun\s*\(\s*([^,]+)\s*,\s*"([^"]+)"\s*,\s*Material\.([A-Z0-9_]+)/);
  if (m) {
    return { kind: 'SF', sfId: m[1].trim(), label: m[2], material: m[3] };
  }
  // BlockMatcher.material(Material.XXX, "label", BlockFace.UP?)
  m = expr.match(/BlockMatcher\.material\s*\(\s*Material\.([A-Z0-9_]+)\s*,\s*"([^"]+)"(?:\s*,\s*BlockFace\.([A-Z]+))?/);
  if (m) {
    return { kind: 'VANILLA', material: m[1], label: m[2], facing: m[3] || null };
  }
  // BlockMatcher.lazyTag("id", ..., Material.XXX, ..., "label")
  m = expr.match(/BlockMatcher\.lazyTag\s*\(\s*"([^"]+)"[^,]*,[^,]*,\s*Material\.([A-Z0-9_]+)\s*,[^,]*,\s*"([^"]+)"/);
  if (m) {
    return { kind: 'TAG', tag: m[1], material: m[2], label: m[3] };
  }
  if (expr.includes('buildAnyCopperMatcher') || expr.includes('buildCopperMatcher')) {
    const lm = expr.match(/"([^"]+)"/);
    return { kind: 'TAG', tag: 'copper_blocks', material: 'WAXED_COPPER_BLOCK', label: lm ? lm[1] : '任意銅塊（含氧化／打蠟）' };
  }
  if (expr.includes('buildWoodBeamMatcher')) {
    return { kind: 'TAG', tag: 'logs', material: 'OAK_LOG', label: '任意原木／去皮原木' };
  }
  if (expr.includes('buildGlassConduitMatcher')) {
    return { kind: 'TAG', tag: 'glass', material: 'GLASS', label: '玻璃／強化玻璃' };
  }
  if (expr.includes('buildUpwardPistonMatcher')) {
    return { kind: 'VANILLA', material: 'PISTON', label: '普通活塞（朝上）', facing: 'UP' };
  }
  return { kind: 'VANILLA', material: 'STONE', label: expr };
}

function collectLocalMatchers(codeChunk, constMap) {
  const map = {};
  const re = /BlockMatcher\s+([a-zA-Z0-9_]+)\s*=\s*([^;]+);/g;
  for (const m of codeChunk.matchAll(re)) {
    const parsed = parseInlineMatcher(m[2].trim());
    if (parsed.sfId && constMap[parsed.sfId]) {
      parsed.sfId = constMap[parsed.sfId];
    }
    map[m[1]] = parsed;
  }
  return map;
}

function extractStructures(constMap, cdTiers, modelToTexture) {
  const structures = [];

  // 1. 13 Slimefun4 Core Multiblocks from PonderCatalog.java
  const ponderSrc = readJava('multiblock/PonderCatalog.java');
  const ponderStart = ponderSrc.indexOf('private static List<PonderStep.PonderEntry> buildBuiltinSlimefunEntries()');
  const ponderBody = ponderSrc.slice(ponderStart);
  const ponderMatchers = collectLocalMatchers(ponderBody, constMap);

  const addRe = /add\s*\(\s*map\s*,\s*"([^"]+)"\s*,\s*"([^"]+)"\s*,\s*"([^"]+)"\s*,\s*Material\.([A-Z0-9_]+)\s*,/g;
  let pm;
  while ((pm = addRe.exec(ponderBody)) !== null) {
    const openIdx = ponderBody.indexOf('(', pm.index);
    const bal = extractBalanced(ponderBody, openIdx);
    if (!bal) continue;
    const blueprint = parseMultiblockBuilder(bal.content, ponderMatchers);
    structures.push({
      id: pm[1],
      name: pm[2],
      description: pm[3],
      category: 'SLIMEFUN_CORE',
      categoryLabel: 'Slimefun4 核心多方塊',
      iconMaterial: pm[4],
      texture: null,
      sourceFile: 'src/main/java/com/kubryan/sfutilitybridge/multiblock/PonderCatalog.java',
      blueprint,
    });
  }

  // 2. Soul Inscription Forge (3x3x2)
  const soulSrc = readJava('inscription/SoulInscriptionSlimefunRegistry.java');
  const soulFn = soulSrc.slice(soulSrc.indexOf('buildForgeStructure()'), soulSrc.indexOf('public void register()'));
  const soulBp = parseMultiblockBuilder(soulFn, {});
  if (soulBp.legend.F) soulBp.legend.F.sfId = constMap['SoulInscriptionModels.FORGE_CORE_ID'] || 'SFU_SOUL_FORGE_CORE';
  structures.push({
    id: 'sfu_soul_inscription_forge',
    sfId: 'SFU_SOUL_INSCRIPTION_FORGE',
    name: '鑄魂銘刻台',
    description: '3×3×2 精巧鑄魂祭壇：消耗同部位 Slimefun 盔甲或原版鞘翅，將機能銘刻至原版盔甲',
    category: 'SFU_MULTIBLOCK',
    categoryLabel: 'SFU 自訂重工多方塊',
    iconMaterial: 'SOUL_LANTERN',
    texture: modelToTexture['soul_inscription_forge'] || null,
    sourceFile: 'src/main/java/com/kubryan/sfutilitybridge/inscription/SoulInscriptionSlimefunRegistry.java',
    blueprint: soulBp,
  });

  // 3. Kinetic Windmill & Waterwheel (3x3x3)
  const kinSrc = readJava('kinetic/KineticStructure.java');
  const kinFn = kinSrc.slice(kinSrc.indexOf('buildMultiblockStructure('), kinSrc.indexOf('validateLiveRig('));
  const wwPart = kinFn.slice(0, kinFn.indexOf('// 風力風車'));
  const wmPart = kinFn.slice(kinFn.indexOf('// 風力風車'));
  const wwMatchers = collectLocalMatchers(wwPart, constMap);
  wwMatchers.core = { kind: 'SF', sfId: 'SFU_WATERWHEEL_CORE', label: '水力發電機核心', material: 'WAXED_COPPER_GRATE' };
  const wmMatchers = collectLocalMatchers(wmPart, constMap);
  wmMatchers.core = { kind: 'SF', sfId: 'SFU_WINDMILL_CORE', label: '風力發電機核心', material: 'WAXED_COPPER_BULB' };

  structures.push({
    id: 'sfu_windmill_rig',
    sfId: 'SFU_WINDMILL_RIG',
    name: '大型旋轉風力風車機座',
    description: '3×3×3 塔頂工業軸承機座，正前方留空伸出風車主軸，可掛載 1～8 枚風帆葉片（直徑 5m～15m）',
    category: 'SFU_MULTIBLOCK',
    categoryLabel: 'SFU 自訂重工多方塊',
    iconMaterial: 'WAXED_COPPER_BULB',
    texture: null,
    sourceFile: 'src/main/java/com/kubryan/sfutilitybridge/kinetic/KineticStructure.java',
    blueprint: parseMultiblockBuilder(wmPart, wmMatchers),
  });
  structures.push({
    id: 'sfu_waterwheel_rig',
    sfId: 'SFU_WATERWHEEL_RIG',
    name: '大型旋轉水力水車機座',
    description: '3×3×3 河岸石基水輪機座，正前方留空伸出橫軸，可掛載 1～8 枚水車斗組（直徑 4m～10m）',
    category: 'SFU_MULTIBLOCK',
    categoryLabel: 'SFU 自訂重工多方塊',
    iconMaterial: 'WAXED_COPPER_GRATE',
    texture: null,
    sourceFile: 'src/main/java/com/kubryan/sfutilitybridge/kinetic/KineticStructure.java',
    blueprint: parseMultiblockBuilder(wwPart, wwMatchers),
  });

  // 4. Giant Twin-Gear Crushing Mill (5x5x4)
  const crushSrc = readJava('crusher/CrushingMillStructure.java');
  const crushFn = crushSrc.slice(crushSrc.indexOf('buildMultiblockStructure()'), crushSrc.indexOf('validateLiveRig('));
  const crushMatchers = collectLocalMatchers(crushFn, constMap);
  crushMatchers.core = { kind: 'SF', sfId: 'SFU_CRUSHING_MILL_CORE', label: '巨型雙齒輪粉碎磨坊核心', material: 'WAXED_CHISELED_COPPER' };
  structures.push({
    id: 'sfu_crushing_mill_rig',
    sfId: 'SFU_CRUSHING_MILL_RIG',
    name: '巨型雙齒輪粉碎磨坊',
    description: '5×5×4 工業實景工廠，中央 3×3 淨空懸浮雙向咬合旋轉巨齒輪，支援 1×～5× 壓縮圓石與全服粉碎配方',
    category: 'SFU_MULTIBLOCK',
    categoryLabel: 'SFU 自訂重工多方塊',
    iconMaterial: 'WAXED_CHISELED_COPPER',
    texture: modelToTexture['modular/controller_crusher'] || null,
    sourceFile: 'src/main/java/com/kubryan/sfutilitybridge/crusher/CrushingMillStructure.java',
    blueprint: parseMultiblockBuilder(crushFn, crushMatchers),
  });

  // 5. Modular Machinery 6 Flagship Factories
  const modScanSrc = readJava('modular/ModularStructureScanner.java');
  const modularDefs = [
    {
      fn: 'buildAssemblyMultiblockStructure',
      id: 'sfu_mm_assembly_rig',
      sfId: 'SFU_MM_ASSEMBLY_RIG',
      name: '模塊化自動組裝線',
      desc: '5×5×4 無塵玻璃自動組裝廠房，中央 3×3×2 腔室可放任意 Slimefun 工作台或電動加工機核心',
      icon: 'OBSERVER',
      tex: 'modular/controller_assembly',
    },
    {
      fn: 'buildAlchemyMultiblockStructure',
      id: 'sfu_mm_alchemy_rig',
      sfId: 'SFU_MM_ALCHEMY_RIG',
      name: '工業煉金與發酵蒸餾槽',
      desc: '5×5×4 銅骨玻璃巨型反應蒸餾槽，3D 動態變色液面與冷凝盤管，須裝至少 1 個流體／觸媒倉',
      icon: 'BREWING_STAND',
      tex: 'modular/controller_alchemy',
    },
    {
      fn: 'buildBlastFurnaceMultiblockStructure',
      id: 'sfu_mm_blast_furnace_rig',
      sfId: 'SFU_MM_BLAST_FURNACE_RIG',
      name: '工業電弧高爐',
      desc: '5×5×5 煙囪式模塊化煉鋼與合金高爐，整合全服合金與原版燒煉，選配岩漿享 1.5× 加速',
      icon: 'BLAST_FURNACE',
      tex: 'modular/controller_blast_furnace',
    },
    {
      fn: 'buildWasherMultiblockStructure',
      id: 'sfu_mm_washer_rig',
      sfId: 'SFU_MM_WASHER_RIG',
      name: '工業離心洗礦廠',
      desc: '5×5×4 高速水幕離心洗礦廠，忠於原版洗礦／淘金機率，支援礫石直洗礦粉兩段合一',
      icon: 'CAULDRON',
      tex: 'modular/controller_washer',
    },
    {
      fn: 'buildGreenhouseMultiblockStructure',
      id: 'sfu_mm_greenhouse_rig',
      sfId: 'SFU_MM_GREENHOUSE_RIG',
      name: '巨型無塵水培溫室',
      desc: '5×5×5 全採光天窗溫室，4 格栽培母株鎖定槽不消耗母株，支援 ExoticGarden／Gastronomicon／FlowerPower',
      icon: 'MOSS_BLOCK',
      tex: 'modular/controller_greenhouse',
    },
    {
      fn: 'buildSoulSimulatorMultiblockStructure',
      id: 'sfu_mm_soul_simulator_rig',
      sfId: 'SFU_MM_SOUL_SIMULATOR_RIG',
      name: '電磁靈魂模擬塔',
      desc: '5×5×5 零實體高壓電磁拘束塔，支援滿階 SoulJar 與刷怪籠無實體產出原版掉落物',
      icon: 'SOUL_LANTERN',
      tex: 'modular/controller_soul_simulator',
    },
  ];

  for (let i = 0; i < modularDefs.length; i++) {
    const def = modularDefs[i];
    const startIdx = modScanSrc.indexOf(`public static MultiblockStructure ${def.fn}()`);
    const nextIdx =
      i + 1 < modularDefs.length
        ? modScanSrc.indexOf(`public static MultiblockStructure ${modularDefs[i + 1].fn}()`)
        : modScanSrc.indexOf('private static BlockMatcher buildAnyCopperMatcher');
    if (startIdx === -1) continue;
    const chunk = modScanSrc.slice(startIdx, nextIdx);
    const localM = collectLocalMatchers(chunk, constMap);
    structures.push({
      id: def.id,
      sfId: def.sfId,
      name: def.name,
      description: def.desc,
      category: 'SFU_MULTIBLOCK',
      categoryLabel: 'SFU 自訂重工多方塊',
      iconMaterial: def.icon,
      texture: modelToTexture[def.tex] || null,
      sourceFile: 'src/main/java/com/kubryan/sfutilitybridge/modular/ModularStructureScanner.java',
      blueprint: parseMultiblockBuilder(chunk, localM),
    });
  }

  // 6. Chunk Destroyer T1..T5 (5x5x4)
  const cdStructSrc = readJava('chunkdestroyer/ChunkDestroyerStructure.java');
  const cdFn = cdStructSrc.slice(
    cdStructSrc.indexOf('buildMultiblockStructure('),
    cdStructSrc.indexOf('expectedTotalBlockCount()')
  );
  for (const t of cdTiers) {
    const tierMatchers = {
      upwardPiston: { kind: 'VANILLA', material: 'PISTON', label: '普通活塞（朝上）', facing: 'UP' },
      glassConduit: { kind: 'TAG', tag: 'glass', material: 'GLASS', label: '玻璃／防凋零玻璃（能量導管）' },
    };
    const bp = parseMultiblockBuilder(cdFn, tierMatchers);
    bp.legend.T = { kind: 'VANILLA', material: t.pillarMat, label: t.pillarLabel };
    bp.legend.F = { kind: 'VANILLA', material: t.frameMat, label: t.frameLabel };
    bp.legend.R = { kind: 'VANILLA', material: t.trussMat, label: t.trussLabel };
    bp.legend.A = { kind: 'VANILLA', material: t.capMat, label: t.capLabel };
    bp.legend.C = { kind: 'SF', sfId: t.coreId, label: stripMcColors(t.coreRawName), material: t.coreMat };
    // Recompute summary with resolved tier labels
    bp.materialsSummary = bp.materialsSummary.map((entry) => ({
      ...entry,
      ...(bp.legend[entry.symbol] || {}),
    }));

    structures.push({
      id: `sfu_chunk_destroyer_${t.tierKey.toLowerCase()}`,
      sfId: t.rigId,
      name: `重型區塊破壞龍門鑽井架 (${t.tierKey})`,
      description: `5×5×4 固定 1×1 區塊採礦鑽井架（每週期 ${t.blocksPerCycle} 格｜單格 ${t.energyPerBlock} J），主材為${t.pillarLabel}`,
      category: 'SFU_MULTIBLOCK',
      categoryLabel: 'SFU 自訂重工多方塊',
      iconMaterial: t.pillarMat,
      texture: null,
      sourceFile: 'src/main/java/com/kubryan/sfutilitybridge/chunkdestroyer/ChunkDestroyerStructure.java',
      blueprint: bp,
    });
  }

  // 7. Wild Structures Datapack (sfu_structures_datapack_phase1)
  const wildMeta = {
    ruin_outpost: {
      name: '古文明前哨站',
      sizeHint: '15×15 以內',
      biomeZh: '森林系生態域 (#minecraft:is_forest)',
      lootTable: 'outpost_common.json',
      markerTag: 'sfu_spawn:ruin_guard_t1',
      description: 'Phase 1 野外遺跡：森林地表生成之古文明石造前哨站，含前哨戰利品箱與守衛喚醒點',
    },
    sunken_shrine: {
      name: '秘境水畔神龕',
      sizeHint: '13×13 以內',
      biomeZh: '河流生態域 (#minecraft:is_river)',
      lootTable: 'shrine_fishing.json',
      markerTag: 'sfu_spawn:ruin_guard_t1',
      description: 'Phase 1 野外遺跡：河岸水畔生成之秘境釣魚神龕，含海磷漁獲戰利品箱',
    },
  };

  const structSetPath = path.join(DATAPACK_ROOT, 'data/sfu_structures/worldgen/structure_set/phase1_overworld.json');
  const structSet = fs.existsSync(structSetPath) ? JSON.parse(fs.readFileSync(structSetPath, 'utf8')) : null;
  const worldgenDir = path.join(DATAPACK_ROOT, 'data/sfu_structures/worldgen/structure');
  const lootDir = path.join(DATAPACK_ROOT, 'data/sfu_structures/loot_table/chests');

  for (const file of walkFiles(worldgenDir, '.json')) {
    const id = path.basename(file, '.json');
    const json = JSON.parse(fs.readFileSync(file, 'utf8'));
    const meta = wildMeta[id] || { name: id, biomeZh: json.biomes, description: '野外結構 Datapack' };
    const weightEntry = structSet?.structures?.find((s) => s.structure.endsWith(`:${id}`));
    const lootPath = meta.lootTable ? path.join(lootDir, meta.lootTable) : null;
    const lootJson = lootPath && fs.existsSync(lootPath) ? JSON.parse(fs.readFileSync(lootPath, 'utf8')) : null;

    const lootItems = [];
    for (const pool of lootJson?.pools || []) {
      for (const e of pool.entries || []) {
        const countFn = (e.functions || []).find((f) => f.function === 'minecraft:set_count');
        const matKey = (e.name || '').replace('minecraft:', '').toUpperCase();
        lootItems.push({
          id: e.name,
          name: VANILLA_ZH[matKey] || matKey,
          min: countFn?.count?.min ?? 1,
          max: countFn?.count?.max ?? 1,
        });
      }
    }

    structures.push({
      id: `wild_${id}`,
      name: meta.name,
      description: meta.description,
      category: 'WILD_STRUCTURE',
      categoryLabel: '野外遺跡結構 (Datapack Phase 1)',
      iconMaterial: id === 'sunken_shrine' ? 'PRISMARINE_BRICKS' : 'MOSSY_STONE_BRICKS',
      texture: null,
      sourceFile: `sfu_structures_datapack_phase1/data/sfu_structures/worldgen/structure/${id}.json`,
      wildInfo: {
        structureId: `sfu_structures:${id}`,
        biomes: json.biomes,
        biomeZh: meta.biomeZh,
        step: json.step,
        terrainAdaptation: json.terrain_adaptation,
        sizeHint: meta.sizeHint,
        weight: weightEntry?.weight ?? 1,
        placement: structSet?.placement || null,
        locateCommand: `/locate structure sfu_structures:${id}`,
        lootTableId: meta.lootTable ? `sfu_structures:chests/${meta.lootTable.replace('.json', '')}` : null,
        lootItems,
        markerTag: meta.markerTag,
      },
      blueprint: null,
    });
  }

  return structures;
}

// ==================== Main ====================
function main() {
  const constMap = collectJavaStringConstants();
  const categories = extractCategories();
  const { textures, modelToTexture, sfPackTextureById, textureScaleMap } = copyAndIndexTextures();
  const fishing = extractFishingData(modelToTexture);
  const equivalenceGroups = extractEquivalenceGroups();
  const { items, cdTiers } = extractAllSfuItems(constMap, modelToTexture, fishing);
  const structures = extractStructures(constMap, cdTiers, modelToTexture);

  // Assign Slimefun4 pack textures, explicit textureSource provenance, and emoji-free display names
  for (const it of items) {
    it.name = stripDisplayEmoji(it.name);
    if (it.texture) {
      it.textureSource = 'sfu';
    } else if (sfPackTextureById[it.id.toUpperCase()]) {
      it.texture = sfPackTextureById[it.id.toUpperCase()];
      it.textureSource = 'slimefun-pack';
    } else {
      it.textureSource = 'vanilla';
    }
  }

  for (const s of structures) {
    s.name = stripDisplayEmoji(s.name);
    if (s.blueprint?.legend) {
      for (const info of Object.values(s.blueprint.legend)) {
        if (info?.label) info.label = stripDisplayEmoji(info.label);
      }
    }
    if (s.blueprint?.materialsSummary) {
      for (const m of s.blueprint.materialsSummary) {
        if (m?.label) m.label = stripDisplayEmoji(m.label);
      }
    }
  }

  const vanillaMapPath = path.join(WEB_ROOT, 'scripts/vanilla-texture-map.json');
  const vanillaTextureMap = fs.existsSync(vanillaMapPath)
    ? JSON.parse(fs.readFileSync(vanillaMapPath, 'utf8'))
    : {};

  // Enrich fish texture names from FishSpecies.java
  const fishNameById = Object.fromEntries(fishing.species.map((f) => [f.id, f.name]));
  for (const t of textures) {
    if (t.group === 'fish') {
      const fid = t.id.replace('fish/', '');
      if (fishNameById[fid]) t.name = fishNameById[fid];
    }
  }

  // Verify unresolved recipe tokens
  const knownSfIds = new Set(items.map((i) => i.id));
  let missingRefs = [];
  let unknownTokens = [];
  for (const it of items) {
    if (!it.recipe) continue;
    for (const slot of it.recipe) {
      if (!slot) continue;
      if (slot.kind === 'UNKNOWN') unknownTokens.push(`${it.id} -> ${slot.id}`);
      if (slot.kind === 'SF' && !knownSfIds.has(slot.id)) {
        missingRefs.push(`${it.id} -> SF:${slot.id}`);
      }
    }
  }

  const NON_CRAFTABLE_RECIPE_KEYS = new Set([
    'null',
    'mob_drop',
    'geo_miner',
    'gold_pan',
    'multiblock',
    'barter_drop',
    'ore_washer',
    'ancient_altar',
    'ancient_altar_drop',
    'loot',
    'world_gen',
  ]);
  const plannableCount = items.filter(
    (i) =>
      i.recipe &&
      i.recipe.some(Boolean) &&
      !NON_CRAFTABLE_RECIPE_KEYS.has(String(i.recipeType || 'null').toLowerCase())
  ).length;

  for (const s of structures) {
    if (s.category === 'SFU_MULTIBLOCK') s.categoryLabel = 'SFU 大型多方塊機器';
    else if (s.category === 'SLIMEFUN_CORE') s.categoryLabel = 'Slimefun4 基礎多方塊';
    else if (s.category === 'WILD_STRUCTURE') s.categoryLabel = '野外遺跡結構';
  }

  const catalog = {
    generatedAt: new Date().toISOString(),
    project: {
      name: 'SFUtilityBridge',
      mcVersion: 'Purpur / Paper 26.3',
      slimefunVersion: 'Slimefun4 RC-37',
      repo: 'kubryan/Slimefun-4-26.3',
    },
    stats: {
      totalItems: items.length,
      sfuItems: items.filter((i) => i.source === 'SFU').length,
      coreItems: items.filter((i) => i.source === 'SLIMEFUN_CORE').length,
      craftableItems: plannableCount,
      fishSpecies: fishing.species.length,
      rodModules: fishing.modules.length,
      textures: textures.length,
      slimefunPackTextures: Object.keys(sfPackTextureById).length,
      structures: structures.length,
      equivalenceGroups: equivalenceGroups.length,
    },
    categories,
    items,
    vanillaZh: VANILLA_ZH,
    vanillaTextureMap,
    textureScaleMap,
    equivalenceGroups,
    fishing,
    textures,
    structures,
  };

  fs.mkdirSync(path.dirname(OUT_DATA_FILE), { recursive: true });
  fs.writeFileSync(OUT_DATA_FILE, JSON.stringify(catalog, null, 2), 'utf8');

  const catalogIdsPath = path.join(RESOURCES_ROOT, 'planner-web-catalog-ids.txt');
  const sortedCatalogIds = [...new Set(items.map((i) => String(i.id || '').trim().toUpperCase()).filter(Boolean))].sort();
  fs.mkdirSync(path.dirname(catalogIdsPath), { recursive: true });
  fs.writeFileSync(catalogIdsPath, `${sortedCatalogIds.join('\n')}\n`, 'utf8');

  console.log('✓ SFUtilityBridge catalog extracted successfully!');
  console.log(`✓ Synced ${sortedCatalogIds.length} catalog IDs -> src/main/resources/planner-web-catalog-ids.txt`);
  console.log('  Stats:', JSON.stringify(catalog.stats, null, 2));
  if (unknownTokens.length) {
    console.warn('! Unknown recipe tokens:', unknownTokens);
  }
  if (missingRefs.length) {
    console.warn('! Missing SF item definitions referenced in recipes:', [...new Set(missingRefs)]);
  }
}

main();
