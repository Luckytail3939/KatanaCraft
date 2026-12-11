#version 150

// 奥行き（深度テクスチャ）を読んで、そのまま奥行きとして書く。
// 影MODなどで奥行きの形式が違い、そのまま写せない時に使う
uniform sampler2D Sampler0;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    gl_FragDepth = texture(Sampler0, texCoord).r;
    fragColor = vec4(0.0);
}
