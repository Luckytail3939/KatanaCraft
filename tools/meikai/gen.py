"""冥界第一層のワールド生成 JSON を書き出す（次元・地形の設定・バイオーム・地物）。
python gen.py <resources フォルダ>"""
import json, os, sys
R = sys.argv[1] if len(sys.argv) > 1 else '/mnt/user-data/outputs/KatanaCraft/src/main/resources'
D = R + '/data/katanacraft'
def save(p, obj):
    os.makedirs(os.path.dirname(p), exist_ok=True)
    json.dump(obj, open(p, 'w', encoding='utf-8'), ensure_ascii=False, indent=2)
def blk(n, **props):
    d = {"Name": n}
    if props: d["Properties"] = {k: str(v).lower() for k, v in props.items()}
    return d

# ------------------------------------------------------------------ 次元の種類（高さ 0〜512、天井あり、少し明るい）
save(f'{D}/dimension_type/meikai.json', {
    "ultrawarm": False, "natural": False, "coordinate_scale": 1.0, "has_skylight": False, "has_ceiling": True,
    "ambient_light": 0.38, "monster_spawn_light_level": 15, "monster_spawn_block_light_limit": 15,
    "piglin_safe": False, "bed_works": False, "respawn_anchor_works": False, "has_raids": False,
    "logical_height": 512, "min_y": 0, "height": 512,
    "infiniburn": "#minecraft:infiniburn_overworld", "effects": "katanacraft:meikai"})

# ------------------------------------------------------------------ 地形
STEPS = [(-1.0, -0.95), (-0.55, -0.95), (-0.5, -0.62), (-0.27, -0.62), (-0.22, -0.3), (-0.02, -0.3), (0.03, 0.02), (0.22, 0.02),
         (0.27, 0.34), (0.47, 0.34), (0.52, 0.66), (0.72, 0.66), (0.77, 0.95), (1.0, 0.95)]
terrain = {"type": "minecraft:interpolated", "argument": {"type": "minecraft:add",
    "argument1": {"type": "minecraft:add",
        # 高さの勾配（y=80 で +1.6、y=320 で -1.6。段々で ±1.33 ずれるので、地面は 100〜300 あたり）
        "argument1": {"type": "minecraft:y_clamped_gradient", "from_y": 80, "to_y": 320, "from_value": 1.6, "to_value": -1.6},
        # 段々の崖
        "argument2": {"type": "minecraft:spline", "spline": {
            "coordinate": {"type": "minecraft:noise", "noise": "minecraft:continentalness", "xz_scale": 1.15, "y_scale": 0.0},
            "points": [{"location": l, "value": v * 1.4, "derivative": 0.0} for l, v in STEPS]}}},
    # 崖の面のでこぼこ・張り出し
    "argument2": {"type": "minecraft:add",
        "argument1": {"type": "minecraft:mul", "argument1": {"type": "minecraft:noise", "noise": "minecraft:surface", "xz_scale": 1.6, "y_scale": 0.9}, "argument2": 0.12},
        "argument2": {"type": "minecraft:mul", "argument1": {"type": "minecraft:noise", "noise": "minecraft:cave_cheese", "xz_scale": 0.45, "y_scale": 1.1}, "argument2": 0.07}}}}
shape = {"type": "katanacraft:meikai_shape", "terrain": terrain}
def shifted(noise, s=0.25):
    return {"type": "minecraft:shifted_noise", "noise": noise, "xz_scale": s, "y_scale": 0.0, "shift_x": 0.0, "shift_y": 0.0, "shift_z": 0.0}

def surface():
    # 地表（床）のブロック。天井の下の地面でも効くように、stone_depth（床）で決める
    floor = lambda run: {"type": "minecraft:condition", "if_true": {"type": "minecraft:stone_depth", "offset": 0, "surface_type": "floor",
                         "add_surface_depth": False, "secondary_depth_range": 0}, "then_run": run}
    under = lambda run: {"type": "minecraft:condition", "if_true": {"type": "minecraft:stone_depth", "offset": 0, "surface_type": "floor",
                         "add_surface_depth": True, "secondary_depth_range": 0}, "then_run": run}
    b = lambda n, **p: {"type": "minecraft:block", "result_state": blk(n, **p)}
    steep = lambda yes, no: {"type": "minecraft:sequence", "sequence": [
        {"type": "minecraft:condition", "if_true": {"type": "minecraft:steep"}, "then_run": yes}, no]}
    biome = lambda ids, run: {"type": "minecraft:condition", "if_true": {"type": "minecraft:biome", "biome_is": ids}, "then_run": run}
    above = lambda y, yes, no: {"type": "minecraft:sequence", "sequence": [
        {"type": "minecraft:condition", "if_true": {"type": "minecraft:y_above", "anchor": {"absolute": y}, "surface_depth_multiplier": 0,
         "add_stone_depth": False}, "then_run": yes}, no]}
    gravel = {"type": "minecraft:noise_threshold", "noise": "minecraft:gravel", "min_threshold": 0.1, "max_threshold": 1.0}
    nth = lambda n, t: {"type": "minecraft:noise_threshold", "noise": n, "min_threshold": t, "max_threshold": 10.0}
    seq = lambda *xs: {"type": "minecraft:sequence", "sequence": list(xs)}
    return seq(
        {"type": "minecraft:condition", "if_true": {"type": "minecraft:vertical_gradient", "random_name": "katanacraft:meikai_floor",
         "true_at_and_below": {"above_bottom": 0}, "false_at_and_above": {"above_bottom": 5}}, "then_run": b("minecraft:bedrock")},
        {"type": "minecraft:condition", "if_true": {"type": "minecraft:not", "invert": {"type": "minecraft:vertical_gradient",
         "random_name": "katanacraft:meikai_roof", "true_at_and_below": {"below_top": 5}, "false_at_and_above": {"below_top": 0}}},
         "then_run": b("minecraft:bedrock")},
        # 湖の底: 泥に、深層岩・凝灰岩・粘土がまだらに混じる（底の大岩は MeikaiWatersFeature）
        biome(["katanacraft:meikai_reservoir"], seq(
            # 中央の島: 苔に深層岩がまだらに混じる（段差のハーフブロックは MeikaiWatersFeature）
            floor(above(64, seq(
                {"type": "minecraft:condition", "if_true": nth("minecraft:gravel", 0.32), "then_run": b("minecraft:cobbled_deepslate")},
                {"type": "minecraft:condition", "if_true": nth("minecraft:packed_ice", 0.45), "then_run": b("minecraft:polished_deepslate")},
                b("katanacraft:meikai_moss")), seq(
                {"type": "minecraft:condition", "if_true": nth("minecraft:calcite", 0.18), "then_run": b("minecraft:deepslate")},
                {"type": "minecraft:condition", "if_true": nth("minecraft:gravel", 0.25), "then_run": b("minecraft:tuff")},
                {"type": "minecraft:condition", "if_true": nth("minecraft:packed_ice", 0.3), "then_run": b("minecraft:clay")},
                b("minecraft:mud")))),
            under(above(64, b("katanacraft:meifu_soil"), seq(
                {"type": "minecraft:condition", "if_true": nth("minecraft:calcite", 0.05), "then_run": b("minecraft:deepslate")},
                b("minecraft:packed_mud")))))),
        biome(["katanacraft:meikai_rim"], seq(
            floor(seq({"type": "minecraft:condition", "if_true": gravel, "then_run": b("minecraft:gravel")}, b("minecraft:tuff"))),
            under(b("minecraft:tuff")))),
        biome(["katanacraft:meikai_cliffs"], seq(
            floor(steep(b("minecraft:calcite"), b("katanacraft:meikai_moss"))),
            under(steep(b("minecraft:calcite"), b("katanacraft:meifu_soil"))))),
        biome(["katanacraft:meikai_falls"], seq(
            floor(steep(b("minecraft:mossy_cobblestone"), b("katanacraft:meikai_moss"))),
            under(b("katanacraft:meifu_soil")))),
        biome(["katanacraft:meikai_moonwood"], seq(
            floor(steep(b("katanacraft:meifu_soil"), b("katanacraft:meikai_moss"))),
            under(b("katanacraft:meifu_soil")))),
        biome(["katanacraft:meikai_slope"], seq(
            floor(steep(b("minecraft:tuff"), b("minecraft:calcite"))),
            under(b("minecraft:tuff")))),
    )

save(f'{D}/worldgen/noise_settings/meikai.json', {
    "sea_level": 0, "disable_mob_generation": False, "aquifers_enabled": False, "ore_veins_enabled": False, "legacy_random_source": False,
    "default_block": blk("minecraft:deepslate", axis="y"), "default_fluid": blk("minecraft:water", level=0),
    "noise": {"min_y": 0, "height": 512, "size_horizontal": 1, "size_vertical": 2},
    "noise_router": {"barrier": 0, "fluid_level_floodedness": 0, "fluid_level_spread": 0, "lava": 0,
        "temperature": shifted("minecraft:temperature"), "vegetation": shifted("minecraft:vegetation"),
        "continents": {"type": "katanacraft:meikai_ring"}, "erosion": 0, "depth": 0, "ridges": 0,
        "initial_density_without_jaggedness": shape, "final_density": shape,
        "vein_toggle": 0, "vein_ridged": 0, "vein_gap": 0},
    "spawn_target": [], "surface_rule": surface()})

# ------------------------------------------------------------------ 次元（バイオームは中心からの距離と、気温・植生のノイズで選ぶ）
P = lambda t, h, c: {"temperature": t, "humidity": h, "continentalness": c, "erosion": [-1.0, 1.0], "weirdness": [-1.0, 1.0], "depth": 0.0, "offset": 0.0}
ALL = [-1.0, 1.0]
save(f'{D}/dimension/meikai.json', {"type": "katanacraft:meikai", "generator": {"type": "minecraft:noise", "settings": "katanacraft:meikai",
    "biome_source": {"type": "minecraft:multi_noise", "biomes": [
        {"biome": "katanacraft:meikai_reservoir", "parameters": P(ALL, ALL, [-2.0, -1.3])},
        {"biome": "katanacraft:meikai_abyss", "parameters": P(ALL, ALL, [-1.3, -0.055])},
        {"biome": "katanacraft:meikai_rim", "parameters": P(ALL, ALL, [-0.055, 0.09])},
        {"biome": "katanacraft:meikai_cliffs", "parameters": P([-1.0, -0.15], ALL, [0.09, 0.8])},
        {"biome": "katanacraft:meikai_falls", "parameters": P([-0.15, 0.2], ALL, [0.09, 0.8])},
        {"biome": "katanacraft:meikai_moonwood", "parameters": P([0.2, 1.0], ALL, [0.09, 0.8])},
        {"biome": "katanacraft:meikai_slope", "parameters": P(ALL, ALL, [0.8, 2.0])},
    ]}}})

# ------------------------------------------------------------------ 地物
def cf(name, obj): save(f'{D}/worldgen/configured_feature/{name}.json', obj)
def pf(name, feature, placement): save(f'{D}/worldgen/placed_feature/{name}.json', {"feature": feature, "placement": placement})
biome_f = {"type": "minecraft:biome"}
every = lambda n: {"type": "minecraft:count_on_every_layer", "count": n}
cnt = lambda n: {"type": "minecraft:count", "count": n}
sq = {"type": "minecraft:in_square"}
hr = lambda a, b: {"type": "minecraft:height_range", "height": {"type": "minecraft:uniform", "min_inclusive": {"absolute": a}, "max_inclusive": {"absolute": b}}}

cf('meikai_waters', {"type": "katanacraft:meikai_waters", "config": {}})
pf('meikai_waters', "katanacraft:meikai_waters", [])

# 月見木（枝分かれして、青白く光る葉が垂れる木）
cf('tsukimi_tree', {"type": "minecraft:tree", "config": {
    "ignore_vines": True, "force_dirt": False,
    "minimum_size": {"type": "minecraft:two_layers_feature_size", "limit": 1, "lower_size": 0, "upper_size": 2},
    "dirt_provider": {"type": "minecraft:simple_state_provider", "state": blk("katanacraft:meifu_soil")},
    "trunk_provider": {"type": "minecraft:simple_state_provider", "state": blk("minecraft:stripped_birch_log", axis="y")},
    "foliage_provider": {"type": "minecraft:simple_state_provider", "state": blk("katanacraft:tsukimi_leaves", distance=7, persistent=False, waterlogged=False)},
    "trunk_placer": {"type": "minecraft:cherry_trunk_placer", "base_height": 8, "height_rand_a": 3, "height_rand_b": 1,
        "branch_count": {"type": "minecraft:weighted_list", "distribution": [{"data": 1, "weight": 1}, {"data": 2, "weight": 2}, {"data": 3, "weight": 1}]},
        "branch_horizontal_length": {"type": "minecraft:uniform", "value": {"min_inclusive": 2, "max_inclusive": 4}},
        "branch_start_offset_from_top": {"min_inclusive": -4, "max_inclusive": -3},
        "branch_end_offset_from_top": {"type": "minecraft:uniform", "value": {"min_inclusive": -1, "max_inclusive": 0}}},
    "foliage_placer": {"type": "minecraft:cherry_foliage_placer", "radius": 4, "offset": 0, "height": 5,
        "wide_bottom_layer_hole_chance": 0.25, "corner_hole_chance": 0.25, "hanging_leaves_chance": 0.3, "hanging_leaves_extension_chance": 0.5},
    "decorators": []}})
tree_on = {"type": "minecraft:block_predicate_filter", "predicate": {"type": "minecraft:matching_blocks", "offset": [0, -1, 0],
           "blocks": ["katanacraft:meikai_moss", "katanacraft:meifu_soil", "minecraft:moss_block", "minecraft:dirt"]}}
pf('tsukimi_trees', "katanacraft:tsukimi_tree", [every(3), tree_on, biome_f])
pf('tsukimi_trees_sparse', "katanacraft:tsukimi_tree", [{"type": "minecraft:rarity_filter", "chance": 3}, every(1), tree_on, biome_f])

# 月光草
cf('moonlight_grass_patch', {"type": "minecraft:random_patch", "config": {"tries": 40, "xz_spread": 6, "y_spread": 2, "feature": {
    "feature": {"type": "minecraft:simple_block", "config": {"to_place": {"type": "minecraft:simple_state_provider", "state": blk("katanacraft:moonlight_grass")}}},
    "placement": [{"type": "minecraft:block_predicate_filter", "predicate": {"type": "minecraft:all_of", "predicates": [
        {"type": "minecraft:matching_blocks", "blocks": "minecraft:air"},
        {"type": "minecraft:matching_blocks", "offset": [0, -1, 0], "blocks": ["katanacraft:meikai_moss", "minecraft:moss_block"]}]}}]}}})
pf('moonlight_grass_patch', "katanacraft:moonlight_grass_patch", [every(2), biome_f])
pf('moonlight_grass_sparse', "katanacraft:moonlight_grass_patch", [{"type": "minecraft:rarity_filter", "chance": 2}, every(1), biome_f])

# 崖から湧く水（滝）
cf('meikai_spring', {"type": "minecraft:spring_feature", "config": {"state": {"Name": "minecraft:water", "Properties": {"falling": "true"}},
    "requires_block_below": False, "rock_count": 4, "hole_count": 1,
    "valid_blocks": ["minecraft:deepslate", "minecraft:tuff", "minecraft:calcite", "minecraft:stone", "minecraft:moss_block", "minecraft:dirt",
                     "minecraft:mossy_cobblestone", "katanacraft:meikai_moss", "katanacraft:meifu_soil", "minecraft:clay"]}})
pf('meikai_springs', "katanacraft:meikai_spring", [cnt(40), sq, hr(110, 440), biome_f])
pf('meikai_springs_dense', "katanacraft:meikai_spring", [cnt(140), sq, hr(110, 440), biome_f])

# 光る地衣類（壁と天井）
cf('meikai_glow_lichen', {"type": "minecraft:multiface_growth", "config": {"block": "minecraft:glow_lichen", "search_range": 20,
    "chance_of_spreading": 0.5, "can_place_on_floor": False, "can_place_on_ceiling": True, "can_place_on_wall": True,
    "can_be_placed_on": ["minecraft:deepslate", "minecraft:tuff", "minecraft:calcite", "minecraft:stone", "minecraft:mossy_cobblestone"]}})
pf('meikai_glow_lichen', "katanacraft:meikai_glow_lichen", [cnt(80), sq, hr(90, 500), biome_f])

# 縁の岩
cf('meikai_rim_rock', {"type": "minecraft:forest_rock", "config": {"state": blk("minecraft:tuff")}})
pf('meikai_rim_rocks', "katanacraft:meikai_rim_rock", [every(1), {"type": "minecraft:rarity_filter", "chance": 2}, biome_f])

# 外壁のアメジスト
pf_ore = lambda: None

# ------------------------------------------------------------------ バイオーム
ORDER = [  # すべてのバイオームで同じ順番（順番が食い違うとワールドが作れない）
    [], [], [], [], ["katanacraft:meikai_waters"], [],
    ["minecraft:ore_iron_middle", "minecraft:ore_gold_lower", "minecraft:ore_copper", "minecraft:ore_diamond"],
    [], ["katanacraft:meikai_springs", "katanacraft:meikai_springs_dense"],
    ["katanacraft:meikai_glow_lichen", "katanacraft:meikai_rim_rocks", "katanacraft:tsukimi_trees", "katanacraft:tsukimi_trees_sparse",
     "katanacraft:moonlight_grass_patch", "katanacraft:moonlight_grass_sparse"],
    []]
def feats(use):
    return [[f for f in step if f in use] for step in ORDER]
MONSTERS = [{"type": "minecraft:skeleton", "weight": 80, "minCount": 1, "maxCount": 3},
            {"type": "minecraft:zombie", "weight": 80, "minCount": 1, "maxCount": 3},
            {"type": "minecraft:stray", "weight": 40, "minCount": 1, "maxCount": 2},
            {"type": "minecraft:spider", "weight": 50, "minCount": 1, "maxCount": 2},
            {"type": "minecraft:enderman", "weight": 8, "minCount": 1, "maxCount": 2}]
def spawners(monsters=True, squid=False):
    return {"monster": MONSTERS if monsters else [], "creature": [], "ambient": [{"type": "minecraft:bat", "weight": 10, "minCount": 2, "maxCount": 4}],
            "water_creature": [{"type": "minecraft:glow_squid", "weight": 10, "minCount": 2, "maxCount": 4}] if squid else [],
            "underground_water_creature": [], "water_ambient": [], "misc": [], "axolotls": []}
def biome(name, use, fog, water=0x3B5AD6, water_fog=0x0F1A40, particle=None, ambient=None, music=None, monsters=True, squid=False, additions=True):
    eff = {"fog_color": fog, "sky_color": 0x0B0F24, "water_color": water, "water_fog_color": water_fog,
           "grass_color": 0x5FA8B8, "foliage_color": 0x7FB8D8,
           "mood_sound": {"sound": "minecraft:ambient.cave", "tick_delay": 6000, "block_search_extent": 8, "offset": 2.0}}
    if particle: eff["particle"] = {"options": {"type": particle[0]}, "probability": particle[1]}
    if ambient: eff["ambient_sound"] = ambient
    if additions: eff["additions_sound"] = {"sound": "minecraft:ambient.soul_sand_valley.additions", "tick_chance": 0.0045}
    if music: eff["music"] = {"sound": music, "min_delay": 12000, "max_delay": 24000, "replace_current_music": False}
    save(f'{D}/worldgen/biome/{name}.json', {"has_precipitation": False, "temperature": 0.6, "downfall": 0.4, "effects": eff,
         "carvers": {}, "features": feats(use), "spawners": spawners(monsters, squid), "spawn_costs": {}})
ORES = ["minecraft:ore_iron_middle", "minecraft:ore_gold_lower", "minecraft:ore_copper", "minecraft:ore_diamond"]
biome('meikai_reservoir', ["katanacraft:meikai_waters", "katanacraft:meikai_springs", "katanacraft:moonlight_grass_sparse"],
      0x24345A, water=0x8A3FD8, water_fog=0x2A0E40, particle=("minecraft:white_ash", 0.004),
      ambient="minecraft:ambient.warped_forest.loop", music="minecraft:music.overworld.deep_dark", monsters=False, squid=True)
# ヒュドラを倒した後の湖（毒が抜けて澄んだ水）。地形の生成では使わず、倒した時に湖の区画をこれへ塗り替える（MeikaiLake）
biome('meikai_reservoir_clear', ["katanacraft:meikai_waters", "katanacraft:meikai_springs", "katanacraft:moonlight_grass_sparse"],
      0x24345A, water=0x3D9A55, water_fog=0x0E2A18, particle=("minecraft:white_ash", 0.004),
      ambient="minecraft:ambient.warped_forest.loop", music="minecraft:music.overworld.deep_dark", monsters=False, squid=True)
biome('meikai_abyss', ["katanacraft:meikai_waters"], 0x9A98B8, particle=("minecraft:white_ash", 0.02),
      ambient="minecraft:ambient.basalt_deltas.loop", music="minecraft:music.overworld.deep_dark", monsters=False, additions=False)
biome('meikai_rim', ["katanacraft:meikai_waters", "katanacraft:meikai_springs", "katanacraft:meikai_glow_lichen", "katanacraft:meikai_rim_rocks"] + ORES,
      0x2C2F4E, particle=("minecraft:white_ash", 0.008), ambient="minecraft:ambient.basalt_deltas.loop", music="minecraft:music.overworld.jagged_peaks")
biome('meikai_cliffs', ["katanacraft:meikai_springs", "katanacraft:meikai_glow_lichen", "katanacraft:tsukimi_trees_sparse",
      "katanacraft:moonlight_grass_sparse"] + ORES, 0x1E2546, particle=("minecraft:white_ash", 0.003),
      ambient="minecraft:ambient.basalt_deltas.loop", music="minecraft:music.overworld.jagged_peaks")
biome('meikai_falls', ["katanacraft:meikai_springs_dense", "katanacraft:meikai_glow_lichen", "katanacraft:tsukimi_trees_sparse",
      "katanacraft:moonlight_grass_patch"] + ORES, 0x22314F, particle=("minecraft:white_ash", 0.002),
      music="minecraft:music.overworld.lush_caves", squid=True)
biome('meikai_moonwood', ["katanacraft:meikai_springs", "katanacraft:meikai_glow_lichen", "katanacraft:tsukimi_trees",
      "katanacraft:moonlight_grass_patch"] + ORES, 0x1C2A4A, particle=("minecraft:glow", 0.004),
      ambient="minecraft:ambient.warped_forest.loop", music="minecraft:music.overworld.old_growth_taiga")
biome('meikai_slope', ["katanacraft:meikai_springs", "katanacraft:meikai_glow_lichen"] + ORES, 0x262640,
      particle=("minecraft:white_ash", 0.006), ambient="minecraft:ambient.basalt_deltas.loop", music="minecraft:music.overworld.deep_dark")
print('worldgen ok')
