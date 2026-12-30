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

import textureMap from '../data/textureMap.json';

export function resolveTextureSrc(texturePath) {
  if (!texturePath) return '';
  return textureMap[texturePath] || `./${texturePath}`;
}

const UNTEXTURED_CUBE_SVG = `<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M21 8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73l7 4a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16Z"/><path d="m3.3 7 8.7 5 8.7-5"/><path d="M12 22V12"/></svg>`;

export function renderItemSlotHtml({ texture, material, name, amount = 1, slotClass = 'item-slot', showLabelIfUntextured = false }) {
  const qtyBadge = amount > 1 ? `<span class="slot-qty">×${amount}</span>` : '';
  if (texture) {
    const src = resolveTextureSrc(texture);
    return `<span class="${slotClass}">
      <img src="${escapeHtml(src)}" alt="${escapeHtml(name)}" class="pixel-art">
      ${qtyBadge}
    </span>`;
  }
  if (showLabelIfUntextured) {
    return `<span class="${slotClass}" title="尚無專屬貼圖（原版基底：${escapeHtml(material || '未知')}）">
      <span class="craft-cell-label">${escapeHtml(name)}</span>
      ${qtyBadge}
    </span>`;
  }
  const untexturedClass = slotClass === 'inner-slot' ? 'inner-slot' : `${slotClass} is-untextured`;
  return `<span class="${untexturedClass}" title="尚無專屬貼圖（原版基底：${escapeHtml(material || '未知')}）">
    <span class="untextured-glyph">${UNTEXTURED_CUBE_SVG}</span>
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
