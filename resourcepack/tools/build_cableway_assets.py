#!/usr/bin/env python3
"""
SFUtilityBridge — 空中纜車（Aerial Cableway）全套 3D 建模、64×64 像素材質、
Blockbench (.bbmodel) 與多角度 3D 預覽圖生成器（純 Python 標準庫，零外部依賴）。

產出資產：
1. 4 套客運車廂 3D 模型＋專屬 64×64 圖集＋.bbmodel：
   - cableway/gondola_wooden_alpine  （經典原木雪山）
   - cableway/gondola_glass_capsule  （全景玻璃膠囊）
   - cableway/gondola_tech_maglev    （科技磁浮飛梭）
   - cableway/gondola_sakura_pavilion（櫻花和風觀光轎）
2. 貨運吊籃 2 狀態 3D 模型＋64×64 圖集＋.bbmodel：
   - cableway/cargo_empty            （空車吊籃）
   - cableway/cargo_loaded           （滿載貨箱吊籃）
3. 7 件套 Slimefun 物品 3D 模型／專屬材質（含 Java item_model 與 Geyser 基岩 32×32 圖示）：
   - cableway/station                （纜車車站驅動核心 — 3D 機箱）
   - cableway/pylon                  （空中纜柱節點 — 3D 雙滑輪塔頭）
   - cableway/call_panel             （月台候車終端 — 3D 候車立台）
   - cableway/linker                 （纜線架設連接器 — 32×32 工具）
   - cableway/cable_coil             （高張力鋼索捲軸 — 32×32 鋼索盤）
   - cableway/gondola_item           （觀光纜車車廂 — 32×32 物品圖示）
   - cableway/cargo_basket_item      （貨運吊籃車廂 — 32×32 物品圖示）

世界座標約定（供 CablewayGondolaRenderer 對齊）：
- ItemDisplay 使用 FIXED + scale (1.6, 1.6, 1.6) → 1 model unit = 0.10 格。
- 客運車廂 ItemDisplay 錨點位於 (sample.x, sample.y - 1.30, sample.z)：
  - model y = 8.0 → world y = -1.30
  - model y = 21.0 → world y = 0.00（鋼索中心線）
  - model y = -4.5..-2.5 → world y = -2.55..-2.35（車廂底板，對齊 4 座位 y = -2.35）
- 貨運吊籃 ItemDisplay 錨點位於 (shifted.x, shifted.y - 1.05, shifted.z)：
  - model y = 8.0 → world y = -1.05
  - model y = 18.5 → world y = 0.00（鋼索中心線）
  - model y = -2.0..-0.8 → world y = -2.05..-1.93（吊籃底板）
- 模型正前方為 +Z（south），搭配 display.fixed.rotation = [0, 180, 0] 使實體 yaw=0 時朝 +Z 行進。
"""

from __future__ import annotations

import base64
import json
import math
import struct
import sys
import uuid
import zlib
from pathlib import Path
from typing import Any, Dict, List, Optional, Sequence, Tuple

RGBA = Tuple[int, int, int, int]
Vec3 = Tuple[float, float, float]

ROOT_DIR = Path(__file__).resolve().parent.parent
JAVA_ASSETS = ROOT_DIR / "java" / "assets" / "sfutilitybridge"
TEX_DIR = JAVA_ASSETS / "textures" / "item" / "cableway"
ITEMS_DIR = JAVA_ASSETS / "items" / "cableway"
MODELS_DIR = JAVA_ASSETS / "models" / "item" / "cableway"
BBMODEL_DIR = ROOT_DIR / "models" / "cableway"


# =============================================================================
# 1. 基礎像素畫布與 PNG 編碼（純標準庫）
# =============================================================================

def hex_rgba(h: str, a: int = 255) -> RGBA:
    h = h.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


def shade(c: RGBA, factor: float) -> RGBA:
    return (
        max(0, min(255, int(round(c[0] * factor)))),
        max(0, min(255, int(round(c[1] * factor)))),
        max(0, min(255, int(round(c[2] * factor)))),
        c[3],
    )


def mix(c1: RGBA, c2: RGBA, t: float) -> RGBA:
    t = max(0.0, min(1.0, t))
    return (
        int(round(c1[0] * (1 - t) + c2[0] * t)),
        int(round(c1[1] * (1 - t) + c2[1] * t)),
        int(round(c1[2] * (1 - t) + c2[2] * t)),
        int(round(c1[3] * (1 - t) + c2[3] * t)),
    )


def blend(dst: RGBA, src: RGBA) -> RGBA:
    sa = src[3] / 255.0
    if sa <= 0.0:
        return dst
    if sa >= 1.0:
        return src
    da = dst[3] / 255.0
    out_a = sa + da * (1.0 - sa)
    if out_a <= 0.0:
        return (0, 0, 0, 0)
    r = int(round((src[0] * sa + dst[0] * da * (1.0 - sa)) / out_a))
    g = int(round((src[1] * sa + dst[1] * da * (1.0 - sa)) / out_a))
    b = int(round((src[2] * sa + dst[2] * da * (1.0 - sa)) / out_a))
    return (max(0, min(255, r)), max(0, min(255, g)), max(0, min(255, b)), int(round(out_a * 255)))


def encode_png(width: int, height: int, pixels: Sequence[RGBA]) -> bytes:
    raw = bytearray()
    for y in range(height):
        raw.append(0)
        base = y * width
        for x in range(width):
            r, g, b, a = pixels[base + x]
            raw.extend((r, g, b, a))

    def chunk(tag: bytes, data: bytes) -> bytes:
        crc = zlib.crc32(tag + data) & 0xFFFFFFFF
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", crc)

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    compressed = zlib.compress(bytes(raw), level=9)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", compressed) + chunk(b"IEND", b"")


def write_png(path: Path, width: int, height: int, pixels: Sequence[RGBA]) -> bytes:
    path.parent.mkdir(parents=True, exist_ok=True)
    data = encode_png(width, height, pixels)
    path.write_bytes(data)
    return data


def hash_noise(x: int, y: int, seed: int = 0) -> float:
    n = (x * 374761393 + y * 668265263 + seed * 1442695041) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0


class Canvas:
    def __init__(self, width: int, height: int, fill: RGBA = (0, 0, 0, 0)) -> None:
        self.width = width
        self.height = height
        self.pixels: List[RGBA] = [fill] * (width * height)

    def get(self, x: int, y: int) -> RGBA:
        if 0 <= x < self.width and 0 <= y < self.height:
            return self.pixels[y * self.width + x]
        return (0, 0, 0, 0)

    def set(self, x: int, y: int, c: RGBA, overwrite: bool = False) -> None:
        if 0 <= x < self.width and 0 <= y < self.height:
            idx = y * self.width + x
            if overwrite or c[3] == 255:
                self.pixels[idx] = c
            elif c[3] > 0:
                self.pixels[idx] = blend(self.pixels[idx], c)

    def rect(self, x0: int, y0: int, w: int, h: int, c: RGBA, overwrite: bool = False) -> None:
        for y in range(y0, y0 + h):
            for x in range(x0, x0 + w):
                self.set(x, y, c, overwrite=overwrite)

    def border(self, x0: int, y0: int, w: int, h: int, c: RGBA, t: int = 1) -> None:
        self.rect(x0, y0, w, t, c)
        self.rect(x0, y0 + h - t, w, t, c)
        self.rect(x0, y0, t, h, c)
        self.rect(x0 + w - t, y0, t, h, c)

    def line(self, x0: int, y0: int, x1: int, y1: int, c: RGBA) -> None:
        dx = abs(x1 - x0)
        dy = abs(y1 - y0)
        sx = 1 if x0 < x1 else -1
        sy = 1 if y0 < y1 else -1
        err = dx - dy
        while True:
            self.set(x0, y0, c)
            if x0 == x1 and y0 == y1:
                break
            e2 = 2 * err
            if e2 > -dy:
                err -= dy
                x0 += sx
            if e2 < dx:
                err += dx
                y0 += sy

    def circle(self, cx: float, cy: float, r: float, c: RGBA, ring_inner: float = 0.0) -> None:
        r2 = r * r
        ri2 = ring_inner * ring_inner
        for y in range(int(math.floor(cy - r - 1)), int(math.ceil(cy + r + 2))):
            for x in range(int(math.floor(cx - r - 1)), int(math.ceil(cx + r + 2))):
                d2 = (x + 0.5 - cx) ** 2 + (y + 0.5 - cy) ** 2
                if ri2 <= d2 <= r2:
                    self.set(x, y, c)


# =============================================================================
# 2. 64×64 圖集繪製工具（4×4 個 16×16 材質塊）
# =============================================================================

class Atlas64(Canvas):
    def __init__(self) -> None:
        super().__init__(64, 64, (0, 0, 0, 0))

    def tile_origin(self, col: int, row: int) -> Tuple[int, int]:
        return col * 16, row * 16

    def fill_wood_planks(
        self, col: int, row: int, base: RGBA, grain: RGBA, seam: RGBA,
        vertical: bool = False, trim: Optional[RGBA] = None, seed: int = 1
    ) -> None:
        ox, oy = self.tile_origin(col, row)
        for dy in range(16):
            for dx in range(16):
                u, v = (dy, dx) if vertical else (dx, dy)
                n = hash_noise(u, v // 2, seed)
                c = mix(base, grain, n * 0.55)
                if v % 4 == 0:
                    c = seam
                elif v % 4 == 1:
                    c = shade(c, 1.08)
                elif (u + (v // 4) * 7) % 16 == 0:
                    c = mix(c, seam, 0.55)
                self.set(ox + dx, oy + dy, c, overwrite=True)
        if trim is not None:
            self.border(ox, oy, 16, 16, trim, 1)
            for rx, ry in [(1, 1), (14, 1), (1, 14), (14, 14)]:
                self.set(ox + rx, oy + ry, shade(trim, 1.25))

    def fill_metal_plate(
        self, col: int, row: int, base: RGBA, hi: RGBA, lo: RGBA,
        rivet: Optional[RGBA] = None, stripe: Optional[RGBA] = None, seed: int = 2
    ) -> None:
        ox, oy = self.tile_origin(col, row)
        for dy in range(16):
            for dx in range(16):
                n = hash_noise(dx, dy, seed)
                grad = 1.06 - (dy / 16.0) * 0.14
                c = shade(mix(base, hi, n * 0.25), grad)
                self.set(ox + dx, oy + dy, c, overwrite=True)
        self.rect(ox, oy, 16, 1, hi)
        self.rect(ox, oy, 1, 16, hi)
        self.rect(ox, oy + 15, 16, 1, lo)
        self.rect(ox + 15, oy, 1, 16, lo)
        if stripe is not None:
            self.rect(ox + 1, oy + 7, 14, 2, stripe)
        if rivet is not None:
            for rx, ry in [(2, 2), (13, 2), (2, 13), (13, 13)]:
                self.set(ox + rx, oy + ry, rivet)
                self.set(ox + rx, oy + ry + 1, lo)

    def fill_shingles(
        self, col: int, row: int, base: RGBA, hi: RGBA, lo: RGBA,
        frost: Optional[RGBA] = None, seed: int = 3
    ) -> None:
        ox, oy = self.tile_origin(col, row)
        for dy in range(16):
            row_idx = dy // 4
            for dx in range(16):
                sx = (dx + (row_idx % 2) * 2) % 4
                sy = dy % 4
                n = hash_noise(dx // 2, dy // 2, seed)
                c = mix(base, hi, n * 0.4)
                if sy == 3:
                    c = lo
                elif sy == 0:
                    c = shade(c, 1.12)
                if sx == 0:
                    c = mix(c, lo, 0.45)
                if frost is not None and (dy <= 2 or (dy == 3 and (dx % 3 != 1))):
                    c = mix(c, frost, 0.85 if dy < 2 else 0.55)
                self.set(ox + dx, oy + dy, c, overwrite=True)

    def fill_glass_pane(
        self, col: int, row: int, frame: RGBA, glass: RGBA, sheen: RGBA,
        mullion: bool = False, lattice: bool = False
    ) -> None:
        ox, oy = self.tile_origin(col, row)
        for dy in range(16):
            for dx in range(16):
                self.set(ox + dx, oy + dy, glass, overwrite=True)
        # 斜向高光反射條
        for i in range(2, 12):
            self.set(ox + i, oy + 14 - i, sheen, overwrite=True)
            if i < 10:
                self.set(ox + i + 1, oy + 14 - i, mix(glass, sheen, 0.55), overwrite=True)
        for i in range(4, 9):
            self.set(ox + i + 4, oy + 14 - i, mix(glass, sheen, 0.45), overwrite=True)
        # 外框
        self.border(ox, oy, 16, 16, frame, 1)
        self.rect(ox + 1, oy + 1, 14, 1, shade(frame, 1.25))
        if mullion:
            self.rect(ox + 7, oy + 1, 2, 14, frame)
            self.rect(ox + 1, oy + 7, 14, 1, frame)
        if lattice:
            for p in (4, 8, 12):
                self.rect(ox + p, oy + 1, 1, 14, frame)
                self.rect(ox + 1, oy + p, 14, 1, frame)

    def fill_fabric_cushion(
        self, col: int, row: int, base: RGBA, stripe1: RGBA, stripe2: RGBA, plaid: bool = True
    ) -> None:
        ox, oy = self.tile_origin(col, row)
        for dy in range(16):
            for dx in range(16):
                c = base
                if plaid:
                    if dx % 6 == 2 or dy % 6 == 2:
                        c = mix(c, stripe1, 0.65)
                    if dx % 6 == 3 and dy % 6 == 3:
                        c = stripe2
                else:
                    # 菱格／條紋絎縫坐墊
                    if (dx + dy) % 6 == 0 or (dx - dy) % 6 == 0:
                        c = mix(c, stripe1, 0.45)
                    if dx in (0, 15) or dy in (0, 15):
                        c = stripe2
                self.set(ox + dx, oy + dy, c, overwrite=True)
        self.border(ox, oy, 16, 16, shade(base, 0.65), 1)

    def fill_pulley_wheel(
        self, col: int, row: int, rim: RGBA, hub: RGBA, spoke: RGBA, bg: RGBA
    ) -> None:
        ox, oy = self.tile_origin(col, row)
        self.rect(ox, oy, 16, 16, bg, overwrite=True)
        self.circle(ox + 8, oy + 8, 7.2, rim, ring_inner=4.6)
        self.circle(ox + 8, oy + 8, 6.2, shade(rim, 1.25), ring_inner=5.3)
        # 十字與對角幅條
        self.rect(ox + 7, oy + 2, 2, 12, spoke)
        self.rect(ox + 2, oy + 7, 12, 2, spoke)
        self.circle(ox + 8, oy + 8, 2.8, hub)
        self.circle(ox + 8, oy + 8, 1.3, shade(hub, 1.35))

    def fill_lantern(
        self, col: int, row: int, frame: RGBA, core: RGBA, glow: RGBA
    ) -> None:
        ox, oy = self.tile_origin(col, row)
        for dy in range(16):
            for dx in range(16):
                dist = math.hypot(dx - 7.5, dy - 7.5) / 8.0
                c = mix(core, glow, min(1.0, dist * 1.15))
                self.set(ox + dx, oy + dy, c, overwrite=True)
        self.border(ox, oy, 16, 16, frame, 2)
        self.rect(ox + 7, oy + 2, 2, 12, frame)
        self.rect(ox + 2, oy + 7, 12, 2, frame)


# =============================================================================
# 3. 四套客運主題＋貨運吊籃 64×64 圖集實作
# =============================================================================

def build_alpine_atlas() -> Atlas64:
    a = Atlas64()
    wood = hex_rgba("#8C5A32")
    wood_g = hex_rgba("#704422")
    wood_s = hex_rgba("#4E2E16")
    dark_wood = hex_rgba("#4A2C18")
    dark_wood_g = hex_rgba("#382011")
    brass = hex_rgba("#CFA142")
    brass_hi = hex_rgba("#F0CB6E")
    brass_lo = hex_rgba("#8A651E")
    iron = hex_rgba("#4D535C")
    iron_hi = hex_rgba("#737B87")
    iron_lo = hex_rgba("#2C3036")
    snow = hex_rgba("#E4EEF7")
    red = hex_rgba("#A83030")
    cream = hex_rgba("#EFE4CC")

    # (0,0) 主車廂雲杉木鑲板＋黃銅細框
    a.fill_wood_planks(0, 0, wood, wood_g, wood_s, vertical=False, trim=dark_wood, seed=11)
    a.rect(1, 2, 14, 1, brass)
    a.rect(1, 13, 14, 1, brass)
    # (1,0) 側板飾紋（雪山菱紋＋黃銅徽章）
    a.fill_wood_planks(1, 0, wood, wood_g, wood_s, vertical=True, trim=dark_wood, seed=12)
    a.rect(16 + 3, 4, 10, 8, dark_wood)
    a.rect(16 + 4, 5, 8, 6, red)
    a.line(16 + 5, 9, 16 + 8, 6, cream)
    a.line(16 + 8, 6, 16 + 10, 9, cream)
    a.border(16 + 3, 4, 10, 8, brass, 1)
    # (2,0) 屋頂木瓦＋微積雪霜邊
    a.fill_shingles(2, 0, hex_rgba("#5C3720"), hex_rgba("#75492B"), hex_rgba("#3B2112"), frost=snow, seed=13)
    # (3,0) 屋脊與簷口黃銅木飾條
    a.fill_metal_plate(3, 0, brass, brass_hi, brass_lo, rivet=brass_hi, seed=14)
    # (0,1) 深橡木角柱
    a.fill_wood_planks(0, 1, dark_wood, dark_wood_g, hex_rgba("#241309"), vertical=True, seed=15)
    # (1,1) 車廂實木地板
    a.fill_wood_planks(1, 1, hex_rgba("#9E6D43"), wood, wood_s, vertical=False, seed=16)
    # (2,1) 阿爾卑斯紅格紋坐墊
    a.fill_fabric_cushion(2, 1, red, cream, hex_rgba("#284B36"), plaid=True)
    # (3,1) 鍛鐵＋黃銅鉚釘吊臂
    a.fill_metal_plate(3, 1, iron, iron_hi, iron_lo, rivet=brass, seed=17)
    # (0,2) 黃銅滑輪輪面
    a.fill_pulley_wheel(0, 2, brass, iron_hi, brass_lo, iron_lo)
    # (1,2) 暖木格框全景玻璃（透明 RGBA）
    a.fill_glass_pane(1, 2, dark_wood, hex_rgba("#BFE8FF", 78), hex_rgba("#FFFFFF", 165), mullion=True)
    # (2,2) 暖琥珀黃銅提燈
    a.fill_lantern(2, 2, brass_lo, hex_rgba("#FFF5C4"), hex_rgba("#FF9E2C"))
    # (3,2) 雪板／行李徽飾
    a.fill_wood_planks(3, 2, red, hex_rgba("#8A2424"), hex_rgba("#5C1515"), vertical=True, trim=brass, seed=18)
    a.rect(48 + 6, 32 + 2, 4, 12, cream)
    a.rect(48 + 7, 32 + 2, 2, 12, brass)
    # (0,3) 雙開木門
    a.fill_wood_planks(0, 3, wood, wood_g, wood_s, vertical=True, trim=dark_wood, seed=19)
    a.rect(7, 48 + 1, 2, 14, dark_wood)
    a.rect(5, 48 + 7, 1, 3, brass_hi)
    a.rect(10, 48 + 7, 1, 3, brass_hi)
    # (1,3) 天花板木格
    a.fill_wood_planks(1, 3, hex_rgba("#6E4629"), dark_wood, wood_s, vertical=False, trim=brass_lo, seed=20)
    # (2,3) 底部防撞鐵條
    a.fill_metal_plate(2, 3, iron_lo, iron, hex_rgba("#1A1D21"), stripe=brass, seed=21)
    # (3,3) 雪白窗簷飾邊
    a.fill_metal_plate(3, 3, snow, hex_rgba("#FFFFFF"), hex_rgba("#B8C9D9"), seed=22)
    return a


def build_glass_capsule_atlas() -> Atlas64:
    a = Atlas64()
    white = hex_rgba("#EEF4FA")
    white_hi = hex_rgba("#FFFFFF")
    white_lo = hex_rgba("#B8C6D6")
    silver = hex_rgba("#9AA8B8")
    silver_hi = hex_rgba("#CED8E3")
    silver_lo = hex_rgba("#627080")
    azure = hex_rgba("#2B74B8")
    azure_hi = hex_rgba("#52A5EC")
    sea_glow = hex_rgba("#7CEFE8")
    sea_core = hex_rgba("#E4FFFF")

    # (0,0) 航空白鋁外殼＋藍銀安全腰線
    a.fill_metal_plate(0, 0, white, white_hi, white_lo, stripe=azure, seed=31)
    # (1,0) 側面瑞士全景條紋面板
    a.fill_metal_plate(1, 0, white, white_hi, white_lo, seed=32)
    a.rect(16 + 1, 5, 14, 3, azure)
    a.rect(16 + 1, 8, 14, 1, azure_hi)
    a.rect(16 + 6, 11, 4, 2, silver)
    # (2,0) 珍珠白流線車頂
    a.fill_metal_plate(2, 0, white_hi, white_hi, white_lo, seed=33)
    # (3,0) 藍銀金屬包邊
    a.fill_metal_plate(3, 0, azure, azure_hi, hex_rgba("#1B4E80"), seed=34)
    # (0,1) 鈦銀支柱
    a.fill_metal_plate(0, 1, silver, silver_hi, silver_lo, seed=35)
    # (1,1) 淺灰防滑甲板
    a.fill_metal_plate(1, 1, hex_rgba("#DCE4EC"), white, silver, seed=36)
    for dy in range(2, 15, 3):
        for dx in range(2, 15, 3):
            a.set(16 + dx, 16 + dy, silver_lo)
    # (2,1) 冰藍現代皮革座椅
    a.fill_fabric_cushion(2, 1, azure, azure_hi, white_lo, plaid=False)
    # (3,1) 航空鋁彎臂吊架
    a.fill_metal_plate(3, 1, silver, silver_hi, silver_lo, rivet=white_hi, seed=37)
    # (0,2) 現代銀藍滑輪
    a.fill_pulley_wheel(0, 2, silver_hi, azure, silver_lo, hex_rgba("#38434F"))
    # (1,2) 超大面積冰藍全景玻璃（極清透 RGBA）
    a.fill_glass_pane(1, 2, silver, hex_rgba("#9EE8FF", 68), hex_rgba("#FFFFFF", 180), mullion=False)
    # (2,2) 海晶冷白柔光頂燈
    a.fill_lantern(2, 2, silver_lo, sea_core, sea_glow)
    # (3,2) 天窗微藍玻璃
    a.fill_glass_pane(3, 2, white_lo, hex_rgba("#C2F4FF", 82), hex_rgba("#FFFFFF", 190), mullion=True)
    # (0,3) 自動滑門面板
    a.fill_metal_plate(0, 3, white, white_hi, white_lo, seed=38)
    a.rect(7, 48 + 1, 2, 14, silver_lo)
    a.rect(2, 48 + 6, 4, 2, azure)
    a.rect(10, 48 + 6, 4, 2, azure)
    # (1,3) 內頂襯板
    a.fill_metal_plate(1, 3, hex_rgba("#E4EDF5"), white_hi, white_lo, seed=39)
    # (2,3) 底部銀灰減震滑橇
    a.fill_metal_plate(2, 3, silver_lo, silver, hex_rgba("#3E4854"), stripe=azure_hi, seed=40)
    # (3,3) 發光指示藍條
    a.fill_metal_plate(3, 3, sea_glow, sea_core, azure_hi, seed=41)
    return a


def build_tech_maglev_atlas() -> Atlas64:
    a = Atlas64()
    slate = hex_rgba("#242933")
    slate_hi = hex_rgba("#3A4354")
    slate_lo = hex_rgba("#14181F")
    teal = hex_rgba("#1A5B6E")
    teal_hi = hex_rgba("#297D94")
    cyan = hex_rgba("#26ECFA")
    cyan_core = hex_rgba("#D6FFFF")
    amber = hex_rgba("#F59E0B")

    # (0,0) 深板岩裝甲＋青藍霓虹導軌
    a.fill_metal_plate(0, 0, slate, slate_hi, slate_lo, stripe=cyan, seed=51)
    # (1,0) 側翼能量散熱格柵
    a.fill_metal_plate(1, 0, slate, slate_hi, slate_lo, seed=52)
    for y in (3, 6, 9, 12):
        a.rect(16 + 3, y, 10, 1, cyan if y in (6, 9) else teal_hi)
    a.rect(16 + 2, 2, 1, 12, amber)
    # (2,0) 深青碳纖裝甲車頂
    a.fill_metal_plate(2, 0, teal, teal_hi, hex_rgba("#0E3642"), seed=53)
    for dy in range(1, 15, 2):
        for dx in range(1, 15, 2):
            if (dx + dy) % 4 == 0:
                a.set(32 + dx, dy, shade(teal, 0.85))
    # (3,0) 青藍電漿光條
    a.fill_metal_plate(3, 0, cyan, cyan_core, teal_hi, seed=54)
    # (0,1) 黑鈦支柱
    a.fill_metal_plate(0, 1, slate_lo, slate_hi, hex_rgba("#0B0E12"), seed=55)
    # (1,1) 科技金屬格紋地板
    a.fill_metal_plate(1, 1, hex_rgba("#2D3442"), slate_hi, slate_lo, seed=56)
    for i in range(2, 14, 4):
        a.rect(16 + i, 16 + 2, 1, 12, teal)
        a.rect(16 + 2, 16 + i, 12, 1, teal)
    # (2,1) 賽博青灰人體工學座椅
    a.fill_fabric_cushion(2, 1, hex_rgba("#2B3B48"), cyan, slate_lo, plaid=False)
    # (3,1) 磁浮懸吊導軌金屬
    a.fill_metal_plate(3, 1, slate_hi, hex_rgba("#59667D"), slate_lo, rivet=cyan, seed=57)
    # (0,2) 磁浮發光線圈環
    a.fill_pulley_wheel(0, 2, cyan, cyan_core, teal_hi, slate_lo)
    # (1,2) 青藍 HUD 科技全景玻璃
    a.fill_glass_pane(1, 2, slate_hi, hex_rgba("#20D8F0", 72), hex_rgba("#C4FFFF", 175), mullion=False)
    a.rect(16 + 2, 32 + 2, 3, 1, cyan)
    a.rect(16 + 11, 32 + 13, 3, 1, cyan)
    # (2,2) 靈魂藍能源核心燈
    a.fill_lantern(2, 2, slate_lo, cyan_core, cyan)
    # (3,2) 警示琥珀推進器飾板
    a.fill_metal_plate(3, 2, slate, slate_hi, slate_lo, stripe=amber, seed=58)
    # (0,3) 氣密閘門
    a.fill_metal_plate(0, 3, slate, slate_hi, slate_lo, seed=59)
    a.rect(7, 48 + 1, 2, 14, slate_lo)
    a.rect(6, 48 + 5, 1, 6, cyan)
    a.rect(9, 48 + 5, 1, 6, cyan)
    # (1,3) 內頂光帶板
    a.fill_metal_plate(1, 3, hex_rgba("#1D232D"), slate_hi, slate_lo, stripe=teal_hi, seed=60)
    # (2,3) 底部磁浮穩姿底盤
    a.fill_metal_plate(2, 3, slate_lo, slate, hex_rgba("#090C10"), stripe=cyan, seed=61)
    # (3,3) 琥珀狀態燈
    a.fill_lantern(3, 3, slate_lo, hex_rgba("#FFF2C2"), amber)
    return a


def build_sakura_pavilion_atlas() -> Atlas64:
    a = Atlas64()
    sakura = hex_rgba("#D69AA6")
    sakura_g = hex_rgba("#BE7E8B")
    sakura_s = hex_rgba("#8C5460")
    vermilion = hex_rgba("#BD3330")
    vermilion_hi = hex_rgba("#DE4B46")
    vermilion_lo = hex_rgba("#7D1D1B")
    tile = hex_rgba("#384152")
    tile_hi = hex_rgba("#525F75")
    tile_lo = hex_rgba("#212733")
    gold = hex_rgba("#E8BE54")
    gold_hi = hex_rgba("#FFF0A6")
    gold_lo = hex_rgba("#A37D24")
    petal = hex_rgba("#FBC4D4")
    washi = hex_rgba("#FFF4DF")

    # (0,0) 櫻花木板＋朱紅金飾腰線
    a.fill_wood_planks(0, 0, sakura, sakura_g, sakura_s, vertical=False, trim=vermilion, seed=71)
    a.rect(1, 2, 14, 1, gold)
    # (1,0) 和風櫻紋雕花側板
    a.fill_wood_planks(1, 0, vermilion, vermilion_hi, vermilion_lo, vertical=True, trim=gold, seed=72)
    # 小櫻花朵圖騰
    for px, py in [(8, 8), (6, 8), (10, 8), (8, 6), (8, 10)]:
        a.set(16 + px, py, petal)
    a.set(16 + 8, 8, gold_hi)
    # (2,0) 黛青和風瓦片屋頂
    a.fill_shingles(2, 0, tile, tile_hi, tile_lo, seed=73)
    # (3,0) 金箔飾簷與屋脊
    a.fill_metal_plate(3, 0, gold, gold_hi, gold_lo, seed=74)
    # (0,1) 朱紅漆木角柱
    a.fill_wood_planks(0, 1, vermilion, vermilion_hi, vermilion_lo, vertical=True, seed=75)
    a.rect(1, 16 + 2, 14, 1, gold)
    a.rect(1, 16 + 13, 14, 1, gold)
    # (1,1) 榻榻米編織地板
    ox, oy = a.tile_origin(1, 1)
    tatami1 = hex_rgba("#C8BA7E")
    tatami2 = hex_rgba("#B4A569")
    for dy in range(16):
        for dx in range(16):
            c = tatami1 if (dx + dy) % 2 == 0 else tatami2
            a.set(ox + dx, oy + dy, c, overwrite=True)
    a.border(ox, oy, 16, 16, hex_rgba("#3B5C47"), 2)
    # (2,1) 緋紅金絲和風坐墊
    a.fill_fabric_cushion(2, 1, vermilion, gold, vermilion_lo, plaid=False)
    # (3,1) 古銅金紋吊臂
    a.fill_metal_plate(3, 1, hex_rgba("#4A3C38"), hex_rgba("#6E5952"), hex_rgba("#2B2220"), rivet=gold, seed=76)
    # (0,2) 金銅和風滑輪
    a.fill_pulley_wheel(0, 2, gold, vermilion_hi, gold_lo, hex_rgba("#2E2523"))
    # (1,2) 櫻粉透光格柵窗（障子窗花）
    a.fill_glass_pane(1, 2, sakura_s, hex_rgba("#FFDCE8", 76), hex_rgba("#FFFFFF", 165), lattice=True)
    # (2,2) 和紙暖白紙燈籠
    a.fill_lantern(2, 2, vermilion_lo, washi, hex_rgba("#FFC870"))
    # (3,2) 垂掛櫻花花瓣簾飾（透明底！）
    ox, oy = a.tile_origin(3, 2)
    a.rect(ox, oy, 16, 16, (0, 0, 0, 0), overwrite=True)
    a.rect(ox, oy, 16, 2, vermilion)
    a.rect(ox, oy + 2, 16, 1, gold)
    for cx, length in [(2, 9), (6, 12), (10, 8), (13, 11)]:
        for y in range(3, 3 + length):
            a.set(ox + cx, oy + y, hex_rgba("#F48FB1", 230))
            if y % 3 == 0:
                a.set(ox + cx + 1, oy + y, petal)
                a.set(ox + cx - 1, oy + y, hex_rgba("#FCE4EC", 240))
    # (0,3) 和風拉門
    a.fill_wood_planks(0, 3, sakura, sakura_g, sakura_s, vertical=True, trim=vermilion, seed=77)
    a.rect(7, 48 + 1, 2, 14, vermilion_lo)
    a.rect(5, 48 + 7, 2, 2, gold_hi)
    a.rect(9, 48 + 7, 2, 2, gold_hi)
    # (1,3) 格天井內頂
    a.fill_wood_planks(1, 3, hex_rgba("#B37682"), sakura_s, hex_rgba("#6E3F4A"), vertical=False, trim=gold_lo, seed=78)
    # (2,3) 朱紅金邊底座框
    a.fill_metal_plate(2, 3, vermilion_lo, vermilion, hex_rgba("#521110"), stripe=gold, seed=79)
    # (3,3) 小提燈（簷角掛燈）
    a.fill_lantern(3, 3, hex_rgba("#3D1412"), hex_rgba("#FFE5E5"), hex_rgba("#FF6B6B"))
    return a


def build_cargo_atlas() -> Atlas64:
    a = Atlas64()
    oak = hex_rgba("#8C6239")
    oak_g = hex_rgba("#704C29")
    oak_s = hex_rgba("#4A3118")
    dark_oak = hex_rgba("#4A321F")
    dark_oak_g = hex_rgba("#362314")
    iron = hex_rgba("#525862")
    iron_hi = hex_rgba("#78808E")
    iron_lo = hex_rgba("#2E3238")
    canvas = hex_rgba("#C8B48A")
    canvas_hi = hex_rgba("#E0CFA8")
    canvas_lo = hex_rgba("#99845C")
    hazard_y = hex_rgba("#EAB308")
    hazard_b = hex_rgba("#1F2329")
    rope = hex_rgba("#C49A52")
    copper = hex_rgba("#C87144")

    # (0,0) 深橡木厚棧板
    a.fill_wood_planks(0, 0, dark_oak, dark_oak_g, hex_rgba("#21140A"), vertical=False, trim=iron_lo, seed=81)
    # (1,0) 工業鍛鐵護欄網（半鏤空！）
    ox, oy = a.tile_origin(1, 0)
    a.rect(ox, oy, 16, 16, (0, 0, 0, 0), overwrite=True)
    a.border(ox, oy, 16, 16, iron, 2)
    for x in (5, 10):
        a.rect(ox + x, oy + 2, 1, 12, iron_hi)
    for y in (5, 10):
        a.rect(ox + 2, oy + y, 12, 1, iron)
    # (2,0) 帆布防雨頂棚
    a.fill_shingles(2, 0, canvas, canvas_hi, canvas_lo, seed=82)
    # (3,0) 黃黑工安斜紋警示條
    ox, oy = a.tile_origin(3, 0)
    for dy in range(16):
        for dx in range(16):
            c = hazard_y if ((dx + dy) // 4) % 2 == 0 else hazard_b
            a.set(ox + dx, oy + dy, c, overwrite=True)
    a.border(ox, oy, 16, 16, iron_lo, 1)
    # (0,1) 重載鍛鐵支柱
    a.fill_metal_plate(0, 1, iron, iron_hi, iron_lo, rivet=iron_hi, seed=83)
    # (1,1) 木質貨箱（帶斜撐＋綁帶）
    a.fill_wood_planks(1, 1, oak, oak_g, oak_s, vertical=False, trim=oak_s, seed=84)
    a.line(16 + 2, 16 + 2, 16 + 13, 16 + 13, oak_s)
    a.line(16 + 13, 16 + 2, 16 + 2, 16 + 13, oak_s)
    a.rect(16 + 7, 16 + 1, 2, 14, rope)
    # (2,1) 木桶側面（鐵箍）
    a.fill_wood_planks(2, 1, hex_rgba("#7D5432"), hex_rgba("#634024"), oak_s, vertical=True, seed=85)
    a.rect(32, 16 + 3, 16, 2, iron_lo)
    a.rect(32, 16 + 11, 16, 2, iron_lo)
    # (3,1) 吊臂鋼樑
    a.fill_metal_plate(3, 1, iron, iron_hi, iron_lo, rivet=copper, seed=86)
    # (0,2) 重載雙滑輪
    a.fill_pulley_wheel(0, 2, iron_hi, copper, iron, iron_lo)
    # (1,2) 銅製零件箱
    a.fill_metal_plate(1, 2, copper, hex_rgba("#E89668"), hex_rgba("#874626"), rivet=iron_hi, seed=87)
    # (2,2) 貨運標籤牌＋麻布礦袋
    a.fill_fabric_cushion(2, 2, hex_rgba("#A89572"), hex_rgba("#8C7958"), rope, plaid=False)
    a.rect(32 + 4, 32 + 5, 8, 6, hex_rgba("#F2E8D0"))
    a.rect(32 + 5, 32 + 7, 6, 1, hazard_b)
    a.rect(32 + 5, 32 + 9, 4, 1, hex_rgba("#B83232"))
    # (3,2) 捲收麻繩
    a.fill_wood_planks(3, 2, rope, hex_rgba("#A67D3C"), hex_rgba("#755422"), vertical=False, seed=88)
    # (0,3) 棧板底鋼樑
    a.fill_metal_plate(0, 3, iron_lo, iron, hex_rgba("#1A1D22"), stripe=hazard_y, seed=89)
    return a


# =============================================================================
# 4. 3D JSON 模型建構工具（自動驗證 [-16, 32] 邊界與合法旋轉角）
# =============================================================================

def tile_uv(col: int, row: int, u0: float = 0.0, v0: float = 0.0, u1: float = 4.0, v1: float = 4.0) -> List[float]:
    return [col * 4.0 + u0, row * 4.0 + v0, col * 4.0 + u1, row * 4.0 + v1]


def make_box(
    name: str,
    x0: float, y0: float, z0: float,
    x1: float, y1: float, z1: float,
    face_tiles: Dict[str, Tuple[int, int]] | Tuple[int, int],
    rotation: Optional[Dict[str, Any]] = None,
    uv_overrides: Optional[Dict[str, List[float]]] = None,
    omit_faces: Sequence[str] = (),
) -> Dict[str, Any]:
    # 嚴格檢查 Minecraft JSON 模型界限 [-16, 32]
    for v in (x0, y0, z0, x1, y1, z1):
        if v < -16.0 or v > 32.0:
            raise ValueError(f"Element '{name}' coordinate {v} out of Minecraft [-16, 32] bounds!")
    if rotation is not None:
        ang = rotation["angle"]
        if ang not in (-45, -22.5, 0, 22.5, 45):
            raise ValueError(f"Element '{name}' illegal Minecraft rotation angle: {ang}")

    all_faces = ("north", "south", "east", "west", "up", "down")
    faces: Dict[str, Any] = {}
    for f in all_faces:
        if f in omit_faces:
            continue
        if uv_overrides and f in uv_overrides:
            uv = uv_overrides[f]
        elif isinstance(face_tiles, tuple):
            uv = tile_uv(*face_tiles)
        else:
            t = face_tiles.get(f, face_tiles.get("default", (0, 0)))
            uv = tile_uv(*t)
        faces[f] = {"uv": [round(n, 3) for n in uv], "texture": "#0"}

    el: Dict[str, Any] = {
        "name": name,
        "from": [round(x0, 3), round(y0, 3), round(z0, 3)],
        "to": [round(x1, 3), round(y1, 3), round(z1, 3)],
        "faces": faces,
    }
    if rotation is not None:
        el["rotation"] = {
            "origin": [round(v, 3) for v in rotation["origin"]],
            "axis": rotation["axis"],
            "angle": rotation["angle"],
        }
    return el


def standard_gondola_display() -> Dict[str, Any]:
    return {
        "gui": {"rotation": [24, 140, 0], "translation": [0, -1.0, 0], "scale": [0.36, 0.36, 0.36]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2.5, 0], "scale": [0.22, 0.22, 0.22]},
        "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [1.0, 1.0, 1.0]},
        "thirdperson_righthand": {"rotation": [65, 45, 0], "translation": [0, 1.5, 0], "scale": [0.24, 0.24, 0.24]},
        "thirdperson_lefthand": {"rotation": [65, 45, 0], "translation": [0, 1.5, 0], "scale": [0.24, 0.24, 0.24]},
        "firstperson_righthand": {"rotation": [0, 135, 0], "translation": [0, 0, 0], "scale": [0.26, 0.26, 0.26]},
        "firstperson_lefthand": {"rotation": [0, 135, 0], "translation": [0, 0, 0], "scale": [0.26, 0.26, 0.26]},
    }


def add_pulley_and_hanger(elements: List[Dict[str, Any]], wire_y: float = 21.0, roof_top_y: float = 13.5, style: str = "classic") -> None:
    """建造鋼索雙滑輪車（緊咬 wire_y）與避震吊臂連接至車頂 roof_top_y。"""
    if style == "maglev":
        # 科技磁浮雙磁環感應夾具
        elements.append(make_box("maglev_spine", 6.8, wire_y + 0.6, 2.5, 9.2, wire_y + 2.0, 13.5, (3, 1)))
        elements.append(make_box("maglev_glow_strip", 7.3, wire_y + 1.8, 3.0, 8.7, wire_y + 2.3, 13.0, (3, 0)))
        for idx, zc in enumerate((4.5, 11.5)):
            elements.append(make_box(f"maglev_ring_top_{idx}", 6.2, wire_y + 0.4, zc - 1.2, 9.8, wire_y + 1.5, zc + 1.2, (0, 2)))
            elements.append(make_box(f"maglev_ring_l_{idx}", 6.2, wire_y - 1.3, zc - 1.0, 7.1, wire_y + 0.5, zc + 1.0, (3, 1)))
            elements.append(make_box(f"maglev_ring_r_{idx}", 8.9, wire_y - 1.3, zc - 1.0, 9.8, wire_y + 0.5, zc + 1.0, (3, 1)))
            elements.append(make_box(f"maglev_coil_{idx}", 6.5, wire_y - 1.6, zc - 0.8, 9.5, wire_y - 0.8, zc + 0.8, (3, 0)))
        # 前傾雙流線吊臂
        elements.append(make_box("hanger_main", 7.1, roof_top_y, 7.0, 8.9, wire_y - 0.8, 9.2, (3, 1)))
        elements.append(make_box("hanger_fin_f", 7.4, roof_top_y + 1.0, 9.2, 8.6, wire_y - 2.0, 10.6, (3, 0),
                                 rotation={"origin": [8, (roof_top_y + wire_y) * 0.5, 9.2], "axis": "x", "angle": 22.5}))
        elements.append(make_box("hanger_mount", 5.2, roof_top_y - 0.8, 5.4, 10.8, roof_top_y + 0.8, 10.6, (0, 1)))
    else:
        # 經典／全景／和風雙滾輪滑輪組
        elements.append(make_box("bogie_beam", 7.2, wire_y + 0.4, 3.0, 8.8, wire_y + 1.8, 13.0, (3, 1)))
        for idx, zc in enumerate((4.6, 11.4)):
            elements.append(make_box(f"pulley_wheel_{idx}", 7.4, wire_y - 0.9, zc - 1.4, 8.6, wire_y + 1.7, zc + 1.4, (0, 2)))
            elements.append(make_box(f"pulley_guard_l_{idx}", 6.7, wire_y - 0.4, zc - 1.0, 7.4, wire_y + 1.5, zc + 1.0, (3, 1)))
            elements.append(make_box(f"pulley_guard_r_{idx}", 8.6, wire_y - 0.4, zc - 1.0, 9.3, wire_y + 1.5, zc + 1.0, (3, 1)))
        # 中央緩衝轉軸盒
        elements.append(make_box("swivel_housing", 6.9, wire_y - 1.9, 6.8, 9.1, wire_y + 0.5, 9.2, (3, 1)))
        # 主垂直吊臂 + 兩側斜撐支臂
        elements.append(make_box("hanger_shaft", 7.3, roof_top_y, 7.3, 8.7, wire_y - 1.8, 8.7, (3, 1)))
        mid_y = (roof_top_y + wire_y - 1.8) * 0.5
        elements.append(make_box("hanger_brace_l", 5.8, roof_top_y - 0.2, 7.5, 6.7, mid_y + 1.2, 8.5, (3, 1),
                                 rotation={"origin": [7.5, roof_top_y, 8.0], "axis": "z", "angle": -22.5}))
        elements.append(make_box("hanger_brace_r", 9.3, roof_top_y - 0.2, 7.5, 10.2, mid_y + 1.2, 8.5, (3, 1),
                                 rotation={"origin": [8.5, roof_top_y, 8.0], "axis": "z", "angle": 22.5}))
        # 車頂避震基座盤
        elements.append(make_box("roof_mount_plate", 5.4, roof_top_y - 0.7, 5.4, 10.6, roof_top_y + 0.5, 10.6, (3, 0)))


def add_four_corner_seats(elements: List[Dict[str, Any]], floor_top_y: float = -2.5) -> None:
    """在車廂內四角落對應實際座位 (±0.42 格 = x/z ±4.2 units) 設置精緻長椅坐墊。"""
    # 前後兩條雙人長椅（左右各覆蓋 2 個座位，中央留走道）
    for tag, z0, z1 in (("front", 11.4, 15.6), ("back", 0.4, 4.6)):
        elements.append(make_box(f"bench_base_{tag}", 0.5, floor_top_y, z0, 15.5, floor_top_y + 1.6, z1, (0, 1)))
        elements.append(make_box(f"bench_cushion_{tag}", 0.8, floor_top_y + 1.6, z0 + 0.2, 15.2, floor_top_y + 2.3, z1 - 0.2, (2, 1)))


# -----------------------------------------------------------------------------
# 主題 1：經典原木雪山（WOODEN_ALPINE）
# -----------------------------------------------------------------------------
def build_gondola_wooden_alpine() -> Dict[str, Any]:
    el: List[Dict[str, Any]] = []
    add_pulley_and_hanger(el, wire_y=21.0, roof_top_y=14.4, style="classic")

    # 底座＋防撞雪橇底框（floor top = -2.5 → world -2.35）
    el.append(make_box("under_skid_l", 0.0, -5.2, -1.5, 2.0, -4.4, 17.5, (2, 3)))
    el.append(make_box("under_skid_r", 14.0, -5.2, -1.5, 16.0, -4.4, 17.5, (2, 3)))
    el.append(make_box("cabin_floor", -1.2, -4.4, -2.0, 17.2, -2.5, 18.0, {"up": (1, 1), "down": (2, 3), "default": (0, 1)}))

    # 車廂下圍板（高 6.6 units = 0.66 格，保留上方寬敞觀景窗）
    el.append(make_box("wall_front", -0.8, -2.5, 16.6, 16.8, 3.8, 17.8, (0, 3)))
    el.append(make_box("wall_back", -0.8, -2.5, -1.8, 16.8, 3.8, -0.6, (0, 3)))
    el.append(make_box("wall_left", -1.0, -2.5, -0.6, 0.2, 3.8, 16.6, (1, 0)))
    el.append(make_box("wall_right", 15.8, -2.5, -0.6, 17.0, 3.8, 16.6, (1, 0)))
    # 窗台木扶手沿
    el.append(make_box("sill_front", -1.3, 3.6, 16.3, 17.3, 4.4, 18.1, (3, 0)))
    el.append(make_box("sill_back", -1.3, 3.6, -2.1, 17.3, 4.4, -0.3, (3, 0)))
    el.append(make_box("sill_left", -1.4, 3.6, -0.3, 0.4, 4.4, 16.3, (3, 0)))
    el.append(make_box("sill_right", 15.6, 3.6, -0.3, 17.4, 4.4, 16.3, (3, 0)))

    # 四角深橡木支柱＋中段細窗柱
    for ix, px in enumerate((-1.2, 15.6)):
        for iz, pz in enumerate((-2.0, 16.4)):
            el.append(make_box(f"corner_pillar_{ix}_{iz}", px, -2.5, pz, px + 1.6, 11.4, pz + 1.6, (0, 1)))
    # 左右中柱
    el.append(make_box("mid_pillar_l", -1.0, 4.4, 7.5, 0.0, 11.2, 8.5, (0, 1)))
    el.append(make_box("mid_pillar_r", 16.0, 4.4, 7.5, 17.0, 11.2, 8.5, (0, 1)))

    # 四面全景透明玻璃窗（薄板 0.3 units）
    el.append(make_box("glass_front", 0.4, 4.4, 17.1, 15.6, 11.0, 17.4, (1, 2)))
    el.append(make_box("glass_back", 0.4, 4.4, -1.4, 15.6, 11.0, -1.1, (1, 2)))
    el.append(make_box("glass_left_f", -0.6, 4.4, 8.5, -0.3, 11.0, 16.4, (1, 2)))
    el.append(make_box("glass_left_b", -0.6, 4.4, -0.4, -0.3, 11.0, 7.5, (1, 2)))
    el.append(make_box("glass_right_f", 16.3, 4.4, 8.5, 16.6, 11.0, 16.4, (1, 2)))
    el.append(make_box("glass_right_b", 16.3, 4.4, -0.4, 16.6, 11.0, 7.5, (1, 2)))

    # 雙坡歐風人字屋頂（以屋脊頂點 y=15.0 為樞軸，向左右 22.5° 順暢下斜包覆簷口）
    el.append(make_box("ceiling_beam", -1.0, 10.8, -1.8, 17.0, 11.6, 17.8, {"down": (1, 3), "default": (0, 1)}))
    el.append(make_box("roof_slope_l", -3.2, 13.7, -3.2, 8.2, 15.0, 19.2, (2, 0),
                       rotation={"origin": [8.0, 15.0, 8.0], "axis": "z", "angle": 22.5}))
    el.append(make_box("roof_slope_r", 7.8, 13.7, -3.2, 19.2, 15.0, 19.2, (2, 0),
                       rotation={"origin": [8.0, 15.0, 8.0], "axis": "z", "angle": -22.5}))
    # 左右屋簷雪白飾條（沿著屋簷下緣）
    el.append(make_box("roof_eave_l", -3.4, 13.4, -3.3, -2.0, 14.4, 19.3, (3, 3),
                       rotation={"origin": [8.0, 15.0, 8.0], "axis": "z", "angle": 22.5}))
    el.append(make_box("roof_eave_r", 18.0, 13.4, -3.3, 19.4, 14.4, 19.3, (3, 3),
                       rotation={"origin": [8.0, 15.0, 8.0], "axis": "z", "angle": -22.5}))
    el.append(make_box("roof_ridge", 7.1, 14.3, -3.5, 8.9, 15.6, 19.5, (3, 0)))
    # 前後山牆階梯三角封板（填滿人字屋頂下方空隙）
    el.append(make_box("gable_front_lo", 0.2, 11.4, 16.6, 15.8, 12.8, 17.6, (0, 0)))
    el.append(make_box("gable_front_hi", 3.6, 12.8, 16.6, 12.4, 14.2, 17.6, (0, 0)))
    el.append(make_box("gable_back_lo", 0.2, 11.4, -1.6, 15.8, 12.8, -0.6, (0, 0)))
    el.append(make_box("gable_back_hi", 3.6, 12.8, -1.6, 12.4, 14.2, -0.6, (0, 0)))

    # 車尾雪板收納架（阿爾卑斯特色！）
    el.append(make_box("ski_rack_bar", 3.0, 1.0, -2.6, 13.0, 2.0, -1.8, (3, 1)))
    el.append(make_box("ski_left", 4.4, -1.5, -3.1, 5.8, 7.5, -2.4, (3, 2)))
    el.append(make_box("ski_right", 10.2, -1.5, -3.1, 11.6, 7.5, -2.4, (3, 2)))

    # 車內座椅＋中央暖琥珀提燈
    add_four_corner_seats(el, floor_top_y=-2.5)
    el.append(make_box("lamp_chain", 7.7, 9.2, 7.7, 8.3, 11.0, 8.3, (3, 1)))
    el.append(make_box("lamp_body", 6.6, 6.8, 6.6, 9.4, 9.3, 9.4, (2, 2)))
    el.append(make_box("lamp_cap", 6.2, 9.1, 6.2, 9.8, 9.7, 9.8, (3, 0)))

    return {
        "textures": {"0": "sfutilitybridge:item/cableway/gondola_wooden_alpine", "particle": "sfutilitybridge:item/cableway/gondola_wooden_alpine"},
        "elements": el,
        "display": standard_gondola_display(),
    }


# -----------------------------------------------------------------------------
# 主題 2：全景玻璃膠囊（GLASS_CAPSULE）
# -----------------------------------------------------------------------------
def build_gondola_glass_capsule() -> Dict[str, Any]:
    el: List[Dict[str, Any]] = []
    add_pulley_and_hanger(el, wire_y=21.0, roof_top_y=13.6, style="classic")

    # 雙條銀藍減震底橇＋圓潤八角切面膠囊底盤
    el.append(make_box("skid_l", 1.2, -5.1, -1.0, 2.8, -4.4, 17.0, (2, 3)))
    el.append(make_box("skid_r", 13.2, -5.1, -1.0, 14.8, -4.4, 17.0, (2, 3)))
    el.append(make_box("floor_core", -0.6, -4.4, -1.4, 16.6, -2.5, 17.4, {"up": (1, 1), "down": (2, 3), "default": (0, 0)}))
    # 底部四面 22.5° 內收膠囊斜面裙邊（以腰帶下緣 y=1.2 為樞軸向下內收至底盤）
    el.append(make_box("hull_skirt_f", -0.6, -3.8, 17.2, 16.6, 1.3, 18.2, (0, 0),
                       rotation={"origin": [8, 1.2, 17.8], "axis": "x", "angle": -22.5}))
    el.append(make_box("hull_skirt_b", -0.6, -3.8, -2.2, 16.6, 1.3, -1.2, (0, 0),
                       rotation={"origin": [8, 1.2, -1.8], "axis": "x", "angle": 22.5}))
    el.append(make_box("hull_skirt_l", -2.2, -3.8, -0.6, -1.2, 1.3, 16.6, (1, 0),
                       rotation={"origin": [-1.8, 1.2, 8], "axis": "z", "angle": 22.5}))
    el.append(make_box("hull_skirt_r", 17.2, -3.8, -0.6, 18.2, 1.3, 16.6, (1, 0),
                       rotation={"origin": [17.8, 1.2, 8], "axis": "z", "angle": -22.5}))

    # 銀白低矮藍條腰帶（保留超大全景落地窗！）
    el.append(make_box("belt_f", -0.8, 1.0, 17.4, 16.8, 2.2, 18.4, (3, 0)))
    el.append(make_box("belt_b", -0.8, 1.0, -2.4, 16.8, 2.2, -1.4, (3, 0)))
    el.append(make_box("belt_l", -2.4, 1.0, -1.4, -1.4, 2.2, 17.4, (3, 0)))
    el.append(make_box("belt_r", 17.4, 1.0, -1.4, 18.4, 2.2, 17.4, (3, 0)))

    # 45° 斜切鋁合金角柱（讓方艙變成精緻圓潤八角球艙！）
    for idx, (cx, cz) in enumerate(((-1.2, -1.2), (17.2, -1.2), (-1.2, 17.2), (17.2, 17.2))):
        el.append(make_box(f"capsule_rib_{idx}", cx - 0.7, -2.4, cz - 0.7, cx + 0.7, 11.4, cz + 0.7, (0, 1),
                           rotation={"origin": [cx, 4.5, cz], "axis": "y", "angle": 45}))

    # 360° 全景高透曲面玻璃（從 y=2.2 直達 y=11.4，視野最開闊！）
    el.append(make_box("pano_glass_f", -0.4, 2.2, 17.7, 16.4, 11.4, 18.0, (1, 2)))
    el.append(make_box("pano_glass_b", -0.4, 2.2, -2.0, 16.4, 11.4, -1.7, (1, 2)))
    el.append(make_box("pano_glass_l", -2.0, 2.2, -0.4, -1.7, 11.4, 16.4, (1, 2)))
    el.append(make_box("pano_glass_r", 17.7, 2.2, -0.4, 18.0, 11.4, 16.4, (1, 2)))

    # 圓拱切角白鋁天窗頂蓋
    el.append(make_box("roof_ring_f", -1.0, 11.2, 16.4, 17.0, 12.4, 18.2, (2, 0)))
    el.append(make_box("roof_ring_b", -1.0, 11.2, -2.2, 17.0, 12.4, -0.4, (2, 0)))
    el.append(make_box("roof_ring_l", -2.2, 11.2, -0.4, -0.4, 12.4, 16.4, (2, 0)))
    el.append(make_box("roof_ring_r", 16.4, 11.2, -0.4, 18.2, 12.4, 16.4, (2, 0)))
    # 內收拱頂框＋全景玻璃天窗
    el.append(make_box("dome_cap_f", 0.5, 12.2, 13.8, 15.5, 13.4, 16.8, (2, 0),
                       rotation={"origin": [8, 12.4, 16.6], "axis": "x", "angle": -22.5}))
    el.append(make_box("dome_cap_b", 0.5, 12.2, -0.8, 15.5, 13.4, 2.2, (2, 0),
                       rotation={"origin": [8, 12.4, -0.6], "axis": "x", "angle": 22.5}))
    el.append(make_box("dome_cap_l", -0.8, 12.2, 0.5, 2.2, 13.4, 15.5, (2, 0),
                       rotation={"origin": [-0.6, 12.4, 8], "axis": "z", "angle": 22.5}))
    el.append(make_box("dome_cap_r", 13.8, 12.2, 0.5, 16.8, 13.4, 15.5, (2, 0),
                       rotation={"origin": [16.6, 12.4, 8], "axis": "z", "angle": -22.5}))
    el.append(make_box("skylight_glass", 1.8, 13.0, 1.8, 14.2, 13.4, 14.2, (3, 2)))

    # 車內現代藍座墊＋海晶頂部光環
    add_four_corner_seats(el, floor_top_y=-2.5)
    el.append(make_box("halo_lamp", 5.8, 11.4, 5.8, 10.2, 12.2, 10.2, (2, 2)))

    return {
        "textures": {"0": "sfutilitybridge:item/cableway/gondola_glass_capsule", "particle": "sfutilitybridge:item/cableway/gondola_glass_capsule"},
        "elements": el,
        "display": standard_gondola_display(),
    }


# -----------------------------------------------------------------------------
# 主題 3：科技磁浮飛梭（TECH_MAGLEV）
# -----------------------------------------------------------------------------
def build_gondola_tech_maglev() -> Dict[str, Any]:
    el: List[Dict[str, Any]] = []
    add_pulley_and_hanger(el, wire_y=21.0, roof_top_y=13.4, style="maglev")

    # 磁浮底盤＋發光穩姿核
    el.append(make_box("chassis_base", -1.2, -4.4, -2.5, 17.2, -2.5, 18.5, {"up": (1, 1), "down": (2, 3), "default": (0, 0)}))
    el.append(make_box("thruster_pod_l", 1.5, -5.4, 3.0, 4.5, -4.3, 13.0, (2, 3)))
    el.append(make_box("thruster_pod_r", 11.5, -5.4, 3.0, 14.5, -4.3, 13.0, (2, 3)))
    el.append(make_box("thruster_glow_l", 2.0, -5.6, 4.0, 4.0, -5.2, 12.0, (3, 0)))
    el.append(make_box("thruster_glow_r", 12.0, -5.6, 4.0, 14.0, -5.2, 12.0, (3, 0)))

    # 空氣動力學前傾機頭（+Z）與機尾（-Z），與斜窗下緣無縫銜接
    el.append(make_box("nose_bevel_f", -0.6, -3.2, 17.4, 16.6, 3.2, 19.4, (0, 0),
                       rotation={"origin": [8, 3.2, 18.2], "axis": "x", "angle": -22.5}))
    el.append(make_box("nose_bevel_b", -0.6, -3.2, -3.4, 16.6, 3.2, -1.4, (0, 0),
                       rotation={"origin": [8, 3.2, -2.2], "axis": "x", "angle": 22.5}))
    # 前後電漿光條（車頭青藍頭燈、車尾琥珀尾燈）
    el.append(make_box("headlight_bar", 2.0, 0.8, 19.3, 14.0, 1.9, 20.2, (3, 0)))
    el.append(make_box("taillight_bar", 2.0, 0.8, -4.3, 14.0, 1.9, -3.4, (3, 3)))

    # 側身裝甲板＋側翼導流鰭片
    el.append(make_box("armor_l", -1.4, -2.5, -2.0, -0.1, 3.4, 18.0, (1, 0)))
    el.append(make_box("armor_r", 16.1, -2.5, -2.0, 17.4, 3.4, 18.0, (1, 0)))
    el.append(make_box("wing_fin_l", -3.2, -0.5, 1.5, -1.2, 1.2, 14.5, (2, 0),
                       rotation={"origin": [-1.2, 0.4, 8.0], "axis": "z", "angle": 22.5}))
    el.append(make_box("wing_fin_r", 17.2, -0.5, 1.5, 19.2, 1.2, 14.5, (2, 0),
                       rotation={"origin": [17.2, 0.4, 8.0], "axis": "z", "angle": -22.5}))
    el.append(make_box("wing_tip_l", -3.3, 0.3, 2.0, -2.7, 1.0, 14.0, (3, 0)))
    el.append(make_box("wing_tip_r", 18.7, 0.3, 2.0, 19.3, 1.0, 14.0, (3, 0)))

    # 前傾斜角黑鈦支柱（科技飛梭輪廓）
    for ix, px in enumerate((-1.2, 15.8)):
        el.append(make_box(f"strut_f_{ix}", px, 3.2, 15.8, px + 1.4, 11.6, 17.4, (0, 1),
                           rotation={"origin": [px + 0.7, 7.4, 16.6], "axis": "x", "angle": 22.5}))
        el.append(make_box(f"strut_b_{ix}", px, 3.2, -1.4, px + 1.4, 11.6, 0.2, (0, 1),
                           rotation={"origin": [px + 0.7, 7.4, -0.6], "axis": "x", "angle": -22.5}))

    # 青藍 HUD 全景觀景窗（前後斜窗＋左右大側窗）
    el.append(make_box("windshield_f", 0.2, 3.2, 16.7, 15.8, 11.4, 17.1, (1, 2),
                       rotation={"origin": [8.0, 7.3, 16.9], "axis": "x", "angle": 22.5}))
    el.append(make_box("windshield_b", 0.2, 3.2, -1.1, 15.8, 11.4, -0.7, (1, 2),
                       rotation={"origin": [8.0, 7.3, -0.9], "axis": "x", "angle": -22.5}))
    el.append(make_box("side_glass_l", -1.0, 3.4, 0.0, -0.6, 11.2, 16.0, (1, 2)))
    el.append(make_box("side_glass_r", 16.6, 3.4, 0.0, 17.0, 11.2, 16.0, (1, 2)))

    # 碳纖流線車頂＋雙青色導光脊
    el.append(make_box("roof_hull", -1.0, 11.2, -0.4, 17.0, 13.0, 16.4, {"down": (1, 3), "default": (2, 0)}))
    el.append(make_box("roof_rail_l", 0.6, 12.9, -0.2, 2.0, 13.6, 16.2, (3, 0)))
    el.append(make_box("roof_rail_r", 14.0, 12.9, -0.2, 15.4, 13.6, 16.2, (3, 0)))

    # 車內座椅＋靈魂藍核心頂燈
    add_four_corner_seats(el, floor_top_y=-2.5)
    el.append(make_box("core_lamp", 6.2, 10.2, 6.2, 9.8, 11.3, 9.8, (2, 2)))

    return {
        "textures": {"0": "sfutilitybridge:item/cableway/gondola_tech_maglev", "particle": "sfutilitybridge:item/cableway/gondola_tech_maglev"},
        "elements": el,
        "display": standard_gondola_display(),
    }


# -----------------------------------------------------------------------------
# 主題 4：櫻花和風觀光轎（SAKURA_PAVILION）
# -----------------------------------------------------------------------------
def build_gondola_sakura_pavilion() -> Dict[str, Any]:
    el: List[Dict[str, Any]] = []
    add_pulley_and_hanger(el, wire_y=21.0, roof_top_y=15.0, style="classic")

    # 朱紅金飾和風轎底＋榻榻米地板
    el.append(make_box("base_frame", -1.4, -4.6, -2.2, 17.4, -3.5, 18.2, (2, 3)))
    el.append(make_box("tatami_floor", -1.0, -3.5, -1.8, 17.0, -2.5, 17.8, {"up": (1, 1), "down": (2, 3), "default": (0, 0)}))
    # 轎底抬桿飾條（傳統和風木轎質感）
    el.append(make_box("palanquin_pole_l", -2.2, -4.2, -4.2, -1.1, -3.0, 20.2, (0, 1)))
    el.append(make_box("palanquin_pole_r", 17.1, -4.2, -4.2, 18.2, -3.0, 20.2, (0, 1)))
    for zcap in (-4.6, 20.2):
        el.append(make_box(f"pole_cap_l_{zcap}", -2.3, -4.3, zcap, -1.0, -2.9, zcap + 0.5, (3, 0)))
        el.append(make_box(f"pole_cap_r_{zcap}", 17.0, -4.3, zcap, 18.3, -2.9, zcap + 0.5, (3, 0)))

    # 櫻木下腰板＋朱漆欄杆扶手
    el.append(make_box("skirt_f", -0.8, -2.5, 16.6, 16.8, 3.2, 17.6, (0, 3)))
    el.append(make_box("skirt_b", -0.8, -2.5, -1.6, 16.8, 3.2, -0.6, (0, 3)))
    el.append(make_box("skirt_l", -1.0, -2.5, -0.6, 0.0, 3.2, 16.6, (1, 0)))
    el.append(make_box("skirt_r", 16.0, -2.5, -0.6, 17.0, 3.2, 16.6, (1, 0)))
    # 外突朱漆欄杆（欄杆上緣金飾）
    el.append(make_box("rail_f", -1.6, 3.0, 16.4, 17.6, 3.9, 18.2, (0, 1)))
    el.append(make_box("rail_b", -1.6, 3.0, -2.2, 17.6, 3.9, -0.4, (0, 1)))
    el.append(make_box("rail_l", -1.8, 3.0, -0.4, 0.2, 3.9, 16.4, (0, 1)))
    el.append(make_box("rail_r", 15.8, 3.0, -0.4, 17.8, 3.9, 16.4, (0, 1)))

    # 四角朱漆立柱
    for ix, px in enumerate((-1.2, 15.6)):
        for iz, pz in enumerate((-2.0, 16.4)):
            el.append(make_box(f"vermilion_col_{ix}_{iz}", px, -2.5, pz, px + 1.6, 11.4, pz + 1.6, (0, 1)))

    # 上半段半透櫻花格柵窗＋垂掛櫻花簾飾
    el.append(make_box("shoji_f", 0.4, 3.9, 17.0, 15.6, 10.6, 17.3, (1, 2)))
    el.append(make_box("shoji_b", 0.4, 3.9, -1.3, 15.6, 10.6, -1.0, (1, 2)))
    el.append(make_box("shoji_l", -0.6, 3.9, -0.4, -0.3, 10.6, 16.4, (1, 2)))
    el.append(make_box("shoji_r", 16.3, 3.9, -0.4, 16.6, 10.6, 16.4, (1, 2)))
    # 簷下垂墜櫻花簾（四面裝飾薄片）
    el.append(make_box("blossom_valance_f", -0.4, 8.2, 17.6, 16.4, 11.2, 17.8, (3, 2)))
    el.append(make_box("blossom_valance_b", -0.4, 8.2, -1.8, 16.4, 11.2, -1.6, (3, 2)))
    el.append(make_box("blossom_valance_l", -1.4, 8.2, -0.6, -1.2, 11.2, 16.6, (3, 2)))
    el.append(make_box("blossom_valance_r", 17.2, 8.2, -0.6, 17.4, 11.2, 16.6, (3, 2)))

    # 和風歇山式飛簷瓦頂（黛青瓦頂自屋脊 y=15.6 向兩側 22.5° 展開＋下緣金箔上翹飛簷）
    el.append(make_box("ceiling_grid", -1.0, 10.8, -1.8, 17.0, 11.6, 17.8, {"down": (1, 3), "default": (0, 1)}))
    el.append(make_box("sakura_gable_f_lo", 1.2, 11.4, 16.5, 14.8, 12.6, 17.5, (1, 0)))
    el.append(make_box("sakura_gable_f_hi", 4.2, 12.6, 16.5, 11.8, 14.0, 17.5, (1, 0)))
    el.append(make_box("sakura_gable_b_lo", 1.2, 11.4, -1.5, 14.8, 12.6, -0.5, (1, 0)))
    el.append(make_box("sakura_gable_b_hi", 4.2, 12.6, -1.5, 11.8, 14.0, -0.5, (1, 0)))
    el.append(make_box("tile_roof_l", -3.4, 14.3, -3.8, 8.2, 15.6, 19.8, (2, 0),
                       rotation={"origin": [8.0, 15.6, 8.0], "axis": "z", "angle": 22.5}))
    el.append(make_box("tile_roof_r", 7.8, 14.3, -3.8, 19.4, 15.6, 19.8, (2, 0),
                       rotation={"origin": [8.0, 15.6, 8.0], "axis": "z", "angle": -22.5}))
    # 左右外延微翹金箔瓦簷（無縫銜接瓦頂末端 x=-2.5 / x=18.5, y=10.3）
    el.append(make_box("eave_curl_l", -5.2, 10.2, -4.0, -2.0, 11.2, 20.0, (3, 0),
                       rotation={"origin": [-2.2, 10.7, 8.0], "axis": "z", "angle": -22.5}))
    el.append(make_box("eave_curl_r", 18.0, 10.2, -4.0, 21.2, 11.2, 20.0, (3, 0),
                       rotation={"origin": [18.2, 10.7, 8.0], "axis": "z", "angle": 22.5}))
    el.append(make_box("roof_ridge_gold", 6.9, 14.9, -4.4, 9.1, 16.3, 20.4, (3, 0)))

    # 屋簷四角垂掛紅白小紙燈籠
    for ix, lx in enumerate((-3.8, 18.2)):
        for iz, lz in enumerate((-3.4, 17.8)):
            el.append(make_box(f"eave_lantern_{ix}_{iz}", lx, 7.6, lz, lx + 1.6, 10.0, lz + 1.6, (3, 3)))

    # 車內緋紅坐墊＋中央和紙暖燈
    add_four_corner_seats(el, floor_top_y=-2.5)
    el.append(make_box("central_chochin", 6.4, 7.4, 6.4, 9.6, 10.2, 9.6, (2, 2)))
    el.append(make_box("chochin_top", 6.8, 10.2, 6.8, 9.2, 10.9, 9.2, (0, 1)))

    return {
        "textures": {"0": "sfutilitybridge:item/cableway/gondola_sakura_pavilion", "particle": "sfutilitybridge:item/cableway/gondola_sakura_pavilion"},
        "elements": el,
        "display": standard_gondola_display(),
    }


# -----------------------------------------------------------------------------
# 貨運吊籃（空車 vs 滿載貨物）
# -----------------------------------------------------------------------------
def build_cargo_basket(loaded: bool) -> Dict[str, Any]:
    el: List[Dict[str, Any]] = []
    # wire_y = 18.5 → world 0.0（錨點 shifted.y - 1.05）
    add_pulley_and_hanger(el, wire_y=18.5, roof_top_y=10.6, style="classic")

    # 防雨帆布雙坡小頂棚（以屋脊 y=11.0 為樞軸向兩側 22.5° 覆蓋，與四角鐵柱自然密合）
    el.append(make_box("canopy_l", -0.2, 10.1, 0.2, 8.2, 11.0, 15.8, (2, 0),
                       rotation={"origin": [8.0, 11.0, 8.0], "axis": "z", "angle": 22.5}))
    el.append(make_box("canopy_r", 7.8, 10.1, 0.2, 16.2, 11.0, 15.8, (2, 0),
                       rotation={"origin": [8.0, 11.0, 8.0], "axis": "z", "angle": -22.5}))
    el.append(make_box("canopy_beam", 7.3, 10.6, 0.0, 8.7, 11.5, 16.0, (0, 1)))

    # 重載鋼樑底盤＋深橡木厚棧板（floor top = -0.8 → world -1.93）
    el.append(make_box("steel_subframe", 1.2, -2.2, 1.2, 14.8, -1.5, 14.8, (0, 3)))
    el.append(make_box("pallet_deck", 1.0, -1.5, 1.0, 15.0, -0.5, 15.0, (0, 0)))

    # 四角黃黑警示防撞角塊＋鍛鐵立柱（頂部齊平於屋簷 y=7.6，不穿出帆布棚）
    for ix, px in enumerate((1.0, 13.8)):
        for iz, pz in enumerate((1.0, 13.8)):
            el.append(make_box(f"hazard_corner_{ix}_{iz}", px - 0.2, -1.8, pz - 0.2, px + 1.4, 0.2, pz + 1.4, (3, 0)))
            el.append(make_box(f"cage_post_{ix}_{iz}", px, 0.2, pz, px + 1.2, 7.6, pz + 1.2, (0, 1)))

    # 四面鍛鐵半鏤空護欄網
    el.append(make_box("cage_mesh_f", 2.0, -0.5, 14.3, 14.0, 5.2, 14.8, (1, 0)))
    el.append(make_box("cage_mesh_b", 2.0, -0.5, 1.2, 14.0, 5.2, 1.7, (1, 0)))
    el.append(make_box("cage_mesh_l", 1.2, -0.5, 2.0, 1.7, 5.2, 14.0, (1, 0)))
    el.append(make_box("cage_mesh_r", 14.3, -0.5, 2.0, 14.8, 5.2, 14.0, (1, 0)))

    if loaded:
        # 滿載貨物：大型實木貨箱＋鐵箍木桶＋銅製精密零件箱＋麻布礦袋＋綁貨麻繩
        el.append(make_box("crate_large", 2.2, -0.5, 2.2, 8.6, 5.8, 8.6, (1, 1)))
        el.append(make_box("barrel_cargo", 8.8, -0.5, 2.4, 13.8, 5.2, 7.6, (2, 1)))
        el.append(make_box("copper_case", 2.4, -0.5, 8.8, 8.4, 4.4, 13.8, (1, 2)))
        el.append(make_box("ore_sack", 8.6, -0.5, 8.2, 13.6, 3.8, 13.6, (2, 2)))
        el.append(make_box("top_crate", 4.2, 5.8, 3.6, 10.2, 8.6, 9.6, (1, 1),
                           rotation={"origin": [7.2, 7.2, 6.6], "axis": "y", "angle": 22.5}))
        # 綁貨麻繩條
        el.append(make_box("strap_x", 1.9, 2.6, 7.4, 14.1, 3.3, 8.6, (3, 2)))
    else:
        # 空車：棧板角落捲好的綁貨麻繩
        el.append(make_box("coiled_rope", 2.6, -0.5, 2.6, 6.2, 1.3, 6.2, (3, 2)))

    return {
        "textures": {"0": "sfutilitybridge:item/cableway/cargo_basket", "particle": "sfutilitybridge:item/cableway/cargo_basket"},
        "elements": el,
        "display": standard_gondola_display(),
    }


# =============================================================================
# 5. 7 件套 Slimefun 物品：3D 模型（3 個方塊）＋ 32×32 精細圖示（全部 7 件供基岩/背包）
# =============================================================================

def draw_station_icon_32() -> Canvas:
    c = Canvas(32, 32, (0, 0, 0, 0))
    slate = hex_rgba("#2B313C")
    slate_hi = hex_rgba("#4A5568")
    slate_lo = hex_rgba("#171B22")
    brass = hex_rgba("#D6A744")
    brass_hi = hex_rgba("#F5D67A")
    brass_lo = hex_rgba("#8A641C")
    cyan = hex_rgba("#2AE8F5")
    # 機箱主體
    for y in range(32):
        for x in range(32):
            n = hash_noise(x, y, 101)
            c.set(x, y, mix(slate, slate_hi, n * 0.25), overwrite=True)
    c.border(0, 0, 32, 32, slate_lo, 2)
    c.border(2, 2, 28, 28, brass, 1)
    # 頂部鋼索槽與指示燈
    c.rect(5, 4, 22, 4, slate_lo)
    c.rect(6, 5, 20, 2, cyan)
    # 中央大黃銅驅動飛輪
    c.circle(16, 18, 9.2, brass_lo)
    c.circle(16, 18, 8.2, brass, ring_inner=4.5)
    c.circle(16, 18, 7.2, brass_hi, ring_inner=6.2)
    c.rect(15, 10, 2, 16, brass)
    c.rect(8, 17, 16, 2, brass)
    c.circle(16, 18, 3.2, slate_hi)
    c.circle(16, 18, 1.8, cyan)
    # 四角鉚釘
    for rx, ry in [(4, 27), (26, 27)]:
        c.rect(rx, ry, 2, 2, brass_hi)
    return c


def draw_pylon_icon_32() -> Canvas:
    c = Canvas(32, 32, (0, 0, 0, 0))
    iron = hex_rgba("#4A535E")
    iron_hi = hex_rgba("#7A8696")
    iron_lo = hex_rgba("#272C33")
    copper = hex_rgba("#CC7A4B")
    copper_hi = hex_rgba("#EB9F71")
    # 桁架鋼塔主柱
    c.rect(13, 8, 6, 23, iron)
    c.rect(14, 8, 2, 23, iron_hi)
    c.rect(18, 8, 1, 23, iron_lo)
    # 底座
    c.rect(9, 27, 14, 4, iron_lo)
    c.rect(10, 28, 12, 2, copper)
    # 橫擔臂
    c.rect(3, 9, 26, 4, iron)
    c.rect(3, 9, 26, 1, iron_hi)
    c.rect(3, 12, 26, 1, iron_lo)
    # 斜撐
    c.line(7, 13, 13, 21, iron_hi)
    c.line(24, 13, 18, 21, iron_hi)
    # 兩側黃銅導輪
    for cx in (6, 26):
        c.circle(cx, 8, 3.6, copper)
        c.circle(cx, 8, 2.2, copper_hi)
        c.circle(cx, 8, 1.1, iron_lo)
    # 頂端避雷燈
    c.rect(15, 3, 2, 5, iron_hi)
    c.rect(14, 2, 4, 2, hex_rgba("#FF645C"))
    return c


def draw_call_panel_icon_32() -> Canvas:
    c = Canvas(32, 32, (0, 0, 0, 0))
    wood = hex_rgba("#784E2C")
    wood_hi = hex_rgba("#9E6B40")
    wood_lo = hex_rgba("#452A15")
    brass = hex_rgba("#D6A744")
    screen = hex_rgba("#12262E")
    cyan = hex_rgba("#38F0E8")
    amber = hex_rgba("#F5B83D")
    # 立柱與底座
    c.rect(9, 27, 14, 4, wood_lo)
    c.rect(10, 28, 12, 2, brass)
    c.rect(13, 17, 6, 10, wood)
    c.rect(14, 17, 2, 10, wood_hi)
    # 上方候車資訊面板箱
    c.rect(5, 4, 22, 14, wood_lo)
    c.rect(6, 5, 20, 12, brass)
    c.rect(7, 6, 18, 10, screen)
    # 螢幕內纜線路線圖示
    c.line(9, 12, 23, 8, cyan)
    c.rect(14, 10, 4, 3, amber)
    c.rect(9, 14, 6, 1, hex_rgba("#52E87A"))
    c.rect(17, 14, 6, 1, cyan)
    return c


def draw_linker_icon_32() -> Canvas:
    c = Canvas(32, 32, (0, 0, 0, 0))
    wood = hex_rgba("#7A4E2B")
    wood_hi = hex_rgba("#A36E41")
    iron = hex_rgba("#647080")
    iron_hi = hex_rgba("#9BA9BA")
    iron_lo = hex_rgba("#343C47")
    brass = hex_rgba("#E0B24C")
    cyan = hex_rgba("#35F2F2")
    # 斜握柄（從左下到右上）
    for i in range(13):
        x = 5 + i
        y = 26 - i
        c.rect(x, y - 1, 3, 3, wood)
        c.set(x, y - 1, wood_hi)
    # 羅盤測距核心
    c.circle(19, 13, 6.2, iron_lo)
    c.circle(19, 13, 5.2, brass, ring_inner=3.4)
    c.circle(19, 13, 3.6, hex_rgba("#18303D"))
    c.circle(19, 13, 1.8, cyan)
    # 頂端雙爪掛鉤
    c.line(23, 9, 28, 4, iron_hi)
    c.line(24, 10, 29, 5, iron)
    c.line(27, 4, 24, 4, iron_hi)
    c.line(28, 5, 28, 8, iron_hi)
    # 能量天線
    c.rect(18, 4, 2, 4, iron_hi)
    c.rect(18, 3, 2, 2, cyan)
    return c


def draw_cable_coil_icon_32() -> Canvas:
    c = Canvas(32, 32, (0, 0, 0, 0))
    steel = hex_rgba("#7A8694")
    steel_hi = hex_rgba("#B4C0CE")
    steel_lo = hex_rgba("#3D454F")
    flange = hex_rgba("#B5753C")
    flange_hi = hex_rgba("#DE9E60")
    flange_lo = hex_rgba("#6E421B")
    # 捲軸上下金屬盤緣
    c.circle(16, 16, 12.2, flange_lo)
    c.circle(16, 16, 11.4, flange, ring_inner=8.6)
    c.circle(16, 16, 10.6, flange_hi, ring_inner=9.8)
    # 纏繞高張力鋼索層
    c.circle(16, 16, 9.0, steel_lo, ring_inner=4.0)
    for r in (8.3, 6.8, 5.3):
        c.circle(16, 16, r, steel, ring_inner=r - 0.9)
    # 絞線亮點
    for deg in range(0, 360, 30):
        rad = math.radians(deg)
        c.set(int(16 + math.cos(rad) * 7.2), int(16 + math.sin(rad) * 7.2), steel_hi)
    # 中央軸孔
    c.circle(16, 16, 4.0, flange_lo)
    c.circle(16, 16, 2.3, (0, 0, 0, 0))
    # 垂出的一小截鋼索尾端
    c.line(24, 24, 29, 28, steel_lo)
    c.line(24, 23, 29, 27, steel_hi)
    return c


def draw_gondola_item_icon_32() -> Canvas:
    c = Canvas(32, 32, (0, 0, 0, 0))
    iron = hex_rgba("#4C5460")
    iron_hi = hex_rgba("#7F8A9A")
    brass = hex_rgba("#DBA946")
    wood = hex_rgba("#8F5B32")
    wood_lo = hex_rgba("#4E2E16")
    glass = hex_rgba("#9EE8FF")
    glass_hi = hex_rgba("#E0FAFF")
    roof = hex_rgba("#5C3720")
    snow = hex_rgba("#E8F2FA")
    # 鋼索斜線
    c.line(2, 5, 29, 3, iron)
    # 雙滑輪＋吊臂
    c.circle(12, 5, 2.1, brass)
    c.circle(20, 4, 2.1, brass)
    c.rect(11, 4, 10, 2, iron_hi)
    c.rect(15, 6, 2, 6, iron_hi)
    # 人字斜屋頂
    for i in range(4):
        c.rect(6 - i // 2, 12 + i, 20 + i, 1, snow if i == 0 else roof)
    c.rect(14, 11, 4, 2, brass)
    # 車廂主體＋全景玻璃窗
    c.rect(6, 16, 20, 12, wood_lo)
    c.rect(7, 16, 18, 6, glass)
    c.line(9, 20, 12, 17, glass_hi)
    c.line(18, 20, 21, 17, glass_hi)
    c.rect(15, 16, 2, 6, wood_lo)
    # 下半木鑲板＋黃銅飾條
    c.rect(7, 22, 18, 5, wood)
    c.rect(7, 22, 18, 1, brass)
    c.rect(7, 26, 18, 1, brass)
    # 暖燈
    c.rect(15, 17, 2, 2, hex_rgba("#FFD56B"))
    # 底橇
    c.rect(8, 28, 16, 2, iron)
    return c


def draw_cargo_basket_item_icon_32() -> Canvas:
    c = Canvas(32, 32, (0, 0, 0, 0))
    iron = hex_rgba("#4E5661")
    iron_hi = hex_rgba("#7C8694")
    oak = hex_rgba("#94673B")
    oak_lo = hex_rgba("#52361A")
    hazard = hex_rgba("#EAB308")
    copper = hex_rgba("#CC7446")
    canvas = hex_rgba("#D6C296")
    # 鋼索與滑輪
    c.line(2, 5, 29, 3, iron)
    c.circle(13, 5, 2.0, copper)
    c.circle(19, 4, 2.0, copper)
    c.rect(15, 6, 2, 6, iron_hi)
    # 帆布小頂棚
    c.rect(8, 12, 16, 2, canvas)
    c.rect(7, 13, 18, 1, hex_rgba("#9E8960"))
    # 四角鐵柱與貨箱
    c.rect(8, 14, 2, 13, iron_hi)
    c.rect(22, 14, 2, 13, iron_hi)
    c.rect(10, 17, 7, 8, oak)
    c.border(10, 17, 7, 8, oak_lo, 1)
    c.rect(17, 19, 5, 6, copper)
    c.border(17, 19, 5, 6, hex_rgba("#7D3E1E"), 1)
    # 鐵籠橫條＋警示底盤
    c.rect(8, 21, 16, 1, iron)
    c.rect(8, 24, 16, 1, iron)
    c.rect(7, 25, 18, 3, iron)
    for x in range(8, 24, 4):
        c.rect(x, 26, 2, 1, hazard)
    return c


def build_station_block_model() -> Dict[str, Any]:
    return {
        "textures": {
            "front": "sfutilitybridge:item/cableway/station",
            "particle": "sfutilitybridge:item/cableway/station",
        },
        "elements": [
            {
                "name": "station_housing",
                "from": [0, 0, 0],
                "to": [16, 16, 16],
                "faces": {f: {"uv": [0, 0, 16, 16], "texture": "#front"} for f in ("north", "south", "east", "west", "up", "down")},
            },
            {
                "name": "drive_flywheel",
                "from": [3, 3, 15.6],
                "to": [13, 13, 17.2],
                "faces": {f: {"uv": [3, 4, 13, 14], "texture": "#front"} for f in ("north", "south", "east", "west", "up", "down")},
            },
            {
                "name": "top_cable_guide",
                "from": [6, 16, 2],
                "to": [10, 18.2, 14],
                "faces": {f: {"uv": [2, 1, 14, 4], "texture": "#front"} for f in ("north", "south", "east", "west", "up", "down")},
            },
        ],
        "display": {
            "gui": {"rotation": [30, 45, 0], "translation": [0, -0.5, 0], "scale": [0.58, 0.58, 0.58]},
            "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
            "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1.0, 1.0, 1.0]},
            "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
            "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
        },
    }


def build_pylon_block_model() -> Dict[str, Any]:
    return {
        "textures": {
            "tex": "sfutilitybridge:item/cableway/pylon",
            "particle": "sfutilitybridge:item/cableway/pylon",
        },
        "elements": [
            {
                "name": "pylon_column",
                "from": [5.5, 0, 5.5],
                "to": [10.5, 16, 10.5],
                "faces": {f: {"uv": [6, 4, 10, 16], "texture": "#tex"} for f in ("north", "south", "east", "west", "up", "down")},
            },
            {
                "name": "crossbar",
                "from": [0.5, 11.5, 6.2],
                "to": [15.5, 14.5, 9.8],
                "faces": {f: {"uv": [1, 4, 15, 7], "texture": "#tex"} for f in ("north", "south", "east", "west", "up", "down")},
            },
            {
                "name": "pulley_left",
                "from": [1.2, 13.5, 6.4],
                "to": [4.4, 16.8, 9.6],
                "faces": {f: {"uv": [1, 2, 5, 6], "texture": "#tex"} for f in ("north", "south", "east", "west", "up", "down")},
            },
            {
                "name": "pulley_right",
                "from": [11.6, 13.5, 6.4],
                "to": [14.8, 16.8, 9.6],
                "faces": {f: {"uv": [11, 2, 15, 6], "texture": "#tex"} for f in ("north", "south", "east", "west", "up", "down")},
            },
        ],
        "display": {
            "gui": {"rotation": [30, 45, 0], "translation": [0, -0.5, 0], "scale": [0.6, 0.6, 0.6]},
            "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
            "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1.0, 1.0, 1.0]},
            "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
            "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
        },
    }


def build_call_panel_block_model() -> Dict[str, Any]:
    return {
        "textures": {
            "tex": "sfutilitybridge:item/cableway/call_panel",
            "particle": "sfutilitybridge:item/cableway/call_panel",
        },
        "elements": [
            {
                "name": "plinth_base",
                "from": [3, 0, 3],
                "to": [13, 2, 13],
                "faces": {f: {"uv": [4, 13, 12, 16], "texture": "#tex"} for f in ("north", "south", "east", "west", "up", "down")},
            },
            {
                "name": "stand_post",
                "from": [6, 2, 6],
                "to": [10, 11, 10],
                "faces": {f: {"uv": [6, 8, 10, 14], "texture": "#tex"} for f in ("north", "south", "east", "west", "up", "down")},
            },
            {
                "name": "display_board",
                "from": [2, 10, 5.5],
                "to": [14, 17, 10.5],
                "rotation": {"origin": [8, 12, 8], "axis": "x", "angle": -22.5},
                "faces": {
                    "south": {"uv": [2, 2, 14, 9], "texture": "#tex"},
                    "north": {"uv": [2, 2, 14, 9], "texture": "#tex"},
                    "east": {"uv": [2, 2, 4, 9], "texture": "#tex"},
                    "west": {"uv": [12, 2, 14, 9], "texture": "#tex"},
                    "up": {"uv": [2, 2, 14, 4], "texture": "#tex"},
                    "down": {"uv": [2, 7, 14, 9], "texture": "#tex"},
                },
            },
        ],
        "display": {
            "gui": {"rotation": [28, 145, 0], "translation": [0, -0.5, 0], "scale": [0.6, 0.6, 0.6]},
            "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
            "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1.0, 1.0, 1.0]},
            "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
            "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
        },
    }


def build_flat_item_model(tex_name: str, handheld: bool = False) -> Dict[str, Any]:
    return {
        "parent": "minecraft:item/handheld" if handheld else "minecraft:item/generated",
        "textures": {"layer0": f"sfutilitybridge:item/cableway/{tex_name}"},
    }


# =============================================================================
# 6. Blockbench (.bbmodel) 匯出器（完整內嵌 PNG，開即編輯）
# =============================================================================

def export_bbmodel(
    out_path: Path,
    model_name: str,
    model_json: Dict[str, Any],
    png_path: Path,
    png_bytes: bytes,
    tex_size: int = 64,
) -> None:
    tex_uuid = str(uuid.uuid5(uuid.NAMESPACE_DNS, f"sfub.cableway.tex.{model_name}"))
    bb_elements: List[Dict[str, Any]] = []
    outliner: List[str] = []

    for idx, el in enumerate(model_json["elements"]):
        el_uuid = str(uuid.uuid5(uuid.NAMESPACE_DNS, f"sfub.cableway.el.{model_name}.{idx}.{el['name']}"))
        outliner.append(el_uuid)
        faces_bb: Dict[str, Any] = {}
        for fname, fdata in el["faces"].items():
            faces_bb[fname] = {"uv": fdata["uv"], "texture": 0}
        bb_el: Dict[str, Any] = {
            "name": el["name"],
            "box_uv": False,
            "rescale": False,
            "locked": False,
            "from": el["from"],
            "to": el["to"],
            "autouv": 0,
            "color": idx % 8,
            "origin": el.get("rotation", {}).get("origin", [8, 8, 8]),
            "faces": faces_bb,
            "type": "cube",
            "uuid": el_uuid,
        }
        if "rotation" in el:
            rot = el["rotation"]
            vec = [0, 0, 0]
            axis_idx = {"x": 0, "y": 1, "z": 2}[rot["axis"]]
            vec[axis_idx] = rot["angle"]
            bb_el["rotation"] = vec
        bb_elements.append(bb_el)

    b64 = base64.b64encode(png_bytes).decode("ascii")
    rel_tex = f"../../java/assets/sfutilitybridge/textures/item/cableway/{png_path.name}"
    bb = {
        "meta": {"format_version": "4.10", "model_format": "java_block", "box_uv": False},
        "name": model_name,
        "model_identifier": f"sfutilitybridge:item/cableway/{model_name}",
        "visible_box": [3, 3, 0],
        "variable_placeholders": "",
        "variable_placeholder_buttons": [],
        "timeline_setups": [],
        "unhandled_root_fields": {},
        "resolution": {"width": tex_size, "height": tex_size},
        "elements": bb_elements,
        "outliner": outliner,
        "textures": [
            {
                "path": str(png_path),
                "name": png_path.name,
                "folder": "item/cableway",
                "namespace": "sfutilitybridge",
                "id": "0",
                "render_mode": "default",
                "render_sides": "auto",
                "frame_time": 1,
                "frame_order_type": "loop",
                "frame_order": "",
                "frame_interpolate": False,
                "visible": True,
                "mode": "bitmap",
                "saved": True,
                "uuid": tex_uuid,
                "relative_path": rel_tex,
                "particle": True,
                "source": f"data:image/png;base64,{b64}",
            }
        ],
        "display": model_json.get("display", {}),
    }
    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_text(json.dumps(bb, indent=2, ensure_ascii=False), encoding="utf-8")


# =============================================================================
# 7. 純 Python 軟體 3D 光柵預覽渲染器（Z-Buffer + 透明玻璃雙通道 + 方向光照）
# =============================================================================

def rotate_point(p: Vec3, origin: Vec3, axis: str, angle_deg: float) -> Vec3:
    if angle_deg == 0:
        return p
    rad = math.radians(angle_deg)
    c, s = math.cos(rad), math.sin(rad)
    x, y, z = p[0] - origin[0], p[1] - origin[1], p[2] - origin[2]
    if axis == "x":
        ny, nz = y * c - z * s, y * s + z * c
        return (origin[0] + x, origin[1] + ny, origin[2] + nz)
    elif axis == "y":
        nx, nz = x * c + z * s, -x * s + z * c
        return (origin[0] + nx, origin[1] + y, origin[2] + nz)
    else:
        nx, ny = x * c - y * s, x * s + y * c
        return (origin[0] + nx, origin[1] + ny, origin[2] + z)


def vsub(a: Vec3, b: Vec3) -> Vec3:
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def vcross(a: Vec3, b: Vec3) -> Vec3:
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def vdot(a: Vec3, b: Vec3) -> float:
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def vnorm(a: Vec3) -> Vec3:
    l = math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2])
    return (a[0] / l, a[1] / l, a[2] / l) if l > 1e-9 else (0.0, 1.0, 0.0)


def render_model_preview(
    model_json: Dict[str, Any],
    atlas: Canvas,
    width: int = 380,
    height: int = 380,
    yaw_deg: float = 35.0,
    pitch_deg: float = 20.0,
    wire_y: Optional[float] = 21.0,
    bg_top: RGBA = (28, 36, 48, 255),
    bg_bot: RGBA = (17, 22, 30, 255),
    zoom: float = 9.5,
    center_y: float = 8.0,
) -> Canvas:
    img = Canvas(width, height)
    for y in range(height):
        t = y / max(1, height - 1)
        row_c = mix(bg_top, bg_bot, t)
        for x in range(width):
            img.pixels[y * width + x] = row_c

    # 攝影機基底（正交等角投影）
    yr = math.radians(yaw_deg)
    pr = math.radians(pitch_deg)
    cam_fwd = vnorm((-math.sin(yr) * math.cos(pr), -math.sin(pr), -math.cos(yr) * math.cos(pr)))
    world_up = (0.0, 1.0, 0.0)
    cam_right = vnorm(vcross(cam_fwd, world_up))
    cam_up = vnorm(vcross(cam_right, cam_fwd))
    light_dir = vnorm((0.45, 0.80, 0.38))

    def project(p: Vec3) -> Tuple[float, float, float]:
        q = (p[0] - 8.0, p[1] - center_y, p[2] - 8.0)
        sx = width * 0.5 + vdot(q, cam_right) * zoom
        sy = height * 0.5 - vdot(q, cam_up) * zoom
        sz = vdot(q, cam_fwd)
        return (sx, sy, sz)

    # 先把鋼索示意線也當作一個細長盒子放進渲染清單
    elements = list(model_json["elements"])
    wire_el = None
    if wire_y is not None:
        wire_el = {
            "name": "__wire__",
            "from": [7.55, wire_y - 0.45, -14.0],
            "to": [8.45, wire_y + 0.45, 30.0],
            "faces": {f: {"uv": [0, 0, 1, 1], "texture": "#wire"} for f in ("north", "south", "east", "west", "up", "down")},
        }
        elements.append(wire_el)

    # 建立所有四邊形面片（拆成 2 個三角形，附 UV 與透明旗標）
    # (is_translucent, avg_depth, tri_verts_screen, tri_uvs, shade_factor, is_wire)
    tris: List[Tuple[bool, float, List[Tuple[float, float, float]], List[Tuple[float, float]], float, bool]] = []

    for el in elements:
        x0, y0, z0 = el["from"]
        x1, y1, z1 = el["to"]
        rot = el.get("rotation")
        is_wire = (el is wire_el)

        # 8 corners
        def xf(pt: Vec3) -> Vec3:
            if rot:
                return rotate_point(pt, tuple(rot["origin"]), rot["axis"], rot["angle"])
            return pt

        # 每個面的 4 頂點（逆時針朝外）與對應 UV (u0,v0,u1,v1)
        face_defs: Dict[str, List[Vec3]] = {
            "south": [(x0, y1, z1), (x0, y0, z1), (x1, y0, z1), (x1, y1, z1)],
            "north": [(x1, y1, z0), (x1, y0, z0), (x0, y0, z0), (x0, y1, z0)],
            "east":  [(x1, y1, z1), (x1, y0, z1), (x1, y0, z0), (x1, y1, z0)],
            "west":  [(x0, y1, z0), (x0, y0, z0), (x0, y0, z1), (x0, y1, z1)],
            "up":    [(x0, y1, z0), (x0, y1, z1), (x1, y1, z1), (x1, y1, z0)],
            "down":  [(x0, y0, z1), (x0, y0, z0), (x1, y0, z0), (x1, y0, z1)],
        }
        for fname, fdata in el["faces"].items():
            verts3 = [xf(v) for v in face_defs[fname]]
            normal = vnorm(vcross(vsub(verts3[1], verts3[0]), vsub(verts3[2], verts3[0])))
            # 背面剔除（除非透明面）
            u0, v0, u1, v1 = fdata["uv"]
            # 抽樣檢查該 UV 區域是否含半透明或全透明像素
            has_alpha = False
            if not is_wire:
                px0 = max(0, min(atlas.width - 1, int((u0 + u1) * 0.5 / 16.0 * atlas.width)))
                py0 = max(0, min(atlas.height - 1, int((v0 + v1) * 0.5 / 16.0 * atlas.height)))
                if atlas.get(px0, py0)[3] < 250:
                    has_alpha = True

            facing = vdot(normal, cam_fwd)
            if not has_alpha and facing > 0.02:
                continue
            if has_alpha and facing > 0.0:
                normal = (-normal[0], -normal[1], -normal[2])

            ndotl = max(0.0, vdot(normal, light_dir))
            sh = 0.58 + 0.45 * ndotl
            if fname == "up":
                sh = min(1.08, sh + 0.06)
            elif fname == "down":
                sh *= 0.78

            sverts = [project(v) for v in verts3]
            uvs = [(u0, v0), (u0, v1), (u1, v1), (u1, v0)]
            for idx_tri in ((0, 1, 2), (0, 2, 3)):
                tv = [sverts[i] for i in idx_tri]
                tu = [uvs[i] for i in idx_tri]
                avg_z = (tv[0][2] + tv[1][2] + tv[2][2]) / 3.0
                tris.append((has_alpha, avg_z, tv, tu, sh, is_wire))

    zbuf = [1e18] * (width * height)

    def rasterize_tri(
        tv: List[Tuple[float, float, float]],
        tu: List[Tuple[float, float]],
        sh: float,
        is_wire: bool,
        translucent: bool,
    ) -> None:
        (x0, y0, z0), (x1, y1, z1), (x2, y2, z2) = tv
        min_x = max(0, int(math.floor(min(x0, x1, x2))))
        max_x = min(width - 1, int(math.ceil(max(x0, x1, x2))))
        min_y = max(0, int(math.floor(min(y0, y1, y2))))
        max_y = min(height - 1, int(math.ceil(max(y0, y1, y2))))
        denom = (y1 - y2) * (x0 - x2) + (x2 - x1) * (y0 - y2)
        if abs(denom) < 1e-6:
            return
        inv_d = 1.0 / denom
        aw, ah = atlas.width, atlas.height
        (u0, v0), (u1, v1), (u2, v2) = tu

        for py in range(min_y, max_y + 1):
            cy = py + 0.5
            for px in range(min_x, max_x + 1):
                cx = px + 0.5
                w0 = ((y1 - y2) * (cx - x2) + (x2 - x1) * (cy - y2)) * inv_d
                w1 = ((y2 - y0) * (cx - x2) + (x0 - x2) * (cy - y2)) * inv_d
                w2 = 1.0 - w0 - w1
                if w0 < -1e-4 or w1 < -1e-4 or w2 < -1e-4:
                    continue
                z = w0 * z0 + w1 * z1 + w2 * z2
                idx = py * width + px
                if z >= zbuf[idx]:
                    continue
                if is_wire:
                    col = shade((44, 48, 56, 255), sh)
                    zbuf[idx] = z
                    img.pixels[idx] = col
                    continue
                u = w0 * u0 + w1 * u1 + w2 * u2
                v = w0 * v0 + w1 * v1 + w2 * v2
                tx = max(0, min(aw - 1, int(u / 16.0 * aw)))
                ty = max(0, min(ah - 1, int(v / 16.0 * ah)))
                texel = atlas.pixels[ty * aw + tx]
                if texel[3] < 10:
                    continue
                col = shade(texel, sh)
                if texel[3] >= 250 and not translucent:
                    zbuf[idx] = z
                    img.pixels[idx] = col
                else:
                    img.pixels[idx] = blend(img.pixels[idx], col)

    # Pass 1: 不透明幾何（含完全透明切孔的護欄網／櫻花簾）
    for has_alpha, avg_z, tv, tu, sh, is_wire in tris:
        if not has_alpha:
            rasterize_tri(tv, tu, sh, is_wire, translucent=False)

    # Pass 2: 半透明玻璃與飾簾（由遠到近排序疊加）
    trans_tris = [t for t in tris if t[0]]
    trans_tris.sort(key=lambda t: -t[1])
    for has_alpha, avg_z, tv, tu, sh, is_wire in trans_tris:
        rasterize_tri(tv, tu, sh, is_wire, translucent=True)

    return img


def blit(dst: Canvas, src: Canvas, ox: int, oy: int, scale: int = 1) -> None:
    for y in range(src.height):
        for x in range(src.width):
            c = src.pixels[y * src.width + x]
            if c[3] == 0:
                continue
            if scale == 1:
                dst.set(ox + x, oy + y, c)
            else:
                dst.rect(ox + x * scale, oy + y * scale, scale, scale, c)


# 簡易 5×7 ASCII 像素字型（供預覽圖面板標題使用）
FONT_5X7: Dict[str, List[str]] = {
    "A": ["01110", "10001", "10001", "11111", "10001", "10001", "10001"],
    "B": ["11110", "10001", "10001", "11110", "10001", "10001", "11110"],
    "C": ["01110", "10001", "10000", "10000", "10000", "10001", "01110"],
    "D": ["11110", "10001", "10001", "10001", "10001", "10001", "11110"],
    "E": ["11111", "10000", "10000", "11110", "10000", "10000", "11111"],
    "F": ["11111", "10000", "10000", "11110", "10000", "10000", "10000"],
    "G": ["01110", "10001", "10000", "10111", "10001", "10001", "01110"],
    "H": ["10001", "10001", "10001", "11111", "10001", "10001", "10001"],
    "I": ["01110", "00100", "00100", "00100", "00100", "00100", "01110"],
    "J": ["00111", "00010", "00010", "00010", "10010", "10010", "01100"],
    "K": ["10001", "10010", "10100", "11000", "10100", "10010", "10001"],
    "L": ["10000", "10000", "10000", "10000", "10000", "10000", "11111"],
    "M": ["10001", "11011", "10101", "10101", "10001", "10001", "10001"],
    "N": ["10001", "11001", "10101", "10011", "10001", "10001", "10001"],
    "O": ["01110", "10001", "10001", "10001", "10001", "10001", "01110"],
    "P": ["11110", "10001", "10001", "11110", "10000", "10000", "10000"],
    "R": ["11110", "10001", "10001", "11110", "10100", "10010", "10001"],
    "S": ["01111", "10000", "10000", "01110", "00001", "00001", "11110"],
    "T": ["11111", "00100", "00100", "00100", "00100", "00100", "00100"],
    "U": ["10001", "10001", "10001", "10001", "10001", "10001", "01110"],
    "V": ["10001", "10001", "10001", "10001", "10001", "01010", "00100"],
    "W": ["10001", "10001", "10001", "10101", "10101", "11011", "10001"],
    "Y": ["10001", "10001", "01010", "00100", "00100", "00100", "00100"],
    "0": ["01110", "10011", "10101", "10101", "11001", "10001", "01110"],
    "1": ["00100", "01100", "00100", "00100", "00100", "00100", "01110"],
    "2": ["01110", "10001", "00001", "00110", "01000", "10000", "11111"],
    "3": ["11110", "00001", "00001", "01110", "00001", "00001", "11110"],
    "4": ["00010", "00110", "01010", "10010", "11111", "00010", "00010"],
    "5": ["11111", "10000", "11110", "00001", "00001", "10001", "01110"],
    "6": ["01110", "10000", "11110", "10001", "10001", "10001", "01110"],
    "7": ["11111", "00001", "00010", "00100", "01000", "01000", "01000"],
    "8": ["01110", "10001", "10001", "01110", "10001", "10001", "01110"],
    "9": ["01110", "10001", "10001", "01111", "00001", "00010", "01100"],
    "-": ["00000", "00000", "00000", "11111", "00000", "00000", "00000"],
    "/": ["00001", "00010", "00100", "00100", "01000", "10000", "00000"],
    " ": ["00000"] * 7,
}


def draw_text(canvas: Canvas, x: int, y: int, text: str, color: RGBA, scale: int = 2) -> None:
    cx = x
    for ch in text.upper():
        glyph = FONT_5X7.get(ch, FONT_5X7[" "])
        for ry, row in enumerate(glyph):
            for rx, bit in enumerate(row):
                if bit == "1":
                    canvas.rect(cx + rx * scale, y + ry * scale, scale, scale, color)
        cx += 6 * scale


# =============================================================================
# 8. 主執行流程：寫出所有資源包檔案＋.bbmodel＋預覽圖
# =============================================================================

def write_item_def(name: str) -> None:
    ITEMS_DIR.mkdir(parents=True, exist_ok=True)
    path = ITEMS_DIR / f"{name}.json"
    data = {"model": {"type": "minecraft:model", "model": f"sfutilitybridge:item/cableway/{name}"}}
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")


def write_model_json(name: str, data: Dict[str, Any]) -> None:
    MODELS_DIR.mkdir(parents=True, exist_ok=True)
    path = MODELS_DIR / f"{name}.json"
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


def main() -> None:
    preview_dir: Optional[Path] = None
    for i, arg in enumerate(sys.argv[1:]):
        if arg == "--preview-dir" and i + 2 <= len(sys.argv[1:]):
            preview_dir = Path(sys.argv[i + 2])

    # 1. 產出 4 套客運車廂資產
    gondola_specs = [
        ("gondola_wooden_alpine", "1. WOODEN ALPINE", build_alpine_atlas, build_gondola_wooden_alpine),
        ("gondola_glass_capsule", "2. GLASS CAPSULE", build_glass_capsule_atlas, build_gondola_glass_capsule),
        ("gondola_tech_maglev", "3. TECH MAGLEV", build_tech_maglev_atlas, build_gondola_tech_maglev),
        ("gondola_sakura_pavilion", "4. SAKURA PAVILION", build_sakura_pavilion_atlas, build_gondola_sakura_pavilion),
    ]

    gondola_built: List[Tuple[str, str, Canvas, Dict[str, Any]]] = []
    for name, label, atlas_fn, model_fn in gondola_specs:
        atlas = atlas_fn()
        png_path = TEX_DIR / f"{name}.png"
        png_bytes = write_png(png_path, atlas.width, atlas.height, atlas.pixels)
        model_json = model_fn()
        write_model_json(name, model_json)
        write_item_def(name)
        export_bbmodel(BBMODEL_DIR / f"{name}.bbmodel", name, model_json, png_path, png_bytes, tex_size=64)
        gondola_built.append((name, label, atlas, model_json))
        print(f"[OK] {name}: {len(model_json['elements'])} elements, {len(png_bytes)} bytes PNG + .bbmodel")

    # 2. 產出貨運吊籃（空車 / 載貨共用 cargo_basket.png 64×64 圖集）
    cargo_atlas = build_cargo_atlas()
    cargo_png_path = TEX_DIR / "cargo_basket.png"
    cargo_png_bytes = write_png(cargo_png_path, cargo_atlas.width, cargo_atlas.height, cargo_atlas.pixels)
    cargo_empty_model = build_cargo_basket(loaded=False)
    cargo_loaded_model = build_cargo_basket(loaded=True)
    for cname, cmodel in (("cargo_empty", cargo_empty_model), ("cargo_loaded", cargo_loaded_model)):
        write_model_json(cname, cmodel)
        write_item_def(cname)
        export_bbmodel(BBMODEL_DIR / f"{cname}.bbmodel", cname, cmodel, cargo_png_path, cargo_png_bytes, tex_size=64)
        print(f"[OK] {cname}: {len(cmodel['elements'])} elements + .bbmodel")

    # 3. 產出 7 件套 Slimefun 物品貼圖與模型
    item_icons: List[Tuple[str, str, Canvas, Dict[str, Any]]] = [
        ("station", "STATION", draw_station_icon_32(), build_station_block_model()),
        ("pylon", "PYLON", draw_pylon_icon_32(), build_pylon_block_model()),
        ("call_panel", "CALL PANEL", draw_call_panel_icon_32(), build_call_panel_block_model()),
        ("linker", "LINKER", draw_linker_icon_32(), build_flat_item_model("linker", handheld=True)),
        ("cable_coil", "CABLE COIL", draw_cable_coil_icon_32(), build_flat_item_model("cable_coil", handheld=False)),
        ("gondola_item", "GONDOLA", draw_gondola_item_icon_32(), build_flat_item_model("gondola_item", handheld=False)),
        ("cargo_basket_item", "CARGO BASKET", draw_cargo_basket_item_icon_32(), build_flat_item_model("cargo_basket_item", handheld=False)),
    ]
    for iname, ilabel, icanvas, imodel in item_icons:
        ipng = write_png(TEX_DIR / f"{iname}.png", icanvas.width, icanvas.height, icanvas.pixels)
        write_model_json(iname, imodel)
        write_item_def(iname)
        print(f"[OK] item/{iname}: {len(ipng)} bytes PNG")

    # 4. 產出多角度 3D 預覽圖（若指定 --preview-dir）
    if preview_dir is not None:
        preview_dir.mkdir(parents=True, exist_ok=True)
        # 預覽圖 1：四套客運車廂 2×2 對照圖（每款同時顯示「前側 3/4」與「後側 3/4」雙角度！）
        pw, ph = 320, 320
        pad = 14
        header_h = 34
        sheet1 = Canvas(pad * 3 + (pw * 2) * 2, pad * 3 + (ph + header_h) * 2, hex_rgba("#121720"))
        for idx, (name, label, atlas, mjson) in enumerate(gondola_built):
            col = idx % 2
            row = idx // 2
            bx = pad + col * (pw * 2 + pad)
            by = pad + row * (ph + header_h + pad)
            sheet1.rect(bx, by, pw * 2, header_h, hex_rgba("#1E2634"))
            draw_text(sheet1, bx + 12, by + 10, f"{label}  -  FRONT / REAR", hex_rgba("#F2E6CE"), scale=2)
            front_v = render_model_preview(mjson, atlas, pw, ph, yaw_deg=36, pitch_deg=18, wire_y=21.0, zoom=8.4, center_y=8.2)
            rear_v = render_model_preview(mjson, atlas, pw, ph, yaw_deg=212, pitch_deg=16, wire_y=21.0, zoom=8.4, center_y=8.2)
            blit(sheet1, front_v, bx, by + header_h)
            blit(sheet1, rear_v, bx + pw, by + header_h)
            sheet1.border(bx, by, pw * 2, ph + header_h, hex_rgba("#38465C"), 2)
        p1 = preview_dir / "cableway_gondolas_preview.png"
        write_png(p1, sheet1.width, sheet1.height, sheet1.pixels)
        print(f"[PREVIEW] {p1}")

        # 預覽圖 2：貨運吊籃（空車 vs 滿載 3D）＋ 7 件套物品總覽
        cw, ch = 360, 340
        sheet2 = Canvas(pad * 3 + cw * 2, pad * 3 + ch + header_h + 180, hex_rgba("#121720"))
        # 上排：空車 vs 載貨 3D
        for idx, (lbl, mjson) in enumerate((("CARGO BASKET - EMPTY", cargo_empty_model), ("CARGO BASKET - LOADED", cargo_loaded_model))):
            bx = pad + idx * (cw + pad)
            by = pad
            sheet2.rect(bx, by, cw, header_h, hex_rgba("#1E2634"))
            draw_text(sheet2, bx + 12, by + 10, lbl, hex_rgba("#F2E6CE"), scale=2)
            v = render_model_preview(mjson, cargo_atlas, cw, ch, yaw_deg=38, pitch_deg=20, wire_y=18.5, zoom=10.5, center_y=8.5)
            blit(sheet2, v, bx, by + header_h)
            sheet2.border(bx, by, cw, ch + header_h, hex_rgba("#38465C"), 2)

        # 下排：7 件套物品 32×32 圖示（放大 3× = 96×96）
        iy = pad * 2 + ch + header_h
        box_w = cw * 2 + pad
        sheet2.rect(pad, iy, box_w, 168, hex_rgba("#1A222E"))
        sheet2.border(pad, iy, box_w, 168, hex_rgba("#38465C"), 2)
        draw_text(sheet2, pad + 14, iy + 12, "7 CABLEWAY SLIMEFUN ITEMS  -  JAVA / BEDROCK", hex_rgba("#F2E6CE"), scale=2)
        slot_w = (box_w - 20) // 7
        for i, (iname, ilabel, icanvas, _) in enumerate(item_icons):
            sx = pad + 10 + i * slot_w + (slot_w - 96) // 2
            sy = iy + 40
            sheet2.rect(sx - 4, sy - 4, 104, 104, hex_rgba("#273244"))
            sheet2.border(sx - 4, sy - 4, 104, 104, hex_rgba("#4C5E7A"), 1)
            blit(sheet2, icanvas, sx, sy, scale=3)
            short = ilabel[:10]
            draw_text(sheet2, sx, sy + 108, short, hex_rgba("#CBD5E1"), scale=1)

        p2 = preview_dir / "cableway_cargo_and_items_preview.png"
        write_png(p2, sheet2.width, sheet2.height, sheet2.pixels)
        print(f"[PREVIEW] {p2}")


if __name__ == "__main__":
    main()
