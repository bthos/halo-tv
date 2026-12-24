#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform sampler2D uTex;
uniform vec2 uRes;
uniform float uAlpha;
uniform float uSoft;          // 0 = whole quad, else width of the soft round edge
uniform float uHaze;          // 0 = clear, 1 = full condensation
varying vec2 vLocal;
varying vec2 vPx;
float hash(vec2 p) {
  p = fract(p * vec2(0.3183, 0.3678));
  p += dot(p, p.yx + 19.19);
  return fract((p.x + p.y) * p.x);
}
void main() {
  vec3 col = texture2D(uTex, vPx / uRes).rgb;
  if (uHaze > 0.0) {
    float g = hash(floor(vPx / 2.0)) - 0.5;
    col = col * (1.0 - 0.10 * uHaze) + uHaze * (vec3(0.040, 0.046, 0.055) + g * 0.022);
  }
  float a = uAlpha;
  if (uSoft > 0.0) a *= smoothstep(1.0, 1.0 - uSoft, length(vLocal));
  gl_FragColor = vec4(col * a, a);            // premultiplied
}
