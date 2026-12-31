#version 150

// 禍津大蜘蛛: 口の奥（C）へ吸い込まれる画面のゆがみ
//  Strength 0〜1 … 始めはわずかに、吸い込みが進むほど強く
//  ・画面が C へすぼまる（まわりの景色が口へ引き寄せられる）
//  ・C へ向かう光の筋（放射のぶれ）
//  ・内へ寄っていく細い波と、ゆるいねじれ
uniform sampler2D Sampler0;
uniform vec2 C;
uniform float Strength;
uniform float Time;
uniform float Aspect;

in vec2 texCoord;
out vec4 fragColor;

vec2 toUv(vec2 s) {
    return clamp(vec2(s.x / Aspect, s.y), vec2(0.001), vec2(0.999));
}

void main() {
    vec2 p = vec2(texCoord.x * Aspect, texCoord.y);
    vec2 c = vec2(C.x * Aspect, C.y);
    vec2 d = p - c;
    float r = length(d);
    vec2 dir = d / max(r, 1e-4);
    float s = Strength;

    // すぼまり: 中心ほど、外の景色を引き寄せて見せる
    float rr = r * (1.0 + s * 0.45 * exp(-r * 1.4));
    // 内へ寄っていく細い波（中心へ向かって流れる）
    rr += s * 0.008 * sin(r * 34.0 + Time * 16.0) * smoothstep(0.0, 0.15, r);
    // ゆるいねじれ（強くなるほど回る）
    float ang = s * s * 0.9 * exp(-r * 1.8);
    float cs = cos(ang), sn = sin(ang);
    vec2 rd = vec2(cs * dir.x - sn * dir.y, sn * dir.x + cs * dir.y);
    vec2 sp = c + rd * rr;

    // 中心へ向かう光の筋（外側から何枚か重ねる）と、わずかな色ずれ
    float blur = s * 0.07 * min(r, 1.2);
    float ca = s * 0.006 * r;
    vec3 col = vec3(0.0);
    const int N = 12;
    for (int i = 0; i < N; i++) {
        float k = float(i) / float(N - 1);
        vec2 sv = sp + rd * blur * k;
        col.r += texture(Sampler0, toUv(sv + rd * ca)).r;
        col.g += texture(Sampler0, toUv(sv)).g;
        col.b += texture(Sampler0, toUv(sv - rd * ca)).b;
    }
    col /= float(N);
    fragColor = vec4(col, 1.0);
}
