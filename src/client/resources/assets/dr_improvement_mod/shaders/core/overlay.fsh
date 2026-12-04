#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec2 uv;
layout(location = 1) in vec4 overlayData;
layout(location = 2) in vec2 guiSize;

layout(location = 0) out vec4 fragColor;

float energyPercent;
float healthPercent;
float manaPercent;
// Gui pixels from the top left, the space the rest of the hud is laid out in
vec2 guiPos;
// Gui pixels from the crosshair, y up, the space the energy arcs and mana bar are laid out in
vec2 crosshairPos;

float opacity = 0.7;
vec4 colorEnergyBase = vec4(0.8, 0, 0.2, opacity);
vec4 colorEnergyBase2 = vec4(0.6, 0, 0.15, opacity);
vec4 colorEnergy = vec4(0, 0.8, 0.55, opacity);
vec4 colorEnergy2 = vec4(0, 0.7, 0.7, opacity);

vec4 colorHpBase = vec4(0.8, 0, 0.2, 0.85);
vec4 colorHp = vec4(0, 0.75, 0.6, 0.85);

vec4 colorManaBase = vec4(0.8, 0, 0.2, opacity);
vec4 colorMana = vec4(0.37, 0.725, 1.0, opacity);

// TODO - config???!+!!+!+!+???!+!
// In gui pixels, so the bar keeps its place at the top at any resolution or gui scale, where DR's own bar was.
// OverlayShader.kt mirrors the bar's size and place to print the hp number above it and draw the meter under it.
float healthBarTop = 13.0;
// Outer edge of the outline to outer edge
float healthBarHeight = 14.0;
float healthBarWidth = 384.0;
float healthBarOutlineSize = 1.5;
float healthBarMixWidth = 1.0;

// TODO - CONFIGGILG?NG?G
// The energy arcs above and below the crosshair and the mana bar under them. They're in gui pixels like the text
// around them, so that text stays clear of them at any resolution or gui scale. OverlayShader.kt mirrors
// energyArcReach, manaBarBottom and energyArcHalfWidth to lay the text and icons around them out.
// From the crosshair to the outer edge of each arc's outline, at its middle
const float energyArcReach = 20.3;
// Of the circle each arc runs along, to the arc's middle
const float energyArcRadius = 86.4;
// Outer edge of the outline to outer edge
const float energyArcThickness = 7.5;
// Each arc runs this far either side of straight up or down, in degrees
const float energyArcHalfAngle = 19.0;
const float energyArcOutlineSize = 0.86;
// The fill shades from its edge colour to its main colour over this far in from its edge
const float energyArcShadeDepth = 3.6;
// From the crosshair to the centre of each arc's circle, below it for the top arc and above it for the bottom one
const float energyArcCentre = energyArcRadius + energyArcThickness / 2.0 - energyArcReach;
// How far each arc reaches either side of the crosshair, which its fill runs across
const float energyArcHalfWidth = energyArcRadius * sin(radians(energyArcHalfAngle)) + energyArcThickness / 2.0;

// From the crosshair down to the outer edge of the mana bar's outline
const float manaBarBottom = 32.3;
// Outer edge of the outline to outer edge
const float manaBarWidth = 62.6;
const float manaBarThickness = 6.9;
const float manaBarOutlineSize = 0.94;
const float manaBarMixWidth = 1.3;

#define PI 3.14159265

float sdArc(in vec2 p, in vec2 sca, in vec2 scb, in float ra, in float rb) {
  p *= mat2(sca.x, sca.y, -sca.y, sca.x);
  p.x = abs(p.x);
  float k = (scb.y * p.x > scb.x * p.y) ? dot(p.xy, scb) : length(p);
  return sqrt(dot(p, p) + ra * ra - 2.0 * ra * k) - rb;
}

float drawEnergyBar(bool flip) {
  float ta = flip ? radians(-90.0) : radians(90.0);
  float tb = radians(energyArcHalfAngle);
  // The arc's own edge, with its outline outside it
  float rb = energyArcThickness / 2.0 - energyArcOutlineSize;

  vec2 offset = vec2(0, energyArcCentre);
  return sdArc(crosshairPos + (flip ? -offset : offset), vec2(sin(ta), cos(ta)), vec2(sin(tb), cos(tb)), energyArcRadius, rb);
}

float drawManaBar() {
  // A capsule whose outline's outer edge meets the bar's edges, as the health bar is
  float radius = manaBarThickness / 2.0 - manaBarOutlineSize;
  float segmentHalfWidth = manaBarWidth / 2.0 - manaBarThickness / 2.0;
  vec2 p = crosshairPos + vec2(0.0, manaBarBottom - manaBarThickness / 2.0);
  return length(vec2(max(abs(p.x) - segmentHalfWidth, 0.0), p.y)) - radius;
}

// Narrowed to stay on screen when the gui is very small
float healthBarHalfWidth() {
  return min(healthBarWidth, guiSize.x - 16.0) / 2.0;
}

float drawHealthBar() {
  // A capsule whose outline's outer edge meets the bar's edges
  float radius = healthBarHeight / 2.0 - healthBarOutlineSize;
  float segmentHalfWidth = healthBarHalfWidth() - healthBarHeight / 2.0;
  vec2 p = guiPos - vec2(guiSize.x / 2.0, healthBarTop + healthBarHeight / 2.0);
  return length(vec2(max(abs(p.x) - segmentHalfWidth, 0.0), p.y)) - radius;
}

vec4 drawArc(float len, bool filled, bool colorGreen) {
  vec4 col = vec4(0.);
  vec4 outline = vec4(vec3(0.), colorEnergyBase.a);
  vec4 inner = filled && colorGreen ? colorEnergy : colorEnergyBase;
  vec4 inner2 = filled && colorGreen ? colorEnergy2 : colorEnergyBase2;

  // pretty???
  vec4 final = mix(inner2, inner, clamp(-len / energyArcShadeDepth, 0.0, 1.0));
  col = mix(col, final, 1. - smoothstep(0., energyArcOutlineSize, len + energyArcOutlineSize / 3));
  if (!filled) {
    col = mix(col, outline, 1. - smoothstep(0., energyArcOutlineSize, abs(len)));
  }
  return col;
}

vec4 drawHealthArc(float len, bool filled) {
  vec4 col = vec4(0.);
  vec4 outline = vec4(vec3(0.), colorHpBase.a);
  vec4 inner;

  // End of the filled healthbar
  float halfWidth = healthBarHalfWidth();
  float filledEnd = guiSize.x / 2.0 - halfWidth + 2.0 * halfWidth * healthPercent;
  if (filled && guiPos.x <= filledEnd) {
    inner = colorHp;
  } else if (filled && guiPos.x >= filledEnd) {
    float mixxy = guiPos.x - filledEnd;
    if (mixxy < healthBarMixWidth) {
      inner = mix(colorHp, colorHpBase, mixxy / healthBarMixWidth);
    } else {
      inner = colorHpBase;
    }
  } else {
    inner = colorHpBase;
  }

  col = mix(col, inner, 1. - smoothstep(0., healthBarOutlineSize, len + healthBarOutlineSize / 3));
  if (!filled) {
    col = mix(col, outline, 1. - smoothstep(0., healthBarOutlineSize, abs(len)));
  }
  return col;
}

vec4 drawManaArc(float len, bool filled) {
  vec4 col = vec4(0.);
  vec4 outline = vec4(vec3(0.), colorManaBase.a);
  vec4 inner;

  // End of the filled manabar
  float filledEnd = -manaBarWidth / 2.0 + manaBarWidth * manaPercent;
  if (filled && crosshairPos.x <= filledEnd) {
    inner = colorMana;
  } else if (filled && crosshairPos.x >= filledEnd) {
    float mixxy = crosshairPos.x - filledEnd;
    if (mixxy < manaBarMixWidth) {
      inner = mix(colorMana, colorManaBase, mixxy / manaBarMixWidth);
    } else {
      inner = colorManaBase;
    }
  } else {
    inner = colorManaBase;
  }

  col = mix(col, inner, 1. - smoothstep(0., manaBarOutlineSize, len + manaBarOutlineSize / 3));
  if (!filled) {
    col = mix(col, outline, 1. - smoothstep(0., manaBarOutlineSize, abs(len)));
  }
  return col;
}

void main() {
  fragColor = vec4(0.0);
  energyPercent = overlayData.r;
  healthPercent = overlayData.g;
  manaPercent = overlayData.b;
  guiPos = vec2(uv.x, 1.0 - uv.y) * guiSize;
  crosshairPos = vec2(guiPos.x - guiSize.x / 2.0, guiSize.y / 2.0 - guiPos.y);

  vec4 top = drawArc(drawEnergyBar(false), false, false);
  float energyFill = (crosshairPos.x + energyArcHalfWidth) / (2.0 * energyArcHalfWidth);
  bool topPercent = energyFill < min(1., energyPercent * 2);
  vec4 topFilled = drawArc(drawEnergyBar(false), true, topPercent);
  vec4 colT = mix(top, topFilled, topFilled.a);

  vec4 btm = drawArc(drawEnergyBar(true), false, false);
  bool btmPercent = energyFill < min(1., max(0., (energyPercent - .5) * 2.));
  vec4 btmFilled = drawArc(drawEnergyBar(true), true, btmPercent);
  vec4 colB = mix(btm, btmFilled, btmFilled.a);

  // Mana bar
  vec4 mana = drawManaArc(drawManaBar(), false);
  float mPerc = min(1.0, manaPercent);
  vec4 manaBlue = drawManaArc(drawManaBar(), true);
  vec4 colM = mix(mana, manaBlue, mPerc > 0.0 ? manaBlue.a : 0.0);

  vec4 health = drawHealthArc(drawHealthBar(), false);
  vec4 healthGreen = drawHealthArc(drawHealthBar(), true);
  vec4 colH = mix(health, healthGreen, healthGreen.a);

  if (colT.a > 0) {
    fragColor = colT;
    fragColor.a *= .85;
  } else if (colB.a > 0) {
    fragColor = colB;
    fragColor.a *= .85;
  } else if (colM.a > 0.0) {
    fragColor = colM;
    fragColor.a *= 0.85;
  }
  else if (colH.a > 0) {
    fragColor = colH;
    fragColor.a *= .95;
  }
}
