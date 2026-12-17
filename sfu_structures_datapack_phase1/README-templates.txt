SFUtilityBridge 野外遺跡 Phase 1 Datapack 骨架說明
================================================
1. 適用版本：Minecraft / Purpur 26.3（Data Pack min_format/max_format: [121, 0]）。
2. 需自行於創造模式用原版結構方塊錄製並補入以下 2 個 .nbt 模板至 data/sfu_structures/structure/：
   - ruin_outpost.nbt   （建議 15x15 以內，古文明前哨站）
   - sunken_shrine.nbt  （建議 13x13 以內，秘境水畔神龕）
3. 寶箱綁定方式（錄製 .nbt 前於創造模式執行，請勿在箱內預放物品）：
   - 前哨站寶箱：/setblock ~ ~ ~ minecraft:chest{LootTable:"sfu_structures:chests/outpost_common"}
   - 水畔神龕箱：/setblock ~ ~ ~ minecraft:chest{LootTable:"sfu_structures:chests/shrine_fishing"}
4. 守衛喚醒點預埋方式（錄製 .nbt 時務必開啟「包含實體」）：
   - /summon minecraft:marker ~ ~ ~ {Tags:["sfu_spawn:ruin_guard_t1"]}
5. 部署方式：解壓放入專案 src/main/resources/datapack/sfu_structures/，
   或直接將本壓縮檔放入測試服 world/datapacks/ 後重啟並執行 /locate structure #sfu_structures:all 驗證。
