#version 150

// 禍津大蜘蛛の終わり: 円い口の牙が、画面のまわりから閉じてきてカメラを噛む（0・10・18 tick）。画面の上に重ねて描く
uniform float T;        // カメラが呑まれてからの tick
uniform float Aspect;

in vec2 texCoord;
out vec4 fragColor;

const float TAU = 6.2831853;
float h2(vec2 p) { vec3 q = fract(vec3(p.xyx) * 0.1031); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }
float ss(float a, float b, float x) { x = clamp((x - a) / (b - a), 0.0, 1.0); return x * x * (3.0 - 2.0 * x); }

// open: 口の開き。0 で閉じきる → x: 牙か、y: 濡れた照り
vec2 fangs(vec2 p, float open, float rot, float n, float seed) {
    float r = length(p), a = atan(p.y, p.x) / TAU * n + rot, i = floor(a), f = abs(fract(a) - 0.5) * 2.0;
    float L = 0.55 * (0.65 + 0.7 * h2(vec2(mod(i, n), seed)));
    float e = open - L * pow(1.0 - f, 1.25) + 0.012 * sin(r * 40.0 + i);
    float body = ss(-0.006, 0.006, r - e);
    float rim = ss(0.05, 0.0, abs(r - e)) * body, sp = ss(0.16, 0.0, abs(f - 0.28)) * ss(open + 0.18, open - L * 0.6, r) * body;
    return vec2(body, rim * 0.8 + sp * 0.55);
}
float gape(float t0, float shut, float back) {          // 1.75 = 画面の外、0 = 閉じきった
    float c = ss(t0 - 2.4, t0, T), o = ss(t0 + shut, t0 + shut + back, T);
    return mix(1.75, -0.06, c * c * (1.0 - o * (2.0 - o)));
}

void main() {
    vec2 p = (texCoord - 0.5) * vec2(Aspect, 1.0);
    float op = min(gape(0.0, 0.9, 3.6), min(gape(10.0, 0.6, 3.4), gape(18.0, 0.8, 3.0)));
    vec2 f2 = fangs(p, op + 0.22, T * 0.03, 17.0, 5.0), f1 = fangs(p, op, -T * 0.04 + 0.5, 11.0, 2.0);
    vec3 col = mix(vec3(0.035, 0.008, 0.045) + f2.y * vec3(0.30, 0.04, 0.16), vec3(0.012, 0.002, 0.016) + f1.y * vec3(0.55, 0.10, 0.22), f1.x);
    fragColor = vec4(col, max(f1.x, f2.x));
}
