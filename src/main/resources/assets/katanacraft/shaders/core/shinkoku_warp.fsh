#version 150

// 神刻断ち: 次元の亀裂の真ん中（C）へ吸い込まれる画面のゆがみ
//  C … 亀裂の真ん中（画面の 0〜1 の座標。画面の外でもよい）
//  画面が C へ引き込まれ（すぼまり）、C のまわりで渦を巻き、C へ向かう流れのぶれと色ずれが出る
uniform sampler2D Sampler0;
uniform vec2 C;
uniform float Strength;
uniform float Time;
uniform float Aspect;
uniform vec2 A;
uniform vec2 B;
uniform float Band;
uniform float Ripple;
uniform sampler2D Sampler1; // 門のまわりのずらし量
uniform float DispOn;

in vec2 texCoord;
out vec4 fragColor;

vec2 toUv(vec2 s) {
    return clamp(vec2(s.x / Aspect, s.y), vec2(0.001), vec2(0.999));
}

void main() {
    vec2 p = vec2(texCoord.x * Aspect, texCoord.y);

    // 門のまわりの空間のゆがみ
    if (DispOn > 0.5) {
        vec2 dd = (texture(Sampler1, texCoord).rg - 0.5) * 2.0 * 0.035;
        p += vec2(dd.x * Aspect, dd.y);
    }

    // 亀裂のまわりの空間が波打つ（陽炎のように、縁から外へ広がる波）
    if (Ripple > 0.001) {
        vec2 a = vec2(A.x * Aspect, A.y), b = vec2(B.x * Aspect, B.y);
        vec2 ab = b - a;
        float u = clamp(dot(p - a, ab) / max(dot(ab, ab), 1e-6), 0.0, 1.0);
        vec2 dl = p - (a + ab * u);
        float rl = length(dl);
        vec2 nl = dl / max(rl, 1e-4);
        float outside = rl - Band;
        float near = exp(-max(outside, 0.0) * 4.0) * smoothstep(-Band * 0.5, Band * 0.15, outside);
        float wv = sin(rl * 90.0 - Time * 12.0) * 0.006 + sin(rl * 37.0 - Time * 7.0 + u * 20.0) * 0.004;
        vec2 jit = vec2(sin(p.y * 60.0 + Time * 9.0), cos(p.x * 55.0 + Time * 8.0)) * 0.0025;
        p += (nl * wv + jit) * near * Ripple;
    }
    vec2 c = vec2(C.x * Aspect, C.y);
    vec2 d = p - c;
    float r = length(d);
    vec2 dir = d / max(r, 1e-4);

    // すぼまり: 中心に近いほど遠くの像を引き寄せる（樽の逆）
    float pinch = Strength * 0.55;
    float rr = r * (1.0 + pinch * exp(-r * 1.8));
    // 渦: 中心に近いほど強くねじれ、時間とともに回る
    float ang = Strength * (1.6 * exp(-r * 2.2) + 0.25 * exp(-r * 0.6)) * (1.0 + 0.15 * sin(Time * 5.0));
    float cs = cos(ang), sn = sin(ang);
    vec2 rd = vec2(cs * dir.x - sn * dir.y, sn * dir.x + cs * dir.y);
    // 波打ち
    rr += Strength * 0.012 * sin(r * 40.0 - Time * 14.0) * exp(-r * 1.5);
    vec2 sp = c + rd * rr;

    // 中心へ向かう流れのぶれ（何枚か重ねる）と色ずれ
    float blur = Strength * 0.08 * min(r, 1.2);
    float ca = Strength * 0.010 * (0.5 + r);
    vec3 col = vec3(0.0);
    const int N = 10;
    for (int i = 0; i < N; i++) {
        float k = float(i) / float(N - 1);
        vec2 sv = sp - rd * blur * k;
        col.r += texture(Sampler0, toUv(sv + rd * ca)).r;
        col.g += texture(Sampler0, toUv(sv)).g;
        col.b += texture(Sampler0, toUv(sv - rd * ca)).b;
    }
    col /= float(N);

    // 中心は闇に飲まれ、画面の縁も暗くなる
    col *= 1.0 - Strength * 0.7 * exp(-r * 14.0);
    vec2 e = texCoord - 0.5;
    col *= 1.0 - Strength * 0.5 * smoothstep(0.25, 0.8, length(e * vec2(1.2, 1.0)));
    fragColor = vec4(col, 1.0);
}
