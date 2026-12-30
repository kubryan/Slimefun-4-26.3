import { unzlibSync } from 'fflate';
import { MAX_TARGET_AMOUNT, MIN_TARGET_AMOUNT } from './recipeCalculator.js';

export const MAX_SAVED_PLANS = 16;
export const MAX_IMPORT_ITEMS = 12;
const MAX_ENCODED_LENGTH = 16384;
const MAX_DECOMPRESSED_BYTES = 512 * 1024;

const RESEARCH_CODE_MAP = {
  U: 'UNLOCKED',
  L: 'LOCKED',
  N: 'NONE',
};

export function decodeBase64UrlToBytes(b64u) {
  if (typeof b64u !== 'string' || !b64u || !/^[A-Za-z0-9_-]+$/.test(b64u)) {
    throw new Error('連結編碼字元不合法');
  }
  const padded = b64u.replace(/-/g, '+').replace(/_/g, '/') + '='.repeat((4 - (b64u.length % 4)) % 4);
  if (typeof atob === 'function') {
    const bin = atob(padded);
    const bytes = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) {
      bytes[i] = bin.charCodeAt(i);
    }
    return bytes;
  }
  return Uint8Array.from(Buffer.from(padded, 'base64'));
}

async function inflateWithNativeStream(bytes) {
  const ds = new DecompressionStream('deflate');
  const writer = ds.writable.getWriter();
  let writeErr = null;
  const writePromise = writer
    .write(bytes)
    .then(() => writer.close())
    .catch((err) => {
      writeErr = err;
    });

  const reader = ds.readable.getReader();
  const chunks = [];
  let total = 0;

  try {
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      if (value) {
        total += value.byteLength;
        if (total > MAX_DECOMPRESSED_BYTES) {
          try {
            await reader.cancel();
          } catch {}
          throw new Error('解壓後資料超過安全上限');
        }
        chunks.push(value);
      }
    }
  } finally {
    await writePromise;
  }

  if (writeErr) {
    throw writeErr;
  }

  const merged = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    merged.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return merged;
}

function inflateWithFflateFallback(bytes) {
  const out = unzlibSync(bytes);
  if (out.byteLength > MAX_DECOMPRESSED_BYTES) {
    throw new Error('解壓後資料超過安全上限');
  }
  return out;
}

/**
 * 解壓 z1 (RFC 1950 zlib)：優先使用瀏覽器原生 DecompressionStream，
 * 若遇舊版 Safari (< 16.4) 等不支援環境則自動回退至輕量純 JS fflate.unzlibSync。
 */
export async function inflateZlibBytes(bytes, { forceFallback = false } = {}) {
  if (!forceFallback && typeof DecompressionStream === 'function') {
    try {
      return await inflateWithNativeStream(bytes);
    } catch (nativeErr) {
      // 若原生串流在特定舊環境異常，嘗試純 JS 回退一次
      try {
        return inflateWithFflateFallback(bytes);
      } catch {
        throw nativeErr;
      }
    }
  }
  return inflateWithFflateFallback(bytes);
}

function normalizeResearchCode(code) {
  return RESEARCH_CODE_MAP[String(code || 'N').toUpperCase()] || 'NONE';
}

function normalizeMaterialResearch(rawMap) {
  if (!rawMap || typeof rawMap !== 'object' || Array.isArray(rawMap)) return {};
  const out = {};
  for (const [k, v] of Object.entries(rawMap)) {
    const normKey = String(k || '').trim().toUpperCase();
    const normVal = normalizeResearchCode(v);
    if (normKey && normVal !== 'NONE') {
      out[normKey] = normVal;
    }
  }
  return out;
}

function normalizeSnapshotMaterials(rawArr) {
  if (!Array.isArray(rawArr)) return [];
  const out = [];
  for (const row of rawArr) {
    if (!Array.isArray(row) || row.length < 3) continue;
    const token = String(row[0] || '').trim().toUpperCase();
    const name = String(row[1] || token).trim();
    const required = Math.max(0, Math.floor(Number(row[2]) || 0));
    const researchStatus = normalizeResearchCode(row[3]);
    const unresolvableReason = row[4] ? String(row[4]).trim() : null;
    if (!token || required <= 0) continue;
    out.push({
      token,
      name,
      required,
      researchStatus,
      unresolvable: Boolean(unresolvableReason),
      unresolvableReason,
    });
  }
  return out;
}

/**
 * 解碼並驗證由伺服器 PlannerWebExporter 產出的 v1. / z1. 連結負載。
 */
export async function decodePlannerPayload(encoded, options = {}) {
  if (typeof encoded !== 'string' || encoded.length < 4 || encoded.length > MAX_ENCODED_LENGTH) {
    throw new Error('連結資料格式無效或超過安全長度上限');
  }

  const prefix = encoded.slice(0, 3);
  const body = encoded.slice(3);
  const rawBytes = decodeBase64UrlToBytes(body);

  let jsonBytes;
  if (prefix === 'v1.') {
    if (rawBytes.byteLength > MAX_DECOMPRESSED_BYTES) {
      throw new Error('連結資料超過安全上限');
    }
    jsonBytes = rawBytes;
  } else if (prefix === 'z1.') {
    jsonBytes = await inflateZlibBytes(rawBytes, options);
  } else {
    throw new Error(`不支援的連結版本前綴：${prefix}`);
  }

  let parsed;
  try {
    const text = new TextDecoder('utf-8', { fatal: true }).decode(jsonBytes);
    parsed = JSON.parse(text);
  } catch {
    throw new Error('連結內容損毀或非有效 UTF-8 JSON');
  }

  if (!parsed || typeof parsed !== 'object' || parsed.v !== 1 || !Array.isArray(parsed.i)) {
    throw new Error('不支援的規劃連結協定版本或結構');
  }

  const playerName = String(parsed.p || 'Player').trim().slice(0, 32) || 'Player';
  const exportedAtMs = Number(parsed.t) > 0 ? Math.floor(Number(parsed.t) * 1000) : Date.now();

  const items = [];
  for (const raw of parsed.i.slice(0, MAX_IMPORT_ITEMS)) {
    if (!raw || typeof raw !== 'object') continue;
    const targetId = String(raw.id || '').trim().toUpperCase();
    if (!targetId) continue;

    const targetAmount = Math.max(
      MIN_TARGET_AMOUNT,
      Math.min(MAX_TARGET_AMOUNT, Math.floor(Number(raw.q) || 1))
    );
    const mode = String(raw.m || 'B').toUpperCase() === 'D' ? 'DIRECT' : 'BASE';
    const researchStatus = normalizeResearchCode(raw.r);
    const materialResearch = normalizeMaterialResearch(raw.rm);
    const targetName = raw.n ? String(raw.n).trim() : null;
    const targetMaterial = raw.mat ? String(raw.mat).trim().toUpperCase() : null;
    const hasSnapshotPayload =
      Array.isArray(raw.s) || Boolean(raw.ur) || Boolean(raw.tr) || Boolean(targetName);

    const snapshot = hasSnapshotPayload
      ? {
          unresolvableReason: raw.ur ? String(raw.ur).trim() : null,
          truncated: Boolean(raw.tr),
          materials: normalizeSnapshotMaterials(raw.s),
        }
      : null;

    items.push({
      targetId,
      targetName,
      targetMaterial,
      targetAmount,
      mode,
      researchStatus,
      materialResearch,
      snapshot,
    });
  }

  if (items.length === 0) {
    throw new Error('連結內沒有任何有效的規劃物品');
  }

  return {
    version: 1,
    encoding: prefix.slice(0, 2),
    playerName,
    exportedAtMs,
    items,
  };
}

export function toSavedPlanEntry(item, playerName, exportedAtMs, idx = 0) {
  return {
    planId: `game_${exportedAtMs}_${idx}_${item.targetId}`,
    targetId: item.targetId,
    targetName: item.targetName || null,
    targetMaterial: item.targetMaterial || null,
    targetAmount: item.targetAmount,
    mode: item.mode,
    savedAtMs: exportedAtMs,
    source: 'game',
    playerName,
    researchStatus: item.researchStatus || 'NONE',
    materialResearch: item.materialResearch || {},
    snapshot: item.snapshot || null,
  };
}

function planMatchKey(plan) {
  return `${String(plan?.targetId || '').toUpperCase()}::${String(plan?.mode || 'BASE').toUpperCase()}`;
}

/**
 * 計算「合併加入」與「覆蓋取代」的確定性結果，包含超過 16 筆上限時會被淘汰的最舊舊紀錄清單。
 */
export function computeImportPlanDiff(existingPlans, decodedPayload, maxPlans = MAX_SAVED_PLANS) {
  const existing = Array.isArray(existingPlans) ? existingPlans : [];
  const incomingEntries = decodedPayload.items.map((item, idx) =>
    toSavedPlanEntry(item, decodedPayload.playerName, decodedPayload.exportedAtMs, idx)
  );

  const incomingKeys = new Set(incomingEntries.map(planMatchKey));
  const existingByKey = new Map(existing.map((p) => [planMatchKey(p), p]));

  let updatedCount = 0;
  let addedCount = 0;
  const normalizedIncoming = incomingEntries.map((inc) => {
    const prev = existingByKey.get(planMatchKey(inc));
    if (prev) {
      updatedCount++;
      return { ...inc, planId: prev.planId || inc.planId };
    }
    addedCount++;
    return inc;
  });

  const untouchedExisting = existing.filter((p) => !incomingKeys.has(planMatchKey(p)));
  const combined = [...normalizedIncoming, ...untouchedExisting];

  const mergedPlans = combined.slice(0, maxPlans);
  const evictedPlans = combined.slice(maxPlans);
  const replacedPlans = incomingEntries.slice(0, maxPlans);

  return {
    mergedPlans,
    replacedPlans,
    incomingEntries: normalizedIncoming,
    importedCount: normalizedIncoming.length,
    updatedCount,
    addedCount,
    evictedPlans,
    overflowCount: evictedPlans.length,
  };
}
