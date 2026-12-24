#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform sampler2D uTex;
uniform vec2 uRes;
uniform float uRadius;        // px of the target
uniform float uBoost;         // extra weight of bright points
uniform float uGain;          // exposure, linear light
varying vec2 vPx;
void main() {
  vec3 sum = vec3(0.0);
  float total = 0.0;
  float a = 0.0;
  for (int i = 0; i < 160; i++) {
    float r = sqrt((float(i) + 0.5) / 160.0) * uRadius;
    a += 2.39996323;
    vec3 c = texture2D(uTex, (vPx + vec2(cos(a), sin(a)) * r) / uRes).rgb;
    c *= c;                                   // to linear light
    float l = max(c.r, max(c.g, c.b));
    float w = 1.0 + uBoost * l * l * l;
    sum += c * w;
    total += w;
  }
  vec3 c = sum / total * uGain;
  gl_FragColor = vec4(sqrt(c / (1.0 + c * 0.35) * 1.35), 1.0);   // soft shoulder, no clipped discs
}
