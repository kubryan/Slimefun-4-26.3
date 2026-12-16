# 生態釣魚 36 條魚清單與生成 Prompt

> 風格定案（2026-12-16 同伴拍板）：原版像素風、側面橫躺頭左尾右、32x32、只有傳說魚有金色特效外觀。
> 生成方式：Gemini 逐條生成 → 蕾米埃爾去背、裁切、縮 32x32 透明 PNG。
> 通用模板：`Minecraft vanilla pixel art style item icon, a single fish in side view lying horizontally, head facing left, tail on right, flat 2D sprite, chunky pixels, limited color palette, clean silhouette, solid plain background, no text, no shadow, no frame, centered, game asset style like vanilla cod and salmon icons. Fish description: [描述]`
> 傳說魚描述尾加：`golden glowing patterns and sparkles on the body, legendary aura`（3 條已生成完成）。

## 海洋（8 條）

| # | 名稱 | 稀有度 | 條件 | 描述（接在模板後） |
| --- | --- | --- | --- | --- |
| 1 | 淺灘銀鯡 | 普通 | 常駐 | small silver herring, light grey scales, simple fins |
| 2 | 珊瑚礁雀鯛 | 普通 | 常駐 | tropical reef fish, orange and white stripes, round body |
| 3 | 海帶青魚 | 普通 | 常駐 | greenish mackerel, dark stripes on back |
| 4 | 浪花飛魚 | 普通 | 常駐 | flying fish with large wing-like pectoral fins, pale blue |
| 5 | 深水燈籠魚 | 稀有 | 深水 | deep water lantern fish, dark blue body, glowing lure on head |
| 6 | 雨幕旗魚 | 稀有 | 雨天 | swordfish with long pointed bill, steel blue body |
| 7 | 月潮金槍 | 史詩 | 深水＋夜 | large tuna, metallic blue back, silver belly, crescent tail |
| 8 | 深海夜航者 | 傳說 | 深水＋夜 | ✅ 已生成（deep_sea_night_32.png） |

## 河流（6 條）

| # | 名稱 | 稀有度 | 條件 | 描述 |
| --- | --- | --- | --- | --- |
| 9 | 溪石斑 | 普通 | 常駐 | small stream fish, brown spotted body |
| 10 | 蘆葦鯽 | 普通 | 常駐 | crucian carp, olive gold scales |
| 11 | 急流虹鱒 | 普通 | 常駐 | rainbow trout, pink stripe along side, speckled |
| 12 | 夜巡鯰 | 稀有 | 夜間 | catfish with long whiskers, dark grey body |
| 13 | 瀑布躍鯉 | 稀有 | 常駐 | koi carp, white and red patches, flowing fins |
| 14 | 星河銀鰻 | 史詩 | 夜間 | slender silver eel, faint blue sheen, ribbon-like body |

## 沼澤／紅樹林（5 條）

| # | 名稱 | 稀有度 | 條件 | 描述 |
| --- | --- | --- | --- | --- |
| 15 | 泥沼彈塗 | 普通 | 常駐 | mudskipper, brown mottled body, big eyes on top |
| 16 | 紅樹根鱸 | 普通 | 常駐 | mangrove perch, reddish brown scales |
| 17 | 螢火鱂 | 稀有 | 夜間 | tiny killifish, teal body with glowing dots |
| 18 | 毒霧河豚 | 史詩 | 雨天 | pufferfish, green spiky round body, inflated |
| 19 | 雨沼金鱗 | 傳說 | 雨＋夜 | ✅ 已生成（swamp_gold_32.png） |

## 雪地／冰洋（4 條）

| # | 名稱 | 稀有度 | 條件 | 描述 |
| --- | --- | --- | --- | --- |
| 20 | 冰下鱈 | 普通 | 常駐 | pale cod, icy white blue scales |
| 21 | 雪原白鮭 | 普通 | 常駐 | white salmon, light pink tint |
| 22 | 極光鯡 | 稀有 | 夜間 | herring with aurora green and purple sheen |
| 23 | 暴風雪冰龍魚 | 史詩 | 下雪 | ice dragon fish, translucent crystal fins, frost spikes |

## 洞穴水體（4 條）

| # | 名稱 | 稀有度 | 條件 | 描述 |
| --- | --- | --- | --- | --- |
| 24 | 盲洞魚 | 普通 | 常駐 | blind cave fish, pale pink, no eyes |
| 25 | 鐘乳石鰍 | 普通 | 常駐 | loach, stone grey mottled, whiskers |
| 26 | 螢光洞鯰 | 稀有 | 常駐 | cave catfish, dark body with cyan glowing spots |
| 27 | 紫晶洞魚 | 史詩 | 常駐 | amethyst cave fish, purple crystal scales and fins |

## 地獄熔岩（5 條，Phase 3）

| # | 名稱 | 稀有度 | 條件 | 描述 |
| --- | --- | --- | --- | --- |
| 28 | 熔岩小鯉 | 普通 | 熔岩模組 | lava carp, orange red scales, ember fins |
| 29 | 黑石鰻 | 普通 | 熔岩模組 | blackstone eel, dark body with magma cracks |
| 30 | 烈焰鱸 | 稀有 | 熔岩模組 | blaze perch, yellow orange fins like flames |
| 31 | 靈魂沙鯰 | 稀有 | 熔岩模組 | soul sand catfish, brown body, soul blue eyes |
| 32 | 熔核龍魚 | 史詩 | 熔岩模組 | magma core dragon fish, obsidian black scales, glowing lava core |

## 末地虛空水池（4 條）

| # | 名稱 | 稀有度 | 條件 | 描述 |
| --- | --- | --- | --- | --- |
| 33 | 末影小魚 | 普通 | 常駐 | ender fish, dark purple body, magenta eyes |
| 34 | 歌萊果鯛 | 普通 | 常駐 | chorus fish, pink purple scales, chorus flower fins |
| 35 | 虛空浮鰩 | 史詩 | 常駐 | void ray, flat purple body, long tail, star speckles |
| 36 | 虛空星鯨 | 傳說 | 常駐 | ✅ 已生成（void_star_32.png） |

## 稀有度統計

普通 18、稀有 9、史詩 6、傳說 3，共 36。Phase 1（扣地獄 5 條）31 條，含完整 3 條傳說。
