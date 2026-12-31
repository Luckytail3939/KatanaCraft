# カロンの船着き場の桟橋（岩屋の南の口から海へ）。
# 船の大きさ・水面の高さ・海底の深さで、桟橋の長さや足（杭）の長さが変わる。
# 同じ作りを MOD の中（CharonPier.java）でも使う。
#
# 座標は岩屋のストラクチャーの中の座標（x: 東, y: 上, z: 南）。
#   deck_y   : 甲板の高さ（岩屋の床と同じ = 4）
#   mouth_x  : 口の真ん中の x
#   z0       : 桟橋の付け根の z（岩屋の南の端のすぐ外）
#   water    : 甲板から水面までの高さ（甲板の何段下が水面か）
#   depth    : 水面から海底までの深さ
#   ship_len, ship_w : 停める船の長さ・幅
def pier(deck_y=4, mouth_x=40, z0=48, water=3, depth=14, ship_len=20, ship_w=7, walk_len=14):
    B = {}
    def put(x, y, z, name, **props):
        B[(x, y, z)] = (name, {k: str(v) for k, v in props.items()})
    wy = deck_y - water            # 水面の高さ
    bed = wy - depth               # 海底の高さ
    W = 2                          # 通路の半幅（幅 5）
    # ---- 通路（口から南へ）
    z1 = z0 + walk_len - 1
    # ---- T 字の先（船を横づけする所）: 船の長さ + 両はし 4 ずつ、奥行き 5
    half = ship_len // 2 + 4
    tz0, tz1 = z1 + 1, z1 + 5
    def deck(x, z, edge=False):
        # 甲板: 黒樫の板。縁は樫の皮をはいだ丸太の梁
        if edge:
            put(x, deck_y, z, 'minecraft:stripped_dark_oak_log', axis='x' if z in (tz0, tz1) else 'z')
        else:
            put(x, deck_y, z, 'minecraft:dark_oak_planks' if (x + z) % 5 else 'minecraft:spruce_planks')
    for z in range(z0, z1 + 1):
        for x in range(mouth_x - W, mouth_x + W + 1):
            deck(x, z, edge=abs(x - mouth_x) == W)
    for z in range(tz0, tz1 + 1):
        for x in range(mouth_x - half, mouth_x + half + 1):
            deck(x, z, edge=z in (tz0, tz1) or abs(x - mouth_x) == half)
    # ---- 足（杭）: 4 マスおきに、甲板の下から海底まで。海底には深層岩の台
    legs = []
    for z in range(z0 + 2, z1 + 1, 4):
        legs += [(mouth_x - W, z), (mouth_x + W, z)]
    for x in range(mouth_x - half, mouth_x + half + 1, 4):
        legs += [(x, tz0), (x, tz1)]
    legs += [(mouth_x + half, tz0), (mouth_x + half, tz1)]
    for (x, z) in set(legs):
        for y in range(bed, deck_y):
            put(x, y, z, 'minecraft:dark_oak_log', axis='y')
        put(x, bed - 1, z, 'minecraft:polished_deepslate')
        # 水ぎわの帯（フジツボのように苔むした石）
        put(x, wy, z, 'minecraft:mossy_stone_bricks')
    # ---- 甲板の下の筋かい（水面の少し上を横に通す）
    by = wy + 1 if deck_y - wy >= 3 else None
    if by is not None:
        for z in range(z0 + 2, z1 + 1, 4):
            for x in range(mouth_x - W + 1, mouth_x + W):
                put(x, by, z, 'minecraft:stripped_dark_oak_log', axis='x')
        for x in range(mouth_x - half + 1, mouth_x + half):
            if (x - (mouth_x - half)) % 4:
                put(x, by, tz0, 'minecraft:stripped_dark_oak_log', axis='x')
                put(x, by, tz1, 'minecraft:stripped_dark_oak_log', axis='x')
    # ---- 手すり（通路の両側・T 字の北側）。船を着ける南側は開けて、係船柱を立てる
    for z in range(z0, z1 + 1):
        if (z - z0) % 6 == 3: continue
        for x in (mouth_x - W, mouth_x + W):
            put(x, deck_y + 1, z, 'minecraft:dark_oak_fence')
    for x in range(mouth_x - half, mouth_x + half + 1):
        if abs(x - mouth_x) <= W: continue
        put(x, deck_y + 1, tz0, 'minecraft:dark_oak_fence')
    for z in range(tz0, tz1 + 1):
        put(mouth_x - half, deck_y + 1, z, 'minecraft:dark_oak_fence')
        put(mouth_x + half, deck_y + 1, z, 'minecraft:dark_oak_fence')
    # ---- 係船柱（船の綱をかける柱）: 南の縁に、船の長さにそって 5 マスおき。鎖を垂らす
    for x in range(mouth_x - ship_len // 2, mouth_x + ship_len // 2 + 1, 5):
        put(x, deck_y + 1, tz1, 'minecraft:polished_blackstone_wall')
        put(x, deck_y + 2, tz1, 'minecraft:polished_blackstone_button', face='floor', facing='south')
        for y in range(wy + 1, deck_y):
            put(x, y, tz1 + 1, 'minecraft:chain', axis='y')
    # ---- 灯り: 魂の灯籠を、柱の上に（通路は 6 マスおき、T 字の両はしと真ん中）
    def lamp(x, z):
        put(x, deck_y + 1, z, 'minecraft:dark_oak_fence')
        put(x, deck_y + 2, z, 'minecraft:dark_oak_fence')
        put(x, deck_y + 3, z, 'minecraft:soul_lantern', hanging='false')
    for z in range(z0 + 3, z1 + 1, 6):
        lamp(mouth_x - W, z); lamp(mouth_x + W, z)
    lamp(mouth_x - half, tz0); lamp(mouth_x + half, tz0)
    lamp(mouth_x - half, tz1); lamp(mouth_x + half, tz1)
    # ---- 両はしの、水面へ下りるはしご
    for sx in (mouth_x - half + 2, mouth_x + half - 2):
        for y in range(wy, deck_y + 1):
            put(sx, y, tz1 + 1, 'minecraft:ladder', facing='south')
    # ---- 船の停まる所（目安: 船の大きさの水面の枠。ストラクチャーには入れない）
    berth = (mouth_x - ship_len // 2, tz1 + 2, ship_len, ship_w, wy)
    return B, berth
