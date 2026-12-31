/**
 * 方案 B：復古木質＋黃銅 16×16 像素 SVG 圖示庫（零外部依賴、離線安全）。
 * 用於原版箱子（CHEST）等特殊方塊，以及任何原版材質離線／載入失敗時的無縫備援圖示。
 */

function svgToDataUri(svg) {
  return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg.replace(/\s+/g, ' ').trim())}`;
}

const PIXEL_SVGS = {
  chest: svgToDataUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16" shape-rendering="crispEdges">
    <rect x="1" y="2" width="14" height="12" fill="#4A2E1B"/>
    <rect x="2" y="3" width="12" height="3" fill="#A6743E"/>
    <rect x="2" y="6" width="12" height="1" fill="#3A2213"/>
    <rect x="2" y="7" width="12" height="6" fill="#8C5A35"/>
    <rect x="3" y="4" width="10" height="1" fill="#BA864C"/>
    <rect x="7" y="5" width="2" height="3" fill="#E3C578"/>
    <rect x="7" y="7" width="2" height="1" fill="#C9A24B"/>
  </svg>`),

  ingot: svgToDataUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16" shape-rendering="crispEdges">
    <rect x="3" y="6" width="10" height="5" fill="#6B4226"/>
    <rect x="4" y="5" width="8" height="2" fill="#E3C578"/>
    <rect x="4" y="7" width="8" height="3" fill="#C9A24B"/>
    <rect x="5" y="6" width="4" height="1" fill="#FAF4E6"/>
  </svg>`),

  gear: svgToDataUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16" shape-rendering="crispEdges">
    <rect x="6" y="2" width="4" height="12" fill="#8C5A35"/>
    <rect x="2" y="6" width="12" height="4" fill="#8C5A35"/>
    <rect x="4" y="4" width="8" height="8" fill="#C9A24B"/>
    <rect x="6" y="6" width="4" height="4" fill="#4A2E1B"/>
  </svg>`),

  tool: svgToDataUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16" shape-rendering="crispEdges">
    <rect x="3" y="11" width="2" height="2" fill="#6B4226"/>
    <rect x="5" y="9" width="2" height="2" fill="#8C5A35"/>
    <rect x="7" y="7" width="2" height="2" fill="#8C5A35"/>
    <rect x="9" y="5" width="2" height="2" fill="#C9A24B"/>
    <rect x="7" y="3" width="6" height="2" fill="#E3C578"/>
    <rect x="11" y="5" width="2" height="4" fill="#C9A24B"/>
  </svg>`),

  food: svgToDataUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16" shape-rendering="crispEdges">
    <rect x="2" y="8" width="12" height="3" fill="#6B4226"/>
    <rect x="4" y="11" width="8" height="2" fill="#4A2E1B"/>
    <rect x="3" y="7" width="10" height="2" fill="#E3C578"/>
    <rect x="5" y="5" width="6" height="2" fill="#F2A649"/>
    <rect x="6" y="3" width="1" height="2" fill="#C9A24B"/>
    <rect x="9" y="3" width="1" height="2" fill="#C9A24B"/>
  </svg>`),

  fish: svgToDataUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16" shape-rendering="crispEdges">
    <rect x="4" y="6" width="8" height="4" fill="#5A8DA6"/>
    <rect x="6" y="5" width="5" height="6" fill="#7AB3CC"/>
    <rect x="2" y="5" width="2" height="6" fill="#3D6C85"/>
    <rect x="11" y="7" width="1" height="1" fill="#1E1C1A"/>
  </svg>`),

  energy: svgToDataUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16" shape-rendering="crispEdges">
    <rect x="7" y="2" width="4" height="2" fill="#F2A649"/>
    <rect x="5" y="4" width="4" height="3" fill="#E3C578"/>
    <rect x="4" y="7" width="8" height="2" fill="#F2A649"/>
    <rect x="7" y="9" width="4" height="3" fill="#E3C578"/>
    <rect x="5" y="12" width="4" height="2" fill="#C9A24B"/>
  </svg>`),

  magic: svgToDataUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16" shape-rendering="crispEdges">
    <rect x="7" y="2" width="2" height="12" fill="#C9A24B"/>
    <rect x="2" y="7" width="12" height="2" fill="#C9A24B"/>
    <rect x="5" y="5" width="6" height="6" fill="#E3C578"/>
    <rect x="7" y="7" width="2" height="2" fill="#FAF4E6"/>
  </svg>`),

  rail: svgToDataUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16" shape-rendering="crispEdges">
    <rect x="2" y="6" width="12" height="6" fill="#6B4226"/>
    <rect x="3" y="7" width="10" height="4" fill="#8C5A35"/>
    <rect x="4" y="12" width="2" height="2" fill="#C9A24B"/>
    <rect x="10" y="12" width="2" height="2" fill="#C9A24B"/>
    <rect x="7" y="2" width="2" height="4" fill="#C9A24B"/>
  </svg>`),

  book: svgToDataUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16" shape-rendering="crispEdges">
    <rect x="3" y="2" width="10" height="12" fill="#6B4226"/>
    <rect x="4" y="3" width="8" height="10" fill="#8C5A35"/>
    <rect x="5" y="4" width="6" height="2" fill="#E3C578"/>
    <rect x="12" y="3" width="1" height="10" fill="#EFE3C8"/>
  </svg>`),

  block: svgToDataUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16" shape-rendering="crispEdges">
    <rect x="2" y="2" width="12" height="12" fill="#4A2E1B"/>
    <rect x="3" y="3" width="10" height="4" fill="#C9A24B"/>
    <rect x="3" y="7" width="10" height="6" fill="#8C5A35"/>
    <rect x="4" y="4" width="8" height="2" fill="#E3C578"/>
  </svg>`),

  lightningRod: svgToDataUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16" shape-rendering="crispEdges">
    <rect x="3" y="11" width="3" height="3" fill="#8C4A27"/>
    <rect x="5" y="9" width="3" height="3" fill="#B86435"/>
    <rect x="7" y="7" width="3" height="3" fill="#D17A45"/>
    <rect x="9" y="4" width="4" height="4" fill="#E5985A"/>
    <rect x="10" y="3" width="4" height="4" fill="#F2B872"/>
    <rect x="11" y="4" width="2" height="2" fill="#FCE0B0"/>
  </svg>`),

  tripwireHook: svgToDataUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16" shape-rendering="crispEdges">
    <rect x="4" y="2" width="8" height="5" fill="#7D5430"/>
    <rect x="5" y="3" width="6" height="3" fill="#A67444"/>
    <rect x="6" y="7" width="4" height="3" fill="#8D959E"/>
    <rect x="5" y="10" width="6" height="4" fill="#68707A"/>
    <rect x="7" y="11" width="2" height="2" fill="#EFE3C8"/>
  </svg>`),

  endRod: svgToDataUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16" shape-rendering="crispEdges">
    <rect x="3" y="10" width="4" height="4" fill="#6D4B78"/>
    <rect x="4" y="11" width="2" height="2" fill="#8E679C"/>
    <rect x="6" y="7" width="4" height="4" fill="#DDD2E0"/>
    <rect x="9" y="4" width="4" height="4" fill="#F5EEF8"/>
    <rect x="11" y="2" width="3" height="3" fill="#FFFFFF"/>
  </svg>`),

  lever: svgToDataUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16" shape-rendering="crispEdges">
    <rect x="3" y="10" width="10" height="4" fill="#6E7075"/>
    <rect x="4" y="11" width="8" height="2" fill="#8C8F96"/>
    <rect x="7" y="7" width="3" height="4" fill="#7D5430"/>
    <rect x="9" y="4" width="3" height="4" fill="#9E6C3E"/>
    <rect x="10" y="2" width="3" height="3" fill="#B8804C"/>
  </svg>`),

  torch: svgToDataUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16" shape-rendering="crispEdges">
    <rect x="4" y="10" width="3" height="4" fill="#6B4226"/>
    <rect x="6" y="7" width="3" height="4" fill="#8C5A35"/>
    <rect x="8" y="4" width="4" height="4" fill="#F29422"/>
    <rect x="9" y="2" width="4" height="4" fill="#FFD15C"/>
    <rect x="10" y="3" width="2" height="2" fill="#FFF7D6"/>
  </svg>`),

  redstoneTorch: svgToDataUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16" shape-rendering="crispEdges">
    <rect x="4" y="10" width="3" height="4" fill="#6B4226"/>
    <rect x="6" y="7" width="3" height="4" fill="#8C5A35"/>
    <rect x="8" y="4" width="4" height="4" fill="#B82A1E"/>
    <rect x="9" y="2" width="4" height="4" fill="#E84B3C"/>
    <rect x="10" y="3" width="2" height="2" fill="#FFABA3"/>
  </svg>`),

  fire: svgToDataUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16" shape-rendering="crispEdges">
    <rect x="3" y="8" width="10" height="6" fill="#C94418"/>
    <rect x="4" y="5" width="8" height="7" fill="#E87220"/>
    <rect x="6" y="3" width="4" height="7" fill="#F5A623"/>
    <rect x="7" y="6" width="2" height="5" fill="#FFE07D"/>
  </svg>`),
};

export const SPECIAL_VANILLA_SVGS = {
  CHEST: PIXEL_SVGS.chest,
  LIGHTNING_ROD: PIXEL_SVGS.lightningRod,
  TRIPWIRE_HOOK: PIXEL_SVGS.tripwireHook,
  END_ROD: PIXEL_SVGS.endRod,
  LEVER: PIXEL_SVGS.lever,
  TORCH: PIXEL_SVGS.torch,
  REDSTONE_TORCH: PIXEL_SVGS.redstoneTorch,
  FIRE: PIXEL_SVGS.fire,
};

export function pickVintageFallbackSvg(material = '', category = '') {
  const m = String(material || '').toUpperCase();
  const c = String(category || '').toUpperCase();
  if (SPECIAL_VANILLA_SVGS[m]) return SPECIAL_VANILLA_SVGS[m];
  if (m === 'CHEST' || m === 'BARREL' || m === 'SHULKER_BOX' || c === 'STORAGE') return PIXEL_SVGS.chest;
  if (m.includes('MINECART') || m.includes('RAIL') || c === 'SKY_TRANSIT') return PIXEL_SVGS.rail;
  if (m.includes('FISH') || m.includes('COD') || m.includes('SALMON') || c === 'FISHING') return PIXEL_SVGS.fish;
  if (m.includes('STEW') || m.includes('SOUP') || m.includes('PIE') || m.includes('COOKED') || c === 'FISHING_FOOD') return PIXEL_SVGS.food;
  if (m.includes('INGOT') || m.includes('NUGGET') || m.includes('DUST') || m.includes('PLATE')) return PIXEL_SVGS.ingot;
  if (m.includes('PICKAXE') || m.includes('AXE') || m.includes('HOE') || m.includes('SHOVEL') || m.includes('STICK') || m.includes('ROD') || c === 'TOOLS') return PIXEL_SVGS.tool;
  if (m.includes('BOOK') || m.includes('PAPER') || m.includes('MAP')) return PIXEL_SVGS.book;
  if (m.includes('REDSTONE') || m.includes('SCULK') || m.includes('LIGHTNING') || c === 'FLUX_ENERGY' || c === 'KINETIC_ENERGY') return PIXEL_SVGS.energy;
  if (m.includes('AMETHYST') || m.includes('SOUL') || m.includes('ENDER') || c === 'SOUL_FORGE') return PIXEL_SVGS.magic;
  if (m.includes('FURNACE') || m.includes('PISTON') || m.includes('HOPPER') || c === 'HEAVY_INDUSTRY' || c === 'HEAVY_MINING') return PIXEL_SVGS.gear;
  return PIXEL_SVGS.block;
}

export { PIXEL_SVGS };
