#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
  mat4 ModelViewMat;
  mat4 TextureMat;
  vec4 ColorModulator;
  vec3 ModelOffset;
};

layout(std140) uniform Projection {
  mat4 ProjMat;
};

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;

layout(location = 0) out vec2 uv;
layout(location = 1) out vec4 overlayData;
layout(location = 2) out vec2 guiSize;

void main() {
  gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
  uv = 0.5 * gl_Position.xy + vec2(0.5);
  overlayData = Color;
  // The gui projection is an ortho over the scaled gui size, so its scale terms are 2 / size
  guiSize = 2.0 / abs(vec2(ProjMat[0][0], ProjMat[1][1]));
}
