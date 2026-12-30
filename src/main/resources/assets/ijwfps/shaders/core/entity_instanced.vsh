#version 330
#extension GL_ARB_separate_shader_objects : require

#if defined(PER_FACE_LIGHTING) || !defined(NO_CARDINAL_LIGHTING)
#include <minecraft:light.glsl>
#endif
#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>

// Slot 0: static per-vertex ModelPart local geometry (24 B/vertex, stepRate = 0)
layout(location = 0) in vec3 LocalPos;
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec3 LocalNormal;

// Slot 1: per-instance ModelPart affine pose + material attributes (64 B/instance, stepRate = 1)
layout(location = 3) in vec4 InstRow0;
layout(location = 4) in vec4 InstRow1;
layout(location = 5) in vec4 InstRow2;
layout(location = 6) in vec4 Color;
layout(location = 7) in ivec2 UV1;
layout(location = 8) in ivec2 UV2;
layout(location = 9) in uint InstFlags;

#if !defined(NO_OVERLAY) && !defined(OIT_ALPHA_ONLY)
uniform sampler2D Sampler1;
#endif

#if !defined(EMISSIVE) && !defined(OIT_ALPHA_ONLY)
uniform sampler2D Sampler2;
#endif

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;

#ifdef PER_FACE_LIGHTING
layout(location = 2) out vec4 vertexPerFaceColorBack;
layout(location = 3) out vec4 vertexPerFaceColorFront;
#else
layout(location = 2) out vec4 vertexColor;
#endif

#ifndef EMISSIVE
layout(location = 4) out vec4 lightMapColor;
#endif

#ifndef NO_OVERLAY
layout(location = 5) out vec4 overlayColor;
#endif

layout(location = 6) out vec2 texCoord0;
#ifdef GLINT
layout(location = 7) out vec2 texCoordGlint;
#endif

void main() {
    vec4 lp = vec4(LocalPos, 1.0);
    vec3 Position = vec3(dot(InstRow0, lp), dot(InstRow1, lp), dot(InstRow2, lp));
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

    // Exact vanilla fog distances in camera-relative world space (before ModelViewMat)
    sphericalVertexDistance = fog_spherical_distance(Position);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);

#if defined(PER_FACE_LIGHTING) || !defined(NO_CARDINAL_LIGHTING)
    vec3 n;
    if ((InstFlags & 1u) != 0u) {
        // Uniform / orthonormal pose (including scale(-s, -s, s)): A * LocalNormal normalized
        n = vec3(dot(InstRow0.xyz, LocalNormal), dot(InstRow1.xyz, LocalNormal), dot(InstRow2.xyz, LocalNormal));
    } else {
        // General affine pose (non-uniform / mirrored scale): sign(det(A)) * cofactor(A) * LocalNormal
        vec3 c0 = vec3(InstRow0.x, InstRow1.x, InstRow2.x);
        vec3 c1 = vec3(InstRow0.y, InstRow1.y, InstRow2.y);
        vec3 c2 = vec3(InstRow0.z, InstRow1.z, InstRow2.z);
        vec3 cof0 = cross(c1, c2);
        vec3 cof1 = cross(c2, c0);
        vec3 cof2 = cross(c0, c1);
        float det = dot(c0, cof0);
        float sgn = det < 0.0 ? -1.0 : 1.0;
        n = (cof0 * LocalNormal.x + cof1 * LocalNormal.y + cof2 * LocalNormal.z) * sgn;
    }
    float lenSq = dot(n, n);
    vec3 Normal = lenSq > 1.0e-12 ? n * inversesqrt(lenSq) : vec3(0.0, 1.0, 0.0);
    // Match vanilla BufferBuilder RGBA8_SNORM quantization (NormI8.pack) to eliminate 1-LSB drift
    Normal = trunc(clamp(Normal, -1.0, 1.0) * 127.0) / 127.0;
#endif

#ifdef PER_FACE_LIGHTING
    vec2 light = minecraft_compute_light(Light0_Direction, Light1_Direction, Normal);
    vertexPerFaceColorBack = minecraft_mix_light_separate(-light, Color);
    vertexPerFaceColorFront = minecraft_mix_light_separate(light, Color);
#elif defined(NO_CARDINAL_LIGHTING)
    vertexColor = Color;
#else
    vertexColor = minecraft_mix_light(Light0_Direction, Light1_Direction, Normal, Color);
#endif

#if !defined(EMISSIVE) && !defined(OIT_ALPHA_ONLY)
    lightMapColor = sample_lightmap(Sampler2, UV2);
#endif

#if !defined(NO_OVERLAY) && !defined(OIT_ALPHA_ONLY)
    overlayColor = texelFetch(Sampler1, UV1, 0);
#endif

    texCoord0 = UV0;

#ifdef APPLY_TEXTURE_MATRIX
    texCoord0 = (TextureMat * vec4(UV0, 0.0, 1.0)).xy;
#endif

#ifdef GLINT
    texCoordGlint = (TextureMat * vec4(UV0, 0.0, 1.0)).xy;
#endif
}
