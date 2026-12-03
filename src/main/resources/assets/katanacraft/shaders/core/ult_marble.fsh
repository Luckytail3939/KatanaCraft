#version 150

// 固有結界（ウユニ塩湖）: 地形を描いた直後に、画面を「果てしなく平らな塩の湖と暗い空」で描き替える。
//  Mode 0: 地形の代わりに湖面と空を描く（奥行きも湖面のものに書き換えるので、敵は湖面の上に立って見える）
//  Mode 1: 取っておいた画面（Sampler1 色 / Sampler2 奥行き）を、結界の中だけ描き戻す
//          （ブロックエンティティや水・ガラスなど、地形より後に描かれるものを消すため）
// 結界の広がり（Reach）: 地形か湖面の点が、中心から Reach 以内なら描き替える

uniform sampler2D Sampler0;   // 地形の奥行き（Mode 0 の直前に写したもの）
uniform sampler2D Sampler1;   // 取っておいた色
uniform sampler2D Sampler2;   // 取っておいた奥行き
uniform float Mode;
uniform float Reach;
uniform float PlaneH;         // 湖面の高さ（カメラから見て。カメラより下なら負）
uniform vec3 Center;          // 結界の中心（カメラから見た位置）
uniform vec2 CamMod;          // カメラの位置（x, z）を 1024 で割った余り。塩の模様を地面に固定するため
uniform vec3 SkyColor;
uniform mat4 ProjM;
uniform mat4 InvProjM;
uniform mat4 ViewM;
uniform mat4 InvViewM;

in vec2 texCoord;
out vec4 fragColor;

vec3 worldDir(vec2 uv) {
    vec4 v = InvProjM * vec4(uv * 2.0 - 1.0, 1.0, 1.0);
    return normalize(mat3(InvViewM) * (v.xyz / v.w));
}

vec3 worldAt(vec2 uv, float d) {
    vec4 v = InvProjM * vec4(uv * 2.0 - 1.0, d * 2.0 - 1.0, 1.0);
    return (InvViewM * vec4(v.xyz / v.w, 1.0)).xyz;
}

float depthOf(vec3 p) {
    vec4 clip = ProjM * (ViewM * vec4(p, 1.0));
    return clamp(clip.z / clip.w * 0.5 + 0.5, 0.0, 0.999999);
}

float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }

vec2 hash2(vec2 p) {
    p = vec2(dot(p, vec2(127.1, 311.7)), dot(p, vec2(269.5, 183.3)));
    return fract(sin(p) * 43758.5453);
}

float vnoise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1, 0)), f.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), f.x), f.y);
}

// 塩の板の境目（ひび）までの距離。不揃いな多角形のひびになる
float crackDist(vec2 x) {
    vec2 n = floor(x), f = fract(x);
    vec2 mg = vec2(0.0), mr = vec2(0.0);
    float md = 8.0;
    for (int j = -1; j <= 1; j++)
    for (int i = -1; i <= 1; i++) {
        vec2 g = vec2(float(i), float(j));
        vec2 r = g + hash2(n + g) - f;
        float d = dot(r, r);
        if (d < md) { md = d; mr = r; mg = g; }
    }
    md = 8.0;
    for (int j = -2; j <= 2; j++)
    for (int i = -2; i <= 2; i++) {
        vec2 g = mg + vec2(float(i), float(j));
        vec2 r = g + hash2(n + g) - f;
        if (dot(mr - r, mr - r) > 1.0e-5) md = min(md, dot(0.5 * (mr + r), normalize(r - mr)));
    }
    return md;
}

// 六角形の盛り上がり（乾いた塩の模様）: 縁ほど 1
float hexEdge(vec2 p) {
    p /= 2.6;
    vec2 r = vec2(1.0, 1.7320508);
    vec2 h = r * 0.5;
    vec2 a = mod(p, r) - h;
    vec2 b = mod(p - h, r) - h;
    vec2 g = dot(a, a) < dot(b, b) ? a : b;
    vec2 q = abs(g);
    float d = max(dot(q, normalize(vec2(1.0, 1.7320508))), q.x);
    return smoothstep(0.42, 0.5, d);
}

// 塩の地面の明るさ。dist = カメラからの距離（遠いほど細かい模様を消して、ちらつきを防ぐ）
vec3 saltColor(vec2 w, float dist) {
    // ゆがみ（模様をまっすぐにしない）
    vec2 warp = vec2(vnoise(w * 0.21), vnoise(w * 0.21 + 17.3)) - 0.5;
    vec2 ww = w + warp * 2.2;

    float base = 0.34;
    base += (vnoise(w * 0.045) - 0.5) * 0.10;                 // 大きなまだら
    base += (vnoise(w * 0.6) - 0.5) * 0.05;                   // 細かいざらつき

    float nearF = 1.0 - smoothstep(22.0, 70.0, dist);
    float midF = 1.0 - smoothstep(60.0, 170.0, dist);

    // 盛り上がった六角形の縁（白い）
    float hex = hexEdge(ww);
    base += 0.13 * hex * midF;

    // 大きなひび（7 ブロックほどの板）
    float big = crackDist(ww / 7.0);
    float bw = 0.018 + 0.012 * vnoise(w * 0.3);
    float c1 = 1.0 - smoothstep(bw * 0.5, bw, big);
    base -= 0.22 * c1 * midF;
    base += 0.06 * (1.0 - smoothstep(bw, bw * 3.0, big)) * midF; // ひびの縁は少し白く盛り上がる

    // 細かいひび（ところどころにだけ）
    float small = crackDist(ww / 1.9 + 31.7);
    float c2 = 1.0 - smoothstep(0.012, 0.03, small);
    float patchy = smoothstep(0.42, 0.62, vnoise(w * 0.09 + 5.1));
    base -= 0.13 * c2 * patchy * nearF;

    // 枝分かれした髪の毛のようなひび
    float hair = abs(vnoise(ww * 0.8) - 0.5);
    base -= 0.08 * (1.0 - smoothstep(0.0, 0.025, hair)) * patchy * nearF;

    return vec3(base) * vec3(0.98, 0.99, 1.04);
}

void main() {
    vec3 dir = worldDir(texCoord);
    float td = texture(Sampler0, texCoord).r;

    // 結界の中か
    bool cover = Reach > 1.0e4;
    if (!cover && td < 1.0) {
        vec3 tp = worldAt(texCoord, td);
        cover = length(tp.xz - Center.xz) < Reach;
    }
    float tHit = -1.0;
    if (dir.y < -1.0e-4) tHit = PlaneH / dir.y;
    vec3 hit = dir * max(tHit, 0.0);
    if (!cover && tHit > 0.0) cover = length(hit.xz - Center.xz) < Reach;
    if (!cover) discard;

    if (Mode > 0.5) {
        fragColor = vec4(texture(Sampler1, texCoord).rgb, 1.0);
        gl_FragDepth = texture(Sampler2, texCoord).r;
        return;
    }

    if (tHit > 0.0) {
        // 湖面。色は控えめ（鏡の映り込みは後の白黒の処理で重ねる）
        vec2 wxz = hit.xz + CamMod;
        vec3 salt = saltColor(wxz, tHit);
        // 遠くは空の色に溶ける（地平線）
        float far = smoothstep(120.0, 700.0, tHit);
        vec3 col = mix(salt, SkyColor * 1.4, far);
        fragColor = vec4(col, 1.0);
        gl_FragDepth = depthOf(hit);
    } else {
        // 地平線より上: 暗い空（月は後で描く）
        fragColor = vec4(SkyColor, 1.0);
        gl_FragDepth = 1.0;
    }
}
