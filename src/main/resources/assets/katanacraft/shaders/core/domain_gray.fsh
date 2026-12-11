#version 150

// 止まった時の画面:
//  1. 鏡の地面（ウユニ塩湖）: 領域の中の上向きの地面に、画面に映っているもの・暗い空・血の月を映す
//     （画面の奥行きをたどって反射を探す「画面空間反射」。画面の外にあるものは映らない）
//  2. 白黒: 画面の中心から半径 Radius の内側を白黒にする（Invert=1 なら外側）。映った月だけは赤いまま

uniform sampler2D Sampler0;   // 画面の色
uniform sampler2D Sampler1;   // 画面の奥行き
uniform sampler2D Sampler2;   // 月面の絵
uniform float Radius;
uniform float Invert;
uniform float Aspect;
uniform float Mirror;         // 鏡の濃さ 0〜1
uniform float MirrorR;        // 鏡になる範囲（領域の半径、ブロック）
uniform vec3 Center;          // 領域の中心（カメラから見た位置）
uniform vec3 Target;          // 狙った敵の足元（カメラから見た位置。いなければ遠く）
uniform vec3 MoonDir;         // 月の方向
uniform float MoonSize;       // 月の見かけの半径（tan）
uniform vec3 MoonColor;
uniform vec3 SkyColor;
uniform float Time;
uniform float Dark;           // 世界を暗い赤黒に沈める（影 MOD や DH で霧の色が効かない時）
uniform mat4 ProjM;
uniform mat4 InvProjM;
uniform mat4 ViewM;
uniform mat4 InvViewM;

in vec2 texCoord;
out vec4 fragColor;

vec3 viewPos(vec2 uv) {
    float d = texture(Sampler1, uv).r;
    vec4 v = InvProjM * vec4(uv * 2.0 - 1.0, d * 2.0 - 1.0, 1.0);
    return v.xyz / v.w;
}

// 鏡に映る空（暗い空と血の月）。戻り値: rgb = 白黒にする色、a = 0。月は moon に色を返す
vec3 skyReflect(vec3 r, out vec3 moon) {
    moon = vec3(0.0);
    float m = dot(r, MoonDir);
    if (m > 0.0) {
        vec3 u = normalize(cross(MoonDir, vec3(0.0, 1.0, 0.0)));
        vec3 v = cross(u, MoonDir);
        vec2 mc = vec2(dot(r, u), dot(r, v)) / (m * MoonSize);
        float dd = length(mc);
        if (dd < 1.0) {
            vec4 tex = texture(Sampler2, vec2(0.5 - mc.x * 0.5, 0.5 + mc.y * 0.5));
            moon = MoonColor * tex.r * tex.a;
        }
        // 月の周りのにじみ
        moon += MoonColor * 0.25 * exp(-max(dd - 1.0, 0.0) * 0.55) * step(1.0, dd); // 空の月と同じく、広く薄れていく
    }
    return SkyColor;
}

// 足元から広がる波紋。xz = 面の傾き、戻り値の z 成分 = 波の頂の明るさ
vec3 ripple(vec2 p, vec3 src, float time) {
    vec2 d = p - src.xz;
    float r = length(d);
    if (r < 0.05 || r > 26.0) return vec3(0.0);
    float amp = exp(-r * 0.12) * smoothstep(0.3, 1.5, r);
    float ph = r * 0.9 - time * 1.8;                      // 波の間隔は広く、ゆっくり
    vec2 dir = d / r;
    float s = sin(ph);
    float crest = pow(max(s, 0.0), 14.0) * amp;
    return vec3(dir * cos(ph) * amp * 0.07, crest * 0.7);
}

void main() {
    vec3 c = texture(Sampler0, texCoord).rgb;
    vec3 col = c;
    vec3 moonAdd = vec3(0.0);

    // ---- 鏡の地面 ----
    float depth = texture(Sampler1, texCoord).r;
    // 面の向きは、隣の画素との差から求める（条件分岐の外で計算する必要がある）
    vec3 vp = viewPos(texCoord);
    vec3 wp = (InvViewM * vec4(vp, 1.0)).xyz;              // カメラから見た位置（ワールドの向き）
    vec3 n = normalize(cross(dFdx(wp), dFdy(wp)) + vec3(0.0, 1e-6, 0.0));
    // 鏡は「足元の高さの、真っ平な水面」。地面がそれより低ければ水の下、少しの起伏（草・花・段差）は水に沈んで見えなくなる
    // （ウユニ塩湖のように、範囲の中は一枚の平らな鏡になる）。高い丘や木、生き物はそのまま水面から出る
    vec3 dirv = normalize(wp);
    float yp = Center.y;
    bool onMirror = false;
    vec3 sp = wp;
    if (Mirror > 0.001 && yp < -0.05 && dirv.y < -1e-4) {
        float tp = yp / dirv.y;
        vec3 hp = dirv * tp;
        float lenw = depth < 1.0 ? length(wp) : 1e9;
        if (tp <= lenw + 0.05 || wp.y < yp + 1.1) {
            sp = hp;
            onMirror = true;
        }
    }
    if (onMirror) {
        float dist = length(sp.xz - Center.xz);
        float inside = 1.0 - smoothstep(MirrorR - 2.0, MirrorR, dist);
        vec3 wp = sp;
        if (inside > 0.0) {
            // ごく浅い水のさざ波
            vec3 nn = vec3(0.0, 1.0, 0.0);
            nn.x += 0.010 * (sin(wp.x * 2.7 + wp.z * 0.6 + Time * 1.6) + sin(wp.z * 3.3 - Time * 1.2));
            nn.z += 0.010 * (cos(wp.z * 2.4 + wp.x * 0.7 + Time * 1.4) + cos(wp.x * 3.1 - Time * 1.1));
            vec3 rp = vec3(0.0);                                  // 波紋なし（使う時は ripple(wp.xz, Center, Time)）
            nn.xz += rp.xy;
            nn = normalize(nn);
            vec3 r = reflect(normalize(wp), nn);

            vec3 refl;
            vec3 moon;
            refl = skyReflect(r, moon);
            float hitFade = 0.0;
            float t = 0.25;
            for (int i = 0; i < 48; i++) {
                vec3 p = wp + r * t;
                vec4 pv = ViewM * vec4(p, 1.0);
                vec4 clip = ProjM * pv;
                if (clip.w <= 0.0) break;
                vec2 suv = clip.xy / clip.w * 0.5 + 0.5;
                if (suv.x < 0.0 || suv.x > 1.0 || suv.y < 0.0 || suv.y > 1.0) break;
                float sd = texture(Sampler1, suv).r;
                if (sd < 1.0) {
                    vec3 sv = viewPos(suv);
                    float diff = sv.z - pv.z;                     // 正 = 光線が物の後ろに入った
                    if (diff > 0.0 && diff < 0.6 + t * 0.08) {
                        vec2 e = min(suv, 1.0 - suv);
                        hitFade = clamp(min(e.x, e.y) * 12.0, 0.0, 1.0); // 画面の端ほど薄く
                        refl = mix(refl, texture(Sampler0, suv).rgb, hitFade);
                        moon *= 1.0 - hitFade;
                        break;
                    }
                }
                t = t * 1.16 + 0.15;
            }
            float fres = 0.75 + 0.25 * pow(1.0 - abs(normalize(wp).y), 3.0);
            float k = inside * Mirror * fres;
            vec3 salt = c * 0.30 + vec3(0.035);                   // 塩の白さ（ひびや模様が見える程度に）
            col = mix(c, refl * 0.88 + salt + vec3(0.55) * min(rp.z, 1.0), k); // 波紋の頂がきらめく
            moonAdd = moon * k;
        }
    }

    // ---- 暗く沈める ----
    // 真っ暗にはせず、暗い所を少し持ち上げて、周りの景色がかすかに見える薄暗さに
    vec3 dim = pow(max(col, vec3(0.0)), vec3(0.8)) * vec3(0.78, 0.66, 0.72) + vec3(0.012, 0.008, 0.012);
    col = mix(col, dim, Dark);

    // ---- 白黒 ----
    float l = dot(col, vec3(0.299, 0.587, 0.114));
    vec3 mono = vec3(l) * vec3(0.95, 0.97, 1.06);
    mono = clamp((mono - 0.5) * 1.2 + 0.5, 0.0, 1.0);
    mono = mono * 1.1 + 0.025;                                 // ほんの少し明るく

    vec2 p = texCoord - 0.5;
    p.x *= Aspect;
    float d = length(p) / (0.5 * Aspect);

    float inside = 1.0 - smoothstep(Radius - 0.02, Radius, d);
    if (Invert > 0.5) inside = 1.0 - inside;

    vec3 outc = mix(col, mono, inside);
    outc *= mix(1.0, 1.0 - 0.25 * smoothstep(0.45, 1.2, d), inside);
    outc += moonAdd;                                          // 映った月は赤いまま
    if (Radius > 0.001 && Radius < 1.25) {
        float e = (d - Radius) * 60.0;
        outc += vec3(0.75, 0.55, 1.0) * exp(-e * e) * 0.8;
    }
    fragColor = vec4(outc, 1.0);
}
