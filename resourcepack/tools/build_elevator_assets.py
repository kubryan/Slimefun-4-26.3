#!/usr/bin/env python3
"""
SFUtilityBridge — 平滑實體電梯（Smooth Entity Elevator）高精細 3D 轎廂建模、
64×64 像素材質圖集、Blockbench (.bbmodel) 與多角度 3D 軟體光柵預覽生成器
（純 Python 標準庫，零外部依賴）。

產出資產：
1. 3 款高辨識度 3D 主題轎廂（50+ 精細幾何元素＋專屬 64×64 圖集＋.bbmodel）：
   - elevator/cabin_walnut_brass    （胡桃木黃銅古典梯：Art Deco 拱門＋指針樓層錶盤＋水晶吊燈＋絲絨長椅）
   - elevator/cabin_panorama_glass  （全景玻璃現代觀光梯：八角切角玻璃艙＋懸浮光環＋全景拱頂天窗＋全息控台）
   - elevator/cabin_copper_freight  （切製銅工業貨梯：斜撐桁架＋外露黃銅齒輪＋雙滑輪組＋壓力錶＋避震彈簧）
2. 4 件 Slimefun 物品 64×64 貼圖與模型（保留供後續強化）：
   - elevator/pulley, elevator/call_panel, elevator/cabin_kit, elevator/wrench

世界座標對齊約定（對應 ElevatorCabinRenderer）：
- 轎廂主體 X/Z 範圍 [-5.0..21.0]（寬 26.0 units），Y 範圍 [-7.0..23.0]（高 30.0 units），中心 (8, 8, 8)。
- 所有元素座標嚴格落在 Minecraft 合法範圍 [-16, 32] 內。
- 正面 +Z（z = 19.2..21.0）保留完整雕飾門框與開放門洞，無縫銜接動態 BlockDisplay 雙開滑門。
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
TEX_DIR = JAVA_ASSETS / "textures" / "item" / "elevator"
ITEMS_DIR = JAVA_ASSETS / "items" / "elevator"
MODELS_DIR = JAVA_ASSETS / "models" / "item" / "elevator"
BBMODEL_DIR = ROOT_DIR / "models" / "elevator"


# =============================================================================
# 1. 像素畫布、混色與 PNG 編碼（純標準庫）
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


def hash_noise(x: int, y: int, seed: int = 0) -> float:
    n = (x * 374761393 + y * 668265263 + seed * 1442695041) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0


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

    def line(self, x0: int, y0: int, x1: int, y1: int, c: RGBA, thickness: int = 1) -> None:
        dx = abs(x1 - x0)
        dy = abs(y1 - y0)
        sx = 1 if x0 < x1 else -1
        sy = 1 if y0 < y1 else -1
        err = dx - dy
        r = max(0, thickness // 2)
        while True:
            if thickness <= 1:
                self.set(x0, y0, c)
            else:
                self.rect(x0 - r, y0 - r, thickness, thickness, c)
            if x0 == x1 and y0 == y1:
                break
            e2 = 2 * err
            if e2 > -dy:
                err -= dy
                x0 += sx
            if e2 < dx:
                err += dx
                y0 += sy

    def circle(self, cx: float, cy: float, r: float, c: RGBA, ring_inner: float = 0.0, overwrite: bool = False) -> None:
        r2 = r * r
        ri2 = ring_inner * ring_inner
        for y in range(int(math.floor(cy - r - 1)), int(math.ceil(cy + r + 2))):
            for x in range(int(math.floor(cx - r - 1)), int(math.ceil(cx + r + 2))):
                d2 = (x + 0.5 - cx) ** 2 + (y + 0.5 - cy) ** 2
                if ri2 <= d2 <= r2:
                    self.set(x, y, c, overwrite=overwrite)


class Atlas64(Canvas):
    """64×64 高密度圖集（4×4 = 16 個 16×16 精繪材質塊，每格佔 UV 4×4）。"""

    def __init__(self) -> None:
        super().__init__(64, 64, (0, 0, 0, 0))

    def tile_wood(
        self, tx: int, ty: int, base: RGBA, grain: RGBA, seam: RGBA,
        vertical: bool = False, trim: Optional[RGBA] = None, seed: int = 1
    ) -> None:
        x0, y0 = tx * 16, ty * 16
        for dy in range(16):
            for dx in range(16):
                n = hash_noise(dx, dy, seed)
                c = shade(base, 0.90 + 0.18 * n)
                along = dy if vertical else dx
                across = dx if vertical else dy
                if across % 4 == 0:
                    c = seam
                elif (along + across * 3) % 7 == 0 and n > 0.35:
                    c = grain
                self.set(x0 + dx, y0 + dy, c, overwrite=True)
        if trim is not None:
            self.border(x0, y0, 16, 16, trim, 1)

    def tile_parquet(self, tx: int, ty: int, c1: RGBA, c2: RGBA, seam: RGBA, border_c: RGBA, seed: int = 9) -> None:
        """人字拼花／幾何鑲嵌木地板"""
        x0, y0 = tx * 16, ty * 16
        for dy in range(16):
            for dx in range(16):
                n = hash_noise(dx, dy, seed)
                block = ((dx // 4) + (dy // 4)) % 2 == 0
                base = c1 if block else c2
                c = shade(base, 0.92 + 0.14 * n)
                if dx % 4 == 0 or dy % 4 == 0:
                    c = seam
                self.set(x0 + dx, y0 + dy, c, overwrite=True)
        self.border(x0, y0, 16, 16, border_c, 1)
        self.border(x0 + 2, y0 + 2, 12, 12, shade(border_c, 1.15), 1)

    def tile_metal(
        self, tx: int, ty: int, base: RGBA, hi: RGBA, lo: RGBA,
        stripe: Optional[RGBA] = None, rivets: bool = False, brushed_v: bool = False, seed: int = 10
    ) -> None:
        x0, y0 = tx * 16, ty * 16
        for dy in range(16):
            for dx in range(16):
                n = hash_noise(dx // (1 if brushed_v else 2), dy // (2 if brushed_v else 1), seed)
                c = shade(base, 0.91 + 0.17 * n)
                if dx == 0 or dy == 0:
                    c = hi
                elif dx == 15 or dy == 15:
                    c = lo
                self.set(x0 + dx, y0 + dy, c, overwrite=True)
        if stripe is not None:
            self.rect(x0 + 1, y0 + 6, 14, 3, stripe)
            self.rect(x0 + 1, y0 + 6, 14, 1, shade(stripe, 1.2))
        if rivets:
            for rx, ry in ((2, 2), (13, 2), (2, 13), (13, 13)):
                self.set(x0 + rx, y0 + ry, hi)
                self.set(x0 + rx, y0 + ry + (1 if ry < 8 else -1), lo)

    def tile_velvet(self, tx: int, ty: int, base: RGBA, hi: RGBA, lo: RGBA, button: RGBA) -> None:
        """古典絲絨拉扣坐墊"""
        x0, y0 = tx * 16, ty * 16
        for dy in range(16):
            for dx in range(16):
                n = hash_noise(dx, dy, 44)
                c = shade(base, 0.90 + 0.16 * n)
                if (dx + dy) % 8 == 0 or (dx - dy) % 8 == 0:
                    c = lo
                self.set(x0 + dx, y0 + dy, c, overwrite=True)
        self.border(x0, y0, 16, 16, lo, 1)
        for bx, by in ((4, 4), (11, 4), (4, 11), (11, 11), (8, 8)):
            self.set(x0 + bx, y0 + by, button)
            self.set(x0 + bx - 1, y0 + by - 1, hi)

    def tile_glass(self, tx: int, ty: int, frame: RGBA, tint: RGBA, glint: RGBA, art_deco: bool = False) -> None:
        x0, y0 = tx * 16, ty * 16
        self.rect(x0, y0, 16, 16, tint, overwrite=True)
        self.border(x0, y0, 16, 16, frame, 1)
        # 細膩清透斜向玻璃高光（低不透明度不搶戲）
        soft_glint = (glint[0], glint[1], glint[2], min(115, glint[3]))
        for i in range(3, 12):
            self.set(x0 + i, y0 + 14 - i, soft_glint)
        if art_deco:
            # 典雅 Art Deco 黃銅細格框（纖細俐落不擋視野）
            self.rect(x0 + 7, y0 + 1, 1, 14, frame)
            self.rect(x0 + 1, y0 + 3, 14, 1, frame)
            self.rect(x0 + 1, y0 + 12, 14, 1, frame)
            for dx, dy in ((2, 2), (13, 2), (2, 13), (13, 13)):
                self.set(x0 + dx, y0 + dy, shade(frame, 1.3))

    def tile_dial(self, tx: int, ty: int, rim: RGBA, face: RGBA, tick: RGBA, needle: RGBA) -> None:
        """復古半圓樓層指針錶盤／工業壓力表"""
        x0, y0 = tx * 16, ty * 16
        self.rect(x0, y0, 16, 16, shade(rim, 0.55), overwrite=True)
        self.circle(x0 + 8, y0 + 8, 7.2, rim)
        self.circle(x0 + 8, y0 + 8, 5.6, face)
        for ang_deg in range(-150, 180, 30):
            rad = math.radians(ang_deg)
            px = int(round(x0 + 8 + math.cos(rad) * 4.5))
            py = int(round(y0 + 8 + math.sin(rad) * 4.5))
            self.set(px, py, tick)
        self.line(x0 + 8, y0 + 8, x0 + 11, y0 + 4, needle)
        self.circle(x0 + 8, y0 + 8, 1.4, rim)

    def tile_gear(self, tx: int, ty: int, tooth: RGBA, hi: RGBA, lo: RGBA, hub: RGBA) -> None:
        """機械齒輪／滑輪滾輪（透明底，呈現真實齒輪輪廓）"""
        x0, y0 = tx * 16, ty * 16
        self.rect(x0, y0, 16, 16, (0, 0, 0, 0), overwrite=True)
        # 8 齒外輪
        for a in range(0, 360, 45):
            rad = math.radians(a)
            gx = int(round(x0 + 8 + math.cos(rad) * 6.5))
            gy = int(round(y0 + 8 + math.sin(rad) * 6.5))
            self.rect(gx - 1, gy - 1, 3, 3, hi if a < 180 else lo)
        self.circle(x0 + 8, y0 + 8, 6.0, tooth)
        self.circle(x0 + 8, y0 + 8, 5.0, hi, ring_inner=4.0)
        self.circle(x0 + 8, y0 + 8, 3.6, (0, 0, 0, 0), overwrite=True)
        # 十字輻條＋中央軸承
        self.rect(x0 + 7, y0 + 3, 2, 10, lo)
        self.rect(x0 + 3, y0 + 7, 10, 2, lo)
        self.circle(x0 + 8, y0 + 8, 2.2, hub)

    def tile_lamp(self, tx: int, ty: int, frame: RGBA, core: RGBA, glow: RGBA) -> None:
        x0, y0 = tx * 16, ty * 16
        self.rect(x0, y0, 16, 16, glow, overwrite=True)
        self.rect(x0 + 3, y0 + 3, 10, 10, core, overwrite=True)
        self.rect(x0 + 5, y0 + 5, 6, 6, hex_rgba("#FFFFFF"), overwrite=True)
        self.border(x0, y0, 16, 16, frame, 2)
        self.border(x0 + 2, y0 + 2, 12, 12, glow, 1)

    def tile_hazard(self, tx: int, ty: int, yellow: RGBA, dark: RGBA, trim: RGBA) -> None:
        x0, y0 = tx * 16, ty * 16
        for dy in range(16):
            for dx in range(16):
                c = yellow if ((dx + dy) // 3) % 2 == 0 else dark
                self.set(x0 + dx, y0 + dy, c, overwrite=True)
        self.border(x0, y0, 16, 16, trim, 1)

    def tile_grate(self, tx: int, ty: int, bar: RGBA, hi: RGBA, bg: RGBA) -> None:
        """工業細格鐵銅護網（通透明快，清晰透視內部蒸氣管與壓力錶）"""
        x0, y0 = tx * 16, ty * 16
        self.rect(x0, y0, 16, 16, bg, overwrite=True)
        self.border(x0, y0, 16, 16, bar, 1)
        for i in (4, 8, 12):
            self.rect(x0 + i, y0 + 1, 1, 14, bar)
            self.rect(x0 + 1, y0 + i, 14, 1, hi)

    def tile_holo_panel(self, tx: int, ty: int, bg: RGBA, frame: RGBA, cyan: RGBA, hi: RGBA) -> None:
        """科幻全息樓層觸控螢幕"""
        x0, y0 = tx * 16, ty * 16
        self.rect(x0, y0, 16, 16, bg, overwrite=True)
        self.border(x0, y0, 16, 16, frame, 2)
        self.rect(x0 + 3, y0 + 3, 10, 3, hi)
        for row in (7, 10, 12):
            self.rect(x0 + 3, y0 + row, 4, 2, cyan)
            self.rect(x0 + 9, y0 + row, 4, 2, shade(cyan, 0.75))


# =============================================================================
# 2. 3 款高質感主題轎廂 64×64 圖集（16 格全利用）
# =============================================================================

def build_walnut_brass_atlas() -> Atlas64:
    """胡桃木黃銅古典梯（Grand Hotel Art Deco）"""
    a = Atlas64()
    walnut = hex_rgba("#5A3621")
    walnut_hi = hex_rgba("#7A4C30")
    walnut_lo = hex_rgba("#2E190E")
    mahogany = hex_rgba("#743E24")
    brass = hex_rgba("#D8A646")
    brass_hi = hex_rgba("#FAE08E")
    brass_lo = hex_rgba("#8A621B")
    burgundy = hex_rgba("#7C1E2B")
    burgundy_hi = hex_rgba("#A83242")
    burgundy_lo = hex_rgba("#4A0E17")
    iron = hex_rgba("#2D323A")
    iron_hi = hex_rgba("#505866")
    iron_lo = hex_rgba("#181B20")

    # Row 0: (0,0)雕花護牆板 (1,0)人字拼花地板 (2,0)雕花木格天花板 (3,0)拉絲黃銅柱／扶手
    a.tile_wood(0, 0, walnut, walnut_hi, walnut_lo, vertical=True, trim=brass_lo, seed=11)
    a.border(2, 2, 12, 12, brass, 1)
    a.border(4, 4, 8, 8, walnut_lo, 1)
    a.rect(6, 6, 4, 4, brass_hi)
    a.tile_parquet(1, 0, mahogany, walnut, walnut_lo, brass_lo, seed=12)
    a.tile_wood(2, 0, walnut_lo, walnut, hex_rgba("#1C0E07"), vertical=False, trim=brass, seed=13)
    a.border(32 + 3, 3, 10, 10, brass_lo, 1)
    a.tile_metal(3, 0, brass, brass_hi, brass_lo, rivets=True, brushed_v=True, seed=14)

    # Row 1: (0,1)深胡桃木雕柱 (1,1)Art Deco 黃銅格花玻璃 (2,1)水晶暖白吊燈 (3,1)鑄鐵機械鋼索座
    a.tile_wood(0, 1, walnut_lo, walnut_hi, hex_rgba("#1C0E07"), vertical=True, trim=brass, seed=15)
    a.rect(6, 16 + 1, 4, 14, brass_lo)
    a.rect(7, 16 + 1, 2, 14, brass_hi)
    a.tile_glass(1, 1, brass, hex_rgba("#E4F2F8", 88), hex_rgba("#FFF9E0", 195), art_deco=True)
    a.tile_lamp(2, 1, brass_lo, hex_rgba("#FFFBE6"), hex_rgba("#F7CE68"))
    a.tile_metal(3, 1, iron, iron_hi, iron_lo, rivets=True, seed=16)

    # Row 2: (0,2)黃銅雕花門眉／踢腳線 (1,2)酒紅絲絨拉扣坐墊 (2,2)復古半圓指針樓層錶盤 (3,2)黃銅滑輪齒輪
    a.tile_metal(0, 2, brass, brass_hi, brass_lo, stripe=brass_hi, seed=17)
    a.tile_velvet(1, 2, burgundy, burgundy_hi, burgundy_lo, brass_hi)
    a.tile_dial(2, 2, brass, hex_rgba("#F7EED7"), walnut_lo, hex_rgba("#B82525"))
    a.tile_gear(3, 2, brass, brass_hi, brass_lo, iron)

    # Row 3: (0,3)車內黃銅按鈕控盤 (1,3)底盤深木包鐵 (2,3)暖金水晶燈穗 (3,3)黃銅鏤空柵欄
    a.tile_holo_panel(0, 3, walnut_lo, brass, brass_hi, hex_rgba("#FFF3C2"))
    a.tile_wood(1, 3, walnut_lo, walnut, iron_lo, vertical=False, trim=iron_hi, seed=18)
    a.tile_lamp(2, 3, brass, hex_rgba("#FFFFFF"), hex_rgba("#FFE599"))
    a.tile_grate(3, 3, brass_lo, brass_hi, (0, 0, 0, 0))
    return a


def build_panorama_glass_atlas() -> Atlas64:
    """全景玻璃現代觀光梯（Futuristic Observation Capsule）"""
    a = Atlas64()
    white = hex_rgba("#EDF3F9")
    white_hi = hex_rgba("#FFFFFF")
    white_lo = hex_rgba("#BAC7D6")
    titanium = hex_rgba("#8E9EAE")
    titanium_hi = hex_rgba("#C8D4E0")
    titanium_lo = hex_rgba("#526070")
    navy = hex_rgba("#1E3E66")
    navy_hi = hex_rgba("#31639E")
    cyan = hex_rgba("#3CEEFF")
    cyan_core = hex_rgba("#E0FFFF")

    # Row 0: (0,0)航空白鋁護板＋海藍線 (1,0)石英防滑菱格甲板 (2,0)銀白拱頂肋骨 (3,0)冷青 LED 光帶
    a.tile_metal(0, 0, white, white_hi, white_lo, stripe=navy_hi, seed=21)
    a.tile_metal(1, 0, hex_rgba("#E3ECF5"), white_hi, white_lo, seed=22)
    for dy in range(2, 15, 4):
        for dx in range(2, 15, 4):
            a.rect(16 + dx, dy, 2, 2, titanium)
    a.tile_metal(2, 0, titanium, titanium_hi, titanium_lo, rivets=True, seed=23)
    a.tile_metal(3, 0, cyan, cyan_core, hex_rgba("#158AA8"), seed=24)

    # Row 1: (0,1)八角拉絲鈦銀肋柱（縱向細青藍光線） (1,1)超清冰藍全景玻璃 (2,1)懸浮冷白光環燈 (3,1)磁浮藍鋼索耦合頭
    a.tile_metal(0, 1, titanium, titanium_hi, titanium_lo, brushed_v=True, seed=25)
    a.rect(7, 16 + 1, 2, 14, cyan)
    a.tile_glass(1, 1, titanium_hi, hex_rgba("#9EEBFF", 52), hex_rgba("#FFFFFF", 110), art_deco=False)
    a.tile_lamp(2, 1, titanium_lo, cyan_core, cyan)
    a.tile_metal(3, 1, navy, navy_hi, hex_rgba("#112640"), stripe=cyan, rivets=True, seed=26)

    # Row 2: (0,2)銀白藍光門框 (1,2)冰藍現代皮質長椅 (2,2)全息數位儀表盤 (3,2)銀青磁浮感應環
    a.tile_metal(0, 2, white, white_hi, titanium_lo, stripe=cyan, seed=27)
    a.tile_velvet(1, 2, hex_rgba("#2B6CB0"), hex_rgba("#52A0E8"), navy, cyan_core)
    a.tile_holo_panel(2, 2, hex_rgba("#0E2233"), titanium_hi, cyan, cyan_core)
    a.tile_gear(3, 2, titanium_hi, cyan, titanium_lo, navy)

    # Row 3: (0,3)天窗微藍穹頂玻璃 (1,3)深海藍減震底盤 (2,3)LED 呼吸白藍光塊 (3,3)透明欄杆玻璃
    a.tile_glass(0, 3, white_lo, hex_rgba("#C2F5FF", 78), hex_rgba("#FFFFFF", 200), art_deco=False)
    a.tile_metal(1, 3, hex_rgba("#233245"), titanium, hex_rgba("#121B26"), stripe=cyan, seed=28)
    a.tile_lamp(2, 3, navy, hex_rgba("#FFFFFF"), cyan)
    a.tile_glass(3, 3, cyan, hex_rgba("#7CE4FF", 70), hex_rgba("#FFFFFF", 180), art_deco=False)
    return a


def build_copper_freight_atlas() -> Atlas64:
    """切製銅工業貨梯（Create / Steampunk Heavy Industrial）"""
    a = Atlas64()
    slate = hex_rgba("#323740")
    slate_hi = hex_rgba("#4F5765")
    slate_lo = hex_rgba("#1A1D22")
    copper = hex_rgba("#C26742")
    copper_hi = hex_rgba("#E89268")
    copper_lo = hex_rgba("#7A3A1E")
    verdigris = hex_rgba("#4BA38E")
    brass = hex_rgba("#D9A642")
    brass_hi = hex_rgba("#FCE18A")
    amber = hex_rgba("#F5B82E")

    # Row 0: (0,0)深板岩鉚釘裝甲板 (1,0)花紋防滑重載鋼板地台 (2,0)切製銅鉚釘頂板 (3,0)切製銅護欄＋銅綠條紋
    a.tile_metal(0, 0, slate, slate_hi, slate_lo, rivets=True, seed=31)
    a.tile_metal(1, 0, slate, slate_hi, slate_lo, seed=32)
    for dy in range(2, 14, 3):
        for dx in range(2, 14, 3):
            a.set(16 + dx, dy, slate_hi)
            a.set(16 + dx + 1, dy + 1, slate_lo)
    a.tile_metal(2, 0, copper, copper_hi, copper_lo, rivets=True, seed=33)
    a.tile_metal(3, 0, copper, copper_hi, copper_lo, stripe=verdigris, rivets=True, seed=34)

    # Row 1: (0,1)黑鐵工字桁架柱 (1,1)鏤空工業菱形鐵銅護網 (2,1)暖橘工業籠燈 (3,1)重型鋼索軸承箱
    a.tile_metal(0, 1, slate_lo, slate_hi, hex_rgba("#101216"), rivets=True, brushed_v=True, seed=35)
    a.tile_grate(1, 1, copper_lo, copper_hi, hex_rgba("#1A1D22", 36))
    a.tile_lamp(2, 1, slate_lo, hex_rgba("#FFF2C2"), amber)
    a.tile_metal(3, 1, slate_hi, copper_hi, slate_lo, rivets=True, seed=36)

    # Row 2: (0,2)黃黑斜紋工業警示帶 (1,2)實木工地工具箱／折疊椅 (2,2)蒸氣壓力錶盤 (3,2)外露大黃銅齒輪／滑輪
    a.tile_hazard(0, 2, amber, slate_lo, copper_lo)
    a.tile_wood(1, 2, hex_rgba("#754B2A"), hex_rgba("#94633B"), hex_rgba("#452A15"), vertical=False, trim=slate_lo, seed=37)
    a.tile_dial(2, 2, copper, hex_rgba("#EFE7D4"), slate_lo, hex_rgba("#D63024"))
    a.tile_gear(3, 2, brass, brass_hi, copper_lo, slate_lo)

    # Row 3: (0,3)工業紅銅拉桿控盒 (1,3)銅綠氧化底樑 (2,3)避震彈簧線圈 (3,3)黃銅蒸汽導管
    a.tile_holo_panel(0, 3, slate_lo, copper, amber, hex_rgba("#FFF0A6"))
    a.tile_metal(1, 3, verdigris, hex_rgba("#78C7B4"), hex_rgba("#2D6B5D"), rivets=True, seed=38)
    # 避震彈簧
    a.rect(32, 48, 16, 16, (0, 0, 0, 0), overwrite=True)
    for y in range(49, 63, 3):
        a.rect(34, y, 12, 2, slate_hi)
        a.rect(34, y + 1, 12, 1, copper_hi)
    a.tile_metal(3, 3, brass, brass_hi, copper_lo, brushed_v=True, seed=39)
    return a


# =============================================================================
# 3. 3 款高辨識度 3D 轎廂建模（正面 +Z 留空配合動態雙開滑門）
# =============================================================================

def tile_uv(tx: int, ty: int, pad: float = 0.06) -> List[float]:
    return [tx * 4.0 + pad, ty * 4.0 + pad, (tx + 1) * 4.0 - pad, (ty + 1) * 4.0 - pad]


def make_box(
    name: str,
    x0: float, y0: float, z0: float,
    x1: float, y1: float, z1: float,
    face_tiles: Any,
    rotation: Optional[Dict[str, Any]] = None,
) -> Dict[str, Any]:
    faces: Dict[str, Any] = {}
    for f in ("north", "south", "east", "west", "up", "down"):
        if isinstance(face_tiles, tuple):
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


def cabin_display_transforms() -> Dict[str, Any]:
    return {
        "gui": {"rotation": [22, 145, 0], "translation": [0, -0.5, 0], "scale": [0.30, 0.30, 0.30]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2.0, 0], "scale": [0.20, 0.20, 0.20]},
        "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [1.0, 1.0, 1.0]},
        "thirdperson_righthand": {"rotation": [65, 45, 0], "translation": [0, 1.5, 0], "scale": [0.22, 0.22, 0.22]},
        "firstperson_righthand": {"rotation": [0, 135, 0], "translation": [0, 0, 0], "scale": [0.22, 0.22, 0.22]},
    }


def build_cabin_walnut_brass() -> Dict[str, Any]:
    """主題 1：胡桃木黃銅古典梯 — Art Deco 拱形黃銅門眉、指針錶盤、水晶吊燈、酒紅絲絨長椅"""
    el: List[Dict[str, Any]] = []

    # 1. 階梯式胡桃木黃銅底座＋人字拼花地板＋底部鑄鐵防震托樑
    el.append(make_box("plinth_lower", -4.6, -7.6, -4.6, 20.6, -6.8, 20.6, (1, 3)))
    el.append(make_box("cabin_floor", -5.0, -6.8, -5.0, 21.0, -5.4, 21.0,
                       {"up": (1, 0), "down": (1, 3), "default": (0, 2)}))
    el.append(make_box("brass_kickplate_b", -5.1, -6.6, -5.1, 21.1, -5.7, -4.7, (0, 2)))
    el.append(make_box("brass_kickplate_l", -5.1, -6.6, -4.8, -4.7, -5.7, 20.8, (0, 2)))
    el.append(make_box("brass_kickplate_r", 20.7, -6.6, -4.8, 21.1, -5.7, 20.8, (0, 2)))
    el.append(make_box("door_threshold", -4.6, -5.5, 19.6, 20.6, -5.1, 21.2, (0, 2)))

    # 2. 四角古典雕花柱＋黃銅柱礎與柱頭
    for ix, px in enumerate((-5.0, 19.0)):
        for iz, pz in enumerate((-5.0, 19.0)):
            el.append(make_box(f"pillar_base_{ix}_{iz}", px - 0.2, -5.4, pz - 0.2, px + 2.2, -3.6, pz + 2.2, (3, 0)))
            el.append(make_box(f"pillar_shaft_{ix}_{iz}", px, -3.6, pz, px + 2.0, 19.6, pz + 2.0, (0, 1)))
            el.append(make_box(f"pillar_cap_{ix}_{iz}", px - 0.3, 19.6, pz - 0.3, px + 2.3, 21.2, pz + 2.3, (3, 0)))

    # 3. 三面典雅護牆＋黃銅腰線＋Art Deco 彩格觀景窗＋室內黃銅中柱
    # 後牆 (-Z)
    el.append(make_box("wall_back_lo", -3.0, -5.4, -4.9, 19.0, 5.2, -3.7, (0, 0)))
    el.append(make_box("wall_back_dado", -3.2, 5.0, -5.1, 19.2, 5.9, -3.4, (0, 2)))
    el.append(make_box("wall_back_glass_l", -3.0, 5.9, -4.5, 7.2, 19.6, -4.1, (1, 1)))
    el.append(make_box("wall_back_glass_r", 8.8, 5.9, -4.5, 19.0, 19.6, -4.1, (1, 1)))
    el.append(make_box("wall_back_center_col", 7.2, -5.4, -5.0, 8.8, 21.0, -3.6, (3, 0)))
    # 左牆 (-X)
    el.append(make_box("wall_left_lo", -4.9, -5.4, -3.0, -3.7, 5.2, 19.0, (0, 0)))
    el.append(make_box("wall_left_dado", -5.1, 5.0, -3.2, -3.4, 5.9, 19.2, (0, 2)))
    el.append(make_box("wall_left_glass", -4.5, 5.9, -3.0, -4.1, 19.6, 19.0, (1, 1)))
    el.append(make_box("wall_left_mullion", -4.8, 5.9, 7.4, -3.8, 19.6, 8.6, (3, 0)))
    # 右牆 (+X)
    el.append(make_box("wall_right_lo", 19.7, -5.4, -3.0, 20.9, 5.2, 19.0, (0, 0)))
    el.append(make_box("wall_right_dado", 19.4, 5.0, -3.2, 21.1, 5.9, 19.2, (0, 2)))
    el.append(make_box("wall_right_glass", 20.1, 5.9, -3.0, 20.5, 19.6, 19.0, (1, 1)))
    el.append(make_box("wall_right_mullion", 19.8, 5.9, 7.4, 20.8, 19.6, 8.6, (3, 0)))

    # 4. 正面（+Z）Art Deco 黃銅拱形門眉＋復古半圓指針式樓層錶盤（門洞保持暢通！）
    el.append(make_box("door_lintel_main", -3.0, 19.6, 19.2, 19.0, 21.2, 21.2, (0, 2)))
    el.append(make_box("arch_corner_l", -3.0, 18.5, 19.5, -0.4, 19.7, 20.9, (3, 0),
                       rotation={"origin": [-3.0, 19.6, 20.2], "axis": "z", "angle": -22.5}))
    el.append(make_box("arch_corner_r", 16.4, 18.5, 19.5, 19.0, 19.7, 20.9, (3, 0),
                       rotation={"origin": [19.0, 19.6, 20.2], "axis": "z", "angle": 22.5}))
    # 復古圓形指針樓層錶盤（門眉正上方突出立體感！）
    el.append(make_box("dial_housing", 4.8, 20.6, 20.2, 11.2, 24.4, 21.7,
                       {"south": (2, 2), "north": (3, 0), "default": (0, 2)}))
    el.append(make_box("dial_crest", 6.2, 24.4, 20.4, 9.8, 25.4, 21.4, (3, 0)))

    # 5. 豪華內裝：靠後牆酒紅絲絨拉扣長椅＋兩側黃銅扶手＋車內黃銅樓層按鈕盒
    el.append(make_box("bench_wood_base", -1.4, -5.4, -3.6, 17.4, -2.4, 0.4, (0, 0)))
    el.append(make_box("bench_velvet_seat", -1.2, -2.4, -3.4, 17.2, -1.0, 0.6, (1, 2)))
    el.append(make_box("bench_velvet_back", -1.2, -1.0, -3.6, 17.2, 3.8, -2.4, (1, 2)))
    el.append(make_box("bench_arm_l", -1.8, -2.4, -3.4, -0.8, 0.8, 0.6, (3, 0)))
    el.append(make_box("bench_arm_r", 16.8, -2.4, -3.4, 17.8, 0.8, 0.6, (3, 0)))
    # 左右黃銅扶手與支座
    el.append(make_box("handrail_l", -3.4, 4.2, 0.8, -2.6, 5.0, 18.0, (3, 0)))
    el.append(make_box("handrail_r", 18.6, 4.2, 0.8, 19.4, 5.0, 18.0, (3, 0)))
    # 車內右側古典黃銅按鈕箱
    el.append(make_box("cabin_ctrl_box", 18.4, 5.8, 15.8, 19.6, 11.4, 18.6,
                       {"west": (0, 3), "south": (0, 3), "default": (3, 0)}))

    # 6. 華麗多層階梯頂冠＋中央暖白水晶吊燈（主燈＋4 枝燭臂）
    el.append(make_box("ceiling_tray", -5.2, 21.0, -5.2, 21.2, 22.4, 21.2,
                       {"up": (2, 0), "down": (2, 0), "default": (0, 2)}))
    el.append(make_box("roof_dome_tier", -2.4, 22.4, -2.4, 18.4, 23.6, 18.4,
                       {"up": (2, 0), "default": (3, 0)}))
    # 屋頂四周鏤空黃銅皇冠欄杆
    el.append(make_box("crown_rail_b", -4.6, 22.4, -4.8, 20.6, 24.4, -4.3, (3, 3)))
    el.append(make_box("crown_rail_l", -4.8, 22.4, -4.6, -4.3, 24.4, 20.6, (3, 3)))
    el.append(make_box("crown_rail_r", 20.3, 22.4, -4.6, 20.8, 24.4, 20.6, (3, 3)))
    # 室內歐風水晶吊燈（位置微降使門外一眼可見暖金水晶光澤）
    el.append(make_box("chand_stem", 7.3, 17.6, 7.3, 8.7, 21.2, 8.7, (3, 0)))
    el.append(make_box("chand_core", 5.8, 14.4, 5.8, 10.2, 17.8, 10.2, (2, 1)))
    el.append(make_box("chand_finial", 7.0, 13.2, 7.0, 9.0, 14.5, 9.0, (2, 3)))
    for ax, az in ((3.8, 7.2), (10.6, 7.2), (7.2, 3.8), (7.2, 10.6)):
        el.append(make_box(f"chand_bulb_{int(ax)}_{int(az)}", ax, 16.2, az, ax + 1.6, 18.2, az + 1.6, (2, 3)))
    el.append(make_box("chand_bar_x", 4.2, 15.8, 7.5, 11.8, 16.5, 8.5, (3, 0)))
    el.append(make_box("chand_bar_z", 7.5, 15.8, 4.2, 8.5, 16.5, 11.8, (3, 0)))

    # 7. 頂部中央黃銅鑄鐵雙滑輪鋼索掛座
    el.append(make_box("hitch_base", 4.4, 23.6, 4.4, 11.6, 24.6, 11.6, (3, 1)))
    el.append(make_box("hitch_wheel_l", 6.2, 24.4, 5.6, 7.4, 27.4, 10.4, (3, 2)))
    el.append(make_box("hitch_wheel_r", 8.6, 24.4, 5.6, 9.8, 27.4, 10.4, (3, 2)))
    el.append(make_box("hitch_axle", 5.6, 25.4, 7.3, 10.4, 26.4, 8.7, (3, 0)))

    return {
        "textures": {
            "0": "sfutilitybridge:item/elevator/cabin_walnut_brass",
            "particle": "sfutilitybridge:item/elevator/cabin_walnut_brass",
        },
        "elements": el,
        "display": cabin_display_transforms(),
    }


def build_cabin_panorama_glass() -> Dict[str, Any]:
    """主題 2：全景玻璃現代觀光梯 — 八角切角玻璃膠囊、底部懸浮青藍光環、拱頂玻璃天窗、全息控制柱"""
    el: List[Dict[str, Any]] = []

    # 1. 流線斜收底部引擎底盤＋青藍懸浮光環（超有未來感！）
    el.append(make_box("under_pod", -1.5, -8.2, -1.5, 17.5, -6.8, 17.5, (1, 3)))
    el.append(make_box("under_glow_ring_f", -2.8, -7.8, 17.2, 18.8, -7.0, 18.4, (3, 0)))
    el.append(make_box("under_glow_ring_b", -2.8, -7.8, -2.4, 18.8, -7.0, -1.2, (3, 0)))
    el.append(make_box("under_glow_ring_l", -2.4, -7.8, -1.4, -1.2, -7.0, 17.4, (3, 0)))
    el.append(make_box("under_glow_ring_r", 17.2, -7.8, -1.4, 18.4, -7.0, 17.4, (3, 0)))
    # 主甲板（石英防滑地板）
    el.append(make_box("cabin_deck", -4.8, -6.8, -4.8, 20.8, -5.4, 20.8,
                       {"up": (1, 0), "down": (1, 3), "default": (0, 2)}))
    # 底部四面 22.5° 流線內收裙邊
    el.append(make_box("skirt_b", -3.4, -7.4, -5.0, 19.4, -5.2, -3.6, (0, 0),
                       rotation={"origin": [8, -5.4, -4.4], "axis": "x", "angle": 22.5}))
    el.append(make_box("skirt_l", -5.0, -7.4, -3.4, -3.6, -5.2, 19.4, (0, 0),
                       rotation={"origin": [-4.4, -5.4, 8], "axis": "z", "angle": 22.5}))
    el.append(make_box("skirt_r", 19.6, -7.4, -3.4, 21.0, -5.2, 19.4, (0, 0),
                       rotation={"origin": [20.4, -5.4, 8], "axis": "z", "angle": -22.5}))
    el.append(make_box("door_threshold", -4.2, -5.5, 19.6, 20.2, -5.1, 21.1, (0, 2)))

    # 2. 45° 斜切八角鈦銀骨架肋柱＋青藍垂直 LED 燈柱
    for idx, (cx, cz) in enumerate(((-4.0, -4.0), (20.0, -4.0), (-4.0, 20.0), (20.0, 20.0))):
        el.append(make_box(f"oct_rib_{idx}", cx - 1.1, -5.4, cz - 1.1, cx + 1.1, 20.8, cz + 1.1, (0, 1),
                           rotation={"origin": [cx, 7.5, cz], "axis": "y", "angle": 45}))
    # 四條內側冷白青藍光條
    for idx, (lx, lz) in enumerate(((-3.1, -3.1), (18.4, -3.1), (-3.1, 18.4), (18.4, 18.4))):
        el.append(make_box(f"led_bar_{idx}", lx, -4.6, lz, lx + 0.7, 20.2, lz + 0.7, (3, 0)))

    # 3. 270° 超大全景無框落地玻璃（底邊僅極低白鋁踢腳帶，視野最大！）
    el.append(make_box("base_lip_b", -3.0, -5.4, -4.9, 19.0, -3.4, -4.0, (0, 0)))
    el.append(make_box("base_lip_l", -4.9, -5.4, -3.0, -4.0, -3.4, 19.0, (0, 0)))
    el.append(make_box("base_lip_r", 20.0, -5.4, -3.0, 20.9, -3.4, 19.0, (0, 0)))
    el.append(make_box("pano_glass_b", -3.0, -3.4, -4.6, 19.0, 20.4, -4.2, (1, 1)))
    el.append(make_box("pano_glass_l", -4.6, -3.4, -3.0, -4.2, 20.4, 19.0, (1, 1)))
    el.append(make_box("pano_glass_r", 20.2, -3.4, -3.0, 20.6, 20.4, 19.0, (1, 1)))
    # 細緻透明玻璃內扶手
    el.append(make_box("glass_rail_b", -2.4, 3.6, -3.6, 18.4, 4.3, -2.9, (0, 2)))
    el.append(make_box("glass_rail_l", -3.6, 3.6, -2.2, -2.9, 4.3, 18.0, (0, 2)))
    el.append(make_box("glass_rail_r", 18.9, 3.6, -2.2, 19.6, 4.3, 18.0, (0, 2)))

    # 4. 正面門楣＋現代流光狀態燈帶（正面開口留給雙開滑門）
    el.append(make_box("front_lintel", -3.2, 19.6, 19.4, 19.2, 21.0, 21.1, (0, 2)))
    el.append(make_box("front_led_accent", -1.0, 20.1, 20.8, 17.0, 20.7, 21.4, (3, 0)))

    # 5. 現代內裝：懸浮式冰藍極簡長椅＋右側科幻全息觸控操作柱
    el.append(make_box("float_bench_leg_l", 0.5, -5.4, -3.0, 2.0, -2.4, -1.5, (2, 0)))
    el.append(make_box("float_bench_leg_r", 14.0, -5.4, -3.0, 15.5, -2.4, -1.5, (2, 0)))
    el.append(make_box("float_bench_pad", -0.8, -2.4, -3.4, 16.8, -1.2, 0.2, (1, 2)))
    # 全息觸控柱（斜面 22.5° 螢幕）
    el.append(make_box("holo_stand", 16.6, -5.4, 15.6, 18.6, 5.2, 17.6, (2, 0)))
    el.append(make_box("holo_screen", 16.0, 5.0, 15.0, 19.0, 10.6, 16.4,
                       {"west": (2, 2), "south": (2, 2), "north": (2, 2), "default": (3, 1)},
                       rotation={"origin": [17.5, 5.2, 16.2], "axis": "x", "angle": -22.5}))

    # 6. 流線八角拱頂天窗（22.5° 斜面穹頂＋全景玻璃天窗＋懸浮冷白光環頂燈）
    el.append(make_box("roof_ring_b", -4.6, 20.4, -4.8, 20.6, 21.6, -2.6, (2, 0)))
    el.append(make_box("roof_ring_f", -4.6, 20.4, 18.6, 20.6, 21.6, 20.8, (2, 0)))
    el.append(make_box("roof_ring_l", -4.8, 20.4, -2.6, -2.6, 21.6, 18.6, (2, 0)))
    el.append(make_box("roof_ring_r", 18.6, 20.4, -2.6, 20.8, 21.6, 18.6, (2, 0)))

    el.append(make_box("dome_slope_b", 0.6, 21.0, -3.2, 15.4, 22.2, 1.6, (2, 0),
                       rotation={"origin": [8, 21.2, -2.8], "axis": "x", "angle": -22.5}))
    el.append(make_box("dome_slope_f", 0.6, 21.0, 14.4, 15.4, 22.2, 19.2, (2, 0),
                       rotation={"origin": [8, 21.2, 18.8], "axis": "x", "angle": 22.5}))
    el.append(make_box("dome_slope_l", -3.2, 21.0, 0.6, 1.6, 22.2, 15.4, (2, 0),
                       rotation={"origin": [-2.8, 21.2, 8], "axis": "z", "angle": 22.5}))
    el.append(make_box("dome_slope_r", 14.4, 21.0, 0.6, 19.2, 22.2, 15.4, (2, 0),
                       rotation={"origin": [18.8, 21.2, 8], "axis": "z", "angle": -22.5}))
    # 中央全景玻璃天窗＋車內懸浮光環
    el.append(make_box("skylight_pane", 1.2, 22.8, 1.2, 14.8, 23.4, 14.8, (0, 3)))
    el.append(make_box("halo_light_n", 3.6, 19.8, 3.6, 12.4, 20.6, 4.6, (2, 1)))
    el.append(make_box("halo_light_s", 3.6, 19.8, 11.4, 12.4, 20.6, 12.4, (2, 1)))
    el.append(make_box("halo_light_w", 3.6, 19.8, 4.6, 4.6, 20.6, 11.4, (2, 1)))
    el.append(make_box("halo_light_e", 11.4, 19.8, 4.6, 12.4, 20.6, 11.4, (2, 1)))

    # 7. 頂部航空磁浮鋼索耦合器
    el.append(make_box("coupler_hub", 5.0, 23.2, 5.0, 11.0, 24.4, 11.0, (3, 1)))
    el.append(make_box("coupler_glow", 5.8, 24.4, 5.8, 10.2, 25.2, 10.2, (3, 0)))
    el.append(make_box("coupler_cap", 6.5, 25.2, 6.5, 9.5, 26.6, 9.5, (3, 1)))

    return {
        "textures": {
            "0": "sfutilitybridge:item/elevator/cabin_panorama_glass",
            "particle": "sfutilitybridge:item/elevator/cabin_panorama_glass",
        },
        "elements": el,
        "display": cabin_display_transforms(),
    }


def build_cabin_copper_freight() -> Dict[str, Any]:
    """主題 3：切製銅工業貨梯 — 斜撐工字桁架、外露大黃銅齒輪、雙滑輪鋼索組、避震彈簧、壓力錶"""
    el: List[Dict[str, Any]] = []

    # 1. 重載花紋鋼板底盤＋四角避震彈簧組＋黃黑警示防撞槓
    el.append(make_box("freight_deck", -5.0, -6.8, -5.0, 21.0, -5.4, 21.0,
                       {"up": (1, 0), "down": (0, 1), "default": (0, 2)}))
    for ix, sx in enumerate((-4.2, 17.6)):
        for iz, sz in enumerate((-4.2, 17.6)):
            el.append(make_box(f"shock_spring_{ix}_{iz}", sx, -8.4, sz, sx + 2.6, -6.8, sz + 2.6, (2, 3)))
    el.append(make_box("hazard_bumper_b", -5.2, -6.6, -5.3, 21.2, -4.4, -4.4, (0, 2)))
    el.append(make_box("hazard_bumper_l", -5.3, -6.6, -4.6, -4.4, -4.4, 20.6, (0, 2)))
    el.append(make_box("hazard_bumper_r", 20.4, -6.6, -4.6, 21.3, -4.4, 20.6, (0, 2)))
    el.append(make_box("door_threshold", -4.6, -5.5, 19.6, 20.6, -5.0, 21.2, (0, 2)))

    # 2. 四角重型鉚釘黑鐵工字立柱＋銅綠強化包角
    for ix, px in enumerate((-5.0, 19.0)):
        for iz, pz in enumerate((-5.0, 19.0)):
            el.append(make_box(f"girder_col_{ix}_{iz}", px, -5.4, pz, px + 2.0, 21.4, pz + 2.0, (0, 1)))
            el.append(make_box(f"copper_collar_lo_{ix}_{iz}", px - 0.2, 4.4, pz - 0.2, px + 2.2, 6.2, pz + 2.2, (3, 0)))
            el.append(make_box(f"copper_collar_hi_{ix}_{iz}", px - 0.2, 18.8, pz - 0.2, px + 2.2, 20.6, pz + 2.2, (1, 3)))

    # 3. 三面工業結構：深板岩鉚釘下牆＋鏤空銅鐵菱格網＋切製銅防撞橫槓＋斜撐桁架
    # 後牆 (-Z)
    el.append(make_box("back_plate_lo", -3.0, -4.4, -4.9, 19.0, 5.2, -3.9, (0, 0)))
    el.append(make_box("back_grate_hi", -3.0, 5.2, -4.6, 19.0, 20.8, -4.1, (1, 1)))
    el.append(make_box("back_rail", -3.2, 4.8, -3.8, 19.2, 6.2, -2.6, (3, 0)))
    # 後牆蒸氣銅管與壓力錶！
    el.append(make_box("steam_pipe_v", 13.8, -4.4, -3.8, 15.2, 20.6, -2.6, (3, 3)))
    el.append(make_box("pressure_gauge", 12.6, 10.6, -3.9, 16.4, 14.4, -2.2,
                       {"south": (2, 2), "north": (2, 2), "default": (3, 0)}))
    # 左牆 (-X) 與右牆 (+X)
    el.append(make_box("left_plate_lo", -4.9, -4.4, -3.0, -3.9, 5.2, 19.0, (0, 0)))
    el.append(make_box("left_grate_hi", -4.6, 5.2, -3.0, -4.1, 20.8, 19.0, (1, 1)))
    el.append(make_box("left_rail", -3.8, 4.8, -3.0, -2.6, 6.2, 19.0, (3, 0)))

    el.append(make_box("right_plate_lo", 19.9, -4.4, -3.0, 20.9, 5.2, 19.0, (0, 0)))
    el.append(make_box("right_grate_hi", 20.1, 5.2, -3.0, 20.6, 20.8, 19.0, (1, 1)))
    el.append(make_box("right_rail", 18.6, 4.8, -3.0, 19.8, 6.2, 19.0, (3, 0)))

    # 左右外側斜撐桁架（±22.5° Create 重工機械感！）
    el.append(make_box("truss_l_a", -5.2, 5.4, 1.0, -4.4, 20.2, 2.4, (0, 1),
                       rotation={"origin": [-4.8, 12.8, 8.0], "axis": "x", "angle": 22.5}))
    el.append(make_box("truss_l_b", -5.2, 5.4, 13.6, -4.4, 20.2, 15.0, (0, 1),
                       rotation={"origin": [-4.8, 12.8, 8.0], "axis": "x", "angle": -22.5}))
    el.append(make_box("truss_r_a", 20.4, 5.4, 1.0, 21.2, 20.2, 2.4, (0, 1),
                       rotation={"origin": [20.8, 12.8, 8.0], "axis": "x", "angle": 22.5}))
    el.append(make_box("truss_r_b", 20.4, 5.4, 13.6, 21.2, 20.2, 15.0, (0, 1),
                       rotation={"origin": [20.8, 12.8, 8.0], "axis": "x", "angle": -22.5}))

    # 左右外側外露大型黃銅齒輪組（略微外移與桁架立體分層！）
    el.append(make_box("side_gear_l", -6.1, 14.6, 4.6, -4.9, 21.4, 11.4, (3, 2)))
    el.append(make_box("side_gear_r", 20.9, 14.6, 4.6, 22.1, 21.4, 11.4, (3, 2)))

    # 4. 正面重型切製銅門楣＋工業拉桿控盒
    el.append(make_box("front_lintel", -3.2, 19.6, 19.2, 19.2, 21.4, 21.2, (2, 0)))
    el.append(make_box("front_hazard_strip", -2.4, 21.0, 20.4, 18.4, 22.2, 21.4, (0, 2)))
    el.append(make_box("industrial_ctrl", 17.6, 5.6, 15.8, 19.2, 11.2, 18.4,
                       {"west": (0, 3), "south": (0, 3), "default": (3, 1)}))

    # 5. 車內實木工具貨物箱（貼後角不擋乘客）
    el.append(make_box("tool_crate", -3.2, -5.4, -3.4, 2.2, -0.4, 1.4, (1, 2)))
    el.append(make_box("crate_strap", -3.3, -3.2, -3.5, 2.3, -2.4, 1.5, (0, 1)))

    # 6. 重型切製銅桁架頂蓋＋雙工業暖橘籠燈＋大型雙滑輪鋼索組
    el.append(make_box("freight_roof", -5.0, 21.4, -5.0, 21.0, 22.8, 21.0,
                       {"up": (2, 0), "down": (0, 0), "default": (3, 0)}))
    el.append(make_box("roof_beam_x", -5.4, 22.6, 6.4, 21.4, 24.0, 9.6, (0, 1)))
    el.append(make_box("roof_beam_z", 6.4, 22.6, -5.4, 9.6, 24.0, 21.4, (0, 1)))
    # 雙工業暖光籠燈
    el.append(make_box("cage_lamp_l", 0.6, 19.2, 5.8, 4.8, 21.4, 10.2, (2, 1)))
    el.append(make_box("cage_lamp_r", 11.2, 19.2, 5.8, 15.4, 21.4, 10.2, (2, 1)))
    # 頂部巨型雙滑輪捲揚頭
    el.append(make_box("pulley_frame_l", 4.6, 23.6, 5.4, 5.8, 28.4, 10.6, (3, 1)))
    el.append(make_box("pulley_frame_r", 10.2, 23.6, 5.4, 11.4, 28.4, 10.6, (3, 1)))
    el.append(make_box("pulley_wheel_1", 5.8, 23.8, 4.6, 7.6, 29.4, 11.4, (3, 2)))
    el.append(make_box("pulley_wheel_2", 8.4, 23.8, 4.6, 10.2, 29.4, 11.4, (3, 2)))
    el.append(make_box("pulley_axle", 4.2, 26.0, 7.2, 11.8, 27.2, 8.8, (3, 0)))

    return {
        "textures": {
            "0": "sfutilitybridge:item/elevator/cabin_copper_freight",
            "particle": "sfutilitybridge:item/elevator/cabin_copper_freight",
        },
        "elements": el,
        "display": cabin_display_transforms(),
    }


# =============================================================================
# 3B. 3 款對應風格 3D 帶窗滑動門片（標準化 16×16×1.6，支援 3×3 / 2×2 動態縮放）
#     ＋ 頂部動態旋轉 3D 黃銅捲揚滾筒（pulley_drum）
# =============================================================================

def door_display_transforms() -> Dict[str, Any]:
    return {
        "gui": {"rotation": [18, 155, 0], "translation": [0, 0, 0], "scale": [0.55, 0.55, 0.55]},
        "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [1.0, 1.0, 1.0]},
    }


def build_door_leaf_model(theme_name: str, style: str) -> Dict[str, Any]:
    """
    建立單扇 3D 帶窗電梯門片（X:[0..16], Y:[0..16], Z:[7.2..8.8]，中心 (8,8,8)）：
    - 寬 16 units、高 16 units，讓 ElevatorCabinRenderer 可直接以 (leafWidth, doorHeight, 1.0)
      精準等比適配 3×3（門洞寬 2.20×高 2.50）與 2×2（門洞寬 1.44×高 2.33）！
    """
    el: List[Dict[str, Any]] = []
    if style == "walnut":
        # 胡桃木黃銅古典帶窗門：深木雕花下半門板＋黃銅框＋Art Deco 透明視窗＋內側黃銅把條
        el.append(make_box("door_frame_l", 0.0, 0.0, 7.2, 2.2, 16.0, 8.8, (0, 1)))
        el.append(make_box("door_frame_r", 13.8, 0.0, 7.2, 16.0, 16.0, 8.8, (0, 1)))
        el.append(make_box("door_frame_top", 2.2, 14.2, 7.2, 13.8, 16.0, 8.8, (0, 2)))
        el.append(make_box("door_frame_bot", 2.2, 0.0, 7.2, 13.8, 1.8, 8.8, (0, 2)))
        # 下半段胡桃木鑲板
        el.append(make_box("door_lower_panel", 2.2, 1.8, 7.4, 13.8, 7.4, 8.6, (0, 0)))
        el.append(make_box("door_mid_brass", 2.0, 7.2, 7.1, 14.0, 8.1, 8.9, (3, 0)))
        # 上半段 Art Deco 透視窗玻璃＋中央細黃銅窗格
        el.append(make_box("door_window_glass", 2.2, 8.1, 7.75, 13.8, 14.2, 8.25, (1, 1)))
        el.append(make_box("door_window_mullion", 7.6, 8.1, 7.5, 8.4, 14.2, 8.5, (3, 0)))
        # 雙面立體黃銅拉手飾條
        el.append(make_box("door_brass_strip_f", 2.4, 5.4, 8.7, 3.6, 10.2, 9.2, (3, 0)))
        el.append(make_box("door_brass_strip_b", 2.4, 5.4, 6.8, 3.6, 10.2, 7.3, (3, 0)))
    elif style == "panorama":
        # 全景玻璃現代觀光門：纖細銀白鋁框＋超大面積清透全景玻璃＋垂直青藍 LED 邊緣光條
        el.append(make_box("door_alu_l", 0.0, 0.0, 7.3, 1.5, 16.0, 8.7, (0, 2)))
        el.append(make_box("door_alu_r", 14.5, 0.0, 7.3, 16.0, 16.0, 8.7, (0, 2)))
        el.append(make_box("door_alu_top", 1.5, 14.6, 7.3, 14.5, 16.0, 8.7, (2, 0)))
        el.append(make_box("door_alu_bot", 1.5, 0.0, 7.3, 14.5, 1.6, 8.7, (0, 0)))
        # 超大落地全景玻璃門片
        el.append(make_box("door_pano_glass", 1.5, 1.6, 7.75, 14.5, 14.6, 8.25, (1, 1)))
        # 雙面防撞橫條＋冷青感應光條
        el.append(make_box("door_mid_bar", 1.5, 7.4, 7.5, 14.5, 8.2, 8.5, (0, 2)))
        el.append(make_box("door_led_edge", 0.5, 1.6, 7.1, 1.2, 14.6, 8.9, (3, 0)))
    else:
        # 切製銅工業貨梯門：深板岩鉚釘鋼板＋黃黑底邊警示條＋上半部工業格柵視窗＋切製銅防撞槓
        el.append(make_box("door_steel_l", 0.0, 0.0, 7.2, 2.0, 16.0, 8.8, (0, 1)))
        el.append(make_box("door_steel_r", 14.0, 0.0, 7.2, 16.0, 16.0, 8.8, (0, 1)))
        el.append(make_box("door_steel_top", 2.0, 14.2, 7.2, 14.0, 16.0, 8.8, (2, 0)))
        el.append(make_box("door_hazard_bot", 2.0, 0.0, 7.2, 14.0, 2.0, 8.8, (0, 2)))
        # 下半段深板岩鉚釘裝甲
        el.append(make_box("door_armor_lo", 2.0, 2.0, 7.4, 14.0, 7.8, 8.6, (0, 0)))
        el.append(make_box("door_copper_bar", 1.8, 7.4, 7.0, 14.2, 8.6, 9.0, (3, 0)))
        # 上半段通透工業格柵窗
        el.append(make_box("door_grate_win", 2.0, 8.6, 7.7, 14.0, 14.2, 8.3, (1, 1)))
        el.append(make_box("door_handle_f", 2.4, 5.2, 8.7, 4.0, 9.8, 9.2, (3, 3)))
        el.append(make_box("door_handle_b", 2.4, 5.2, 6.8, 4.0, 9.8, 7.3, (3, 3)))

    return {
        "textures": {
            "0": f"sfutilitybridge:item/elevator/{theme_name}",
            "particle": f"sfutilitybridge:item/elevator/{theme_name}",
        },
        "elements": el,
        "display": door_display_transforms(),
    }


def build_pulley_drum_atlas() -> Atlas64:
    """頂部動態旋轉捲揚滾筒專屬 64×64 圖集（鋼索纏繞紋＋黃銅齒輪法蘭＋超頻藍光核）"""
    a = Atlas64()
    slate = hex_rgba("#2D323B")
    slate_hi = hex_rgba("#4E5666")
    slate_lo = hex_rgba("#16191F")
    brass = hex_rgba("#D6A546")
    brass_hi = hex_rgba("#FCE18D")
    brass_lo = hex_rgba("#87601B")
    copper = hex_rgba("#C26742")
    copper_hi = hex_rgba("#EA966E")
    copper_lo = hex_rgba("#7A3A1E")
    cable = hex_rgba("#768191")
    cable_hi = hex_rgba("#AAB5C4")
    cyan = hex_rgba("#38EEFF")

    # (0,0) 緊密纏繞鋼索滾筒表面
    for dy in range(16):
        for dx in range(16):
            stripe = (dx % 2 == 0)
            c = cable_hi if stripe else shade(cable, 0.72)
            if dy in (0, 15):
                c = slate_lo
            a.set(dx, dy, c, overwrite=True)
    # (1,0) 黃銅齒輪側法蘭
    a.tile_gear(1, 0, brass, brass_hi, brass_lo, slate_lo)
    # (2,0) 鑄鐵軸心與軸承蓋
    a.tile_metal(2, 0, slate, slate_hi, slate_lo, rivets=True, seed=91)
    # (3,0) 切製銅馬達護罩＋青藍通量光線
    a.tile_metal(3, 0, copper, copper_hi, copper_lo, stripe=cyan, rivets=True, seed=92)
    # (0,1) 黃銅加強肋條
    a.tile_metal(0, 1, brass, brass_hi, brass_lo, rivets=True, seed=93)
    return a


def build_pulley_drum_model() -> Dict[str, Any]:
    """
    頂部捲揚機動態旋轉 3D 滾筒（繞 X 軸旋轉，水平軸線沿 X 方向，中心 (8,8,8)）：
    由八角鋼索捲筒＋兩側大黃銅齒輪法蘭＋四條加強銅肋構成，旋轉時視覺極具機械張力！
    """
    el: List[Dict[str, Any]] = []
    # 主鋼索捲筒（橫跨 x = 2.0..14.0，兩組交錯 45° 疊成逼真八角圓筒！）
    el.append(make_box("drum_core_a", 2.4, 3.8, 3.8, 13.6, 12.2, 12.2, (0, 0)))
    el.append(make_box("drum_core_b", 2.4, 3.8, 3.8, 13.6, 12.2, 12.2, (0, 0),
                       rotation={"origin": [8, 8, 8], "axis": "x", "angle": 45}))
    # 貫穿中央黑鐵主軸
    el.append(make_box("drum_axle", -1.0, 6.4, 6.4, 17.0, 9.6, 9.6, (2, 0)))
    # 兩側大型黃銅齒輪法蘭（東西兩面呈現齒輪輪廓，外周緣採實心黃銅滾邊）
    el.append(make_box("flange_gear_l", 0.8, 1.4, 1.4, 2.4, 14.6, 14.6,
                       {"east": (1, 0), "west": (1, 0), "default": (0, 1)}))
    el.append(make_box("flange_gear_r", 13.6, 1.4, 1.4, 15.2, 14.6, 14.6,
                       {"east": (1, 0), "west": (1, 0), "default": (0, 1)}))
    # 滾筒外圈 4 根等距黃銅撥動肋條（強化轉動方向感）
    el.append(make_box("rib_top", 2.6, 11.8, 7.2, 13.4, 13.0, 8.8, (0, 1)))
    el.append(make_box("rib_bot", 2.6, 3.0, 7.2, 13.4, 4.2, 8.8, (0, 1)))
    el.append(make_box("rib_front", 2.6, 7.2, 11.8, 13.4, 8.8, 13.0, (0, 1)))
    el.append(make_box("rib_back", 2.6, 7.2, 3.0, 13.4, 8.8, 4.2, (0, 1)))
    # 兩側切製銅超頻電感環
    el.append(make_box("coil_ring_l", -0.4, 5.2, 5.2, 0.8, 10.8, 10.8, (3, 0)))
    el.append(make_box("coil_ring_r", 15.2, 5.2, 5.2, 16.4, 10.8, 10.8, (3, 0)))

    return {
        "textures": {
            "0": "sfutilitybridge:item/elevator/pulley_drum",
            "particle": "sfutilitybridge:item/elevator/pulley_drum",
        },
        "elements": el,
        "display": {
            "gui": {"rotation": [28, 135, 0], "translation": [0, 0, 0], "scale": [0.55, 0.55, 0.55]},
            "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1.0, 1.0, 1.0]},
        },
    }


# =============================================================================
# 4. 4 件 Slimefun 物品 64×64 圖示與多部件 3D 模型
# =============================================================================

def draw_pulley_icon_64() -> Canvas:
    c = Canvas(64, 64, (0, 0, 0, 0))
    slate = hex_rgba("#383E48")
    slate_hi = hex_rgba("#586170")
    slate_lo = hex_rgba("#1E2229")
    brass = hex_rgba("#CFA048")
    brass_hi = hex_rgba("#F5D882")
    brass_lo = hex_rgba("#87611D")
    copper = hex_rgba("#C26A45")
    cable = hex_rgba("#7E8794")
    glow = hex_rgba("#38F0FF")
    c.rect(6, 6, 52, 52, slate)
    c.border(6, 6, 52, 52, slate_lo, 3)
    c.border(9, 9, 46, 46, slate_hi, 2)
    for rx, ry in ((12, 12), (48, 12), (12, 48), (48, 48)):
        c.rect(rx, ry, 4, 4, brass_hi)
        c.rect(rx + 2, ry + 2, 2, 2, brass_lo)
    c.rect(14, 18, 36, 26, slate_lo)
    c.rect(16, 22, 32, 18, brass)
    for x in range(18, 46, 3):
        c.rect(x, 22, 1, 18, cable)
        c.rect(x + 1, 22, 1, 18, brass_hi)
    c.rect(13, 19, 4, 24, copper)
    c.rect(47, 19, 4, 24, copper)
    c.circle(32, 31, 7, brass_lo, ring_inner=4)
    c.circle(32, 31, 4, glow)
    c.rect(29, 44, 6, 14, cable)
    c.rect(31, 44, 2, 14, slate_hi)
    c.rect(18, 49, 8, 4, glow)
    c.rect(38, 49, 8, 4, glow)
    return c


def draw_call_panel_icon_64() -> Canvas:
    c = Canvas(64, 64, (0, 0, 0, 0))
    slate = hex_rgba("#2D323B")
    slate_hi = hex_rgba("#4A5260")
    slate_lo = hex_rgba("#181B21")
    copper = hex_rgba("#C26A45")
    copper_hi = hex_rgba("#E89970")
    copper_lo = hex_rgba("#7A3C22")
    screen = hex_rgba("#12262E")
    cyan = hex_rgba("#45F2FF")
    amber = hex_rgba("#FFD166")
    c.rect(10, 6, 44, 52, copper)
    c.border(10, 6, 44, 52, copper_lo, 3)
    c.border(13, 9, 38, 46, copper_hi, 2)
    c.rect(16, 12, 32, 40, slate)
    c.rect(20, 15, 24, 10, screen)
    c.border(20, 15, 24, 10, slate_lo, 1)
    c.rect(24, 18, 4, 4, cyan)
    c.rect(31, 17, 9, 2, amber)
    c.rect(31, 21, 7, 2, amber)
    c.circle(32, 33, 6.2, slate_hi)
    c.circle(32, 33, 4.8, slate_lo)
    for dy in range(4):
        c.rect(32 - dy, 30 + dy, dy * 2 + 1, 1, cyan)
    c.circle(32, 45, 6.2, slate_hi)
    c.circle(32, 45, 4.8, slate_lo)
    for dy in range(4):
        c.rect(32 - (3 - dy), 43 + dy, (3 - dy) * 2 + 1, 1, amber)
    return c


def draw_cabin_kit_icon_64() -> Canvas:
    c = Canvas(64, 64, (0, 0, 0, 0))
    walnut = hex_rgba("#5A3722")
    walnut_lo = hex_rgba("#321D11")
    brass = hex_rgba("#D6A74B")
    brass_hi = hex_rgba("#F7DC88")
    glass = hex_rgba("#7CE4FF")
    glass_hi = hex_rgba("#DDF9FF")
    copper = hex_rgba("#C46B43")
    copper_hi = hex_rgba("#EB9A72")
    iron = hex_rgba("#464E59")
    c.rect(22, 8, 20, 4, brass)
    c.rect(22, 12, 4, 6, brass)
    c.rect(38, 12, 4, 6, brass)
    c.rect(8, 16, 48, 40, walnut)
    c.border(8, 16, 48, 40, walnut_lo, 3)
    c.border(11, 19, 42, 34, brass, 2)
    c.rect(14, 24, 10, 24, walnut)
    c.border(14, 24, 10, 24, brass_hi, 1)
    c.rect(17, 30, 4, 10, brass)
    c.rect(27, 24, 10, 24, glass)
    c.border(27, 24, 10, 24, iron, 1)
    c.line(29, 32, 35, 26, glass_hi, 2)
    c.rect(40, 24, 10, 24, copper)
    c.border(40, 24, 10, 24, copper_hi, 1)
    c.rect(42, 40, 6, 4, hex_rgba("#F2B632"))
    c.rect(28, 17, 8, 6, brass_hi)
    c.rect(30, 19, 4, 2, walnut_lo)
    return c


def draw_wrench_icon_64() -> Canvas:
    c = Canvas(64, 64, (0, 0, 0, 0))
    steel = hex_rgba("#B4C0CE")
    steel_hi = hex_rgba("#E4ECF5")
    steel_lo = hex_rgba("#5A6573")
    copper = hex_rgba("#C86D46")
    copper_hi = hex_rgba("#EE9C74")
    copper_lo = hex_rgba("#7D3F24")
    redstone = hex_rgba("#F23D3D")
    redstone_hi = hex_rgba("#FF9B9B")
    c.line(16, 48, 44, 20, copper_lo, 9)
    c.line(16, 48, 44, 20, copper, 7)
    c.line(18, 46, 42, 22, copper_hi, 2)
    c.circle(46, 18, 11, steel_lo)
    c.circle(46, 18, 9.2, steel)
    c.circle(46, 18, 7.5, steel_hi, ring_inner=5.8)
    for dy in range(-5, 5):
        for dx in range(-5, 5):
            if dx + dy > -2:
                c.set(50 + dx, 14 + dy, (0, 0, 0, 0), overwrite=True)
    c.circle(15, 49, 7.5, steel_lo)
    c.circle(15, 49, 5.8, steel)
    c.circle(31, 33, 3.8, steel_lo)
    c.circle(31, 33, 2.6, redstone)
    c.set(30, 32, redstone_hi)
    return c


def build_pulley_block_model() -> Dict[str, Any]:
    """立體多部件電梯捲揚機主機 3D 物品模型（鋼架＋橫向黃銅捲筒＋兩側馬達箱＋底部鋼索導口）"""
    return {
        "textures": {
            "tex": "sfutilitybridge:item/elevator/pulley",
            "particle": "sfutilitybridge:item/elevator/pulley",
        },
        "elements": [
            {"name": "base_frame", "from": [1, 1, 1], "to": [15, 4, 15],
             "faces": {f: {"uv": [1.5, 1.5, 14.5, 4.5], "texture": "#tex"} for f in ("north", "south", "east", "west", "up", "down")}},
            {"name": "side_motor_l", "from": [1, 4, 2], "to": [4.5, 14, 14],
             "faces": {f: {"uv": [1.5, 2, 5, 14], "texture": "#tex"} for f in ("north", "south", "east", "west", "up", "down")}},
            {"name": "side_motor_r", "from": [11.5, 4, 2], "to": [15, 14, 14],
             "faces": {f: {"uv": [11, 2, 14.5, 14], "texture": "#tex"} for f in ("north", "south", "east", "west", "up", "down")}},
            {"name": "brass_drum", "from": [4.5, 5.5, 4.5], "to": [11.5, 12.5, 11.5],
             "faces": {f: {"uv": [4, 5.5, 12, 10.5], "texture": "#tex"} for f in ("north", "south", "east", "west", "up", "down")}},
            {"name": "top_arch", "from": [2, 13.5, 4], "to": [14, 15.5, 12],
             "faces": {f: {"uv": [2, 1.5, 14, 3.5], "texture": "#tex"} for f in ("north", "south", "east", "west", "up", "down")}},
            {"name": "cable_nozzle", "from": [6.5, 0, 6.5], "to": [9.5, 2, 9.5],
             "faces": {f: {"uv": [7, 11, 9, 14.5], "texture": "#tex"} for f in ("north", "south", "east", "west", "up", "down")}},
        ],
        "display": {
            "gui": {"rotation": [30, 45, 0], "translation": [0, 0, 0], "scale": [0.625, 0.625, 0.625]},
            "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
            "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.5, 0.5, 0.5]},
            "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
            "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
        },
    }


def build_call_panel_block_model() -> Dict[str, Any]:
    """立體多部件樓層呼叫面板 3D 物品模型（切製銅背板＋深板岩機身＋凸起發光螢幕與雙按鍵）"""
    return {
        "textures": {
            "tex": "sfutilitybridge:item/elevator/call_panel",
            "particle": "sfutilitybridge:item/elevator/call_panel",
        },
        "elements": [
            {"name": "copper_backplate", "from": [2, 1, 5.5], "to": [14, 15, 9.5],
             "faces": {f: {"uv": [2.5, 1.5, 13.5, 14.5], "texture": "#tex"} for f in ("north", "south", "east", "west", "up", "down")}},
            {"name": "slate_face", "from": [3.2, 2.2, 9.5], "to": [12.8, 13.8, 10.6],
             "faces": {f: {"uv": [4, 3, 12, 13], "texture": "#tex"} for f in ("north", "south", "east", "west", "up", "down")}},
            {"name": "led_screen", "from": [4.5, 10.2, 10.5], "to": [11.5, 12.8, 11.2],
             "faces": {f: {"uv": [5, 3.8, 11, 6.2], "texture": "#tex"} for f in ("north", "south", "east", "west", "up", "down")}},
            {"name": "btn_up", "from": [6.4, 6.6, 10.5], "to": [9.6, 9.4, 11.4],
             "faces": {f: {"uv": [6.5, 7, 9.5, 9.5], "texture": "#tex"} for f in ("north", "south", "east", "west", "up", "down")}},
            {"name": "btn_down", "from": [6.4, 3.2, 10.5], "to": [9.6, 6.0, 11.4],
             "faces": {f: {"uv": [6.5, 10, 9.5, 12.5], "texture": "#tex"} for f in ("north", "south", "east", "west", "up", "down")}},
        ],
        "display": {
            "gui": {"rotation": [26, 148, 0], "translation": [0, 0, 0], "scale": [0.70, 0.70, 0.70]},
            "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.28, 0.28, 0.28]},
            "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.6, 0.6, 0.6]},
            "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
            "firstperson_righthand": {"rotation": [0, 135, 0], "translation": [0, 0, 0], "scale": [0.45, 0.45, 0.45]},
        },
    }


def build_flat_item_model(tex_name: str, handheld: bool = False) -> Dict[str, Any]:
    return {
        "parent": "minecraft:item/handheld" if handheld else "minecraft:item/generated",
        "textures": {"layer0": f"sfutilitybridge:item/elevator/{tex_name}"},
    }


# =============================================================================
# 5. Blockbench (.bbmodel) 匯出器
# =============================================================================

def export_bbmodel(
    out_path: Path, model_name: str, model_json: Dict[str, Any], png_path: Path, png_bytes: bytes, tex_size: int = 64
) -> None:
    tex_uuid = str(uuid.uuid5(uuid.NAMESPACE_DNS, f"sfub.elevator.tex.{model_name}"))
    bb_elements: List[Dict[str, Any]] = []
    outliner: List[str] = []

    for idx, el in enumerate(model_json["elements"]):
        el_uuid = str(uuid.uuid5(uuid.NAMESPACE_DNS, f"sfub.elevator.el.{model_name}.{idx}.{el['name']}"))
        outliner.append(el_uuid)
        faces_bb = {fname: {"uv": fdata["uv"], "texture": 0} for fname, fdata in el["faces"].items()}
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
            vec[{"x": 0, "y": 1, "z": 2}[rot["axis"]]] = rot["angle"]
            bb_el["rotation"] = vec
        bb_elements.append(bb_el)

    b64 = base64.b64encode(png_bytes).decode("ascii")
    bb = {
        "meta": {"format_version": "4.10", "model_format": "java_block", "box_uv": False},
        "name": model_name,
        "model_identifier": f"sfutilitybridge:item/elevator/{model_name}",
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
                "folder": "item/elevator",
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
                "relative_path": f"../../java/assets/sfutilitybridge/textures/item/elevator/{png_path.name}",
                "particle": True,
                "source": f"data:image/png;base64,{b64}",
            }
        ],
        "display": model_json.get("display", {}),
    }
    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_text(json.dumps(bb, indent=2, ensure_ascii=False), encoding="utf-8")


# =============================================================================
# 6. 純 Python 3D 軟體光柵渲染器（Z-Buffer + 半透明玻璃雙通道 + 垂直鋼索示意）
# =============================================================================

def rotate_point(p: Vec3, origin: Vec3, axis: str, angle_deg: float) -> Vec3:
    rad = math.radians(angle_deg)
    ca, sa = math.cos(rad), math.sin(rad)
    x, y, z = p[0] - origin[0], p[1] - origin[1], p[2] - origin[2]
    if axis == "x":
        ny, nz = y * ca - z * sa, y * sa + z * ca
        return (x + origin[0], ny + origin[1], nz + origin[2])
    if axis == "y":
        nx, nz = x * ca + z * sa, -x * sa + z * ca
        return (nx + origin[0], y + origin[1], nz + origin[2])
    nx, ny = x * ca - y * sa, x * sa + y * ca
    return (nx + origin[0], ny + origin[1], z + origin[2])


def vsub(a: Vec3, b: Vec3) -> Vec3:
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def vcross(a: Vec3, b: Vec3) -> Vec3:
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def vdot(a: Vec3, b: Vec3) -> float:
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def vnorm(a: Vec3) -> Vec3:
    ln = math.sqrt(vdot(a, a))
    return (a[0] / ln, a[1] / ln, a[2] / ln) if ln > 1e-9 else (0.0, 1.0, 0.0)


def render_model_preview(
    model_json: Dict[str, Any],
    atlas: Canvas,
    width: int,
    height: int,
    yaw_deg: float,
    pitch_deg: float,
    zoom: float = 6.4,
    center_y: float = 9.0,
) -> Canvas:
    img = Canvas(width, height, hex_rgba("#141923"))
    # 柔和背景漸層
    for y in range(height):
        t = y / max(1, height - 1)
        bg = mix(hex_rgba("#1D2433"), hex_rgba("#0E121A"), t)
        for x in range(width):
            img.pixels[y * width + x] = bg

    yaw = math.radians(yaw_deg)
    pitch = math.radians(pitch_deg)
    dist = 92.0
    target = (8.0, center_y, 8.0)
    cam_pos = (
        target[0] + dist * math.cos(pitch) * math.sin(yaw),
        target[1] + dist * math.sin(pitch),
        target[2] + dist * math.cos(pitch) * math.cos(yaw),
    )
    cam_fwd = vnorm(vsub(target, cam_pos))
    cam_right = vnorm(vcross(cam_fwd, (0.0, 1.0, 0.0)))
    cam_up = vcross(cam_right, cam_fwd)
    light_dir = vnorm((0.52, 0.78, 0.45))

    def project(p: Vec3) -> Tuple[float, float, float]:
        rel = vsub(p, cam_pos)
        vx = vdot(rel, cam_right)
        vy = vdot(rel, cam_up)
        vz = vdot(rel, cam_fwd)
        sx = width * 0.5 + vx * zoom
        sy = height * 0.5 - vy * zoom
        return (sx, sy, vz)

    # 加入頂部垂直示意鋼索（讓預覽能一眼確認鋼索與掛座咬合！）
    render_elements = list(model_json["elements"])
    render_elements.append({
        "name": "_preview_cable",
        "from": [7.5, 24.0, 7.5],
        "to": [8.5, 36.0, 8.5],
        "faces": {f: {"uv": [0, 0, 1, 1], "texture": "#wire"} for f in ("north", "south", "east", "west")},
    })

    face_def = {
        "north": ((1, 1, 0), (1, 0, 0), (0, 0, 0), (0, 1, 0)),
        "south": ((0, 1, 1), (0, 0, 1), (1, 0, 1), (1, 1, 1)),
        "west": ((0, 1, 0), (0, 0, 0), (0, 0, 1), (0, 1, 1)),
        "east": ((1, 1, 1), (1, 0, 1), (1, 0, 0), (1, 1, 0)),
        "up": ((0, 1, 0), (0, 1, 1), (1, 1, 1), (1, 1, 0)),
        "down": ((0, 0, 1), (0, 0, 0), (1, 0, 0), (1, 0, 1)),
    }

    tris: List[Tuple[bool, float, List[Tuple[float, float, float]], List[Tuple[float, float]], float, bool]] = []
    for el in render_elements:
        x0, y0, z0 = el["from"]
        x1, y1, z1 = el["to"]
        xs, ys, zs = (x0, x1), (y0, y1), (z0, z1)
        rot = el.get("rotation")
        is_wire = el["name"] == "_preview_cable"

        for fname, fdata in el["faces"].items():
            corners = face_def[fname]
            verts3: List[Vec3] = []
            for cx, cy, cz in corners:
                pt = (xs[cx], ys[cy], zs[cz])
                if rot is not None:
                    pt = rotate_point(pt, tuple(rot["origin"]), rot["axis"], rot["angle"])
                verts3.append(pt)
            normal = vnorm(vcross(vsub(verts3[1], verts3[0]), vsub(verts3[2], verts3[0])))
            u0, v0, u1, v1 = fdata["uv"]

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
            sh = 0.56 + 0.48 * ndotl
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

    def rasterize(tv, tu, sh, is_wire, translucent):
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
                    zbuf[idx] = z
                    img.pixels[idx] = shade((90, 98, 112, 255), sh)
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

    for has_alpha, avg_z, tv, tu, sh, is_wire in tris:
        if not has_alpha:
            rasterize(tv, tu, sh, is_wire, translucent=False)
    trans = [t for t in tris if t[0]]
    trans.sort(key=lambda t: -t[1])
    for has_alpha, avg_z, tv, tu, sh, is_wire in trans:
        rasterize(tv, tu, sh, is_wire, translucent=True)
    return img


def blit(dst: Canvas, src: Canvas, ox: int, oy: int) -> None:
    for y in range(src.height):
        for x in range(src.width):
            c = src.pixels[y * src.width + x]
            if c[3] > 0:
                dst.set(ox + x, oy + y, c)


FONT_5X7 = {
    "A": ["01110", "10001", "10001", "11111", "10001", "10001", "10001"],
    "B": ["11110", "10001", "10001", "11110", "10001", "10001", "11110"],
    "C": ["01110", "10001", "10000", "10000", "10000", "10001", "01110"],
    "D": ["11110", "10001", "10001", "10001", "10001", "10001", "11110"],
    "E": ["11111", "10000", "10000", "11110", "10000", "10000", "11111"],
    "F": ["11111", "10000", "10000", "11110", "10000", "10000", "10000"],
    "G": ["01110", "10001", "10000", "10111", "10001", "10001", "01110"],
    "H": ["10001", "10001", "10001", "11111", "10001", "10001", "10001"],
    "I": ["01110", "00100", "00100", "00100", "00100", "00100", "01110"],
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
    "1": ["00100", "01100", "00100", "00100", "00100", "00100", "01110"],
    "2": ["01110", "10001", "00001", "00110", "01000", "10000", "11111"],
    "3": ["11110", "00001", "00001", "01110", "00001", "00001", "11110"],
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
# 7. 主執行流程
# =============================================================================

def write_item_def(name: str) -> None:
    ITEMS_DIR.mkdir(parents=True, exist_ok=True)
    path = ITEMS_DIR / f"{name}.json"
    data = {"model": {"type": "minecraft:model", "model": f"sfutilitybridge:item/elevator/{name}"}}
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

    cabin_specs = [
        ("cabin_walnut_brass", "walnut", "1. WALNUT BRASS", build_walnut_brass_atlas, build_cabin_walnut_brass),
        ("cabin_panorama_glass", "panorama", "2. PANORAMA GLASS", build_panorama_glass_atlas, build_cabin_panorama_glass),
        ("cabin_copper_freight", "copper", "3. COPPER FREIGHT", build_copper_freight_atlas, build_cabin_copper_freight),
    ]

    built_cabins: List[Tuple[str, str, Canvas, Dict[str, Any]]] = []
    built_doors: List[Tuple[str, str, Canvas, Dict[str, Any]]] = []
    for name, style, label, atlas_fn, model_fn in cabin_specs:
        atlas = atlas_fn()
        png_path = TEX_DIR / f"{name}.png"
        png_bytes = write_png(png_path, atlas.width, atlas.height, atlas.pixels)
        model_json = model_fn()
        write_model_json(name, model_json)
        write_item_def(name)
        export_bbmodel(BBMODEL_DIR / f"{name}.bbmodel", name, model_json, png_path, png_bytes, tex_size=64)
        built_cabins.append((name, label, atlas, model_json))
        print(f"[OK] {name}: {len(model_json['elements'])} elements, {len(png_bytes)} bytes PNG + .bbmodel")

        # 同步產出對應風格之 3D 帶窗滑動門片（共用主題 64×64 圖集）
        door_name = name.replace("cabin_", "door_")
        door_json = build_door_leaf_model(name, style)
        write_model_json(door_name, door_json)
        write_item_def(door_name)
        export_bbmodel(BBMODEL_DIR / f"{door_name}.bbmodel", door_name, door_json, png_path, png_bytes, tex_size=64)
        built_doors.append((door_name, label, atlas, door_json))
        print(f"[OK] {door_name}: {len(door_json['elements'])} elements + .bbmodel")

    # 頂部捲揚機動態旋轉 3D 滾筒
    drum_atlas = build_pulley_drum_atlas()
    drum_png_path = TEX_DIR / "pulley_drum.png"
    drum_png_bytes = write_png(drum_png_path, drum_atlas.width, drum_atlas.height, drum_atlas.pixels)
    drum_json = build_pulley_drum_model()
    write_model_json("pulley_drum", drum_json)
    write_item_def("pulley_drum")
    export_bbmodel(BBMODEL_DIR / "pulley_drum.bbmodel", "pulley_drum", drum_json, drum_png_path, drum_png_bytes, tex_size=64)
    print(f"[OK] pulley_drum: {len(drum_json['elements'])} elements, {len(drum_png_bytes)} bytes PNG + .bbmodel")

    item_specs = [
        ("pulley", draw_pulley_icon_64(), build_pulley_block_model()),
        ("call_panel", draw_call_panel_icon_64(), build_call_panel_block_model()),
        ("cabin_kit", draw_cabin_kit_icon_64(), build_flat_item_model("cabin_kit", handheld=False)),
        ("wrench", draw_wrench_icon_64(), build_flat_item_model("wrench", handheld=True)),
    ]
    for name, canvas, model_json in item_specs:
        png_bytes = write_png(TEX_DIR / f"{name}.png", canvas.width, canvas.height, canvas.pixels)
        write_model_json(name, model_json)
        write_item_def(name)
        print(f"[OK] item/{name}: {len(png_bytes)} bytes 64x64 PNG")

    if preview_dir is not None:
        preview_dir.mkdir(parents=True, exist_ok=True)
        pw, ph = 360, 360
        pad = 16
        header_h = 36
        sheet = Canvas(pad * 2 + pw * 2, pad * 4 + (ph + header_h) * 3, hex_rgba("#0E131B"))
        for row, (name, label, atlas, mjson) in enumerate(built_cabins):
            bx = pad
            by = pad + row * (ph + header_h + pad)
            sheet.rect(bx, by, pw * 2, header_h, hex_rgba("#1C2433"))
            draw_text(sheet, bx + 14, by + 11, f"{label}  -  FRONT / REAR", hex_rgba("#F4E8D1"), scale=2)
            front_v = render_model_preview(mjson, atlas, pw, ph, yaw_deg=28, pitch_deg=14, zoom=7.2, center_y=9.5)
            rear_v = render_model_preview(mjson, atlas, pw, ph, yaw_deg=214, pitch_deg=16, zoom=7.2, center_y=9.5)
            blit(sheet, front_v, bx, by + header_h)
            blit(sheet, rear_v, bx + pw, by + header_h)
            sheet.border(bx, by, pw * 2, ph + header_h, hex_rgba("#3B4A63"), 2)
        out_preview = preview_dir / "elevator_cabins_preview.png"
        write_png(out_preview, sheet.width, sheet.height, sheet.pixels)
        print(f"[PREVIEW] {out_preview}")

        # 預覽圖 2：3 款 3D 帶窗滑門片＋動態旋轉捲揚滾筒
        dw, dh = 260, 260
        sheet2 = Canvas(pad * 5 + dw * 4, pad * 2 + dh + header_h, hex_rgba("#0E131B"))
        cards = [
            ("WALNUT DOOR", built_doors[0][2], built_doors[0][3], 18, 10, 11.0),
            ("PANORAMA DOOR", built_doors[1][2], built_doors[1][3], 18, 10, 11.0),
            ("COPPER DOOR", built_doors[2][2], built_doors[2][3], 18, 10, 11.0),
            ("PULLEY DRUM", drum_atlas, drum_json, 35, 22, 10.5),
        ]
        for idx, (lbl, atl, mj, yd, pd, zm) in enumerate(cards):
            bx = pad + idx * (dw + pad)
            by = pad
            sheet2.rect(bx, by, dw, header_h, hex_rgba("#1C2433"))
            draw_text(sheet2, bx + 10, by + 11, lbl, hex_rgba("#F4E8D1"), scale=2)
            v = render_model_preview(mj, atl, dw, dh, yaw_deg=yd, pitch_deg=pd, zoom=zm, center_y=8.0)
            blit(sheet2, v, bx, by + header_h)
            sheet2.border(bx, by, dw, dh + header_h, hex_rgba("#3B4A63"), 2)
        out_preview2 = preview_dir / "elevator_doors_and_drum_preview.png"
        write_png(out_preview2, sheet2.width, sheet2.height, sheet2.pixels)
        print(f"[PREVIEW] {out_preview2}")


if __name__ == "__main__":
    main()
