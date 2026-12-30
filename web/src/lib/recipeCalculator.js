/**
 * SFUtilityBridge 配方拆解與智慧庫存扣除計算引擎（Java RecipeCalculator.java 完整網頁移植版）
 *
 * 完整還原專案核心邏輯：
 * - 支援 DIRECT（直接材料）與 BASE（基礎材料波次彙總拆解）兩種模式
 * - 支援單批多產出（ceilDiv）換算批次，並自動重複利用批次餘數（surplusOutputs）
 * - 智慧扣除玩家背包／儲物網路已有中間產物（同一份庫存只扣一次，並支援原版↔黏液等價折抵）
 * - 循環配方偵測（DFS 精準區分合法共用零件與真正循環）與不可拆解標記（如洗礦機／地質開採機／核反應副產物）
 */

export const MIN_TARGET_AMOUNT = 1;
export const MAX_TARGET_AMOUNT = 10000;
const MAX_EXPANSION_WAVES = 24;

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

export function makeKey(kind, id) {
  return `${String(kind).toUpperCase()}:${String(id).toUpperCase()}`;
}

export function parseKey(token) {
  const idx = token.indexOf(':');
  if (idx === -1) return { kind: 'SF', id: token.toUpperCase() };
  return { kind: token.slice(0, idx).toUpperCase(), id: token.slice(idx + 1).toUpperCase() };
}

function ceilDiv(a, b) {
  if (a <= 0) return 0;
  return Math.ceil(a / Math.max(1, b));
}

export class RecipePlannerEngine {
  constructor(catalog) {
    this.catalog = catalog;
    this.itemsById = new Map(catalog.items.map((item) => [item.id.toUpperCase(), item]));
    this.vanillaZh = catalog.vanillaZh || {};
    this.equivalenceGroups = catalog.equivalenceGroups || [];

    // Build reverse "Used In" index
    this.usedInMap = new Map();
    for (const item of catalog.items) {
      if (!item.recipe) continue;
      const seen = new Set();
      for (const slot of item.recipe) {
        if (!slot) continue;
        const k = makeKey(slot.kind, slot.id);
        if (seen.has(k)) continue;
        seen.add(k);
        if (!this.usedInMap.has(k)) this.usedInMap.set(k, []);
        this.usedInMap.get(k).push(item);
      }
    }

    // Build equivalence lookup map
    this.tokenToGroups = new Map();
    for (const g of this.equivalenceGroups) {
      for (const tok of g.tokens) {
        const norm = tok.toUpperCase();
        if (!this.tokenToGroups.has(norm)) this.tokenToGroups.set(norm, new Set());
        this.tokenToGroups.get(norm).add(g.id);
      }
    }
  }

  getItem(sfId) {
    return this.itemsById.get(String(sfId || '').toUpperCase()) || null;
  }

  getCraftableItems() {
    if (!this._craftableCache) {
      this._craftableCache = this.catalog.items.filter((i) => this.parseRecipe(i).valid);
    }
    return this._craftableCache;
  }

  getUsedIn(kind, id) {
    return this.usedInMap.get(makeKey(kind, id)) || [];
  }

  getEquivalentTokens(token, enabled = true) {
    if (!enabled) return [token];
    const norm = token.toUpperCase();
    const groups = this.tokenToGroups.get(norm);
    if (!groups || groups.size === 0) return [norm];
    const out = new Set([norm]);
    for (const g of this.equivalenceGroups) {
      if (groups.has(g.id)) {
        for (const t of g.tokens) out.add(t.toUpperCase());
      }
    }
    return [...out];
  }

  describeToken(token) {
    const { kind, id } = parseKey(token);
    if (kind === 'SF') {
      const item = this.getItem(id);
      if (item) {
        return {
          token,
          kind: 'SF',
          id: item.id,
          name: item.name,
          material: item.material,
          texture: item.texture,
          recipeType: item.recipeType,
          source: item.source,
        };
      }
      return { token, kind: 'SF', id, name: id, material: 'PAPER', texture: null, recipeType: 'NULL', source: 'UNKNOWN' };
    }
    return {
      token,
      kind: 'VANILLA',
      id,
      name: this.vanillaZh[id] || id,
      material: id,
      texture: null,
      recipeType: 'VANILLA',
      source: 'VANILLA',
    };
  }

  parseRecipe(item) {
    if (!item) return { valid: false, reason: '物品不存在' };
    const rtKey = String(item.recipeType || 'null').toLowerCase();
    if (NON_CRAFTABLE_RECIPE_KEYS.has(rtKey)) {
      const reasonMap = {
        ore_washer: '洗礦機隨機產出（基礎原料）',
        gold_pan: '淘金盤篩選取得（基礎原料）',
        geo_miner: '地質開採機取得（基礎原料）',
        multiblock: '多方塊結構藍圖（請至「結構藍圖」查看）',
        ancient_altar: '古代祭壇儀式（請手動備料）',
        null: '特殊副產物或非合成物品',
      };
      return { valid: false, reason: reasonMap[rtKey] || `不可拆解類型（${rtKey}）` };
    }
    if (!item.recipe || !item.recipe.some(Boolean)) {
      return { valid: false, reason: '此物品無 3×3 合成配方' };
    }
    const ingredients = new Map();
    for (const slot of item.recipe) {
      if (!slot) continue;
      const k = makeKey(slot.kind, slot.id);
      ingredients.set(k, (ingredients.get(k) || 0) + (slot.amount || 1));
    }
    return {
      valid: true,
      outputAmount: Math.max(1, item.outputAmount || 1),
      ingredients,
      recipeType: item.recipeType,
    };
  }

  hasCycleTo(startSfId, targetSfId = startSfId, visited = new Set()) {
    const startUpper = startSfId.toUpperCase();
    const targetUpper = targetSfId.toUpperCase();
    const item = this.getItem(startUpper);
    const parsed = this.parseRecipe(item);
    if (!parsed.valid) return false;

    for (const ingToken of parsed.ingredients.keys()) {
      const { kind, id } = parseKey(ingToken);
      if (kind !== 'SF') continue;
      if (id === targetUpper) return true;
      if (visited.has(id)) continue;
      visited.add(id);
      if (this.hasCycleTo(id, targetUpper, visited)) return true;
    }
    return false;
  }

  deductAvailableWithEquivalence(token, demand, remainingInv, useEquivalence) {
    let left = demand;
    let deducted = 0;
    const candidates = this.getEquivalentTokens(token, useEquivalence);
    for (const cand of candidates) {
      if (left <= 0) break;
      const avail = remainingInv.get(cand) || 0;
      if (avail <= 0) continue;
      const take = Math.min(left, avail);
      remainingInv.set(cand, avail - take);
      left -= take;
      deducted += take;
    }
    return deducted;
  }

  /**
   * 完整還原 RecipeCalculator.calculate(...)
   * @param {string} targetId
   * @param {number} rawAmount
   * @param {'BASE'|'DIRECT'} mode
   * @param {Record<string, number>} inventoryObj  e.g. { "VANILLA:IRON_INGOT": 64, "SF:REINFORCED_ALLOY_INGOT": 4 }
   * @param {{ useEquivalence?: boolean }} opts
   */
  calculate(targetId, rawAmount, mode = 'BASE', inventoryObj = {}, opts = {}) {
    const useEquivalence = opts.useEquivalence !== false;
    const amount = Math.max(MIN_TARGET_AMOUNT, Math.min(MAX_TARGET_AMOUNT, Math.floor(Number(rawAmount) || 1)));
    const target = this.getItem(targetId);
    if (!target) {
      return {
        targetId,
        targetName: targetId,
        targetAmount: amount,
        mode,
        targetUnresolvable: true,
        targetUnresolvableReason: '找不到目標物品',
        materials: [],
        deductedIntermediates: [],
        surplusOutputs: [],
        wavesExecuted: 0,
      };
    }

    const rootRecipe = this.parseRecipe(target);
    if (!rootRecipe.valid) {
      return {
        targetId: target.id,
        targetName: target.name,
        targetAmount: amount,
        mode,
        targetUnresolvable: true,
        targetUnresolvableReason: rootRecipe.reason,
        materials: [],
        deductedIntermediates: [],
        surplusOutputs: [],
        wavesExecuted: 0,
      };
    }

    const inventorySnapshot = new Map();
    for (const [k, v] of Object.entries(inventoryObj || {})) {
      const n = Math.floor(Number(v) || 0);
      if (n > 0) inventorySnapshot.set(k.toUpperCase(), n);
    }

    const rootBatches = ceilDiv(amount, rootRecipe.outputAmount);
    const initialDemands = new Map();
    for (const [ingKey, qty] of rootRecipe.ingredients.entries()) {
      initialDemands.set(ingKey, (initialDemands.get(ingKey) || 0) + qty * rootBatches);
    }

    const surplusOutputs = new Map();
    const rootProduced = rootBatches * rootRecipe.outputAmount;
    if (rootProduced > amount) {
      surplusOutputs.set(makeKey('SF', target.id), rootProduced - amount);
    }

    if (mode === 'DIRECT') {
      const lines = this.buildMaterialLines(initialDemands, new Map(inventorySnapshot), new Map(), useEquivalence);
      return {
        targetId: target.id,
        targetName: target.name,
        targetAmount: amount,
        rootBatches,
        outputAmount: rootRecipe.outputAmount,
        mode,
        targetUnresolvable: false,
        targetUnresolvableReason: null,
        materials: lines,
        deductedIntermediates: [],
        surplusOutputs: this.formatTokenMap(surplusOutputs),
        wavesExecuted: 1,
      };
    }

    // ==================== 基礎材料模式（波次彙總＋智慧單次扣除中間產物） ====================
    const remainingInventory = new Map(inventorySnapshot);
    const deductedIntermediates = new Map();
    const unresolvableReasons = new Map();
    let currentDemands = new Map(initialDemands);
    const expandedIds = new Set([target.id.toUpperCase()]);
    let wavesExecuted = 0;

    for (let wave = 0; wave < MAX_EXPANSION_WAVES; wave++) {
      const nextDemands = new Map();
      let expandedAny = false;

      for (const [token, rawDemand] of currentDemands.entries()) {
        let demand = rawDemand;
        if (demand <= 0) continue;

        const { kind, id } = parseKey(token);
        if (kind !== 'SF') {
          nextDemands.set(token, (nextDemands.get(token) || 0) + demand);
          continue;
        }

        if (unresolvableReasons.has(token)) {
          nextDemands.set(token, (nextDemands.get(token) || 0) + demand);
          continue;
        }

        // If equivalence enabled and SF:COPPER_INGOT is demanded, allow resolving to VANILLA:COPPER_INGOT directly if player prefers?
        // Actually match Java RecipeCalculator exactly: expand normally, deduct equivalents from inventory!
        const sf = this.getItem(id);
        if (!sf) {
          unresolvableReasons.set(token, '物品不存在或擴充未載入');
          nextDemands.set(token, (nextDemands.get(token) || 0) + demand);
          continue;
        }

        const subRecipe = this.parseRecipe(sf);
        if (!subRecipe.valid) {
          unresolvableReasons.set(token, subRecipe.reason);
          nextDemands.set(token, (nextDemands.get(token) || 0) + demand);
          continue;
        }

        if (expandedIds.has(sf.id.toUpperCase()) && this.hasCycleTo(sf.id)) {
          unresolvableReasons.set(token, '偵測到循環配方');
          nextDemands.set(token, (nextDemands.get(token) || 0) + demand);
          continue;
        }

        // 1. 先扣先前批次取整產生的餘數
        const surplus = surplusOutputs.get(token) || 0;
        if (surplus > 0) {
          const usedSurplus = Math.min(demand, surplus);
          demand -= usedSurplus;
          surplusOutputs.set(token, surplus - usedSurplus);
        }

        // 2. 智慧扣除玩家背包／儲物網路已有的中間產物（同一份庫存僅扣一次）
        if (demand > 0) {
          const usedInv = this.deductAvailableWithEquivalence(token, demand, remainingInventory, useEquivalence);
          if (usedInv > 0) {
            demand -= usedInv;
            deductedIntermediates.set(token, (deductedIntermediates.get(token) || 0) + usedInv);
          }
        }

        if (demand <= 0) {
          expandedAny = true;
          continue;
        }

        // 3. 僅將仍缺少的部分往下一層拆解
        const batches = ceilDiv(demand, subRecipe.outputAmount);
        const produced = batches * subRecipe.outputAmount;
        if (produced > demand) {
          surplusOutputs.set(token, (surplusOutputs.get(token) || 0) + (produced - demand));
        }

        expandedIds.add(sf.id.toUpperCase());
        for (const [subIng, subQty] of subRecipe.ingredients.entries()) {
          nextDemands.set(subIng, (nextDemands.get(subIng) || 0) + subQty * batches);
        }
        expandedAny = true;
      }

      currentDemands = nextDemands;
      wavesExecuted++;
      if (!expandedAny) break;
    }

    for (const token of currentDemands.keys()) {
      const { kind } = parseKey(token);
      if (kind === 'SF' && !unresolvableReasons.has(token)) {
        unresolvableReasons.set(token, '配方層級過深或循環');
      }
    }

    const lines = this.buildMaterialLines(currentDemands, remainingInventory, unresolvableReasons, useEquivalence);
    return {
      targetId: target.id,
      targetName: target.name,
      targetAmount: amount,
      rootBatches,
      outputAmount: rootRecipe.outputAmount,
      mode,
      targetUnresolvable: false,
      targetUnresolvableReason: null,
      materials: lines,
      deductedIntermediates: this.formatTokenMap(deductedIntermediates),
      surplusOutputs: this.formatTokenMap(surplusOutputs).filter((x) => x.amount > 0),
      wavesExecuted,
    };
  }

  buildMaterialLines(demands, remainingInventory, unresolvableReasons, useEquivalence) {
    const lines = [];
    for (const [token, required] of demands.entries()) {
      if (required <= 0) continue;
      const owned = this.deductAvailableWithEquivalence(token, required, remainingInventory, useEquivalence);
      const missing = Math.max(0, required - owned);
      const meta = this.describeToken(token);
      const reason = unresolvableReasons.get(token) || null;
      const equiv = this.getEquivalentTokens(token, useEquivalence).filter((t) => t !== token);
      lines.push({
        ...meta,
        required,
        owned,
        missing,
        unresolvable: Boolean(reason),
        unresolvableReason: reason,
        equivalents: equiv.map((t) => this.describeToken(t)),
      });
    }

    // Sort: missing > 0 first (descending missing), then unresolvable, then name
    lines.sort((a, b) => {
      if (a.missing > 0 !== b.missing > 0) return a.missing > 0 ? -1 : 1;
      if (b.missing !== a.missing) return b.missing - a.missing;
      if (b.required !== a.required) return b.required - a.required;
      return a.name.localeCompare(b.name, 'zh-Hant');
    });
    return lines;
  }

  formatTokenMap(map) {
    const out = [];
    for (const [token, amount] of map.entries()) {
      if (amount > 0) {
        out.push({ ...this.describeToken(token), amount });
      }
    }
    return out;
  }

  /**
   * 產生視覺化階層拆解樹（用於「配方拆解樹」分頁展示每一層合成結構）
   */
  buildRecipeTree(targetId, rawAmount, maxDepth = 5, ancestors = new Set()) {
    const amount = Math.max(1, Math.floor(Number(rawAmount) || 1));
    const token = makeKey('SF', targetId);
    const meta = this.describeToken(token);
    const item = this.getItem(targetId);
    const parsed = this.parseRecipe(item);

    if (!parsed.valid || maxDepth <= 0 || ancestors.has(targetId.toUpperCase())) {
      return {
        ...meta,
        amount,
        batches: 0,
        outputAmount: 1,
        surplus: 0,
        leafReason: !parsed.valid ? parsed.reason : ancestors.has(targetId.toUpperCase()) ? '循環配方' : '展開深度上限',
        children: [],
      };
    }

    const batches = ceilDiv(amount, parsed.outputAmount);
    const surplus = batches * parsed.outputAmount - amount;
    const nextAncestors = new Set(ancestors);
    nextAncestors.add(targetId.toUpperCase());

    const children = [];
    for (const [ingToken, ingQty] of parsed.ingredients.entries()) {
      const { kind, id } = parseKey(ingToken);
      const childAmt = ingQty * batches;
      if (kind === 'SF') {
        children.push(this.buildRecipeTree(id, childAmt, maxDepth - 1, nextAncestors));
      } else {
        children.push({
          ...this.describeToken(ingToken),
          amount: childAmt,
          batches: 0,
          outputAmount: 1,
          surplus: 0,
          leafReason: '原版基礎材料',
          children: [],
        });
      }
    }

    return {
      ...meta,
      amount,
      batches,
      outputAmount: parsed.outputAmount,
      surplus,
      recipeType: parsed.recipeType,
      leafReason: null,
      children,
    };
  }
}
