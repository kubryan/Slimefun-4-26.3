#!/usr/bin/env python3
"""
SFUtilityBridge — 平滑實體電梯（Smooth Entity Elevator）全套 3D 轎廂建模、
64×64 像素材質與 Blockbench (.bbmodel) 資產生成器（純 Python 標準庫，零外部依賴）。

產出資產：
1. 3 款 3D 主題轎廂模型＋專屬 64×64 圖集＋.bbmodel：
   - elevator/cabin_walnut_brass    （胡桃木黃銅古典梯）
   - elevator/cabin_panorama_glass  （全景玻璃現代觀光梯）
   - elevator/cabin_copper_freight  （切製銅工業貨梯）
2. 4 件 Slimefun 物品 64×64 專屬貼圖＋模型＋items/ 定義（Java 1.21.4+/26.3 與 Geyser 基岩同步）：
   - elevator/pulley                （電梯捲揚機主機 — 3D 立體機械方塊模型）
   - elevator/call_panel            （樓層呼叫面板 — 3D 壁面操作面板模型）
   - elevator/cabin_kit             （轎廂主題套件 — 64×64 工藝套件圖示）
   - elevator/wrench                （電梯調校扳手 — 64×64 手持調校工具）

世界座標對齊約定（對應 ElevatorCabinRenderer）：
- 轎廂 3D 模型 X/Z 範圍 [-5.0..21.0]（寬 26.0 units），Y 範圍 [-7.0..23.0]（高 30.0 units），中心 (8, 8, 8)。
- ItemDisplay 使用 FIXED + display.fixed.rotation = [0, 180, 0]：
  - 3×3 標準型：scale = (1.6, 1.6, 1.6) → 1 unit = 0.10 格 → 寬 2.60 × 高 3.00 格，錨點 Y = cabinY + 1.50。
  - 2×2 緊湊型：scale = (1.0462, 1.4933, 1.0462) → 寬 1.70 × 高 2.80 格，錨點 Y = cabinY + 1.40。
- 正面 +Z（z = 21.0）保留完整開口與精雕門框，無縫銜接動態 BlockDisplay 內外雙開滑門。
"""

from __future__ import annotations

import base64
import json
import math
import struct
import uuid
import zlib
from pathlib import Path
from typing import Any, Dict, List, Optional, Sequence, Tuple

RGBA = Tuple[int, int, int, int]

ROOT_DIR = Path(__file__).resolve().parent.parent
JAVA_ASSETS = ROOT_DIR / "java" / "assets" / "sfutilitybridge"
TEX_DIR = JAVA_ASSETS / "textures" / "item" / "elevator"
ITEMS_DIR = JAVA_ASSETS / "items" / "elevator"
MODELS_DIR = JAVA_ASSETS / "models" / "item" / "elevator"
BBMODEL_DIR = ROOT_DIR / "models" / "elevator"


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

    def circle(self, cx: float, cy: float, r: float, c: RGBA, ring_inner: float = 0.0) -> None:
        r2 = r * r
        ri2 = ring_inner * ring_inner
        for y in range(int(math.floor(cy - r - 1)), int(math.ceil(cy + r + 2))):
            for x in range(int(math.floor(cx - r - 1)), int(math.ceil(cx + r + 2))):
                d2 = (x + 0.5 - cx) ** 2 + (y + 0.5 - cy) ** 2
                if ri2 <= d2 <= r2:
                    self.set(x, y, c)


class Atlas64(Canvas):
    """64×64 圖集（4×4 個 16×16 材質塊），對應 UV 0..16 每塊 4×4。"""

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
                c = shade(base, 0.92 + 0.16 * n)
                along = dy if vertical else dx
                across = dx if vertical else dy
                if across % 4 == 0:
                    c = seam
                elif (along + across * 2) % 7 == 0 and n > 0.45:
                    c = grain
                self.set(x0 + dx, y0 + dy, c, overwrite=True)
        if trim is not None:
            self.border(x0, y0, 16, 16, trim, 1)

    def tile_metal(
        self, tx: int, ty: int, base: RGBA, hi: RGBA, lo: RGBA,
        stripe: Optional[RGBA] = None, rivets: bool = False, seed: int = 10
    ) -> None:
        x0, y0 = tx * 16, ty * 16
        for dy in range(16):
            for dx in range(16):
                n = hash_noise(dx, dy, seed)
                c = shade(base, 0.93 + 0.14 * n)
                if dx == 0 or dy == 0:
                    c = hi
                elif dx == 15 or dy == 15:
                    c = lo
                self.set(x0 + dx, y0 + dy, c, overwrite=True)
        if stripe is not None:
            self.rect(x0 + 1, y0 + 7, 14, 2, stripe)
        if rivets:
            for rx, ry in ((2, 2), (13, 2), (2, 13), (13, 13)):
                self.set(x0 + rx, y0 + ry, hi)
                self.set(x0 + rx + 1 if rx < 8 else x0 + rx - 1, y0 + ry, lo)

    def tile_glass(self, tx: int, ty: int, frame: RGBA, tint: RGBA, glint: RGBA, mullion: bool = False) -> None:
        x0, y0 = tx * 16, ty * 16
        self.rect(x0, y0, 16, 16, tint, overwrite=True)
        self.border(x0, y0, 16, 16, frame, 1)
        # 柔和斜向玻璃反光
        for i in range(3, 10):
            self.set(x0 + i, y0 + 13 - i, glint)
            if i < 8:
                self.set(x0 + i + 2, y0 + 13 - i, shade(glint, 0.85))
        if mullion:
            self.rect(x0 + 7, y0 + 1, 2, 14, frame)
            self.rect(x0 + 1, y0 + 7, 14, 2, frame)

    def tile_lamp(self, tx: int, ty: int, frame: RGBA, core: RGBA, glow: RGBA) -> None:
        x0, y0 = tx * 16, ty * 16
        self.rect(x0, y0, 16, 16, glow, overwrite=True)
        self.rect(x0 + 3, y0 + 3, 10, 10, core, overwrite=True)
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
        x0, y0 = tx * 16, ty * 16
        self.rect(x0, y0, 16, 16, bg, overwrite=True)
        self.border(x0, y0, 16, 16, bar, 2)
        for i in (4, 8, 12):
            self.rect(x0 + i, y0 + 2, 1, 12, bar)
            self.rect(x0 + 2, y0 + i, 12, 1, hi)


# =============================================================================
# 2. 3 款主題轎廂 64×64 圖集
# =============================================================================

def build_walnut_brass_atlas() -> Atlas64:
    a = Atlas64()
    walnut = hex_rgba("#523321")
    walnut_hi = hex_rgba("#6E4630")
    walnut_lo = hex_rgba("#321D12")
    parquet = hex_rgba("#68412A")
    brass = hex_rgba("#CFA048")
    brass_hi = hex_rgba("#F2D27A")
    brass_lo = hex_rgba("#8A6420")
    iron = hex_rgba("#3A3F47")
    iron_hi = hex_rgba("#5C6470")
    iron_lo = hex_rgba("#22262C")

    # (0,0) 胡桃木雕花護牆板＋黃銅框線
    a.tile_wood(0, 0, walnut, walnut_hi, walnut_lo, vertical=True, trim=brass_lo, seed=11)
    a.border(3, 3, 10, 10, brass, 1)
    # (1,0) 拼花胡桃木地板
    a.tile_wood(1, 0, parquet, walnut_hi, walnut_lo, vertical=False, trim=walnut_lo, seed=12)
    a.border(16 + 2, 2, 12, 12, brass_lo, 1)
    # (2,0) 深色天花木格
    a.tile_wood(2, 0, walnut_lo, walnut, hex_rgba("#21120A"), vertical=False, trim=brass_lo, seed=13)
    # (3,0) 拉絲黃銅立柱與扶手
    a.tile_metal(3, 0, brass, brass_hi, brass_lo, rivets=True, seed=14)
    # (0,1) 胡桃木立柱
    a.tile_wood(0, 1, walnut_lo, walnut, hex_rgba("#1E1008"), vertical=True, trim=brass, seed=15)
    # (1,1) 復古雕花透窗玻璃
    a.tile_glass(1, 1, brass_lo, hex_rgba("#D8ECF5", 92), hex_rgba("#FFF7DC", 180), mullion=True)
    # (2,1) 暖白古典頂燈
    a.tile_lamp(2, 1, brass_lo, hex_rgba("#FFF9E0"), hex_rgba("#F7D47A"))
    # (3,1) 鑄鐵頂部鋼索座
    a.tile_metal(3, 1, iron, iron_hi, iron_lo, rivets=True, seed=16)
    # (0,2) 黃銅裝飾腰線與門框
    a.tile_metal(0, 2, brass, brass_hi, brass_lo, stripe=brass_hi, seed=17)
    # (1,2) 深胡桃木底盤外框
    a.tile_wood(1, 2, walnut_lo, walnut_hi, hex_rgba("#1E1008"), vertical=False, trim=iron_lo, seed=18)
    return a


def build_panorama_glass_atlas() -> Atlas64:
    a = Atlas64()
    quartz = hex_rgba("#EAEFF5")
    quartz_hi = hex_rgba("#FFFFFF")
    quartz_lo = hex_rgba("#C2CCD8")
    alu = hex_rgba("#9AA7B6")
    alu_hi = hex_rgba("#CFD9E5")
    alu_lo = hex_rgba("#606E7D")
    led = hex_rgba("#76F0FF")
    led_core = hex_rgba("#E8FFFF")
    navy = hex_rgba("#244A73")

    # (0,0) 銀白鋁合金護板＋藍銀邊線
    a.tile_metal(0, 0, quartz, quartz_hi, quartz_lo, stripe=navy, seed=21)
    # (1,0) 拋光石英防滑甲板
    a.tile_metal(1, 0, quartz, quartz_hi, quartz_lo, seed=22)
    for dy in range(3, 14, 4):
        for dx in range(3, 14, 4):
            a.set(16 + dx, dy, alu)
    # (2,0) 現代銀白頂板
    a.tile_metal(2, 0, alu, alu_hi, alu_lo, seed=23)
    # (3,0) 冷白 LED 燈條
    a.tile_metal(3, 0, led, led_core, hex_rgba("#2592B8"), seed=24)
    # (0,1) 拉絲鋁角柱
    a.tile_metal(0, 1, alu, alu_hi, alu_lo, rivets=True, seed=25)
    # (1,1) 超清冰藍全景玻璃（極高透明度）
    a.tile_glass(1, 1, alu, hex_rgba("#A8ECFF", 64), hex_rgba("#FFFFFF", 185), mullion=False)
    # (2,1) 海晶冷白頂燈
    a.tile_lamp(2, 1, alu_lo, led_core, led)
    # (3,1) 航空鋼索連接頭
    a.tile_metal(3, 1, navy, alu_hi, hex_rgba("#162E4A"), rivets=True, seed=26)
    # (0,2) 鋁白門框飾條
    a.tile_metal(0, 2, alu_hi, quartz_hi, alu_lo, stripe=led, seed=27)
    # (1,2) 深藍灰底盤
    a.tile_metal(1, 2, hex_rgba("#3B4859"), alu, hex_rgba("#202833"), seed=28)
    return a


def build_copper_freight_atlas() -> Atlas64:
    a = Atlas64()
    slate = hex_rgba("#353A42")
    slate_hi = hex_rgba("#4E5561")
    slate_lo = hex_rgba("#1F2329")
    copper = hex_rgba("#B86544")
    copper_hi = hex_rgba("#DF8B63")
    copper_lo = hex_rgba("#7A3D24")
    verdigris = hex_rgba("#4D9A89")
    amber = hex_rgba("#F2B632")
    lamp_core = hex_rgba("#FFEAB3")

    # (0,0) 磨製深板岩工業護牆
    a.tile_metal(0, 0, slate, slate_hi, slate_lo, rivets=True, seed=31)
    # (1,0) 重載防滑深板岩鋼板地台
    a.tile_metal(1, 0, slate, slate_hi, slate_lo, seed=32)
    for dy in range(2, 14, 3):
        for dx in range(2, 14, 3):
            a.set(16 + dx, dy, slate_hi)
            a.set(16 + dx + 1, dy + 1, slate_lo)
    # (2,0) 切製銅重型頂板
    a.tile_metal(2, 0, copper, copper_hi, copper_lo, rivets=True, seed=33)
    # (3,0) 切製銅鉚釘護欄與結構柱
    a.tile_metal(3, 0, copper, copper_hi, copper_lo, stripe=verdigris, seed=34)
    # (0,1) 深鐵角柱
    a.tile_metal(0, 1, slate_lo, slate_hi, hex_rgba("#14171C"), rivets=True, seed=35)
    # (1,1) 工業銅鐵格柵護網（透氣可見井道）
    a.tile_grate(1, 1, copper_lo, copper_hi, hex_rgba("#1D2126", 48))
    # (2,1) 工業菌光暖橘籠燈
    a.tile_lamp(2, 1, slate_lo, lamp_core, amber)
    # (3,1) 重型捲揚鋼索鎖扣
    a.tile_metal(3, 1, slate_hi, copper_hi, slate_lo, rivets=True, seed=36)
    # (0,2) 黃黑工業警示紋
    a.tile_hazard(0, 2, amber, slate_lo, copper_lo)
    # (1,2) 氧化銅綠工業裝飾邊
    a.tile_metal(1, 2, copper_lo, copper, hex_rgba("#4A2314"), stripe=verdigris, seed=37)
    return a


# =============================================================================
# 3. 3 款 3D 轎廂幾何建模（正面 +Z 留空配合雙開滑門）
# =============================================================================

def tile_uv(tx: int, ty: int, pad: float = 0.05) -> List[float]:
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
        el["rotation"] = rotation
    return el


def cabin_display_transforms() -> Dict[str, Any]:
    return {
        "gui": {"rotation": [24, 145, 0], "translation": [0, -0.5, 0], "scale": [0.32, 0.32, 0.32]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2.0, 0], "scale": [0.20, 0.20, 0.20]},
        "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [1.0, 1.0, 1.0]},
        "thirdperson_righthand": {"rotation": [65, 45, 0], "translation": [0, 1.5, 0], "scale": [0.22, 0.22, 0.22]},
        "firstperson_righthand": {"rotation": [0, 135, 0], "translation": [0, 0, 0], "scale": [0.22, 0.22, 0.22]},
    }


def build_cabin_model(theme_name: str, style: str) -> Dict[str, Any]:
    """
    建造寬 26 units (x/z: -5..21)、高 30 units (y: -7..23) 的精細 3D 電梯轎廂：
    - 正面 +Z（z = 21.0）保留完整出入口與立體門框，無縫銜接動態 BlockDisplay 雙開滑門。
    - 頂部中央建置鋼索減震掛座，直接咬合動態伸縮鋼索。
    """
    el: List[Dict[str, Any]] = []

    # 1. 底板（y = -7.0 .. -5.4）＋底部減震托樑
    el.append(make_box("cabin_floor", -5.0, -7.0, -5.0, 21.0, -5.4, 21.0,
                       {"up": (1, 0), "down": (1, 2), "default": (0, 2)}))
    el.append(make_box("under_beam_l", -3.8, -7.6, -4.4, -1.6, -7.0, 20.4, (3, 1)))
    el.append(make_box("under_beam_r", 17.6, -7.6, -4.4, 19.8, -7.0, 20.4, (3, 1)))
    # 正面出入口金屬門檻
    el.append(make_box("door_threshold", -4.6, -5.5, 19.6, 20.6, -5.1, 21.1, (0, 2)))

    # 2. 頂板（y = 21.4 .. 23.0）＋頂部裝飾簷線＋鋼索懸吊滑輪掛座
    el.append(make_box("cabin_roof", -5.0, 21.4, -5.0, 21.0, 23.0, 21.0,
                       {"up": (2, 0), "down": (2, 0), "default": (0, 2)}))
    el.append(make_box("roof_crown_back", -5.2, 20.8, -5.2, 21.2, 21.6, -4.2, (0, 2)))
    el.append(make_box("roof_crown_front", -5.2, 20.8, 20.2, 21.2, 21.6, 21.2, (0, 2)))
    el.append(make_box("roof_crown_l", -5.2, 20.8, -4.2, -4.2, 21.6, 20.2, (0, 2)))
    el.append(make_box("roof_crown_r", 20.2, 20.8, -4.2, 21.2, 21.6, 20.2, (0, 2)))

    # 頂部中央鋼索掛座（咬合動態鋼索）
    el.append(make_box("cable_hitch_plate", 4.6, 23.0, 4.6, 11.4, 23.8, 11.4, (3, 1)))
    el.append(make_box("cable_hitch_collar", 6.4, 23.8, 6.4, 9.6, 25.0, 9.6, (3, 0)))

    # 3. 四角主立柱＋正面門框兩側精緻門柱
    for ix, px in enumerate((-5.0, 19.2)):
        for iz, pz in enumerate((-5.0, 19.2)):
            el.append(make_box(f"corner_pillar_{ix}_{iz}", px, -5.4, pz, px + 1.8, 21.4, pz + 1.8, (0, 1)))

    # 4. 三面牆體（北面後牆 z=-5，西側左牆 x=-5，東側右牆 x=21；正面 +Z 留空給雙開滑門！）
    if style == "walnut":
        # 古典胡桃木半高雕花護牆 + 上半段典雅透窗玻璃 + 黃銅內扶手
        el.append(make_box("wall_back_lo", -3.2, -5.4, -4.9, 19.2, 5.5, -3.9, (0, 0)))
        el.append(make_box("wall_back_hi_glass", -3.2, 5.5, -4.6, 19.2, 20.6, -4.1, (1, 1)))
        el.append(make_box("wall_back_mid_pillar", 7.2, -5.4, -4.9, 8.8, 21.4, -3.8, (3, 0)))

        el.append(make_box("wall_left_lo", -4.9, -5.4, -3.2, -3.9, 5.5, 19.2, (0, 0)))
        el.append(make_box("wall_left_hi_glass", -4.6, 5.5, -3.2, -4.1, 20.6, 19.2, (1, 1)))
        el.append(make_box("wall_right_lo", 19.9, -5.4, -3.2, 20.9, 5.5, 19.2, (0, 0)))
        el.append(make_box("wall_right_hi_glass", 20.1, 5.5, -3.2, 20.6, 20.6, 19.2, (1, 1)))

        # 三面室內黃銅扶手
        el.append(make_box("handrail_back", -2.8, 4.0, -3.6, 18.8, 4.9, -2.9, (3, 0)))
        el.append(make_box("handrail_left", -3.6, 4.0, -2.6, -2.9, 4.9, 18.6, (3, 0)))
        el.append(make_box("handrail_right", 18.9, 4.0, -2.6, 19.6, 4.9, 18.6, (3, 0)))

        # 古典暖白吊燈
        el.append(make_box("lamp_stem", 7.4, 20.0, 7.4, 8.6, 21.4, 8.6, (3, 0)))
        el.append(make_box("lamp_lantern", 5.6, 17.6, 5.6, 10.4, 20.2, 10.4, (2, 1)))
        el.append(make_box("lamp_crown", 5.0, 20.0, 5.0, 11.0, 20.6, 11.0, (0, 2)))

    elif style == "panorama":
        # 全景玻璃觀光梯：極低鋁白踢腳板 + 三面超大全景落地玻璃 + 四角 LED 燈柱
        el.append(make_box("baseboard_back", -3.2, -5.4, -4.9, 19.2, -2.4, -4.0, (0, 0)))
        el.append(make_box("baseboard_left", -4.9, -5.4, -3.2, -4.0, -2.4, 19.2, (0, 0)))
        el.append(make_box("baseboard_right", 20.0, -5.4, -3.2, 20.9, -2.4, 19.2, (0, 0)))

        # 三面大面積清透全景玻璃
        el.append(make_box("pano_glass_back", -3.2, -2.4, -4.6, 19.2, 21.0, -4.2, (1, 1)))
        el.append(make_box("pano_glass_left", -4.6, -2.4, -3.2, -4.2, 21.0, 19.2, (1, 1)))
        el.append(make_box("pano_glass_right", 20.2, -2.4, -3.2, 20.6, 21.0, 19.2, (1, 1)))

        # 冷白 LED 垂直邊條（四角落內側）
        el.append(make_box("led_strip_bl", -3.4, -2.2, -3.6, -2.8, 20.8, -3.0, (3, 0)))
        el.append(make_box("led_strip_br", 18.8, -2.2, -3.6, 19.4, 20.8, -3.0, (3, 0)))
        el.append(make_box("led_strip_fl", -3.4, -2.2, 19.0, -2.8, 20.8, 19.6, (3, 0)))
        el.append(make_box("led_strip_fr", 18.8, -2.2, 19.0, 19.4, 20.8, 19.6, (3, 0)))

        # 鋁合金扶手＋現代海晶環形頂燈
        el.append(make_box("handrail_back", -2.4, 3.8, -3.7, 18.4, 4.5, -3.1, (0, 2)))
        el.append(make_box("ceiling_led_panel", 4.0, 20.5, 4.0, 12.0, 21.4, 12.0, (2, 1)))

    else:
        # 切製銅工業貨梯：黃黑警示踢腳帶 + 深板岩下牆 + 銅鐵工業格柵上牆 + 雙籠燈
        el.append(make_box("hazard_back", -3.2, -5.4, -5.0, 19.2, -2.8, -3.9, (0, 2)))
        el.append(make_box("hazard_left", -5.0, -5.4, -3.2, -3.9, -2.8, 19.2, (0, 2)))
        el.append(make_box("hazard_right", 19.9, -5.4, -3.2, 21.0, -2.8, 19.2, (0, 2)))

        el.append(make_box("freight_back_lo", -3.2, -2.8, -4.9, 19.2, 5.2, -4.0, (0, 0)))
        el.append(make_box("freight_back_grate", -3.2, 5.2, -4.7, 19.2, 20.8, -4.1, (1, 1)))
        el.append(make_box("freight_left_lo", -4.9, -2.8, -3.2, -4.0, 5.2, 19.2, (0, 0)))
        el.append(make_box("freight_left_grate", -4.7, 5.2, -3.2, -4.1, 20.8, 19.2, (1, 1)))
        el.append(make_box("freight_right_lo", 20.0, -2.8, -3.2, 20.9, 5.2, 19.2, (0, 0)))
        el.append(make_box("freight_right_grate", 20.1, 5.2, -3.2, 20.7, 20.8, 19.2, (1, 1)))

        # 切製銅重型防撞欄杆
        el.append(make_box("copper_guard_b", -3.0, 4.8, -3.7, 19.0, 6.0, -2.8, (3, 0)))
        el.append(make_box("copper_guard_l", -3.7, 4.8, -2.8, -2.8, 6.0, 18.8, (3, 0)))
        el.append(make_box("copper_guard_r", 18.8, 4.8, -2.8, 19.7, 6.0, 18.8, (3, 0)))

        # 雙工業暖光籠燈
        el.append(make_box("cage_lamp_l", 2.0, 19.4, 6.4, 5.6, 21.4, 9.6, (2, 1)))
        el.append(make_box("cage_lamp_r", 10.4, 19.4, 6.4, 14.0, 21.4, 9.6, (2, 1)))

    # 5. 正面門楣橫樑（+Z，與內滑門上方對齊）
    el.append(make_box("door_lintel", -3.2, 19.8, 19.4, 19.2, 21.4, 21.1, (0, 2)))

    return {
        "textures": {
            "0": f"sfutilitybridge:item/elevator/{theme_name}",
            "particle": f"sfutilitybridge:item/elevator/{theme_name}",
        },
        "elements": el,
        "display": cabin_display_transforms(),
    }


# =============================================================================
# 4. 4 件 Slimefun 物品 64×64 專屬貼圖＋模型
# =============================================================================

def draw_pulley_icon_64() -> Canvas:
    """SFU_ELEVATOR_PULLEY：電梯捲揚機主機（鑄鐵框＋黃銅捲線鼓＋齒輪＋紅石超頻燈）"""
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

    # 主機外框
    c.rect(6, 6, 52, 52, slate)
    c.border(6, 6, 52, 52, slate_lo, 3)
    c.border(9, 9, 46, 46, slate_hi, 2)
    # 四角固定螺栓
    for rx, ry in ((12, 12), (48, 12), (12, 48), (48, 48)):
        c.rect(rx, ry, 4, 4, brass_hi)
        c.rect(rx + 2, ry + 2, 2, 2, brass_lo)
    # 中央凹槽與橫向鋼索捲筒
    c.rect(14, 18, 36, 26, slate_lo)
    c.rect(16, 22, 32, 18, brass)
    for x in range(18, 46, 3):
        c.rect(x, 22, 1, 18, cable)
        c.rect(x + 1, 22, 1, 18, brass_hi)
    # 兩側捲筒護盤與齒輪
    c.rect(13, 19, 4, 24, copper)
    c.rect(47, 19, 4, 24, copper)
    c.circle(32, 31, 7, brass_lo, ring_inner=4)
    c.circle(32, 31, 4, glow)
    # 底部垂直鋼索出口＋通量超頻指示條
    c.rect(29, 44, 6, 14, cable)
    c.rect(31, 44, 2, 14, slate_hi)
    c.rect(18, 49, 8, 4, glow)
    c.rect(38, 49, 8, 4, glow)
    return c


def draw_call_panel_icon_64() -> Canvas:
    """SFU_ELEVATOR_CALL_PANEL：樓層呼叫面板（深板岩壁板＋銅框＋發光上下鍵＋樓層小屏）"""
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

    # 外層切製銅框＋深板岩面板
    c.rect(10, 6, 44, 52, copper)
    c.border(10, 6, 44, 52, copper_lo, 3)
    c.border(13, 9, 38, 46, copper_hi, 2)
    c.rect(16, 12, 32, 40, slate)
    # 頂部數位樓層螢幕
    c.rect(20, 15, 24, 10, screen)
    c.border(20, 15, 24, 10, slate_lo, 1)
    # 螢幕顯示「▲ 3F」感像素
    c.rect(24, 18, 4, 4, cyan)
    c.rect(31, 17, 9, 2, amber)
    c.rect(31, 21, 7, 2, amber)
    # 上行按鈕（發光青藍上三角）
    c.circle(32, 33, 6.2, slate_hi)
    c.circle(32, 33, 4.8, slate_lo)
    for dy in range(4):
        c.rect(32 - dy, 30 + dy, dy * 2 + 1, 1, cyan)
    # 下行按鈕（暖琥珀下三角）
    c.circle(32, 45, 6.2, slate_hi)
    c.circle(32, 45, 4.8, slate_lo)
    for dy in range(4):
        c.rect(32 - (3 - dy), 43 + dy, (3 - dy) * 2 + 1, 1, amber)
    return c


def draw_cabin_kit_icon_64() -> Canvas:
    """SFU_ELEVATOR_CABIN_KIT：轎廂主題套件（胡桃木／全景玻璃／切製銅三主題樣板箱）"""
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

    # 提把
    c.rect(22, 8, 20, 4, brass)
    c.rect(22, 12, 4, 6, brass)
    c.rect(38, 12, 4, 6, brass)
    # 外箱底座
    c.rect(8, 16, 48, 40, walnut)
    c.border(8, 16, 48, 40, walnut_lo, 3)
    c.border(11, 19, 42, 34, brass, 2)
    # 三格主題樣板卡（胡桃木 / 全景玻璃 / 切製銅）
    # 1. 左：胡桃木黃銅
    c.rect(14, 24, 10, 24, walnut)
    c.border(14, 24, 10, 24, brass_hi, 1)
    c.rect(17, 30, 4, 10, brass)
    # 2. 中：全景玻璃
    c.rect(27, 24, 10, 24, glass)
    c.border(27, 24, 10, 24, iron, 1)
    c.line(29, 32, 35, 26, glass_hi, 2)
    # 3. 右：切製銅工業
    c.rect(40, 24, 10, 24, copper)
    c.border(40, 24, 10, 24, copper_hi, 1)
    c.rect(42, 40, 6, 4, hex_rgba("#F2B632"))
    # 中央黃銅鎖扣
    c.rect(28, 17, 8, 6, brass_hi)
    c.rect(30, 19, 4, 2, walnut_lo)
    return c


def draw_wrench_icon_64() -> Canvas:
    """SFU_ELEVATOR_WRENCH：電梯調校扳手（銅鐵雙頭斜向扳手＋紅石訊號核心）"""
    c = Canvas(64, 64, (0, 0, 0, 0))
    steel = hex_rgba("#B4C0CE")
    steel_hi = hex_rgba("#E4ECF5")
    steel_lo = hex_rgba("#5A6573")
    copper = hex_rgba("#C86D46")
    copper_hi = hex_rgba("#EE9C74")
    copper_lo = hex_rgba("#7D3F24")
    redstone = hex_rgba("#F23D3D")
    redstone_hi = hex_rgba("#FF9B9B")

    # 斜向主柄（左下到右上）
    c.line(16, 48, 44, 20, copper_lo, 9)
    c.line(16, 48, 44, 20, copper, 7)
    c.line(18, 46, 42, 22, copper_hi, 2)

    # 右上開口鋼質扳手頭
    c.circle(46, 18, 11, steel_lo)
    c.circle(46, 18, 9.2, steel)
    c.circle(46, 18, 7.5, steel_hi, ring_inner=5.8)
    # 挖出扳手開口槽
    for dy in range(-5, 5):
        for dx in range(-5, 5):
            if dx + dy > -2:
                c.set(50 + dx, 14 + dy, (0, 0, 0, 0), overwrite=True)

    # 左下尾端套筒環＋紅石校準指示珠
    c.circle(15, 49, 7.5, steel_lo)
    c.circle(15, 49, 5.8, steel)
    c.circle(15, 49, 2.8, (0, 0, 0, 0))
    # 柄身中段紅石訊號珠
    c.circle(31, 33, 3.8, steel_lo)
    c.circle(31, 33, 2.6, redstone)
    c.set(30, 32, redstone_hi)
    return c


def build_block_item_model(tex_name: str, height_scale: float = 16.0) -> Dict[str, Any]:
    return {
        "textures": {
            "tex": f"sfutilitybridge:item/elevator/{tex_name}",
            "particle": f"sfutilitybridge:item/elevator/{tex_name}",
        },
        "elements": [
            {
                "name": f"{tex_name}_cube",
                "from": [1, 1, 1],
                "to": [15, round(height_scale - 1, 2), 15],
                "faces": {
                    f: {"uv": [1.5, 1.5, 14.5, 14.5], "texture": "#tex"}
                    for f in ("north", "south", "east", "west", "up", "down")
                },
            }
        ],
        "display": {
            "gui": {"rotation": [30, 45, 0], "translation": [0, 0, 0], "scale": [0.625, 0.625, 0.625]},
            "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
            "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.5, 0.5, 0.5]},
            "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
            "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
        },
    }


def build_flat_item_model(tex_name: str, handheld: bool = False) -> Dict[str, Any]:
    return {
        "parent": "minecraft:item/handheld" if handheld else "minecraft:item/generated",
        "textures": {"layer0": f"sfutilitybridge:item/elevator/{tex_name}"},
    }


# =============================================================================
# 5. Blockbench (.bbmodel) 匯出與寫檔工具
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
    # 1. 產出 3 款 3D 主題轎廂（64×64 圖集 + JSON 模型 + items 定義 + .bbmodel）
    cabin_specs = [
        ("cabin_walnut_brass", "walnut", build_walnut_brass_atlas),
        ("cabin_panorama_glass", "panorama", build_panorama_glass_atlas),
        ("cabin_copper_freight", "copper", build_copper_freight_atlas),
    ]
    for name, style, atlas_fn in cabin_specs:
        atlas = atlas_fn()
        png_path = TEX_DIR / f"{name}.png"
        png_bytes = write_png(png_path, atlas.width, atlas.height, atlas.pixels)
        model_json = build_cabin_model(name, style)
        write_model_json(name, model_json)
        write_item_def(name)
        export_bbmodel(BBMODEL_DIR / f"{name}.bbmodel", name, model_json, png_path, png_bytes, tex_size=64)
        print(f"[OK] {name}: {len(model_json['elements'])} elements, {len(png_bytes)} bytes PNG + .bbmodel")

    # 2. 產出 4 件 Slimefun 物品 64×64 專屬貼圖與模型
    item_specs = [
        ("pulley", draw_pulley_icon_64(), build_block_item_model("pulley")),
        ("call_panel", draw_call_panel_icon_64(), build_block_item_model("call_panel")),
        ("cabin_kit", draw_cabin_kit_icon_64(), build_flat_item_model("cabin_kit", handheld=False)),
        ("wrench", draw_wrench_icon_64(), build_flat_item_model("wrench", handheld=True)),
    ]
    for name, canvas, model_json in item_specs:
        png_path = TEX_DIR / f"{name}.png"
        png_bytes = write_png(png_path, canvas.width, canvas.height, canvas.pixels)
        write_model_json(name, model_json)
        write_item_def(name)
        print(f"[OK] item/{name}: {len(png_bytes)} bytes 64x64 PNG")


if __name__ == "__main__":
    main()
