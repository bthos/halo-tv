#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
attribute vec2 aPos;          // unit quad, -1..1
uniform vec4 uRect;           // centre x, y, half width, half height (px)
uniform vec2 uRes;            // target size (px)
uniform float uFlip;          // 1.0 into a texture, -1.0 onto the screen
varying vec2 vLocal;
varying vec2 vPx;
void main() {
  vLocal = aPos;
  vPx = uRect.xy + aPos * uRect.zw;
  vec2 c = vPx / uRes * 2.0 - 1.0;
  gl_Position = vec4(c.x, c.y * uFlip, 0.0, 1.0);
}
