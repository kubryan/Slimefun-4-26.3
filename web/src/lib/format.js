/**
 * 共用格式化、Minecraft 色碼轉換、方塊色票、槽位圖示渲染與安全 DOM 輔助工具。
 */

export const RECIPE_TYPE_LABELS = {
  ENHANCED_CRAFTING_TABLE: '強化工作台',
  SMELTERY: '冶煉廠',
  COMPRESSOR: '壓縮機',
  PRESSURE_CHAMBER: '高壓艙',
  MAGIC_WORKBENCH: '魔法工作台',
  ORE_CRUSHER: '碎礦機',
  GRIND_STONE: '磨石機',
  ARMOR_FORGE: '裝甲鍛造台',
  ORE_WASHER: '洗礦機（隨機產出）',
  GOLD_PAN: '淘金盤',
  GEO_MINER: '地質開採機',
  ANCIENT_ALTAR: '古代祭壇',
  MULTIBLOCK: '多方塊結構藍圖',
  SFU_FURNITURE_WORKBENCH: '木工傢俱工作台',
  NULL: '特殊取得／副產物',
};

const MC_COLORS = {
  '0': '#555b66',
  '1': '#4c73d6',
  '2': '#3aa856',
  '3': '#26a6a6',
  '4': '#cc4949',
  '5': '#a864cc',
  '6': '#e39a3b',
  '7': '#b2b8c2',
  '8': '#7f8794',
  '9': '#6c95ff',
  a: '#62d97b',
  b: '#5cd9e6',
  c: '#f06e6e',
  d: '#e684d4',
  e: '#f2d45c',
  f: '#f4f6fa',
};

export function escapeHtml(str) {
  return String(str ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

/**
 * 將 Minecraft `&a`/`§e` 色碼 Lore 安全轉為 HTML（所有文字均經 escapeHtml 跳脫）。
 */
export function renderMcText(raw) {
  if (!raw) return '&nbsp;';
  const normalized = String(raw).replace(/§/g, '&');
  const tokens = normalized.split(/(&[0-9a-fk-orA-FK-OR])/g);
  let color = null;
  let bold = false;
  let italic = false;
  let html = '';

  for (const tok of tokens) {
    if (/^&[0-9a-fk-orA-FK-OR]$/.test(tok)) {
      const code = tok[1].toLowerCase();
      if (MC_COLORS[code]) {
        color = MC_COLORS[code];
      } else if (code === 'l') {
        bold = true;
      } else if (code === 'o') {
        italic = true;
      } else if (code === 'r') {
        color = null;
        bold = false;
        italic = false;
      }
      continue;
    }
    if (!tok) continue;
    const styles = [];
    if (color) styles.push(`color:${color}`);
    if (bold) styles.push('font-weight:700');
    if (italic) styles.push('font-style:italic');
    const safe = escapeHtml(tok);
    html += styles.length ? `<span style="${styles.join(';')}">${safe}</span>` : safe;
  }
  return html || '&nbsp;';
}

/**
 * 依據原版 Minecraft 方塊／物品名稱產生穩定的工坊代表色，用於藍圖色塊與無材質物品徽章。
 */
export function materialColor(material) {
  const m = String(material || '').toUpperCase();
  if (m.includes('COPPER')) return '#b86839';
  if (m.includes('GOLD') || m.includes('BELL') || m.includes('HONEY') || m.includes('BLAZE')) return '#c79322';
  if (m.includes('DIAMOND') || m.includes('PRISMARINE') || m.includes('SEA_LANTERN') || m.includes('HEART_OF_THE_SEA')) return '#268f8c';
  if (m.includes('EMERALD') || m.includes('MOSS') || m.includes('SLIME') || m.includes('KELP') || m.includes('CACTUS')) return '#2e8555';
  if (m.includes('REDSTONE') || m.includes('TNT') || m.includes('MAGMA') || m.includes('BRICK')) return '#a84232';
  if (m.includes('SOUL') || m.includes('SCULK') || m.includes('CYAN') || m.includes('LIGHT_BLUE')) return '#1f6f82';
  if (m.includes('OBSIDIAN') || m.includes('NETHERITE') || m.includes('BLACKSTONE') || m.includes('COAL') || m.includes('ANVIL')) return '#393f4a';
  if (m.includes('AMETHYST') || m.includes('PURPLE') || m.includes('CHORUS') || m.includes('ENDER')) return '#6e4e85';
  if (m.includes('DEEPSLATE') || m.includes('STONE') || m.includes('FURNACE') || m.includes('DISPENSER') || m.includes('HOPPER') || m.includes('CAULDRON') || m.includes('PISTON')) return '#58626e';
  if (m.includes('IRON') || m.includes('CHAIN') || m.includes('BARS') || m.includes('QUARTZ') || m.includes('SNOW') || m.includes('PAPER')) return '#7c8794';
  if (m.includes('GLASS') || m.includes('ICE')) return '#5a8da6';
  if (m.includes('OAK') || m.includes('WOOD') || m.includes('CHEST') || m.includes('BARREL') || m.includes('CRAFTING') || m.includes('BOOK') || m.includes('LOG') || m.includes('FENCE') || m.includes('COMPOSTER') || m.includes('LECTERN')) return '#8f6339';
  if (m.includes('LAPIS')) return '#2d55a6';

  // Deterministic pleasant muted hue fallback
  let hash = 0;
  for (let i = 0; i < m.length; i++) hash = (hash * 31 + m.charCodeAt(i)) | 0;
  const hue = Math.abs(hash) % 360;
  return `hsl(${hue} 34% 42%)`;
}

import catalog from '../data/catalog.json';
import textureMap from '../data/textureMap.json';
import { SPECIAL_VANILLA_SVGS, pickVintageFallbackSvg } from './pixelIcons.js';

const VANILLA_CDN_PRIMARY = 'https://cdn.jsdelivr.net/gh/InventivetalentDev/minecraft-assets@1.21.4/assets/minecraft/textures/';
const VANILLA_CDN_BACKUP = 'https://raw.githubusercontent.com/InventivetalentDev/minecraft-assets/1.21.4/assets/minecraft/textures/';
const VANILLA_TEX_MAP = catalog.vanillaTextureMap || {};
const TEXTURE_SCALE_MAP = catalog.textureScaleMap || {};

/**
 * 移除品名中的系統 Emoji（⚡🍀🔥🤖📥 等），讓字體與像素材質語言統一。
 */
export function cleanDisplayName(str) {
  return String(str ?? '')
    .replace(/[\p{Extended_Pictographic}\u2600-\u27BF\uFE0F\u200D]/gu, '')
    .replace(/\s{2,}/g, ' ')
    .trim();
}

export function isSfuFramedTexture(texturePath) {
  if (!texturePath) return false;
  if (texturePath.startsWith('textures/slimefun/')) return false;
  if (texturePath.startsWith('textures/fish/')) return false;
  return true;
}

export function resolveTextureSrc(texturePath) {
  if (!texturePath) return '';
  return textureMap[texturePath] || `./${texturePath}`;
}

export function resolveVanillaTextureUrl(material) {
  const m = String(material || '').toUpperCase();
  if (!m || m === 'AIR') return '';
  if (SPECIAL_VANILLA_SVGS[m]) return SPECIAL_VANILLA_SVGS[m];
  const rel = VANILLA_TEX_MAP[m];
  return rel ? `${VANILLA_CDN_PRIMARY}${rel}` : '';
}

export function resolveVanillaBackupUrl(material) {
  const m = String(material || '').toUpperCase();
  if (!m || m === 'AIR' || SPECIAL_VANILLA_SVGS[m]) return '';
  const rel = VANILLA_TEX_MAP[m];
  return rel ? `${VANILLA_CDN_BACKUP}${rel}` : '';
}

export function isVanillaBlockTexture(material) {
  const m = String(material || '').toUpperCase();
  if (!m || SPECIAL_VANILLA_SVGS[m]) return false;
  const rel = VANILLA_TEX_MAP[m] || '';
  return rel.startsWith('block/');
}

export function resolveBlockTextureInfo({ texture = null, material = '', category = '' }) {
  const fallbackSvg = pickVintageFallbackSvg(material, category);
  if (texture) {
    return { primary: resolveTextureSrc(texture), backup: '', fallbackSvg };
  }
  const primary = resolveVanillaTextureUrl(material);
  const backup = resolveVanillaBackupUrl(material);
  if (primary) {
    return { primary, backup, fallbackSvg };
  }
  return { primary: fallbackSvg, backup: '', fallbackSvg };
}

function buildImgErrorHandler(backupUrl, fallbackSvg) {
  if (backupUrl) {
    return `if(!this.dataset.fb){this.dataset.fb='1';this.src='${escapeHtml(backupUrl)}';}else{this.onerror=null;this.src='${fallbackSvg}';}`;
  }
  return `this.onerror=null;this.src='${fallbackSvg}'`;
}

export function renderItemSlotHtml({
  texture,
  material,
  name,
  category = '',
  amount = 1,
  slotClass = 'item-slot',
}) {
  const cleanName = cleanDisplayName(name);
  const qtyBadge = amount > 1 ? `<span class="slot-qty">×${amount}</span>` : '';
  const fallbackSvg = pickVintageFallbackSvg(material, category);

  // Tier 1 & 2: Bundled SFU Resourcepack PNG or Slimefun-PC-26.3-v5 PNG
  if (texture) {
    const src = resolveTextureSrc(texture);
    const framed = isSfuFramedTexture(texture);
    const scaleInfo = TEXTURE_SCALE_MAP[texture];
    const isFullSquare = Boolean(scaleInfo?.fullSquare);
    const scale = scaleInfo?.scale || 1;
    const classes = `${slotClass}${framed ? ' is-sfu-framed' : ''}`;
    const imgClass = `pixel-art ${isFullSquare ? 'icon-is-block' : 'icon-is-sprite'}`;
    const styleAttr = scale !== 1 ? ` style="--icon-scale:${scale};"` : '';
    return `<span class="${classes}">
      <img src="${escapeHtml(src)}" alt="${escapeHtml(cleanName)}" class="${imgClass}"${styleAttr} onerror="${buildImgErrorHandler('', fallbackSvg)}">
      ${qtyBadge}
    </span>`;
  }

  // Tier 3: Verified Vanilla Minecraft 1.21.4 PNG (jsDelivr CDN -> raw.githubusercontent.com -> Vintage Pixel SVG)
  const vanillaUrl = resolveVanillaTextureUrl(material);
  if (vanillaUrl) {
    const backupUrl = resolveVanillaBackupUrl(material);
    const imgClass = `pixel-art ${isVanillaBlockTexture(material) ? 'icon-is-block' : 'icon-is-sprite'}`;
    return `<span class="${slotClass}" title="${escapeHtml(cleanName)}">
      <img src="${escapeHtml(vanillaUrl)}" alt="${escapeHtml(cleanName)}" class="${imgClass}" loading="lazy" onerror="${buildImgErrorHandler(backupUrl, fallbackSvg)}">
      ${qtyBadge}
    </span>`;
  }

  // Tier 4: Vintage Pixel SVG Fallback
  return `<span class="${slotClass}" title="${escapeHtml(cleanName)}">
    <img src="${fallbackSvg}" alt="${escapeHtml(cleanName)}" class="pixel-art icon-is-sprite">
    ${qtyBadge}
  </span>`;
}

export function formatStacks(count) {
  const n = Math.max(0, Math.floor(Number(count) || 0));
  if (n === 0) return '0';
  const stacks = Math.floor(n / 64);
  const rem = n % 64;
  if (stacks === 0) return `${rem} 個`;
  if (rem === 0) return `${stacks} 組`;
  return `${stacks} 組 + ${rem}`;
}

export function formatNumber(n) {
  return Number(n || 0).toLocaleString('zh-TW');
}

export function attachImeSafeEnter(inputEl, onCommit) {
  if (!inputEl) return;
  inputEl.addEventListener('keydown', (event) => {
    if (event.key === 'Enter') {
      event.preventDefault();
      if (event.isComposing || event.keyCode === 229) return;
      onCommit?.(inputEl.value);
    }
  });
}
