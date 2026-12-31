#version 150

// 画面の 1 点ごとに、視線が渦の芯のどれだけ近くを通るかを求め、近いほど景色を引きこみ、回る向きへ引きずる
uniform sampler2D Sampler0;   // 描く前の画面
uniform sampler2D Sampler1;   // その奥行き
uniform mat4 ViewProj;        // カメラから見た位置（向きは世界のまま）→ 画面
uniform mat4 Inverse;         // その逆
uniform float Time;           // 秒
uniform float Power;          // 強さ 0〜1
// 渦の芯の折れ線（xyz = カメラから見た位置、w = ゆがみが届く半径）
uniform vec4 P0;
uniform vec4 P1;
uniform vec4 P2;
uniform vec4 P3;
uniform vec4 P4;
uniform vec4 P5;
uniform vec4 P6;
uniform vec4 P7;
uniform vec4 P8;
uniform vec4 P9;

in vec2 uv;
out vec4 fragColor;

// 区切りごとの、一番近い所の重みつき平均（つなぎ目が見えないように、近い区切りどうしをなめらかに混ぜる）
float sum = 0.0, reach = 0.0, ray = 0.0, where = 0.0, best = 0.0;
vec3 axis = vec3(0.0), along = vec3(0.0);

// 視線（原点から v）と、芯の一区切り a-b の一番近い所
void near(vec3 v, vec4 a, vec4 b, float s0) {
    vec3 d = b.xyz - a.xyz;
    float dd = max(dot(d, d), 1e-4), dv = dot(d, v), av = dot(a.xyz, v), ad = dot(a.xyz, d);
    float den = max(dd - dv * dv, 1e-3 * dd);
    float u = clamp((dv * av - ad) / den, 0.0, 1.0);
    vec3 c = a.xyz + d * u;
    float t = dot(c, v);
    if (t <= 0.0) { u = clamp(-ad / dd, 0.0, 1.0); c = a.xyz + d * u; t = 0.0; }
    float r = max(mix(a.w, b.w, u), 0.05), q = length(v * t - c) / r, w = exp(-16.0 * q);
    sum += w; axis += c * w; along += d / sqrt(dd) * w; reach += r * w; ray += t * w; where += (s0 + u) * w; best += q * w;
}

vec3 world(vec2 p, float z) {
    vec4 w = Inverse * vec4(p * 2.0 - 1.0, z * 2.0 - 1.0, 1.0);
    return w.xyz / w.w;
}

void main() {
    vec3 col = texture(Sampler0, uv).rgb;
    // 視線の向きは、近い点と遠い点の差で求める（1 点だけだと、歩いた時の視点の揺れが何十倍にも広がって、空の物が揺れてしまう）
    vec3 v = normalize(world(uv, 0.9999) - world(uv, 0.5));
    near(v, P0, P1, 0.0);
    near(v, P1, P2, 1.0);
    near(v, P2, P3, 2.0);
    near(v, P3, P4, 3.0);
    near(v, P4, P5, 4.0);
    near(v, P5, P6, 5.0);
    near(v, P6, P7, 6.0);
    near(v, P7, P8, 7.0);
    near(v, P8, P9, 8.0);
    if (sum < 1e-9) { fragColor = vec4(col, 1.0); return; }
    best /= sum; reach /= sum; ray /= sum; where /= sum;
    axis /= sum; along = normalize(along);
    if (best >= 1.0) { fragColor = vec4(col, 1.0); return; }

    // 渦より手前にある物は、ゆがめない
    float scene = length(world(uv, texture(Sampler1, uv).r));
    float behind = smoothstep(ray - reach * 0.75, ray - reach * 0.25, scene);
    float close = smoothstep(0.0, 1.0, ray / (reach * 0.5) + 0.15);
    float k = (1.0 - best) * (1.0 - best) * (1.0 + 2.0 * best) * behind * close * Power * smoothstep(0.0, 0.6, where);

    vec3 at = v * ray, outward = at - axis;
    float d = length(outward);
    outward = d > 1e-3 ? outward / d : normalize(cross(along, v) + 1e-4);
    vec3 around = cross(along, outward);
    // 芯のまわりの角度（三本の筋になって、前へねじれながら流れる）
    vec3 e1 = normalize(cross(along, vec3(0.0, 1.0, 0.0)) + vec3(1e-4)), e2 = cross(e1, along);
    float ang = atan(dot(outward, e2), dot(outward, e1)), s = dot(axis, along);
    float band = sin(ang * 3.0 + best * 9.0 + s * 0.05 - Time * 11.0);
    float ring = sin(best * 26.0 - Time * 16.0 + band * 0.8);       // 外へ走る波紋

    // 引きこむ + 回る向きへ引きずる + 波打つ
    vec3 push = outward * (0.38 * k + 0.075 * ring * k) + around * (0.46 * k + 0.17 * band * k) - along * 0.22 * k * (0.6 + 0.4 * band);
    vec3 got = vec3(0.0);
    for (int i = 0; i < 3; i++) {
        vec4 c = ViewProj * vec4(at + push * reach * (1.0 + 0.05 * float(i - 1) * (1.0 + k)), 1.0);       // 色ごとに少しずれる
        vec2 q = c.w > 0.05 ? c.xy / c.w * 0.5 + 0.5 : uv;
        vec2 move = q - uv;
        float far = length(move);
        q = uv + move / (1.0 + far / 0.30);       // 近くで見た時に、動きすぎて千切れないように
        q = mix(uv, q, smoothstep(0.0, 0.06, min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y))) * 0.8 + 0.2);
        // 画面の外へ出たら、折り返す
        q = 1.0 - abs(1.0 - abs(q));
        got[i] = texture(Sampler0, clamp(q, 0.001, 0.999))[i];
    }
    // 引きのばされた空間は、しわの所が明るく、谷が暗い
    float fold = (ring * 0.55 + band * 0.45) * k;
    got *= 1.0 + 0.42 * fold - 0.20 * k;
    got += vec3(0.05, 0.22, 0.34) * max(fold, 0.0) * 0.50 + vec3(0.02, 0.10, 0.16) * k * 0.35;
    fragColor = vec4(got, 1.0);
}
