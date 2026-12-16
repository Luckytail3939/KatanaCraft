"""冥界第一層のブロックのテクスチャ・モデル・ルートテーブル・タグを書き出す（KatanaCraft の src/main/resources へ）"""
import json, os, random, sys
from PIL import Image
R = sys.argv[1] if len(sys.argv) > 1 else '/mnt/user-data/outputs/KatanaCraft/src/main/resources'
A = R + '/assets/katanacraft'
D = R + '/data/katanacraft'
def save(p, obj):
    os.makedirs(os.path.dirname(p), exist_ok=True)
    json.dump(obj, open(p, 'w', encoding='utf-8'), ensure_ascii=False, indent=2)
def tex(name, im):
    p = f'{A}/textures/block/{name}.png'; os.makedirs(os.path.dirname(p), exist_ok=True); im.save(p)

rnd = random.Random(11)
# 冥苔（上）: 深い青緑の苔に、明るい粒と、かすかに光る点
top = Image.new('RGBA', (16, 16))
pal = [(38, 86, 96), (46, 104, 112), (56, 122, 128), (32, 72, 84), (70, 140, 140)]
for y in range(16):
    for x in range(16):
        v = rnd.random()
        top.putpixel((x, y), pal[0 if v < .3 else 1 if v < .6 else 2 if v < .8 else 3 if v < .95 else 4] + (255,))
for _ in range(5):
    top.putpixel((rnd.randrange(16), rnd.randrange(16)), (150, 225, 230, 255))
tex('meikai_moss_top', top)
# 冥苔（横）: 黒紫がかった土に、上から苔が垂れる
side = Image.new('RGBA', (16, 16))
dirt = [(58, 44, 52), (66, 50, 58), (50, 38, 46), (74, 58, 64)]
for y in range(16):
    for x in range(16):
        side.putpixel((x, y), rnd.choice(dirt) + (255,))
for x in range(16):
    h = 3 + rnd.randrange(3) + (2 if rnd.random() < 0.25 else 0)
    for y in range(h):
        side.putpixel((x, y), top.getpixel((x, y)))
tex('meikai_moss_side', side)
# 月光草: 淡い青白の細い葉、先が白く光る
g = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
for bx in (2, 4, 6, 8, 10, 12, 13):
    h = rnd.randrange(7, 14)
    x = bx
    for i in range(h):
        y = 15 - i
        if 0 <= x < 16:
            c = (110 + i * 6, 170 + i * 5, 215, 255) if i < h - 2 else (225, 245, 255, 255)
            g.putpixel((x, y), c)
        if rnd.random() < 0.25: x += rnd.choice((-1, 1))
tex('moonlight_grass', g)
# 月見木の葉: 青白い葉（すき間あり）
lv = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
lp = [(150, 190, 230), (170, 210, 240), (120, 160, 210), (200, 230, 250)]
for y in range(16):
    for x in range(16):
        if rnd.random() < 0.82:
            lv.putpixel((x, y), rnd.choice(lp) + (255,))
tex('tsukimi_leaves', lv)

# モデル・ブロックステート
save(f'{A}/blockstates/meikai_moss.json', {"variants": {"": {"model": "katanacraft:block/meikai_moss"}}})
save(f'{A}/models/block/meikai_moss.json', {"parent": "minecraft:block/cube_bottom_top",
     "textures": {"top": "katanacraft:block/meikai_moss_top", "side": "katanacraft:block/meikai_moss_side", "bottom": "minecraft:block/dirt"}})
save(f'{A}/models/item/meikai_moss.json', {"parent": "katanacraft:block/meikai_moss"})
save(f'{A}/blockstates/moonlight_grass.json', {"variants": {"": {"model": "katanacraft:block/moonlight_grass"}}})
save(f'{A}/models/block/moonlight_grass.json', {"parent": "minecraft:block/cross", "render_type": "minecraft:cutout",
     "textures": {"cross": "katanacraft:block/moonlight_grass"}})
save(f'{A}/models/item/moonlight_grass.json', {"parent": "minecraft:item/generated", "textures": {"layer0": "katanacraft:block/moonlight_grass"}})
save(f'{A}/blockstates/tsukimi_leaves.json', {"variants": {"": {"model": "katanacraft:block/tsukimi_leaves"}}})
save(f'{A}/models/block/tsukimi_leaves.json', {"parent": "minecraft:block/cube_all", "render_type": "minecraft:cutout_mipped",
     "textures": {"all": "katanacraft:block/tsukimi_leaves"}})
save(f'{A}/models/item/tsukimi_leaves.json', {"parent": "katanacraft:block/tsukimi_leaves"})

# ルートテーブル
def self_drop(name):
    return {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"katanacraft:{name}"}],
            "conditions": [{"condition": "minecraft:survives_explosion"}]}]}
save(f'{D}/loot_tables/blocks/meikai_moss.json', self_drop('meikai_moss'))
shears_or_silk = {"condition": "minecraft:any_of", "terms": [
    {"condition": "minecraft:match_tool", "predicate": {"items": ["minecraft:shears"]}},
    {"condition": "minecraft:match_tool", "predicate": {"enchantments": [{"enchantment": "minecraft:silk_touch", "levels": {"min": 1}}]}}]}
save(f'{D}/loot_tables/blocks/moonlight_grass.json', {"type": "minecraft:block", "pools": [{"rolls": 1,
     "entries": [{"type": "minecraft:item", "name": "katanacraft:moonlight_grass", "conditions": [shears_or_silk]}]}]})
save(f'{D}/loot_tables/blocks/tsukimi_leaves.json', {"type": "minecraft:block", "pools": [
    {"rolls": 1, "entries": [{"type": "minecraft:alternatives", "children": [
        {"type": "minecraft:item", "name": "katanacraft:tsukimi_leaves", "conditions": [shears_or_silk]},
        {"type": "minecraft:item", "name": "minecraft:stick", "conditions": [{"condition": "minecraft:survives_explosion"},
            {"condition": "minecraft:table_bonus", "enchantment": "minecraft:fortune", "chances": [0.02, 0.022222223, 0.025, 0.033333335, 0.1]}]}]}]}]})

# タグ（葉・鍬で掘る）
def add_tag(path, vals):
    p = f'{R}/data/minecraft/tags/blocks/{path}.json'
    d = json.load(open(p)) if os.path.exists(p) else {"replace": False, "values": []}
    for v in vals:
        if v not in d["values"]: d["values"].append(v)
    save(p, d)
add_tag('leaves', ['katanacraft:tsukimi_leaves'])
add_tag('mineable/hoe', ['katanacraft:meikai_moss', 'katanacraft:tsukimi_leaves'])
add_tag('replaceable_by_trees', ['katanacraft:moonlight_grass', 'katanacraft:tsukimi_leaves'])
print('blocks ok')
