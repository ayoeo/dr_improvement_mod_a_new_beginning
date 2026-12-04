#version 330
#extension GL_ARB_separate_shader_objects : require

// Vanilla's text shader, with a capsule worked out per pixel in place of a glyph, so its edge is smooth at any
// distance

#if !defined(IS_SEE_THROUGH)
#include <minecraft:fog.glsl>
#endif

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:oit.glsl>

// The outline just inside the capsule's edge, in the nametag's text pixels. It's black and partly see-through, and
// fades out towards the edge. Capsules.kt draws the same shape and shading into textures for shader packs, so a change
// here goes there too.
const float BORDER = 0.5;
const float BORDER_ALPHA = 0.75;

#if !defined(IS_SEE_THROUGH)
layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
#endif

layout(location = 2) in vec4 vertexColor;
// Where the pixel is in the capsule, in text pixels: across, how far into a rounded end it is (0 along the straight
// middle), and down from the middle
layout(location = 3) in vec2 capsulePos;
layout(location = 4) in float radius;

#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

vec4 calculateFinalColor(vec4 color) {
    #ifdef OIT_ACCUMULATE
    color = sampleColorForAccumulation(color);
    #endif

    #if !defined(IS_SEE_THROUGH)

    #ifdef OIT_ACCUMULATE
    vec4 fogColor = vec4(FogColor.rgb * color.a, FogColor.a);
    #else
    vec4 fogColor = FogColor;
    #endif

    color = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, fogColor);
    #endif

    return color;
}

// Lighter at the top, with a soft highlight just under the edge. Down is from -1 at the top of the fill to 1 at its
// bottom.
float shade(float down) {
    float t = down * 0.5 + 0.5;
    float highlight = (t - 0.2) / 0.1;
    return min(1.0, 0.97 - 0.27 * t + 0.06 * exp(-highlight * highlight));
}

void main() {
    // How far outside the edge the pixel is, and how much of a text pixel a pixel on screen covers
    float outside = length(capsulePos) - radius;
    float pixel = max(fwidth(outside), 1e-5);

    // The fill blends into the outline over a pixel on screen. The edge fades out across the outline, or across a
    // pixel once the outline is thinner than one, so it's smooth from far away too.
    float fill = clamp(0.5 - (outside + BORDER) / pixel, 0.0, 1.0);
    float edge = clamp(-outside / max(BORDER, pixel), 0.0, 1.0);

    // The fill over the black outline, as one colour
    float alpha = mix(BORDER_ALPHA, 1.0, fill);
    float down = clamp(capsulePos.y / (radius - BORDER), -1.0, 1.0);
    vec3 rgb = vertexColor.rgb * shade(down) * (fill / alpha);
    vec4 color = vec4(rgb, vertexColor.a * alpha * edge) * ColorModulator;

    if (color.a < 0.02) {
        discard;
    }

    #ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(gl_FragCoord.z, color.a);
    #else
    fragColor = calculateFinalColor(color);
    #endif
}
