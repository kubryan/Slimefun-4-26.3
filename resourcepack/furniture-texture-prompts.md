# SFUtilityBridge 傢俱系統材質生成提示詞（Gemini Pro 專用）

> 對應程式碼：[FurnitureBuiltinDefinitions.java](../src/main/java/com/kubryan/sfutilitybridge/furniture/FurnitureBuiltinDefinitions.java)  
> 適用資源包：`resourcepack/java/assets/sfutilitybridge/textures/item/furniture/`（目標規格：透明背景 **32×32** 或 **64×64** 像素風 PNG）  
> 建議先將 Gemini Pro 生出的原始高解析圖存到 `resourcepack/raw/furniture/<檔名>.png`，全部完成後再用腳本批次「洋紅去背＋消紫邊＋鄰近取樣縮圖＋打包」。

---

## 一、首張測試圖檢視結論（`furniture_workbench`）

- **可用度：非常高（可直接採用）**。
- **優點**：
  - 虛擬像素網格清晰銳利（主體約 32~36 像素寬），縮至 32×32 或 64×64 不會糊。
  - 等角 3/4 視角、深棕色 1px 像素外框、溫潤木紋與左上打光完全貼合 Minecraft Jappa / Faithful 32x 風格。
  - 細節完整還原（四腳、下層板、左側鐵夾具、藍圖、鐵斧），桌腳鏤空處的洋紅背景乾淨無雜物。
- **後續生成小技巧**：
  1. 下載圖片時**優先存成 PNG**（避免 JPG 壓縮在洋紅交界產生紫邊噪點；若只能存 JPG/WebP 也能靠後製消紫處理）。
  2. **強烈建議把這張 `furniture_workbench` 上傳回 Gemini Pro 當作「風格參考圖」**，確保剩餘 23 件的線條粗細、像素顆粒大小、木頭色調 100% 一致。

---

## 二、開場風格鎖定指令（每次開新對話先貼一次）

### 版本 A：搭配已生成的 `furniture_workbench` 作為參考圖（最推薦）

先上傳 `furniture_workbench` 圖片，再貼上這段：

```text
You are a Minecraft pixel art texture artist. Use the attached workbench image as the EXACT style reference for all following requests in this chat (matching the exact virtual pixel size, 1-pixel dark brown outline, warm wood palette, shading contrast, and isometric 3/4 angle).

Strict visual rules for EVERY image:
- Output: A SINGLE 1:1 square image of a Minecraft-style 32x32 pixel art item icon (upscaled cleanly with crisp square pixels matching the reference image's pixel density).
- Style: Modern Minecraft Jappa / Faithful 32x pixel art style, warm walnut/spruce/oak wood, brass accents, cozy hand-crafted furniture aesthetic.
- Perspective: Isometric 3/4 view (except flat diagonal hand tools like the wrench), consistent top-left warm lighting.
- Pixel clarity: Sharp hard pixel edges, crisp 1-pixel dark outline, visible pixel grid, NO anti-aliasing, NO smooth gradients, NO blur, NO text, NO UI border, NO floor, NO drop shadow.
- Background: Completely flat solid pure magenta (#FF00FF) background for easy chroma-key removal.
- Composition: Centered single object with ~12% empty magenta margin on all sides so nothing is cropped.

Confirm you understand and wait for my first item.
```

### 版本 B：純文字開場（不附參考圖時使用）

```text
You are a Minecraft pixel art texture artist. For all following requests in this chat, generate a SINGLE 1:1 square image of a Minecraft-style 32x32 pixel art item icon (upscaled cleanly with crisp square pixels).

Strict visual rules for EVERY image:
- Style: Modern Minecraft Jappa / Faithful 32x pixel art style, warm walnut wood, brass accents, cozy hand-crafted RPG furniture aesthetic, crisp 1-pixel dark brown outline.
- Perspective: Isometric 3/4 view (like Minecraft 3D block/furniture inventory icons), consistent top-left warm lighting.
- Pixel clarity: Sharp, crisp hard pixel edges, visible pixel grid, NO anti-aliasing, NO smooth gradients, NO blur, NO photorealism, NO text, NO UI border, NO floor, NO drop shadow.
- Background: Completely flat solid pure magenta (#FF00FF) background for easy chroma-key removal.
- Composition: Centered single object with ~12% empty magenta margin on all sides so nothing is cropped.

Confirm you understand and wait for my first item.
```

---

## 三、全部 24 件提示詞與進度清單

### 核心工具與工作台（2 件）

- [x] **01. `furniture_workbench.png`** — 木工傢俱工作台（`SFU_FURNITURE_WORKBENCH`）
```text
Generate: A sturdy spruce wood carpenter's workbench with four thick log legs, a lower wooden shelf, a heavy plank tabletop, a small iron vice clamp on the left side, a light-blue folded blueprint paper on the right, and a small iron axe resting on top. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

- [x] **02. `furniture_wrench.png`** — 傢俱調整扳手（`SFU_FURNITURE_WRENCH`）
```text
Generate: A refined Minecraft-style carpenter's adjustment wrench shown diagonally (bottom-left to top-right), with a wooden stick handle wrapped with gold trim and a polished iron-and-gold double-jaw wrench head. Match the reference pixel art style and 1-pixel dark outline, solid #FF00FF magenta background.
```

---

### 主題一：客廳（5 件）

- [x] **03. `armchair.png`** — 木質扶手椅（`SFU_FURN_ARMCHAIR`）
```text
Generate: A cozy single-seat oak wood armchair with four sturdy legs, wooden armrests, high wooden backrest, and plush red wool seat and back cushions. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

- [x] **04. `sofa.png`** — 雙人布面沙發（`SFU_FURN_SOFA`）
```text
Generate: A wide two-seater upholstered sofa with a dark oak wood base and short wooden legs, warm brown wool double seat cushions, thick rounded armrests, and a cozy cushioned backrest. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

- [x] **05. `coffee_table.png`** — 實木茶几（`SFU_FURN_COFFEE_TABLE`）
```text
Generate: A low rectangular spruce wood living room coffee table with four short log legs, a thin lower storage shelf underneath, and a wide warm-toned wooden tabletop. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

- [x] **06. `fireplace.png`** — 經典石砌壁爐（`SFU_FURN_FIREPLACE`）
```text
Generate: A classic tall stone-brick and red-brick fireplace with a dark oak wooden mantel shelf, a narrow brick chimney on top, crossed oak logs inside the hearth, and warm glowing orange-yellow fire flames burning brightly. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

- [x] **07. `woven_rug.png`** — 手工編織地毯（`SFU_FURN_WOVEN_RUG`）
```text
Generate: A flat woven rectangular living room rug viewed from an elevated isometric angle, with a rich crimson red outer border, crisp white inner trim frame, geometric red center pattern, and tiny woven fringes. Match the reference pixel art style, solid #FF00FF magenta background.
```

---

### 主題二：餐廳（4 件）

- [x] **08. `dining_chair.png`** — 經典餐椅（`SFU_FURN_DINING_CHAIR`）
```text
Generate: A neat tall-back spruce wood dining chair with four slender wooden legs, a soft white fabric seat pad, and a slatted wooden backrest with two horizontal rails. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

- [x] **09. `dining_table.png`** — 長條餐桌（`SFU_FURN_DINING_TABLE`）
```text
Generate: A long sturdy oak wood dining table with four tall square wooden legs, a solid apron beam underneath, and a thick smooth oak plank tabletop. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

- [x] **10. `bar_stool.png`** — 高腳吧台椅（`SFU_FURN_BAR_STOOL`）
```text
Generate: A tall dark oak wood bar stool with four long slender legs, a square iron footrest ring near the bottom, a square wooden seat base, and a sleek black wool cushion on top. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

- [x] **11. `display_cabinet.png`** — 橡木展示置物架（`SFU_FURN_DISPLAY_CABINET`）
```text
Generate: A tall three-tier open oak wood display bookshelf cabinet with solid side panels, wooden back panel, and four horizontal shelves ready to showcase collectibles. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

---

### 主題三：書房與娛樂（5 件）

- [x] **12. `study_desk.png`** — 書房寫字桌（`SFU_FURN_STUDY_DESK`）
```text
Generate: A wide dark oak wood study writing desk with two wooden legs on the left, a built-in drawer cabinet on the right with two golden brass handles, and a raised wooden lip along the back edge of the tabletop. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

- [x] **13. `study_chair.png`** — 高背書房椅（`SFU_FURN_STUDY_CHAIR`）
```text
Generate: An elegant high-back study chair with a dark deepslate cross-shaped base, central iron pedestal pole, dark oak wooden frame, and forest green wool cushioned seat and tall backrest. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

- [x] **14. `grandfather_clock.png`** — 古典落地鐘（`SFU_FURN_GRANDFATHER_CLOCK`）
```text
Generate: A tall antique dark oak wood grandfather clock with a sturdy pedestal base, a central wooden body displaying a shiny golden brass pendulum, an ornate crown top, and a round Minecraft-style clock face with hands. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

- [x] **15. `gramophone.png`** — 復古留聲機（`SFU_FURN_GRAMOPHONE`）
```text
Generate: A vintage gramophone with a square spruce wood speaker box base, a black vinyl record spinning on top with a red center label, and a large curved golden brass acoustic horn. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

- [x] **16. `wall_shelf.png`** — 壁掛裝飾架（`SFU_FURN_WALL_SHELF`）
```text
Generate: A floating oak wood wall shelf plank supported underneath by two dark forged iron L-shaped brackets. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

---

### 主題四：照明（4 件）

- [x] **17. `table_lamp.png`** — 復古檯燈（`SFU_FURN_TABLE_LAMP`）
```text
Generate: A cozy vintage table lamp with a round oak wood base, a slender golden brass stem, and a softly glowing warm yellow fabric lampshade. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

- [x] **18. `floor_lamp.png`** — 歐式落地燈（`SFU_FURN_FLOOR_LAMP`）
```text
Generate: A tall European-style standing floor lamp with a heavy dark oak wood base, a tall slender dark wood pole, and a warm glowing cream-white lampshade on top. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

- [x] **19. `wall_sconce.png`** — 鐵藝壁燈（`SFU_FURN_WALL_SCONCE`）
```text
Generate: A medieval forged iron wall sconce lantern with a dark deepslate wall mounting plate, curved iron arm, and a warm glowing orange glass lantern housing. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

- [x] **20. `chandelier.png`** — 水晶吊燈（`SFU_FURN_CHANDELIER`）
```text
Generate: An ornate hanging golden brass four-arm chandelier with a top chain, four small glowing warm candle lights on the cross arms, and a sparkling light-blue crystal prism pendant hanging at the center bottom. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

---

### 主題五：庭院與綠植（4 件）

- [x] **21. `garden_bench.png`** — 庭園木長椅（`SFU_FURN_GARDEN_BENCH`）
```text
Generate: A classic outdoor park bench with dark forged iron side frames and armrests, and warm spruce wood horizontal slats for the seat and slightly angled backrest. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

- [x] **22. `picnic_table.png`** — 戶外野餐桌（`SFU_FURN_PICNIC_TABLE`）
```text
Generate: A rustic outdoor oak wood picnic table with crossed A-frame log legs, a wide plank tabletop, and two attached long wooden bench seats on the front and back. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

- [x] **23. `large_planter.png`** — 典雅大花盆（`SFU_FURN_LARGE_PLANTER`）
```text
Generate: A decorative square garden planter pot made of warm orange terracotta with a thick oak wood rim frame around the top edge and rich dark brown potting soil inside. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

- [x] **24. `stone_lantern.png`** — 庭院石燈籠（`SFU_FURN_STONE_LANTERN`）
```text
Generate: A traditional Japanese mossy stone-brick garden lantern (toro) with a square mossy stone base, carved stone pillar, small lantern chamber glowing warm golden-yellow inside with four dark corner posts, and a layered stone roof topped with a small stone finial. Match the reference pixel art style, isometric 3/4 view, solid #FF00FF magenta background.
```

---

## 四、省次數選用：2×2 四宮格批次生成模板

若想用 6 次生成完剩下 23 件，可用下方模板（建議依序分組：`[02,03,04,05]`、`[06,07,08,09]`、`[10,11,12,13]`、`[14,15,16,17]`、`[18,19,20,21]`、`[22,23,24]`）：

```text
Generate a 2x2 grid sprite sheet (4 equal square cells, NO grid lines, NO borders, NO text) on a completely flat solid #FF00FF magenta background, matching the attached reference image's exact Minecraft 32x32 pixel art isometric 3/4 style and 1-pixel dark brown outline:
- Top-left: <貼第 1 件描述>
- Top-right: <貼第 2 件描述>
- Bottom-left: <貼第 3 件描述>
- Bottom-right: <貼第 4 件描述>
Keep consistent scale, pixel density, top-left warm lighting, and generous magenta padding around each item.
```

---

## 五、收圖後匯入資源包清單（完成後可直接交由腳本處理）

1. **後製**：洋紅 `#FF00FF` 去背＋邊緣消紫（despill）→ 裁切置中保留約 6% 邊距 → Nearest-Neighbor 縮放為 `32x32`（或 `64x64`）透明 PNG。
2. **路徑**：輸出至 `resourcepack/java/assets/sfutilitybridge/textures/item/furniture/<id>.png`，並補齊對應 `items/furniture/<id>.json`、`models/item/furniture/<id>.json` 與 Geyser `sfutilitybridge_mappings.json`。
3. **程式碼銜接注意**：若僅替換背包／工作台 GUI／圖鑑的 **2D 物品圖示**，而世界內保留原本 11 木種＋16 色複合 Display Entity 3D 拼裝模型，需將「物品欄 `icon_item_model`」與 [FurnitureRenderer.java](../src/main/java/com/kubryan/sfutilitybridge/furniture/FurnitureRenderer.java) 的 3D `model-overrides` 分離，避免地上傢俱變成平面 2D 紙片。
