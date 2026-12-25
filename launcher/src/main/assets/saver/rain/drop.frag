#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform sampler2D uTex;       // the backdrop, only mildly defocused
uniform vec2 uRes;
uniform vec4 uRect;
uniform float uRadius;        // px
uniform float uStretch;       // 1 = resting, >1 = drawn out upwards
uniform vec4 uShape;          // amplitude2, phase2, amplitude3, phase3
uniform float uShadow;        // 1 = first paint, less when a drop is painted again over itself
varying vec2 vLocal;
void main() {
  vec2 q = vLocal * uRect.zw / uRadius;       // in drop radii, y down
  if (q.y < 0.0) {                            // a running drop tapers to a tail
    q.y /= uStretch;
    q.x *= 1.0 + min(-q.y, 1.0) * (uStretch - 1.0) * 0.9;
  }
  float th = atan(q.y, q.x + 0.00001);
  float shape = 1.0 + uShape.x * cos(2.0 * th + uShape.y) + uShape.z * cos(3.0 * th + uShape.w);
  vec2 n = q / shape;
  float d = length(n);
  float aa = 1.6 / uRadius;

  // contact shadow and caustic lift just under the drop
  float below = length((n - vec2(0.0, 0.16)) * vec2(1.04, 0.96));
  float shadow = 0.34 * uShadow * smoothstep(1.22, 0.92, below);

  float inside = smoothstep(1.0 + aa, 1.0 - aa, d);
  if (inside <= 0.0) {
    gl_FragColor = vec4(0.0, 0.0, 0.0, shadow);
    return;
  }
  float d2 = min(d * d, 1.0);
  // wide-angle inverted image: the whole neighbourhood squeezed into the drop
  vec2 look = uRect.xy - n * uRadius * (3.2 + 4.0 * d2) - vec2(0.0, uRadius * 1.5);
  vec3 col = texture2D(uTex, look / uRes).rgb;
  col = col * col * 0.35 + col * 0.95;        // contrast back into the image
  col = col * 1.12 + vec3(0.012, 0.015, 0.02);

  // total internal reflection: dark rim, heavy on top, thin at the bottom
  float top = 0.5 - 0.5 * n.y / max(d, 0.001);
  float rim = smoothstep(0.50 + 0.30 * (1.0 - top), 1.0, d);
  col *= 1.0 - rim * (0.45 + 0.45 * top);
  // light gathered into a crescent along the lower inner edge
  float cres = smoothstep(0.45, 0.82, d) * smoothstep(1.0, 0.86, d) * smoothstep(0.15, 0.95, n.y / max(d, 0.001));
  vec3 glow = texture2D(uTex, (uRect.xy - vec2(0.0, uRadius * 7.0)) / uRes).rgb;
  col += cres * (glow * 0.9 + 0.09);
  // pinpoint reflection of the brightest thing in the room
  float spec = smoothstep(0.17, 0.02, length(n - vec2(-0.30, -0.42)));
  col += spec * 0.42 * smoothstep(3.0, 14.0, uRadius);

  float a = inside + (1.0 - inside) * shadow;
  gl_FragColor = vec4(col * inside, a);       // premultiplied
}
