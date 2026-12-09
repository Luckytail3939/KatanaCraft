#version 150

// 別の画面に描いた向こうの世界を、画面の同じ位置から読んで貼る（裂け目が窓になる）
uniform sampler2D Sampler0;
uniform vec2 ScreenSize;

in vec4 vertexColor;
out vec4 fragColor;

void main() {
    vec3 c = texture(Sampler0, gl_FragCoord.xy / ScreenSize).rgb;
    fragColor = vec4(c * vertexColor.rgb, vertexColor.a);
}
