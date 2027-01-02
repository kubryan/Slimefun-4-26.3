#!/usr/bin/env python3
"""
SFUtilityBridge Phase 3 — 復古木質留聲機純視覺資源包資產生成器（純 Python 標準庫，無第三方依賴）。

嚴格遵守美術定位：
- 溫潤深胡桃木／橡木橫紋（#4A2E1B / #6B4226 / #8C5A35）
- 仿古霧面黃銅細邊框（#C9A24B / #E3C578）
- 米白羊皮紙標籤（#EFE3C8）
- 黑膠唱片深炭黑（#1E1C1A）與暖琥珀色微光（#F2A649）
- 嚴禁任何工業風元素（不使用鋼板、鍛鐵、鉚釘、齒輪或冷灰金屬）

執行後自動產出：
1. resourcepack/java/assets/sfutilitybridge/textures/gui/music_player_bg.png (256x256, 1:1 涵蓋 176x222 雙層箱子)
2. resourcepack/java/assets/sfutilitybridge/font/music_ui.json
3. resourcepack/java/assets/sfutilitybridge/textures/item/music/*.png (28 張 16x16 復古木質圖示)
4. resourcepack/java/assets/sfutilitybridge/items/music/*.json (Minecraft 26.3 item_model)
5. resourcepack/java/assets/sfutilitybridge/models/item/music/*.json
"""

from __future__ import annotations

import json
import math
import struct
import zlib
from pathlib import Path
from typing import Dict, List, Tuple

RGBA = Tuple[int, int, int, int]

ROOT_DIR = Path(__file__).resolve().parent.parent
JAVA_ASSETS = ROOT_DIR / "java" / "assets" / "sfutilitybridge"
TEX_GUI_DIR = JAVA_ASSETS / "textures" / "gui"
TEX_ITEM_DIR = JAVA_ASSETS / "textures" / "item" / "music"
ITEMS_DIR = JAVA_ASSETS / "items" / "music"
MODELS_DIR = JAVA_ASSETS / "models" / "item" / "music"
FONT_DIR = JAVA_ASSETS / "font"


def hex_rgba(h: str, a: int = 255) -> RGBA:
    h = h.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


def blend(dst: RGBA, src: RGBA) -> RGBA:
    sa = src[3] / 255.0
    da = dst[3] / 255.0
    out_a = sa + da * (1.0 - sa)
    if out_a <= 0.0:
        return (0, 0, 0, 0)
    r = int(round((src[0] * sa + dst[0] * da * (1.0 - sa)) / out_a))
    g = int(round((src[1] * sa + dst[1] * da * (1.0 - sa)) / out_a))
    b = int(round((src[2] * sa + dst[2] * da * (1.0 - sa)) / out_a))
    return (min(255, max(0, r)), min(255, max(0, g)), min(255, max(0, b)), int(round(out_a * 255)))


def write_png(path: Path, width: int, height: int, pixels: List[RGBA]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    raw = bytearray()
    for y in range(height):
        raw.append(0)  # Filter type 0 (None)
        row_start = y * width
        for x in range(width):
            r, g, b, a = pixels[row_start + x]
            raw.extend((r, g, b, a))

    def chunk(tag: bytes, data: bytes) -> bytes:
        crc = zlib.crc32(tag + data) & 0xFFFFFFFF
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", crc)

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    compressed = zlib.compress(bytes(raw), level=9)
    png_bytes = (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", ihdr)
        + chunk(b"IDAT", compressed)
        + chunk(b"IEND", b"")
    )
    path.write_bytes(png_bytes)


class Canvas:
    def __init__(self, width: int, height: int, fill: RGBA = (0, 0, 0, 0)) -> None:
        self.width = width
        self.height = height
        self.pixels: List[RGBA] = [fill] * (width * height)

    def set(self, x: int, y: int, color: RGBA) -> None:
        if 0 <= x < self.width and 0 <= y < self.height:
            if color[3] == 255:
                self.pixels[y * self.width + x] = color
            elif color[3] > 0:
                idx = y * self.width + x
                self.pixels[idx] = blend(self.pixels[idx], color)

    def fill_rect(self, x0: int, y0: int, w: int, h: int, color: RGBA) -> None:
        for y in range(y0, y0 + h):
            for x in range(x0, x0 + w):
                self.set(x, y, color)

    def stroke_rect(self, x0: int, y0: int, w: int, h: int, color: RGBA) -> None:
        for x in range(x0, x0 + w):
            self.set(x, y0, color)
            self.set(x, y0 + h - 1, color)
        for y in range(y0, y0 + h):
            self.set(x0, y, color)
            self.set(x0 + w - 1, y, color)

    def save(self, path: Path) -> None:
        write_png(path, self.width, self.height, self.pixels)


# 復古木質留聲機統一色票
C_TRANSPARENT = (0, 0, 0, 0)
C_WALNUT_DEEP = hex_rgba("#362013")
C_WALNUT_DARK = hex_rgba("#4A2E1B")
C_WALNUT_MID = hex_rgba("#6B4226")
C_OAK_WARM = hex_rgba("#8C5A35")
C_OAK_LIGHT = hex_rgba("#B07D50")
C_BRASS_DARK = hex_rgba("#8E6C2A")
C_BRASS_MID = hex_rgba("#C9A24B")
C_BRASS_LIGHT = hex_rgba("#E3C578")
C_BRASS_SHINE = hex_rgba("#F7E5AE")
C_PARCHMENT_DARK = hex_rgba("#CFC09E")
C_PARCHMENT = hex_rgba("#EFE3C8")
C_PARCHMENT_BRIGHT = hex_rgba("#FAF3E0")
C_VINYL_DARK = hex_rgba("#161413")
C_VINYL = hex_rgba("#1E1C1A")
C_VINYL_GROOVE = hex_rgba("#332F2C")
C_AMBER_DARK = hex_rgba("#B86B1F")
C_AMBER = hex_rgba("#F2A649")
C_AMBER_GLOW = hex_rgba("#FFD685")
C_EMERALD_DARK = hex_rgba("#216E45")
C_EMERALD = hex_rgba("#3BA86B")
C_EMERALD_LIGHT = hex_rgba("#76DB9F")
C_CRIMSON_DARK = hex_rgba("#6E1E1A")
C_CRIMSON = hex_rgba("#A8322D")
C_CRIMSON_LIGHT = hex_rgba("#D95B52")
C_PORCELAIN_BLUE = hex_rgba("#3B6E8C")
C_PORCELAIN_LIGHT = hex_rgba("#75B4D4")
C_SLOT_WELL = hex_rgba("#2D1B10")
C_SLOT_INNER = hex_rgba("#3D2517")
C_SLOT_BEVEL_HI = hex_rgba("#7C5030")


def wood_grain_color(x: int, y: int, base: RGBA, delta_scale: int = 9) -> RGBA:
    """柔和胡桃木／橡木橫向木紋（有機自然起伏，無工業網格感）。"""
    wave = math.sin(y * 0.65 + math.sin(x * 0.07) * 1.4) * 0.6 + math.sin((y * 1.7 + x * 0.04)) * 0.4
    delta = int(round(wave * delta_scale))
    return (
        min(255, max(0, base[0] + delta)),
        min(255, max(0, base[1] + int(delta * 0.8))),
        min(255, max(0, base[2] + int(delta * 0.65))),
        base[3],
    )


def build_background_gui() -> Path:
    """
    建立 256x256 復古木質留聲機 54 格雙層箱子底圖（實際可視區塊 0..176 x 0..222）。
    字型設定 height=256, ascent=13 即可 1:1 零縮放失真覆蓋整個箱子介面。
    """
    c = Canvas(256, 256, C_TRANSPARENT)
    w, h = 176, 222

    # 1. 主胡桃木外框底板（圓潤倒角 2px）
    for y in range(h):
        for x in range(w):
            # 去掉最外四角 1px 呈現柔和木框倒角
            if (x in (0, w - 1) and y in (0, 1, h - 2, h - 1)) or (x in (1, w - 2) and y in (0, h - 1)):
                continue
            c.set(x, y, wood_grain_color(x, y, C_WALNUT_MID, delta_scale=8))

    # 2. 外層深胡桃榫接木框陰影與亮面立體邊
    for x in range(2, w - 2):
        c.set(x, 0, C_WALNUT_DEEP)
        c.set(x, 1, C_OAK_WARM)
        c.set(x, 2, C_OAK_LIGHT)
        c.set(x, h - 1, C_WALNUT_DEEP)
        c.set(x, h - 2, C_WALNUT_DARK)
    for y in range(2, h - 2):
        c.set(0, y, C_WALNUT_DEEP)
        c.set(1, y, C_OAK_WARM)
        c.set(2, y, C_OAK_LIGHT)
        c.set(w - 1, y, C_WALNUT_DEEP)
        c.set(w - 2, y, C_WALNUT_DARK)
    # 內角斜邊柔化
    for cx, cy in ((1, 1), (w - 2, 1), (1, h - 2), (w - 2, h - 2)):
        c.set(cx, cy, C_WALNUT_DEEP)

    # 3. 仿古霧面黃銅細邊飾條（內縮 3px，四隅雕花小金點，非工業鉚釘）
    c.stroke_rect(3, 3, w - 6, h - 6, C_BRASS_DARK)
    c.stroke_rect(4, 4, w - 8, h - 8, C_BRASS_MID)
    for cx, cy in ((4, 4), (w - 5, 4), (4, h - 5), (w - 5, h - 5)):
        c.set(cx, cy, C_BRASS_LIGHT)

    # 4. 頂部胡桃木標題銘牌區（y = 5..16，預留 x = 8..168 給疊加米白／暖金文字標題）
    for y in range(5, 16):
        for x in range(6, w - 6):
            c.set(x, y, wood_grain_color(x, y, C_WALNUT_DARK, delta_scale=5))
    c.stroke_rect(6, 5, w - 12, 11, C_BRASS_DARK)
    for x in range(7, w - 7):
        c.set(x, 15, C_WALNUT_DEEP)
    # 右側小型復古音符浮雕點綴（不干擾左側標題文字）
    for dx, dy in ((0, 3), (1, 3), (1, 2), (1, 1), (2, 0), (3, 0), (3, 1), (3, 2), (2, 2)):
        c.set(w - 16 + dx, 8 + dy, C_BRASS_MID)

    # 5. 頂排導覽木槽（Row 0：slots 0..8，y = 17..35）
    for y in range(16, 36):
        for x in range(6, w - 6):
            c.set(x, y, wood_grain_color(x, y, C_OAK_WARM, delta_scale=6))
    # 頂排與主架之間的細黃銅分隔線
    for x in range(6, w - 6):
        c.set(x, 35, C_BRASS_MID)
        c.set(x, 36, C_WALNUT_DEEP)

    # 6. 中央黑膠唱片陳列架（Rows 1..4，y = 36..107）
    # 左右木柱（col 0 與 col 8：x = 6..25, x = 151..170）採深胡桃木紋，襯托翻頁捲軸鍵
    for y in range(36, 107):
        for x in range(6, 25):
            c.set(x, y, wood_grain_color(x, y, C_WALNUT_DARK, delta_scale=6))
        for x in range(151, w - 6):
            c.set(x, y, wood_grain_color(x, y, C_WALNUT_DARK, delta_scale=6))
    # 中央 28 格黑膠櫃背板（cols 1..7：x = 25..151，y = 36..107）
    for y in range(36, 107):
        for x in range(25, 151):
            c.set(x, y, wood_grain_color(x, y, C_WALNUT_DEEP, delta_scale=4))
    c.stroke_rect(24, 36, 128, 71, C_BRASS_DARK)

    # 7. 底部復古黃銅控制盤（Row 5：slots 45..53，y = 107..125）
    for x in range(6, w - 6):
        c.set(x, 106, C_BRASS_MID)
    for y in range(107, 125):
        for x in range(6, w - 6):
            c.set(x, y, wood_grain_color(x, y, C_WALNUT_DARK, delta_scale=6))
    for x in range(6, w - 6):
        c.set(x, 125, C_BRASS_DARK)

    # 8. 繪製 54 個精緻槽位框（依區域微調色調，維持清晰格線與立體內凹）
    def draw_slot(sx: int, sy: int, well: RGBA, inner: RGBA, hi: RGBA, accent_border: RGBA | None = None) -> None:
        c.fill_rect(sx, sy, 18, 18, inner)
        # 內凹立體陰影（上左深、下右柔亮）
        for x in range(sx, sx + 18):
            c.set(x, sy, well)
            c.set(x, sy + 17, hi)
        for y in range(sy, sy + 18):
            c.set(sx, y, well)
            c.set(sx + 17, y, hi)
        c.set(sx + 17, sy, inner)
        c.set(sx, sy + 17, inner)
        if accent_border is not None:
            c.set(sx, sy, accent_border)
            c.set(sx + 17, sy + 17, accent_border)

    # 頂排 9 格（按鈕槽，淺木嵌槽）
    for col in range(9):
        sx = 7 + col * 18
        sy = 17
        # 槽位 4（目前播放狀態）加一點仿古黃銅點綴
        accent = C_BRASS_MID if col == 4 else None
        draw_slot(sx, sy, C_WALNUT_DEEP, hex_rgba("#52331E"), C_OAK_LIGHT, accent)

    # 中央 28 格黑膠唱片槽（深胡桃內襯＋微微暖木木架底邊）
    for row in range(1, 5):
        sy = 17 + row * 18
        for col in range(1, 8):
            sx = 7 + col * 18
            draw_slot(sx, sy, hex_rgba("#21120A"), C_SLOT_WELL, hex_rgba("#5B3A23"))
        # 左側槽位 27（row=3, col=0）與右側槽位 35（row=3, col=8）做雅致翻頁凹槽；其餘邊框格透出純胡桃木柱
        if row == 3:
            draw_slot(7, sy, C_WALNUT_DEEP, C_SLOT_INNER, C_BRASS_DARK)
            draw_slot(7 + 8 * 18, sy, C_WALNUT_DEEP, C_SLOT_INNER, C_BRASS_DARK)

    # 底部控制列（row=5：45..51 與 53 為控制鈕，52 留純木板裝飾）
    for col in range(9):
        if col == 7:
            # 槽位 52：小小黃銅音符飾徽
            mx = 7 + col * 18 + 6
            my = 17 + 5 * 18 + 5
            for dx, dy in ((0, 5), (1, 5), (1, 4), (1, 3), (1, 2), (1, 1), (2, 0), (3, 0), (4, 0), (4, 1), (4, 2), (4, 3), (4, 4), (3, 4)):
                c.set(mx + dx, my + dy, C_BRASS_DARK)
            continue
        sx = 7 + col * 18
        sy = 17 + 5 * 18
        draw_slot(sx, sy, C_WALNUT_DEEP, C_SLOT_INNER, C_BRASS_MID)

    # 9. 「物品欄 / Inventory」米白羊皮紙標籤條（y = 126..137，讓原版 #404040 深灰文字清晰可讀！）
    c.fill_rect(6, 126, w - 12, 12, C_PARCHMENT)
    for x in range(6, w - 6):
        c.set(x, 126, C_PARCHMENT_BRIGHT)
        c.set(x, 137, C_PARCHMENT_DARK)
    c.set(6, 126, C_BRASS_DARK)
    c.set(w - 7, 126, C_BRASS_DARK)
    c.set(6, 137, C_BRASS_DARK)
    c.set(w - 7, 137, C_BRASS_DARK)

    # 10. 玩家下方背包木框（3x9 + 1x9 快捷欄，y = 139..215）
    for row in range(3):
        sy = 139 + row * 18
        for col in range(9):
            sx = 7 + col * 18
            draw_slot(sx, sy, C_WALNUT_DEEP, hex_rgba("#5A3923"), C_OAK_LIGHT)
    # 快捷欄
    for col in range(9):
        sx = 7 + col * 18
        draw_slot(sx, 197, C_WALNUT_DEEP, hex_rgba("#54341F"), C_BRASS_DARK)

    out_path = TEX_GUI_DIR / "music_player_bg.png"
    c.save(out_path)
    return out_path


def render_grid(rows: List[str], palette: Dict[str, RGBA]) -> Canvas:
    assert len(rows) == 16, f"Expected 16 rows, got {len(rows)}"
    c = Canvas(16, 16, C_TRANSPARENT)
    for y, row in enumerate(rows):
        assert len(row) == 16, f"Row {y} expected length 16, got {len(row)}"
        for x, ch in enumerate(row):
            if ch != "." and ch != " ":
                c.set(x, y, palette[ch])
    return c


COMMON_PALETTE: Dict[str, RGBA] = {
    "W": C_WALNUT_DEEP,
    "w": C_WALNUT_DARK,
    "m": C_WALNUT_MID,
    "o": C_OAK_WARM,
    "l": C_OAK_LIGHT,
    "B": C_BRASS_DARK,
    "b": C_BRASS_MID,
    "g": C_BRASS_LIGHT,
    "s": C_BRASS_SHINE,
    "P": C_PARCHMENT_DARK,
    "p": C_PARCHMENT,
    "q": C_PARCHMENT_BRIGHT,
    "V": C_VINYL_DARK,
    "v": C_VINYL,
    "r": C_VINYL_GROOVE,
    "A": C_AMBER_DARK,
    "a": C_AMBER,
    "y": C_AMBER_GLOW,
    "E": C_EMERALD_DARK,
    "e": C_EMERALD,
    "f": C_EMERALD_LIGHT,
    "R": C_CRIMSON_DARK,
    "c": C_CRIMSON,
    "k": C_CRIMSON_LIGHT,
    "C": C_PORCELAIN_BLUE,
    "i": C_PORCELAIN_LIGHT,
}


def build_vinyl_canvas(label_outer: RGBA, label_inner: RGBA, celadon_detail: bool = False) -> Canvas:
    """精緻 16x16 復古黑膠唱片（含光澤紋路與中心紙標）。"""
    c = Canvas(16, 16, C_TRANSPARENT)
    cx, cy = 7.5, 7.5
    for y in range(16):
        for x in range(16):
            dist = math.hypot(x - cx, y - cy)
            if dist <= 7.2:
                if dist >= 6.4:
                    c.set(x, y, C_VINYL_DARK)
                elif dist <= 2.6:
                    if dist <= 0.9:
                        c.set(x, y, C_WALNUT_DEEP)
                    elif dist <= 1.8:
                        c.set(x, y, label_inner)
                    else:
                        c.set(x, y, label_outer)
                else:
                    # 模擬唱片同心溝槽與對角微弱暖光反光
                    angle = math.atan2(y - cy, x - cx)
                    sheen = (abs(angle + 2.35) < 0.45) or (abs(angle - 0.78) < 0.45)
                    if sheen and 3.5 <= dist <= 5.8:
                        c.set(x, y, hex_rgba("#4A423B"))
                    elif int(round(dist)) % 2 == 0:
                        c.set(x, y, C_VINYL_GROOVE)
                    else:
                        c.set(x, y, C_VINYL)
    if celadon_detail:
        # 青花瓷典雅釉藍細紋點綴於唱片標籤外環
        for px, py in ((6, 5), (9, 5), (5, 7), (10, 8), (6, 10), (9, 10)):
            c.set(px, py, C_PORCELAIN_LIGHT)
        for px, py in ((7, 5), (8, 10), (5, 8), (10, 7)):
            c.set(px, py, C_PORCELAIN_BLUE)
    # 細緻黃銅保護外圈高光點
    c.set(4, 2, C_BRASS_DARK)
    c.set(11, 13, C_BRASS_DARK)
    return c


ICONS_GRID: Dict[str, List[str]] = {
    # 1. 全部曲目：復古黃銅雙音符徽章
    "tab_all": [
        "................",
        "......BBBB......",
        "....BBbggbBB....",
        "...BbgssssgbB...",
        "..BbsmmmmmmgbB..",
        "..BgmmBBBBmmgB..",
        "..BgmBgsgbmmgB..",
        "..BgmmbmmbmmgB..",
        "..BgmmbmmbmmgB..",
        "..BgBgbmmBgbB...",
        "..BgsgbmmgsgbB..",
        "..BgBBbmmBBbgB..",
        "...BbgmmmmgbB...",
        "....BBbggbBB....",
        "......BBBB......",
        "................",
    ],
    # 2. 我的收藏：暖金色木雕五角星
    "tab_favorites": [
        "................",
        ".......BB.......",
        "......BsgB......",
        "......BgyB......",
        ".....BbgabB.....",
        ".BBBBbgaygbBBBB.",
        ".BsgggayyagggbB.",
        "..BbgaayyaagbB..",
        "...BbgayyagbB...",
        "....BgaaaagB....",
        "...BbgabbaabB...",
        "...BgaB..BagB...",
        "..BbgaB..BabB...",
        "..BBbB....BbbB..",
        "...BB......BB...",
        "................",
    ],
    # 3. 精選歌單：胡桃木黑膠唱片收納箱
    "tab_playlists": [
        "................",
        "....VVVVVV......",
        "...VvrvrvrVV....",
        "..VvppppvrvvV...",
        "..WppppppvvvW...",
        ".WBBBBBBBBBBBW..",
        ".WoooooooooooW..",
        ".WommmmmmmmmwW..",
        ".WomBBggggBBwW..",
        ".WomBppppppBwW..",
        ".WomBBBBBBBBwW..",
        ".WommmmmmmmmwW..",
        ".WwwwwwwwwwwwW..",
        ".WWWWWWWWWWWWW..",
        "................",
        "................",
    ],
    # 4. 分類輪切：羊皮紙索引標籤夾
    "tab_category": [
        "................",
        "................",
        "..WWWWWW........",
        ".WlooooolW......",
        ".WloBBBBolWWWW..",
        ".WlooooooooooW..",
        ".WmpppppppppmW..",
        ".WmpqqqqqqqpmW..",
        ".WmpPpppppppmW..",
        ".WmpqqqqqqqpmW..",
        ".WmpPpppppppmW..",
        ".WmpppppppppmW..",
        ".WmmmmmmmmmmmW..",
        ".WWWWWWWWWWWWW..",
        "................",
        "................",
    ],
    # 5. 排序切換：羊皮紙階梯條＋黃銅箭頭
    "btn_sort": [
        "................",
        "..WWWWWWWWWWWW..",
        ".WmmmmmmmmmmmmW.",
        ".WmpppppppmBbmW.",
        ".WmPPPPPPPmBbmW.",
        ".WmmmmmmmmmBbmW.",
        ".WmpppppmmmBbmW.",
        ".WmPPPPPmmmBbmW.",
        ".WmmmmmmmmBBbBW.",
        ".WmpppmmmmBggbW.",
        ".WmPPPmmmmmBbBW.",
        ".WmmmmmmmmmmBW..",
        ".WwwwwwwwwwwwwW.",
        "..WWWWWWWWWWWW..",
        "................",
        "................",
    ],
    # 6. 目前播放狀態：復古木質留聲機（黃銅大喇叭＋胡桃底座）
    "status_gramophone": [
        "................",
        "........BBBB....",
        ".......BgsggB...",
        "......BgssggbB..",
        ".....BgssggbbB..",
        "....BgsgggbbB...",
        ".....BgggbbB....",
        "......BbbBB.....",
        ".......BbB......",
        "...VVVVVbVVV....",
        "..WBBBBBBBBBW...",
        "..WlooooooolW...",
        "..WomBBggBBwW...",
        "..WommmmmmmwW...",
        "..WWWWWWWWWWW...",
        "................",
    ],
    # 7. 收藏模式開啟：發光琥珀金星印章
    "btn_fav_mode_on": [
        "................",
        "..BBBBBBBBBBBB..",
        ".BgsyyyyyyyyggB.",
        ".BgyAAayyaAAygB.",
        ".BgyAayyyyaAygB.",
        ".BgaayyyyyyaagB.",
        ".BgyayyyyyyaygB.",
        ".BgyAAyyyyAAygB.",
        ".BgyAayyyyyaAgB.",
        ".BgyAayAAyaAygB.",
        ".BgyAAaAAaAAygB.",
        ".BgyyAAAAAAyygB.",
        ".BggyyyyyyyygbB.",
        "..BBBBBBBBBBBB..",
        "................",
        "................",
    ],
    # 8. 收藏模式關閉：低調胡桃木暗星印章
    "btn_fav_mode_off": [
        "................",
        "..WWWWWWWWWWWW..",
        ".WmmmmmmmmmmmmW.",
        ".WmmmmmWWmmmmmW.",
        ".WmmmmWllWmmmmW.",
        ".WmmWWloooWWmmW.",
        ".WmmWlooooolWmW.",
        ".WmmmWlooolWmmW.",
        ".WmmmmWlolWmmmW.",
        ".WmmmWloWolWmmW.",
        ".WmmmWlWWloWmmW.",
        ".WmmmmWWmmWWmmW.",
        ".WwwwwwwwwwwwwW.",
        "..WWWWWWWWWWWW..",
        "................",
        "................",
    ],
    # 9. 順序連播：翡翠綠寶石鑲黃銅播放三角
    "btn_play_seq": [
        "................",
        "....BB..........",
        "...BggB.........",
        "...BgEfBB.......",
        "...BgEeffBB.....",
        "...BgEeffffBB...",
        "...BgEeeffffgB..",
        "...BgEeeefffgB..",
        "...BgEeeeeffgB..",
        "...BgEeeeeefgB..",
        "...BgEeeefgBB...",
        "...BgEeegBB.....",
        "...BgEgBB.......",
        "...BggB.........",
        "....BB..........",
        "................",
    ],
    # 10. 隨機連播：暖琥珀交錯箭頭
    "btn_play_shuffle": [
        "................",
        "...........BB...",
        "..........BgyB..",
        "..BBBBB...BagyB.",
        ".BgyyyabBBbayyB.",
        ".BaaaaaygbBgyyB.",
        "..BBBBBaygBgyB..",
        ".......BgyB.BB..",
        "......BgayB.....",
        ".....BgaygB.....",
        "..BBBgaaygBB....",
        ".BgyyaaB.BgyB...",
        ".BaaaaB..BagyB..",
        "..BBBB....BgyB..",
        "...........BB...",
        "................",
    ],
    # 11. 上一首：仿古黃銅向左雙三角
    "btn_prev": [
        "................",
        "................",
        "..BB......BB....",
        ".BsgB...BBgbB...",
        ".BgbB..BgssbB...",
        ".BgbB.BgssgbB...",
        ".BgbBBgssggbB...",
        ".BgbBgssgggbB...",
        ".BgbBgssgggbB...",
        ".BgbBBgsssbbB...",
        ".BgbB.BgsgbbB...",
        ".BgbB..BggbbB...",
        ".BgbB...BBbBB...",
        "..BB......BB....",
        "................",
        "................",
    ],
    # 12. 停止播放：深紅漆木方形停止鍵
    "btn_stop": [
        "................",
        "................",
        "..BBBBBBBBBBBB..",
        ".BgsRRRRRRRRgbB.",
        ".BgRkkkkkkkkcgb.",
        ".BgRkcccccckcgb.",
        ".BgRkcccccckcgb.",
        ".BgRkcccccckcgb.",
        ".BgRkcccccckcgb.",
        ".BgRkcccccckcgb.",
        ".BgRkcccccckcgb.",
        ".BgRccccccccRgb.",
        ".BgbRRRRRRRRbbB.",
        "..BBBBBBBBBBBB..",
        "................",
        "................",
    ],
    # 13. 下一首：仿古黃銅向右雙三角
    "btn_next": [
        "................",
        "................",
        "....BB......BB..",
        "...BbgBB...BgsB.",
        "...BbssgB..BbgB.",
        "...BbgssgB.BbgB.",
        "...BbggssgBBbgB.",
        "...BbgggssgBbgB.",
        "...BbgggssgBbgB.",
        "...BbbsssgBBbgB.",
        "...BbbgsgB.BbgB.",
        "...BbbggB..BbgB.",
        "...BBbBB...BbgB.",
        "....BB......BB..",
        "................",
        "................",
    ],
    # 14. 播完即停（單輪）：淺橡木向右單箭頭＋止步線
    "btn_repeat_off": [
        "................",
        "................",
        "................",
        "........WW..WW..",
        ".......WllWWloW.",
        ".......WloWWloW.",
        "..WWWWWWloWWloW.",
        ".WllllllllWWloW.",
        ".WloooooooWWloW.",
        "..WWWWWWloWWloW.",
        ".......WloWWloW.",
        ".......WlmWWlmW.",
        "........WW..WW..",
        "................",
        "................",
        "................",
    ],
    # 15. 單曲循環：暖金色循環箭頭＋中央數字 1
    "btn_repeat_one": [
        "................",
        "....BBBBBBBB....",
        "..BBggyyyyggBB..",
        ".BgyBBggggBBagB.",
        ".BgaB..BB..BagB.",
        ".BgaB.BsyB.BggB.",
        ".BgaB..ByB..BB..",
        "..BB...ByB......",
        ".......ByB..BB..",
        "..BB...ByB.BagB.",
        ".BggB.BsyB.BagB.",
        ".BgaB..BB..BagB.",
        ".BgaBBggggBBagB.",
        "..BBggyyyyggBB..",
        "....BBBBBBBB....",
        "................",
    ],
    # 16. 列表循環：翡翠綠雙向循環箭頭
    "btn_repeat_list": [
        "................",
        ".........EE.....",
        "....EEEEEefE....",
        "..EEffffffefE...",
        ".EfEeeeeeeefE...",
        ".EfEEeeeeEEeE...",
        ".EfE......EE....",
        ".EE.............",
        ".............EE.",
        "....EE......EfE.",
        "...EeEEeeeeEEfE.",
        "...EfeeeeeeeEfE.",
        "...EfeffffffEE..",
        "....EfeEEEEE....",
        ".....EE.........",
        "................",
    ],
    # 17. 音量開啟：復古黃銅留聲機小喇叭＋暖琥珀音波
    "btn_vol_on": [
        "................",
        "..........BB....",
        "......BB..BayB..",
        ".....BsgB..BayB.",
        "....BgsgB.B.ayB.",
        "..BBbgsgB.ByayB.",
        ".BggbgsgB..ByaB.",
        ".BgbbgsgB..ByaB.",
        ".BgbbgsgB..ByaB.",
        ".BggbgsgB..ByaB.",
        "..BBbgsgB.ByayB.",
        "....BgsgB.B.ayB.",
        ".....BbgB..BayB.",
        "......BB..BayB..",
        "..........BB....",
        "................",
    ],
    # 18. 靜音狀態：暗胡桃木喇叭＋深紅斜線叉
    "btn_vol_muted": [
        "................",
        "................",
        "......WW........",
        ".....WloW..RR...",
        "....WmloW.RkR...",
        "..WWwmloWRkcR...",
        ".WmmwmloRkcR....",
        ".WmmwmlRkcR.....",
        ".WmmwmRkcR......",
        ".WmmwRkcR.......",
        "..WWRkcRW.......",
        "...RkcRoW.......",
        "..RkcRWW........",
        "..RRR...........",
        "................",
        "................",
    ],
    # 19. 區域 BGM 開啟：暖亮琥珀木屋音符燈
    "btn_context_on": [
        "................",
        ".......BB.......",
        "......BsgB......",
        ".....WWBBWW.....",
        "....WlooooolW...",
        "...WloBBBBolW...",
        "...WmByyyyBmW...",
        "...WmByaayBmW...",
        "...WmByayyBmW...",
        "...WmByaayBmW...",
        "...WmByyyyBmW...",
        "...WmoBBBBomW...",
        "...WmmmmmmmmW...",
        "..WWWWWWWWWWWW..",
        "................",
        "................",
    ],
    # 20. 區域 BGM 關閉：熄滅暗木屋燈
    "btn_context_off": [
        "................",
        ".......WW.......",
        "......WmmW......",
        ".....WWWWWW.....",
        "....WmmmmmmmW...",
        "...WmmWWWWmmW...",
        "...WmWwwwwWmW...",
        "...WmWwwwwWmW...",
        "...WmWwwwwWmW...",
        "...WmWwwwwWmW...",
        "...WmWwwwwWmW...",
        "...WmmWWWWmmW...",
        "...WwwwwwwwwW...",
        "..WWWWWWWWWWWW..",
        "................",
        "................",
    ],
    # 21. 全服廣播開啟：亮金復古黃銅搖鈴＋音波
    "btn_broadcast_on": [
        "................",
        ".......BB.......",
        "..A...BsgB...A..",
        ".Ay..BgsggB..yA.",
        ".Ay.BgsggggB.yA.",
        "..A.BgsgggbB.A..",
        "....BgsgggbB....",
        "...BgsgggggbB...",
        "...BgsgggggbB...",
        "..BgsgggggggbB..",
        "..BbbbbbbbbbbB..",
        "...BBBBBBBBBB...",
        "......BggB......",
        ".......BB.......",
        "................",
        "................",
    ],
    # 22. 全服廣播關閉：暗木靜音銅鈴＋紅斜槓
    "btn_broadcast_off": [
        "................",
        ".......WW....RR.",
        "......WmmW..RkR.",
        ".....WmoomWRkcR.",
        ".....WmoomRkcR..",
        "....WmoomRkcR...",
        "....WmooRkcR....",
        "...WmooRkcRmW...",
        "...WmoRkcRmmW...",
        "..WmoRkcRmmmW...",
        "..WwRkcRwwwwW...",
        "...RkcRWWWWW....",
        "..RkcRWmmW......",
        "..RRR..WW.......",
        "................",
        "................",
    ],
    # 23. 上一頁：羊皮紙捲軸向左翻頁箭頭
    "btn_page_prev": [
        "................",
        "..WWWWWWWWWWWW..",
        ".WloPPPPPPPPolW.",
        ".WpqqqqqqqqqqpW.",
        ".WpqpppWWpppppW.",
        ".WqppWBBWpppppW.",
        ".WqpWBggWpppppW.",
        ".WqWBgggWWWWppW.",
        ".WqWBgggWggWppW.",
        ".WqpWBggWWWWppW.",
        ".WqppWBBWpppppW.",
        ".WpqpppWWpppppW.",
        ".WppppppppppppW.",
        ".WloPPPPPPPPolW.",
        "..WWWWWWWWWWWW..",
        "................",
    ],
    # 24. 下一頁：羊皮紙捲軸向右翻頁箭頭
    "btn_page_next": [
        "................",
        "..WWWWWWWWWWWW..",
        ".WloPPPPPPPPolW.",
        ".WpqqqqqqqqqqpW.",
        ".WpppppWWpppqpW.",
        ".WpppppWBBWppqW.",
        ".WpppppWggBWpqW.",
        ".WppWWWWgggBWqW.",
        ".WppWggWgggBWqW.",
        ".WppWWWWggBWpqW.",
        ".WpppppWBBWppqW.",
        ".WpppppWWpppqpW.",
        ".WppppppppppppW.",
        ".WloPPPPPPPPolW.",
        "..WWWWWWWWWWWW..",
        "................",
    ],
    # 25. 返回主選單：復古胡桃橡木鑲板門＋黃銅門把
    "btn_back": [
        "................",
        "...WWWWWWWWWW...",
        "..WlooooooooW...",
        "..WomWWmmWWmW...",
        "..WomWloWloW....",
        "..WomWloWloW....",
        "..WomWWmmWWmW...",
        "..WoooooooooW...",
        "..WommmmmBgsW...",
        "..WomWWmmWWmW...",
        "..WomWloWloW....",
        "..WomWloWloW....",
        "..WomWWmmWWmW...",
        "..WwwwwwwwwwW...",
        "..WWWWWWWWWWW...",
        "................",
    ],
}


def write_json(path: Path, data: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


def build_font_json() -> Path:
    """
    建立 font/music_ui.json：
    - \uF808 (-8)：把箱子標題從預設 x=8 移回 x=0
    - \uE100 (256x256, height=256, ascent=13)：1:1 繪製 176x222 復古木質底圖（實寬 176，advance=177）
    - \uF829 (-169)：游標從 x=177 精準回推至 x=8，讓疊加標題文字落在木質銘牌槽內
    """
    font_data = {
        "providers": [
            {
                "type": "space",
                "advances": {
                    "\uF801": -1,
                    "\uF808": -8,
                    "\uF828": -16,
                    "\uF829": -169,
                },
            },
            {
                "type": "bitmap",
                "file": "sfutilitybridge:gui/music_player_bg.png",
                "ascent": 13,
                "height": 256,
                "chars": ["\uE100"],
            },
        ]
    }
    out_path = FONT_DIR / "music_ui.json"
    write_json(out_path, font_data)
    return out_path


def write_item_and_model_json(name: str) -> None:
    item_json = {
        "model": {
            "type": "minecraft:model",
            "model": f"sfutilitybridge:item/music/{name}",
        }
    }
    model_json = {
        "parent": "minecraft:item/generated",
        "textures": {
            "layer0": f"sfutilitybridge:item/music/{name}",
        },
    }
    write_json(ITEMS_DIR / f"{name}.json", item_json)
    write_json(MODELS_DIR / f"{name}.json", model_json)


def main() -> None:
    bg_path = build_background_gui()
    font_path = build_font_json()

    # 1. 全透明佔位格 empty.png
    generated_icons: List[str] = ["empty"]
    Canvas(16, 16, C_TRANSPARENT).save(TEX_ITEM_DIR / "empty.png")
    write_item_and_model_json("empty")

    # 2. 25 張像素手繪按鈕／分頁圖示
    for name, grid in ICONS_GRID.items():
        canvas = render_grid(grid, COMMON_PALETTE)
        canvas.save(TEX_ITEM_DIR / f"{name}.png")
        write_item_and_model_json(name)
        generated_icons.append(name)

    # 3. 通用復古黑膠封面 cover_vinyl & 周杰倫青花黑膠封面 cover_jaychou
    build_vinyl_canvas(C_AMBER, C_PARCHMENT, celadon_detail=False).save(TEX_ITEM_DIR / "cover_vinyl.png")
    write_item_and_model_json("cover_vinyl")
    generated_icons.append("cover_vinyl")

    build_vinyl_canvas(C_BRASS_LIGHT, C_PARCHMENT_BRIGHT, celadon_detail=True).save(TEX_ITEM_DIR / "cover_jaychou.png")
    write_item_and_model_json("cover_jaychou")
    generated_icons.append("cover_jaychou")

    # 統計總新增體積
    total_bytes = bg_path.stat().st_size + font_path.stat().st_size
    for name in generated_icons:
        total_bytes += (TEX_ITEM_DIR / f"{name}.png").stat().st_size
        total_bytes += (ITEMS_DIR / f"{name}.json").stat().st_size
        total_bytes += (MODELS_DIR / f"{name}.json").stat().st_size

    print(f"Generated music_player_bg.png ({bg_path.stat().st_size} bytes)")
    print(f"Generated music_ui.json ({font_path.stat().st_size} bytes)")
    print(f"Generated {len(generated_icons)} music icons + item/model JSONs")
    print(f"Total Phase 3 visual asset footprint: {total_bytes / 1024:.2f} KB (limit: 150 KB)")


if __name__ == "__main__":
    main()
