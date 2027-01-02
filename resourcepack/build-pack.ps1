$ErrorActionPreference = "Stop"

$RootDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$JavaSrc = Join-Path $RootDir "java"
$BedrockSrc = Join-Path $RootDir "bedrock"
$GeyserOutDir = Join-Path $RootDir "geyser"
$DistDir = Join-Path $RootDir "dist"

foreach ($d in @($DistDir, $GeyserOutDir)) {
    if (-not (Test-Path $d)) {
        New-Item -ItemType Directory -Path $d | Out-Null
    }
}

Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

function New-CleanZip {
    param(
        [string]$SourceDir,
        [string]$OutputZip
    )
    if (Test-Path $OutputZip) {
        Remove-Item -Force $OutputZip
    }
    $zip = [System.IO.Compression.ZipFile]::Open($OutputZip, [System.IO.Compression.ZipArchiveMode]::Create)
    try {
        $basePath = (Resolve-Path $SourceDir).Path.TrimEnd('\', '/')
        $files = Get-ChildItem -Path $SourceDir -Recurse -File
        foreach ($file in $files) {
            $rel = $file.FullName.Substring($basePath.Length + 1).Replace('\', '/')
            [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
                $zip,
                $file.FullName,
                $rel,
                [System.IO.Compression.CompressionLevel]::Optimal
            ) | Out-Null
        }
    } finally {
        $zip.Dispose()
    }
}

# 1. Build Java Resource Pack
$JavaZip = Join-Path $DistDir "SFUtilityBridge-Pack.zip"
New-CleanZip -SourceDir $JavaSrc -OutputZip $JavaZip
$JavaSha1 = (Get-FileHash -Path $JavaZip -Algorithm SHA1).Hash.ToLowerInvariant()

Write-Host ""
Write-Host "==========================================" -ForegroundColor Cyan
Write-Host " Java Resource Pack Built Successfully!" -ForegroundColor Green
Write-Host " File : $JavaZip" -ForegroundColor White
Write-Host " SHA-1: $JavaSha1" -ForegroundColor Yellow
Write-Host "==========================================" -ForegroundColor Cyan

# 2. Build Bedrock Resource Pack (.mcpack) + Geyser v2 Custom Item Mappings
if (Test-Path $BedrockSrc) {
    $StageDir = Join-Path ([System.IO.Path]::GetTempPath()) ("sfub_bedrock_stage_" + [Guid]::NewGuid().ToString("N"))
    New-Item -ItemType Directory -Force -Path $StageDir | Out-Null
    try {
        # Copy static bedrock files (manifest.json, pack_icon.png, font, sounds)
        Copy-Item -Path (Join-Path $BedrockSrc "*") -Destination $StageDir -Recurse -Force

        # Sync all Java item PNG textures into Bedrock textures/items/sfutilitybridge/...
        $JavaItemTexRoot = Join-Path $JavaSrc "assets\sfutilitybridge\textures\item"
        $BedrockItemTexRoot = Join-Path $StageDir "textures\items\sfutilitybridge"
        New-Item -ItemType Directory -Force -Path $BedrockItemTexRoot | Out-Null

        $textureData = [ordered]@{}
        $javaBase = (Resolve-Path $JavaItemTexRoot).Path.TrimEnd('\', '/')
        $pngFiles = Get-ChildItem -Path $JavaItemTexRoot -Recurse -Filter "*.png" -File | Sort-Object FullName
        foreach ($png in $pngFiles) {
            $rel = $png.FullName.Substring($javaBase.Length + 1).Replace('\', '/')
            $relNoExt = $rel.Substring(0, $rel.Length - 4)
            $destPath = Join-Path $BedrockItemTexRoot ($rel.Replace('/', '\'))
            $destParent = Split-Path -Parent $destPath
            if (-not (Test-Path $destParent)) {
                New-Item -ItemType Directory -Force -Path $destParent | Out-Null
            }
            Copy-Item -Path $png.FullName -Destination $destPath -Force

            $iconKey = "sfub_" + ($relNoExt -replace '[^a-zA-Z0-9]', '_').ToLowerInvariant()
            $textureData[$iconKey] = [ordered]@{
                textures = "textures/items/sfutilitybridge/$relNoExt"
            }
        }

        $itemTextureJson = [ordered]@{
            resource_pack_name = "sfutilitybridge"
            texture_name       = "atlas.items"
            texture_data       = $textureData
        }
        $itemTexturePath = Join-Path $StageDir "textures\item_texture.json"
        [System.IO.File]::WriteAllText(
            $itemTexturePath,
            ($itemTextureJson | ConvertTo-Json -Depth 6),
            [System.Text.UTF8Encoding]::new($false)
        )

        # Build Geyser Custom Items v2 mappings (format_version: 2)
        $entries = New-Object 'System.Collections.Generic.List[object]'
        $addEntry = {
            param([string]$vanilla, [string]$model, [string]$iconKey, [bool]$handheld = $false)
            if (-not $textureData.Contains($iconKey)) {
                throw "Geyser mapping icon '$iconKey' not found in item_texture.json!"
            }
            $entries.Add([PSCustomObject]@{
                Vanilla  = $vanilla
                Model    = $model
                Icon     = $iconKey
                Handheld = $handheld
            })
        }

        # --- Automated Farming & Ranching Machines (6 Machines) ---
        & $addEntry "minecraft:cartography_table" "sfutilitybridge:agro/farm_manager"         "sfub_agro_farm_manager"         $false
        & $addEntry "minecraft:composter"         "sfutilitybridge:agro/crop_harvester"       "sfub_agro_crop_harvester"       $false
        & $addEntry "minecraft:loom"              "sfutilitybridge:agro/ranch_collector"      "sfub_agro_ranch_collector"      $false
        & $addEntry "minecraft:fletching_table"   "sfutilitybridge:agro/tree_forester"        "sfub_agro_tree_forester"        $false
        & $addEntry "minecraft:copper_grate"      "sfutilitybridge:agro/greenhouse_sprinkler" "sfub_agro_greenhouse_sprinkler" $false
        & $addEntry "minecraft:dried_kelp_block"  "sfutilitybridge:agro/auto_fisher"          "sfub_agro_auto_fisher"          $false

        # --- Simple Storage Network 4 Terminals ---
        & $addEntry "minecraft:smithing_table" "sfutilitybridge:storage/storage_terminal" "sfub_storage_storage_terminal" $false
        & $addEntry "minecraft:crafting_table" "sfutilitybridge:storage/crafting_terminal" "sfub_storage_crafting_terminal" $false
        & $addEntry "minecraft:compass" "sfutilitybridge:storage/wireless_storage_terminal" "sfub_storage_wireless_storage_terminal" $false
        & $addEntry "minecraft:clock" "sfutilitybridge:storage/wireless_crafting_terminal" "sfub_storage_wireless_crafting_terminal" $false

        # --- Modular Industrial Machinery + Crushing Mill + SlimeAE ME Hatches ---
        & $addEntry "minecraft:deepslate_tiles" "sfutilitybridge:modular/casing" "sfub_modular_casing" $false
        & $addEntry "minecraft:light_gray_stained_glass" "sfutilitybridge:modular/glass" "sfub_modular_glass" $false

        & $addEntry "minecraft:chest" "sfutilitybridge:modular/hatch_input" "sfub_modular_hatch_input" $false
        & $addEntry "minecraft:ender_chest" "sfutilitybridge:modular/hatch_input" "sfub_modular_hatch_input" $false

        & $addEntry "minecraft:barrel" "sfutilitybridge:modular/hatch_output" "sfub_modular_hatch_output" $false
        & $addEntry "minecraft:shulker_box" "sfutilitybridge:modular/hatch_output" "sfub_modular_hatch_output" $false

        & $addEntry "minecraft:waxed_copper_bulb" "sfutilitybridge:modular/hatch_energy" "sfub_modular_hatch_energy" $false
        & $addEntry "minecraft:redstone_lamp" "sfutilitybridge:modular/hatch_energy" "sfub_modular_hatch_energy" $false
        & $addEntry "minecraft:sea_lantern" "sfutilitybridge:modular/hatch_energy" "sfub_modular_hatch_energy" $false

        & $addEntry "minecraft:iron_block" "sfutilitybridge:modular/hatch_parallel" "sfub_modular_hatch_parallel" $false
        & $addEntry "minecraft:gold_block" "sfutilitybridge:modular/hatch_parallel" "sfub_modular_hatch_parallel" $false
        & $addEntry "minecraft:diamond_block" "sfutilitybridge:modular/hatch_parallel" "sfub_modular_hatch_parallel" $false

        & $addEntry "minecraft:cauldron" "sfutilitybridge:modular/hatch_fluid" "sfub_modular_hatch_fluid" $false

        & $addEntry "minecraft:light_blue_concrete" "sfutilitybridge:modular/hatch_me_input" "sfub_modular_hatch_me_input" $false
        & $addEntry "minecraft:purple_concrete" "sfutilitybridge:modular/hatch_me_output" "sfub_modular_hatch_me_output" $false
        & $addEntry "minecraft:cyan_concrete" "sfutilitybridge:modular/hatch_me_pattern" "sfub_modular_hatch_me_pattern" $false

        & $addEntry "minecraft:observer" "sfutilitybridge:modular/controller_assembly" "sfub_modular_controller_assembly" $false
        & $addEntry "minecraft:crafting_table" "sfutilitybridge:modular/controller_assembly" "sfub_modular_controller_assembly" $false
        & $addEntry "minecraft:waxed_chiseled_copper" "sfutilitybridge:modular/controller_assembly" "sfub_modular_controller_assembly" $false

        & $addEntry "minecraft:blast_furnace" "sfutilitybridge:modular/controller_alchemy" "sfub_modular_controller_alchemy" $false
        & $addEntry "minecraft:brewing_stand" "sfutilitybridge:modular/controller_alchemy" "sfub_modular_controller_alchemy" $false

        & $addEntry "minecraft:smoker" "sfutilitybridge:modular/controller_blast_furnace" "sfub_modular_controller_blast_furnace" $false
        & $addEntry "minecraft:blast_furnace" "sfutilitybridge:modular/controller_blast_furnace" "sfub_modular_controller_blast_furnace" $false

        & $addEntry "minecraft:cauldron" "sfutilitybridge:modular/controller_washer" "sfub_modular_controller_washer" $false
        & $addEntry "minecraft:moss_block" "sfutilitybridge:modular/controller_greenhouse" "sfub_modular_controller_greenhouse" $false
        & $addEntry "minecraft:soul_lantern" "sfutilitybridge:modular/controller_soul_simulator" "sfub_modular_controller_soul_simulator" $false

        & $addEntry "minecraft:waxed_chiseled_copper" "sfutilitybridge:modular/controller_crusher" "sfub_modular_controller_crusher" $false
        & $addEntry "minecraft:deepslate_bricks" "sfutilitybridge:modular/controller_crusher" "sfub_modular_controller_crusher" $false

        # --- Flux Wireless Energy & Soul Inscription Forge ---
        & $addEntry "minecraft:sculk_catalyst" "sfutilitybridge:flux_controller" "sfub_flux_controller" $false
        & $addEntry "minecraft:waxed_oxidized_copper_bulb" "sfutilitybridge:flux_plug" "sfub_flux_plug" $false
        & $addEntry "minecraft:waxed_copper_bulb" "sfutilitybridge:flux_point" "sfub_flux_point" $false
        & $addEntry "minecraft:sculk_shrieker" "sfutilitybridge:soul_forge_core" "sfub_soul_forge_core" $false
        & $addEntry "minecraft:soul_lantern" "sfutilitybridge:soul_inscription_forge" "sfub_soul_inscription_forge" $false

        # --- Ecology Fishing Rods (T1..T5) ---
        for ($t = 1; $t -le 5; $t++) {
            & $addEntry "minecraft:fishing_rod" "sfutilitybridge:rod/tier$t" "sfub_rod_rod_t$t" $true
        }

        # --- Ecology Fish Species (auto-discovered from textures/item/fish/*.png) ---
        $fishTexDir = Join-Path $JavaItemTexRoot "fish"
        if (Test-Path $fishTexDir) {
            foreach ($fishPng in (Get-ChildItem -Path $fishTexDir -Filter "*.png" -File | Sort-Object Name)) {
                $fishId = [System.IO.Path]::GetFileNameWithoutExtension($fishPng.Name)
                & $addEntry "minecraft:tropical_fish" "sfutilitybridge:fish/$fishId" "sfub_fish_$fishId" $false
            }
        }

        # --- Furniture System (Workbench, Wrench + 23 Builtin Furniture Items) ---
        & $addEntry "minecraft:crafting_table"  "sfutilitybridge:furniture/furniture_workbench" "sfub_furniture_furniture_workbench" $false
        & $addEntry "minecraft:blaze_rod"       "sfutilitybridge:furniture/furniture_wrench"    "sfub_furniture_furniture_wrench"    $true
        & $addEntry "minecraft:oak_stairs"      "sfutilitybridge:furniture/armchair"            "sfub_furniture_armchair"            $false
        & $addEntry "minecraft:red_wool"        "sfutilitybridge:furniture/sofa"                "sfub_furniture_sofa"                $false
        & $addEntry "minecraft:oak_slab"        "sfutilitybridge:furniture/coffee_table"        "sfub_furniture_coffee_table"        $false
        & $addEntry "minecraft:dark_oak_slab"   "sfutilitybridge:furniture/board_game_table"    "sfub_furniture_board_game_table"    $false
        & $addEntry "minecraft:campfire"        "sfutilitybridge:furniture/fireplace"           "sfub_furniture_fireplace"           $false
        & $addEntry "minecraft:red_carpet"      "sfutilitybridge:furniture/woven_rug"           "sfub_furniture_woven_rug"           $false
        & $addEntry "minecraft:spruce_stairs"   "sfutilitybridge:furniture/dining_chair"        "sfub_furniture_dining_chair"        $false
        & $addEntry "minecraft:dark_oak_planks" "sfutilitybridge:furniture/dining_table"        "sfub_furniture_dining_table"        $false
        & $addEntry "minecraft:bamboo_fence"    "sfutilitybridge:furniture/bar_stool"           "sfub_furniture_bar_stool"           $false
        & $addEntry "minecraft:barrel"          "sfutilitybridge:furniture/display_cabinet"     "sfub_furniture_display_cabinet"     $false
        & $addEntry "minecraft:lectern"         "sfutilitybridge:furniture/study_desk"          "sfub_furniture_study_desk"          $false
        & $addEntry "minecraft:dark_oak_stairs" "sfutilitybridge:furniture/study_chair"         "sfub_furniture_study_chair"         $false
        & $addEntry "minecraft:clock"           "sfutilitybridge:furniture/grandfather_clock"   "sfub_furniture_grandfather_clock"   $false
        & $addEntry "minecraft:jukebox"         "sfutilitybridge:furniture/gramophone"          "sfub_furniture_gramophone"          $false
        & $addEntry "minecraft:oak_trapdoor"    "sfutilitybridge:furniture/wall_shelf"          "sfub_furniture_wall_shelf"          $false
        & $addEntry "minecraft:lantern"         "sfutilitybridge:furniture/table_lamp"          "sfub_furniture_table_lamp"          $false
        & $addEntry "minecraft:redstone_lamp"   "sfutilitybridge:furniture/floor_lamp"          "sfub_furniture_floor_lamp"          $false
        & $addEntry "minecraft:soul_lantern"    "sfutilitybridge:furniture/wall_sconce"         "sfub_furniture_wall_sconce"         $false
        & $addEntry "minecraft:end_rod"         "sfutilitybridge:furniture/chandelier"          "sfub_furniture_chandelier"          $false
        & $addEntry "minecraft:oak_fence"       "sfutilitybridge:furniture/garden_bench"        "sfub_furniture_garden_bench"        $false
        & $addEntry "minecraft:campfire"        "sfutilitybridge:furniture/picnic_table"        "sfub_furniture_picnic_table"        $false
        & $addEntry "minecraft:flower_pot"      "sfutilitybridge:furniture/large_planter"       "sfub_furniture_large_planter"       $false
        & $addEntry "minecraft:stone_bricks"    "sfutilitybridge:furniture/stone_lantern"       "sfub_furniture_stone_lantern"       $false

        # --- Aerial Cableway System (7 Slimefun Items) ---
        & $addEntry "minecraft:lodestone"            "sfutilitybridge:cableway/station"           "sfub_cableway_station"           $false
        & $addEntry "minecraft:deepslate_brick_wall" "sfutilitybridge:cableway/pylon"             "sfub_cableway_pylon"             $false
        & $addEntry "minecraft:lectern"              "sfutilitybridge:cableway/call_panel"        "sfub_cableway_call_panel"        $false
        & $addEntry "minecraft:tripwire_hook"        "sfutilitybridge:cableway/linker"            "sfub_cableway_linker"            $true
        & $addEntry "minecraft:iron_chain"           "sfutilitybridge:cableway/cable_coil"        "sfub_cableway_cable_coil"        $false
        & $addEntry "minecraft:minecart"             "sfutilitybridge:cableway/gondola_item"      "sfub_cableway_gondola_item"      $false
        & $addEntry "minecraft:chest_minecart"       "sfutilitybridge:cableway/cargo_basket_item" "sfub_cableway_cargo_basket_item" $false

        # --- Smooth Entity Elevator System (4 Slimefun Items) ---
        & $addEntry "minecraft:crafter"               "sfutilitybridge:elevator/pulley"     "sfub_elevator_pulley"     $false
        & $addEntry "minecraft:waxed_chiseled_copper" "sfutilitybridge:elevator/call_panel" "sfub_elevator_call_panel" $false
        & $addEntry "minecraft:copper_door"           "sfutilitybridge:elevator/cabin_kit"  "sfub_elevator_cabin_kit"  $false
        & $addEntry "minecraft:iron_hoe"              "sfutilitybridge:elevator/wrench"     "sfub_elevator_wrench"     $true

        # Group by vanilla item & guarantee globally unique bedrock_identifier + (vanilla, model) pairs
        $itemsMap = [ordered]@{}
        $usedBedrockIds = New-Object 'System.Collections.Generic.HashSet[string]'
        $usedPairs = New-Object 'System.Collections.Generic.HashSet[string]'

        foreach ($e in $entries) {
            $pairKey = "$($e.Vanilla)|$($e.Model)"
            if (-not $usedPairs.Add($pairKey)) {
                throw "Duplicate Geyser mapping pair: $pairKey"
            }
            $modelSlug = ($e.Model -replace '^sfutilitybridge:', '' -replace '[^a-zA-Z0-9]', '_').ToLowerInvariant()
            $baseBid = "sfutilitybridge:$modelSlug"
            $bid = $baseBid
            if ($usedBedrockIds.Contains($bid)) {
                $vanillaSlug = ($e.Vanilla -replace '^minecraft:', '' -replace '[^a-zA-Z0-9]', '_').ToLowerInvariant()
                $bid = "${baseBid}_${vanillaSlug}"
            }
            if (-not $usedBedrockIds.Add($bid)) {
                throw "Duplicate bedrock_identifier: $bid"
            }

            if (-not $itemsMap.Contains($e.Vanilla)) {
                $itemsMap[$e.Vanilla] = New-Object 'System.Collections.Generic.List[object]'
            }
            $bedrockOpts = [ordered]@{
                icon = $e.Icon
            }
            if ($e.Handheld) {
                $bedrockOpts["display_handheld"] = $true
            }
            $itemsMap[$e.Vanilla].Add([ordered]@{
                type               = "definition"
                bedrock_identifier = $bid
                model              = $e.Model
                bedrock_options    = $bedrockOpts
            })
        }

        $geyserMappings = [ordered]@{
            format_version = 2
            items          = $itemsMap
        }
        $geyserJsonText = $geyserMappings | ConvertTo-Json -Depth 8
        $geyserDistPath = Join-Path $DistDir "sfutilitybridge_mappings.json"
        $geyserRepoPath = Join-Path $GeyserOutDir "sfutilitybridge_mappings.json"
        [System.IO.File]::WriteAllText($geyserDistPath, $geyserJsonText, [System.Text.UTF8Encoding]::new($false))
        [System.IO.File]::WriteAllText($geyserRepoPath, $geyserJsonText, [System.Text.UTF8Encoding]::new($false))

        # Package Bedrock .mcpack
        $BedrockPack = Join-Path $DistDir "SFUtilityBridge-Pack-Bedrock.mcpack"
        New-CleanZip -SourceDir $StageDir -OutputZip $BedrockPack

        Write-Host " Bedrock Pack   : $BedrockPack ($($textureData.Count) textures)" -ForegroundColor Green
        Write-Host " Geyser Mappings: $geyserDistPath ($($entries.Count) item mappings)" -ForegroundColor Green
        Write-Host " (Copy .mcpack -> plugins/Geyser-Spigot/packs/ , mappings.json -> plugins/Geyser-Spigot/custom_mappings/)" -ForegroundColor Gray
    } finally {
        if (Test-Path $StageDir) {
            Remove-Item -Recurse -Force $StageDir -ErrorAction SilentlyContinue
        }
    }
}
