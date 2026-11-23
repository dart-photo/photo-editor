package app.lumen.editor.engine

internal object Shaders {

    const val VERTEX = """#version 300 es
layout(location = 0) in vec2 aPos;
out vec2 vUv;
void main() {
    vUv = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

    /**
     * One "develop" pass: geometry (crop / quarter turns / flip / straighten) then
     * dehaze -> texture/clarity/structure -> sharpen -> exposure & white balance (linear) ->
     * levels -> brightness -> light -> contrast -> shadows/highlights -> local points -> HSL ->
     * selective colour -> vibrance/saturation -> split toning -> curves -> look LUT -> fade -> art effect -> grain -> vignette.
     */
    const val DEVELOP = """#version 300 es
precision highp float;
in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uSrc;
uniform sampler2D uCurve;
uniform sampler2D uLut;
uniform sampler2D uMask;
// Liquify / reshape displacement (RG16F, source uv); highp so small offsets are not quantised.
uniform highp sampler2D uWarp;
uniform bool uUseWarp;

uniform bool uUseMosaic;
uniform int uMosaicStyle;
uniform float uMosaicSize;

uniform bool uOffscreen;
uniform vec2 uSrcSize;
uniform vec2 uCanvasSize;
uniform vec2 uCropMin;
uniform vec2 uCropSize;
uniform float uAngle;
uniform int uTurns;
uniform bool uFlip;
uniform bool uFlipV;
uniform float uShort;
uniform vec2 uPersp;
uniform float uVigRound;
uniform float uVigFeather;

uniform float uExposure;
uniform float uBrightness;
uniform float uContrast;
uniform float uHighlights;
uniform float uShadows;
uniform float uWhites;
uniform float uBlacks;
uniform float uTemperature;
uniform float uTint;
uniform float uVibrance;
uniform float uSaturation;
uniform float uFade;
uniform float uSharpen;
uniform float uVignette;
uniform float uLight;
uniform float uDehaze;
uniform float uTexture;
// Camera live beauty (10 §10.3): skin smoothing and brightening without face masks; 0 everywhere else.
uniform float uLiveSmooth;
uniform float uLiveBright;
uniform float uClarity;
uniform float uStructure;
uniform float uGrain;

uniform bool uUseSplit;
uniform vec2 uSplitHue;
uniform vec2 uSplitAmount;
uniform float uSplitBalance;

uniform bool uUseHsl;
uniform float uHslHue[8];
uniform float uHslSat[8];
uniform float uHslLum[8];

uniform bool uSelActive;
uniform float uSelHue;
uniform float uSelRange;
uniform vec3 uSelShift;

uniform int uLocalCount;
uniform vec2 uLocalPos[8];
uniform float uLocalRadius[8];
uniform vec4 uLocalA[8];

uniform bool uUseCurve;
uniform bool uUseLut;
uniform float uLutMix;

uniform int uEffect;
uniform float uEffectMix;
uniform float uEffectAmount;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
const float HUE_CENTERS[8] = float[8](0.0, 30.0, 60.0, 120.0, 180.0, 240.0, 275.0, 320.0);
const float LUT_N = 33.0;

// >>> lens block (batch 7 task 2): its uniforms and these three functions only.
// Same formulas as Geometry.lensMap / unstretchY (keep in sync); values arrive already repaired by LensUniforms.
uniform vec2 uLensK;        // k1, k2
uniform float uLensAspect;  // source width / height
uniform float uLensVig;     // lens vignetting compensation
uniform vec3 uStretchBand;  // top, bottom, amount
uniform float uStretchH;    // output height factor = 1 + amount * (bottom - top)

float lensF(float r) {
    float r2 = r * r;
    return 1.0 + 0.3 * uLensK.x * r2 + 0.15 * uLensK.y * r2 * r2;
}

// Source uv after canvas mapping -> source uv to sample (radial lens correction).
vec2 lensSrc(vec2 uv) {
    if (uLensK.x == 0.0 && uLensK.y == 0.0) return uv;
    vec2 d = vec2((uv.x - 0.5) * uLensAspect, uv.y - 0.5);
    float corner = 0.5 * sqrt(uLensAspect * uLensAspect + 1.0);
    float r = min(length(d) / corner, 1.0);
    float s = max(lensF(1.0), 1.0);
    return vec2(0.5) + (uv - vec2(0.5)) * (lensF(r) / s);
}
// Final (stretched) output coordinate -> unstretched output coordinate.
vec2 stretchOut(vec2 o) {
    if (uStretchBand.z == 0.0) return o;
    float t = uStretchBand.x;
    float b = uStretchBand.y;
    float a = uStretchBand.z;
    float yy = o.y * uStretchH;
    float e = t + (b - t) * (1.0 + a);
    float y = yy < t ? yy : (yy < e ? t + (yy - t) / (1.0 + a) : b + (yy - e));
    return vec2(o.x, y);
}
// Lens vignetting compensation at source uv.
vec3 lensTone(vec3 c, vec2 uv) {
    if (uLensVig == 0.0) return c;
    vec2 d = vec2((uv.x - 0.5) * uLensAspect, uv.y - 0.5);
    float corner = 0.5 * sqrt(uLensAspect * uLensAspect + 1.0);
    float r = length(d) / corner;
    return clamp(c * (1.0 + 0.8 * uLensVig * r * r), 0.0, 1.0);
}
// <<< lens block

vec2 canvasToSrc(vec2 p) {
    vec2 c = uCanvasSize * 0.5;
    // Perspective first (same order as Geometry.outputToSource); d stays >= 0.3 inside the canvas.
    if (uPersp != vec2(0.0)) {
        vec2 n = (p - c) / c;
        float pd = max(1.0 + 0.35 * (uPersp.x * n.x + uPersp.y * n.y), 0.05);
        p = n / pd * c + c;
    }
    float s = sin(-uAngle);
    float k = cos(-uAngle);
    vec2 d = p - c;
    vec2 q = vec2(k * d.x - s * d.y, s * d.x + k * d.y) + c;
    if (uFlip) q.x = uCanvasSize.x - q.x;
    if (uFlipV) q.y = uCanvasSize.y - q.y;
    vec2 sp;
    if (uTurns == 0) sp = q;
    else if (uTurns == 1) sp = vec2(q.y, uSrcSize.y - q.x);
    else if (uTurns == 2) sp = uSrcSize - q;
    else sp = vec2(uSrcSize.x - q.y, q.x);
    return lensSrc(sp / uSrcSize);
}

vec3 rgb2hsv(vec3 c) {
    vec4 K = vec4(0.0, -1.0 / 3.0, 2.0 / 3.0, -1.0);
    vec4 p = mix(vec4(c.bg, K.wz), vec4(c.gb, K.xy), step(c.b, c.g));
    vec4 q = mix(vec4(p.xyw, c.r), vec4(c.r, p.yzx), step(p.x, c.r));
    float d = q.x - min(q.w, q.y);
    float e = 1.0e-10;
    return vec3(abs(q.z + (q.w - q.y) / (6.0 * d + e)), d / (q.x + e), q.x);
}

vec3 hsv2rgb(vec3 c) {
    vec4 K = vec4(1.0, 2.0 / 3.0, 1.0 / 3.0, 3.0);
    vec3 p = abs(fract(c.xxx + K.xyz) * 6.0 - K.www);
    return c.z * mix(K.xxx, clamp(p - K.xxx, 0.0, 1.0), c.y);
}

vec3 applyHsl(vec3 c) {
    vec3 h = rgb2hsv(c);
    float hue = h.x * 360.0;
    float chroma = smoothstep(0.02, 0.2, h.y);
    float dh = 0.0, ds = 0.0, dl = 0.0, wsum = 0.0;
    for (int i = 0; i < 8; i++) {
        float dist = abs(hue - HUE_CENTERS[i]);
        dist = min(dist, 360.0 - dist);
        float w = 1.0 - smoothstep(0.0, 45.0, dist);
        dh += w * uHslHue[i];
        ds += w * uHslSat[i];
        dl += w * uHslLum[i];
        wsum += w;
    }
    float norm = chroma / max(wsum, 1.0);
    h.x = fract(h.x + dh * norm * 30.0 / 360.0);
    h.y = clamp(h.y * (1.0 + ds * norm), 0.0, 1.0);
    h.z = clamp(h.z * (1.0 + dl * norm * 0.5), 0.0, 1.0);
    return hsv2rgb(h);
}

// Shifts hue / saturation / brightness only for colours close to the picked hue.
vec3 applySelective(vec3 c) {
    vec3 h = rgb2hsv(c);
    float dist = abs(h.x - uSelHue);
    dist = min(dist, 1.0 - dist);
    float range = max(uSelRange, 0.05);
    float w = (1.0 - smoothstep(0.5 * range, range, dist)) * smoothstep(0.05, 0.25, h.y);
    h.x = fract(h.x + uSelShift.x * w * 60.0 / 360.0);
    h.y = clamp(h.y * (1.0 + uSelShift.y * w), 0.0, 1.0);
    h.z = clamp(h.z * (1.0 + uSelShift.z * w * 0.5), 0.0, 1.0);
    return hsv2rgb(h);
}

// Local points: weights fall off with distance measured in source pixels against the short side.
vec3 applyLocal(vec3 c, vec2 uv) {
    vec4 acc = vec4(0.0);
    for (int i = 0; i < 8; i++) {
        if (i >= uLocalCount) break;
        float r = max(uLocalRadius[i], 0.01);
        float d = length((uv - uLocalPos[i]) * uSrcSize) / uShort;
        float w = 1.0 - smoothstep(0.35 * r, r, d);
        acc += uLocalA[i] * w;
    }
    acc = clamp(acc, vec4(-1.0), vec4(1.0));
    c = clamp(c * exp2(acc.x), 0.0, 1.0);
    c = clamp((c - 0.5) * (1.0 + acc.y) + 0.5, 0.0, 1.0);
    float l = dot(c, LUMA);
    c = clamp(mix(vec3(l), c, 1.0 + acc.z), 0.0, 1.0);
    c = clamp(c * vec3(1.0 + 0.15 * acc.w, 1.0, 1.0 - 0.15 * acc.w), 0.0, 1.0);
    return c;
}

vec3 sampleLut(vec3 c) {
    float b = c.b * (LUT_N - 1.0);
    float b0 = floor(b);
    float b1 = min(b0 + 1.0, LUT_N - 1.0);
    float f = b - b0;
    float x = c.r * (LUT_N - 1.0) + 0.5;
    float y = (c.g * (LUT_N - 1.0) + 0.5) / LUT_N;
    vec3 s0 = texture(uLut, vec2((b0 * LUT_N + x) / (LUT_N * LUT_N), y)).rgb;
    vec3 s1 = texture(uLut, vec2((b1 * LUT_N + x) / (LUT_N * LUT_N), y)).rgb;
    return mix(s0, s1, f);
}

// Mip level whose texel covers roughly [fraction] of the short side: a cheap blur that
// looks the same in the preview and in the full-resolution export.
float lodFor(float fraction) {
    return max(log2(fraction * uShort), 0.0);
}

// Camera live beauty: edge-preserving smoothing (a blurred sample, weighted down where it differs from the pixel, so
// eyes, brows and hair keep their edges) and a gentle lift, both only where the colour looks like skin (YCbCr box).
vec3 liveBeauty(vec3 c, vec2 uv) {
    if (uLiveSmooth <= 0.0 && uLiveBright <= 0.0) return c;
    float y = dot(c, LUMA);
    float cb = (c.b - y) * 0.564;
    float cr = (c.r - y) * 0.713;
    float off = max(abs(cb + 0.10) - 0.10, 0.0) + max(abs(cr - 0.10) - 0.08, 0.0);
    float skin = (1.0 - smoothstep(0.0, 0.04, off)) * smoothstep(0.12, 0.25, y);
    if (skin <= 0.0) return c;
    vec3 blur = textureLod(uSrc, uv, lodFor(0.006)).rgb;
    float d = length(blur - c);
    float keep = exp(-d * d * 60.0);
    c = mix(c, blur, clamp(uLiveSmooth, 0.0, 1.0) * skin * keep * 0.85);
    c += clamp(uLiveBright, 0.0, 1.0) * skin * 0.18 * (1.0 - c);
    return c;
}

// Exposure, white balance, levels and brightness; shared by the pixel and the blurred
// sample that weights shadows/highlights, so both see the same tonal base.
vec3 tone(vec3 c) {
    vec3 lin = pow(c, vec3(2.2));
    lin *= exp2(uExposure * 2.0);
    lin *= vec3(1.0 + 0.15 * uTemperature, 1.0 - 0.12 * uTint, 1.0 - 0.15 * uTemperature);
    c = clamp(pow(max(lin, vec3(0.0)), vec3(1.0 / 2.2)), 0.0, 1.0);
    float bl = -0.15 * uBlacks;
    float wl = 1.0 - 0.15 * uWhites;
    c = clamp((c - bl) / (wl - bl), 0.0, 1.0);
    return pow(c, vec3(exp2(-uBrightness)));
}

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

// Colour steps that a re-sampled pixel must still go through (effects that read uSrc elsewhere).
vec3 regrade(vec3 s) {
    s = tone(s);
    s = clamp((s - 0.5) * (1.0 + uContrast) + 0.5, 0.0, 1.0);
    float l = dot(s, LUMA);
    return clamp(mix(vec3(l), s, 1.0 + uSaturation), 0.0, 1.0);
}

// >>> face warp block (batch 11 task 2): its uniforms (texture unit 11) and faceWarp only.
// Source uv -> source uv: the reshape sliders, applied after the liquify field.
// Primitives: 2 texels each (type, cx, cy, radius) and (a, b, 0, 0), RGBA32F on unit 11; same maths as FaceWarp.apply (keep in sync).
uniform highp sampler2D uFaceWarp;
uniform int uFaceWarpCount;      // 0 (no faces / all sliders 0): faceWarp returns u untouched
const int FACE_MAX_PRIMS = 128;     // = FaceWarp.MAX_PRIMS

vec2 faceWarp(vec2 u) {
    if (uFaceWarpCount <= 0) return u;
    // Radii are in source heights, so distances are measured with x scaled by the source aspect.
    float aspect = uSrcSize.x / uSrcSize.y;
    for (int i = 0; i < FACE_MAX_PRIMS; i++) {
        if (i >= uFaceWarpCount) break;
        vec4 p0 = texelFetch(uFaceWarp, ivec2(i * 2, 0), 0);
        vec4 p1 = texelFetch(uFaceWarp, ivec2(i * 2 + 1, 0), 0);
        vec2 c = p0.yz;
        float r = length((u - c) * vec2(aspect, 1.0));
        if (r >= p0.w) continue;
        float t = r / p0.w;
        float k = 1.0 - t * t;
        float f = k * k;
        if (p0.x < 0.5) {
            u = c + (u - c) * (1.0 - p1.x * f);
        } else {
            u -= p1.xy * f;
        }
        u = clamp(u, vec2(0.0), vec2(1.0));
    }
    return u;
}
// <<< face warp block

// Applies the liquify field, then the face reshape, to an in-image source UV; clamped so samples never leave the image.
vec2 warpUv(vec2 u) {
    if (uUseWarp) u = clamp(u + texture(uWarp, u).rg, vec2(0.0), vec2(1.0));
    return clamp(faceWarp(u), vec2(0.0), vec2(1.0));
}

// Source UV for an output coordinate; clamped so shifted samples never read outside the image.
vec2 outToSrc(vec2 p) {
    return warpUv(clamp(canvasToSrc((uCropMin + p * uCropSize) * uCanvasSize), vec2(0.0), vec2(1.0)));
}

// Art effects. outPx = output size in pixels.
vec3 artEffect(vec3 c, vec2 o, vec2 outPx) {
    float outShort = min(outPx.x, outPx.y);
    float L = dot(c, LUMA);
    if (uEffect == 1) {
        vec3 dark = hsv2rgb(vec3(uEffectAmount, 0.7, 0.25));
        vec3 light = hsv2rgb(vec3(fract(uEffectAmount + 0.5), 0.35, 1.0));
        return mix(dark, light, L);
    } else if (uEffect == 2) {
        float cell = max(mix(0.004, 0.02, uEffectAmount) * outShort, 2.0);
        const float CS = 0.70710678;
        vec2 p = o * outPx;
        vec2 rp = vec2(CS * p.x + CS * p.y, -CS * p.x + CS * p.y) / cell;
        float d = length(fract(rp) - vec2(0.5));
        // Colour halftone: dots carry the photo's own colour, so saturated (low-luma) areas stay
        // colourful instead of turning almost black; dot size still grows with darkness.
        float r = 0.08 + 0.46 * sqrt(clamp(1.0 - L, 0.0, 1.0));
        float ink = 1.0 - smoothstep(r - 0.06, r + 0.06, d);
        return mix(vec3(0.96, 0.95, 0.92), c * 0.92, ink);
    } else if (uEffect == 3) {
        float sh = uEffectAmount * 0.02;
        vec3 base = regrade(textureLod(uSrc, outToSrc(o), 0.0).rgb);
        float rr = regrade(textureLod(uSrc, outToSrc(o + vec2(sh, 0.0)), 0.0).rgb).r;
        float bb = regrade(textureLod(uSrc, outToSrc(o - vec2(sh, 0.0)), 0.0).rgb).b;
        vec3 g = vec3(c.r + (rr - base.r), c.g, c.b + (bb - base.b));
        float row = floor(o.y * 120.0);
        g *= 1.0 - 0.12 * hash(vec2(row, 3.0)) * uEffectAmount;
        return clamp(g, 0.0, 1.0);
    } else if (uEffect == 4) {
        float lv = mix(2.0, 8.0, uEffectAmount);
        return floor(c * (lv - 1.0) + 0.5) / (lv - 1.0);
    } else if (uEffect == 5) {
        // Edges from a slightly blurred source, sampled at a fixed fraction of the short side:
        // grain and texture noise are ignored, and lines look the same in preview and export.
        vec2 d = vec2(0.0015 * outShort) / outPx;
        float lod = lodFor(0.0015);
        float lx = dot(regrade(textureLod(uSrc, outToSrc(o + vec2(d.x, 0.0)), lod).rgb), LUMA)
                 - dot(regrade(textureLod(uSrc, outToSrc(o - vec2(d.x, 0.0)), lod).rgb), LUMA);
        float ly = dot(regrade(textureLod(uSrc, outToSrc(o + vec2(0.0, d.y)), lod).rgb), LUMA)
                 - dot(regrade(textureLod(uSrc, outToSrc(o - vec2(0.0, d.y)), lod).rgb), LUMA);
        float ink = smoothstep(0.03, mix(0.3, 0.08, uEffectAmount), abs(lx) + abs(ly));
        return mix(vec3(0.96), vec3(0.08), ink);
    } else if (uEffect == 6) {
        float cell = max(mix(0.005, 0.04, uEffectAmount) * outShort, 1.0);
        vec2 centre = (floor(o * outPx / cell) + 0.5) * cell / outPx;
        return regrade(textureLod(uSrc, outToSrc(min(centre, vec2(1.0))), lodFor(cell / outShort)).rgb);
    } else if (uEffect == 7) {
        return regrade(textureLod(uSrc, outToSrc(vec2(min(o.x, 1.0 - o.x), o.y)), 0.0).rgb);
    } else if (uEffect == 8) {
        // Kaleidoscope: N mirrored wedges around the centre (amount = 4..12 wedges), in square units.
        vec2 asp = outPx / outShort;
        vec2 p = (o - 0.5) * asp;
        float n = floor(mix(4.0, 12.0, uEffectAmount) + 0.5);
        float seg = 6.2831853 / n;
        float a = mod(atan(p.y, p.x), seg);
        a = min(a, seg - a);
        vec2 q = vec2(cos(a), sin(a)) * length(p) / asp + 0.5;
        return regrade(textureLod(uSrc, outToSrc(clamp(q, 0.0, 1.0)), 0.0).rgb);
    } else if (uEffect == 9) {
        // VHS: colour bleed, scan lines, a wobbling band and soft noise; amount = strength.
        float k = uEffectAmount;
        float wob = 0.004 * k * sin(o.y * 40.0 + hash(vec2(floor(o.y * 30.0), 7.0)) * 6.0);
        vec3 base = regrade(textureLod(uSrc, outToSrc(o + vec2(wob, 0.0)), 0.0).rgb);
        float r = regrade(textureLod(uSrc, outToSrc(o + vec2(wob + 0.006 * k, 0.0)), lodFor(0.002)).rgb).r;
        float b = regrade(textureLod(uSrc, outToSrc(o + vec2(wob - 0.006 * k, 0.0)), lodFor(0.002)).rgb).b;
        vec3 v = vec3(r, base.g, b);
        v *= 1.0 - 0.18 * k * step(0.5, fract(o.y * outPx.y / 3.0));
        v += (hash(o * outPx) - 0.5) * 0.08 * k;
        return clamp(mix(v, vec3(dot(v, LUMA)), 0.15), 0.0, 1.0);
    } else if (uEffect == 10) {
        // Comic: flat colour bands and dark ink lines (amount = line weight).
        vec2 d = vec2(0.002 * outShort) / outPx;
        float lod = lodFor(0.002);
        float lx = dot(regrade(textureLod(uSrc, outToSrc(o + vec2(d.x, 0.0)), lod).rgb), LUMA)
                 - dot(regrade(textureLod(uSrc, outToSrc(o - vec2(d.x, 0.0)), lod).rgb), LUMA);
        float ly = dot(regrade(textureLod(uSrc, outToSrc(o + vec2(0.0, d.y)), lod).rgb), LUMA)
                 - dot(regrade(textureLod(uSrc, outToSrc(o - vec2(0.0, d.y)), lod).rgb), LUMA);
        float ink = smoothstep(0.05, mix(0.25, 0.08, uEffectAmount), abs(lx) + abs(ly));
        vec3 hsv = rgb2hsv(c);
        hsv.y = min(hsv.y * 1.3, 1.0);
        hsv.z = floor(hsv.z * 4.0 + 0.5) / 4.0;
        return mix(hsv2rgb(hsv), vec3(0.05), ink);
    } else if (uEffect == 11) {
        // Colour pop: one hue (amount picks it; 0 = red) keeps its colour, the rest turns black and white.
        vec3 hsv = rgb2hsv(c);
        float dh = abs(fract(hsv.x - uEffectAmount + 0.5) - 0.5);
        float keep = (1.0 - smoothstep(0.04, 0.09, dh)) * smoothstep(0.15, 0.3, hsv.y);
        return mix(vec3(L), c, keep);
    } else if (uEffect == 12) {
        // Neon: glowing coloured edges on a dark photo (amount = hue of the glow).
        vec2 d = vec2(0.002 * outShort) / outPx;
        float lod = lodFor(0.003);
        float lx = dot(regrade(textureLod(uSrc, outToSrc(o + vec2(d.x, 0.0)), lod).rgb), LUMA)
                 - dot(regrade(textureLod(uSrc, outToSrc(o - vec2(d.x, 0.0)), lod).rgb), LUMA);
        float ly = dot(regrade(textureLod(uSrc, outToSrc(o + vec2(0.0, d.y)), lod).rgb), LUMA)
                 - dot(regrade(textureLod(uSrc, outToSrc(o - vec2(0.0, d.y)), lod).rgb), LUMA);
        float e = smoothstep(0.02, 0.15, abs(lx) + abs(ly));
        vec3 glow = hsv2rgb(vec3(uEffectAmount, 0.8, 1.0));
        return clamp(c * 0.18 + glow * e * 1.3, 0.0, 1.0);
    }
    return c;
}

// >>> region block (batch 8 task 1): its uniforms (texture unit 5 allowed) and regionFx only.
// c: toned colour; uv: source uv (after warp); o: unstretched output coordinate.
uniform int uRegionN;
uniform int uRegionKind[4];     // 0 radial, 1 linear, 2 brush, 3 subject (cutout mask), 4 subject without a mask (weight 0)
uniform vec4 uRegionGeo[4];     // radial: centre xy + radii zw (short sides); linear: start xy + end zw (source uv)
uniform vec4 uRegionP[4];       // rotation (radians), feather, invert (0/1), filter strength (-1..1)
uniform vec4 uRegionA[4];       // exposure, contrast, highlights, shadows
uniform vec4 uRegionB[4];       // saturation, temperature, tint, clarity
uniform sampler2D uRegionMask;  // unit 5: brush masks, channel i = region i (source uv)

// Cutout mask value at the pixel, set in main before regionFx (uCutoutMask is declared further down, after this block).
float gSubjectW = 0.0;

// Same formula as RegionMask.weight (keep in sync).
float regionWeight(int i, vec2 uv) {
    vec4 g = uRegionGeo[i];
    vec2 sc = uSrcSize / uShort;
    float w;
    if (uRegionKind[i] == 4) return 0.0;
    if (uRegionKind[i] == 3) {
        w = gSubjectW;
    } else if (uRegionKind[i] == 2) {
        w = texture(uRegionMask, uv)[i];
    } else if (uRegionKind[i] == 1) {
        vec2 a = (uv - g.xy) * sc;
        vec2 d = (g.zw - g.xy) * sc;
        float len = max(length(d), 0.01);
        float t = dot(a, d) / (len * len);
        w = 1.0 - smoothstep(0.0, 1.0, t);
    } else {
        vec2 d = (uv - g.xy) * sc;
        float ca = cos(uRegionP[i].x);
        float sa = sin(uRegionP[i].x);
        vec2 l = vec2(ca * d.x + sa * d.y, -sa * d.x + ca * d.y) / max(g.zw, vec2(0.02));
        w = 1.0 - smoothstep(1.0, 1.0 + max(uRegionP[i].y, 0.01), length(l));
    }
    return uRegionP[i].z > 0.5 ? 1.0 - w : w;
}

// Filter strength multiplier, same as RegionMask.filterScale: clamp(1 + sum(weight * filter), 0, 2).
float regionFilterScale(vec2 uv) {
    float k = 1.0;
    for (int i = 0; i < 4; i++) {
        if (i >= uRegionN) break;
        float f = uRegionP[i].w;
        if (f != 0.0) k += regionWeight(i, uv) * f;
    }
    return clamp(k, 0.0, 2.0);
}

vec3 regionFx(vec3 c, vec2 uv, vec2 o) {
    if (uRegionN <= 0) return c;
    for (int i = 0; i < 4; i++) {
        if (i >= uRegionN) break;
        float w = regionWeight(i, uv);
        if (w <= 0.0005) continue;
        vec4 a = uRegionA[i];
        vec4 b = uRegionB[i];
        if (b.w != 0.0) {
            // Local contrast against the blurred, toned neighbourhood (same idea as the clarity band of the detail block).
            float dMid = dot(c, LUMA) - dot(tone(textureLod(uSrc, uv, lodFor(0.02)).rgb), LUMA);
            float midtone = 1.0 - abs(2.0 * dot(c, LUMA) - 1.0) * 0.6;
            c = clamp(c + dMid * b.w * w * midtone * 1.5, 0.0, 1.0);
        }
        c = clamp(c * exp2(a.x * w), 0.0, 1.0);
        c = clamp((c - 0.5) * (1.0 + a.y * w) + 0.5, 0.0, 1.0);
        float l = dot(c, LUMA);
        c += a.w * 0.35 * w * (1.0 - smoothstep(0.0, 0.5, l)) + a.z * 0.35 * w * smoothstep(0.5, 1.0, l);
        c = clamp(c, 0.0, 1.0);
        l = dot(c, LUMA);
        c = clamp(mix(vec3(l), c, 1.0 + b.x * w), 0.0, 1.0);
        c = clamp(c * vec3(1.0 + 0.15 * b.y * w, 1.0 - 0.12 * b.z * w, 1.0 - 0.15 * b.y * w), 0.0, 1.0);
    }
    return c;
}
// <<< region block

// >>> wheel block (batch 8 task 2): its uniforms and wheelFx only.
uniform float uMidHue;
uniform float uMidAmount;
// Midtone tint: same maths as ColorWheel.applyMid (bell weight on luma, luma restored).
vec3 wheelFx(vec3 c) {
    if (uMidAmount <= 0.0) return c;
    float l0 = dot(c, LUMA);
    float bell = 4.0 * l0 * (1.0 - l0);
    float w = bell * bell;
    vec3 mc = hsv2rgb(vec3(uMidHue, 1.0, 1.0));
    vec3 n = c + (mc - dot(mc, LUMA)) * (uMidAmount * 0.3 * w);
    n += l0 - dot(n, LUMA);
    return clamp(n, 0.0, 1.0);
}
// <<< wheel block

// >>> bokeh block (batch 10 task 2): its uniforms (texture unit 7), gBokehKeep and bokehFx only.
// Depth-aware blur on the very first source sample. The field texture is laid out like the source (source uv):
// R = depth (255 = nearest), G = subject mask, B = brush "keep sharp", A = brush "force blur".
// Formulas mirror BokehLook (coc, gatherWeight, inside).
uniform highp sampler2D uBokehField;
uniform bool uBokehOn;           // false: no field or amount 0 -> bokehFx returns c, gBokehKeep stays 1
uniform float uBokehFocus;       // depth 0..1 that stays sharp
uniform float uBokehAmount;      // 0..1, scales the largest radius
uniform float uBokehRange;       // 0..1 band around the focus depth that stays sharp
uniform int uBokehShape;         // 0 disc, 1 hexagon, 2 heart, 3 star, 4 cateye, 5 swirl, 6 bubble
uniform float uBokehHighlight;   // 0..1 bokeh-ball boost
uniform bool uBokehShow;         // tint the area kept sharp (on screen while the brush is in use)
uniform highp sampler2D uBokehFill;  // unit 8: the photo with the subject filled from its surroundings (field grid)
uniform bool uBokehUseFill;      // subject in focus: blurred background samples read the fill, so no subject colour leaks out
uniform int uBokehLightCount;
uniform vec4 uBokehLight[32];    // two per light: (u, v, depth, -), (r, g, b, -); source uv
const int BOKEH_MAX_LIGHTS = 16;

// 1 = in focus, 0 = fully blurred; set by bokehFx and read by main to fade the detail passes, which would re-add sharpness.
float gBokehKeep = 1.0;

const float BOKEH_MAX_RADIUS = 0.05;   // fraction of the OUTPUT short side at amount 1 (BokehLook.MAX_RADIUS)
const int BOKEH_SAMPLES = 64;

// Blur 0..1 of a field texel (BokehLook.coc).
float bokehCoc(vec4 f) {
    float base = smoothstep(uBokehRange * 0.5, uBokehRange * 0.5 + 0.2, abs(f.r - uBokehFocus)) * (1.0 - f.b);
    return max(base, f.a);
}

// Is the unit-disc point p inside the kernel (BokehLook.inside)? Codes 0 and 4..6 are discs here.
bool bokehInside(int code, vec2 p) {
    float r2 = dot(p, p);
    if (code == 1) {
        vec2 a = abs(p);
        return a.y <= 0.866 && 0.866 * a.x + 0.5 * a.y <= 0.866;
    }
    if (code == 2) {
        float hx = 1.4 * p.x;
        float hy = -1.4 * p.y + 0.125;
        float a = hx * hx + hy * hy - 1.0;
        return a * a * a - hx * hx * hy * hy * hy <= 0.0;
    }
    if (code == 3) {
        if (r2 <= 1e-12) return true;
        float two = 1.2566371;
        float a = atan(p.y, p.x) + 1.5707963;
        a -= two * floor(a / two);
        float f = a > two * 0.5 ? two - a : a;
        float lim = 0.2645 / (0.2645 * cos(f) + 0.636 * sin(f));
        return sqrt(r2) <= lim;
    }
    return r2 <= 1.0;
}

// c = the raw source sample at uv; returns the blurred source colour (before any grading).
vec3 bokehFx(vec3 c, vec2 uv, vec2 o) {
    if (!uBokehOn) return c;
    vec4 f0 = textureLod(uBokehField, uv, 0.0);
    float coc0 = bokehCoc(f0);
    // A depth step across the focus plane interpolates through it and would leave a thin sharp ring (BokehLook.crossesFocus).
    vec2 nd = vec2(0.006 * uShort) / uSrcSize;
    float dLo = f0.r, dHi = f0.r, cMax = coc0;
    for (int k = 0; k < 4; k++) {
        vec2 off = k == 0 ? vec2(nd.x, 0.0) : k == 1 ? vec2(-nd.x, 0.0) : k == 2 ? vec2(0.0, nd.y) : vec2(0.0, -nd.y);
        vec4 fn = textureLod(uBokehField, clamp(uv + off, vec2(0.0), vec2(1.0)), 0.0);
        dLo = min(dLo, fn.r);
        dHi = max(dHi, fn.r);
        cMax = max(cMax, bokehCoc(fn));
    }
    if (dLo < uBokehFocus - uBokehRange * 0.5 && dHi > uBokehFocus + uBokehRange * 0.5) coc0 = max(coc0, cMax * (1.0 - f0.b));
    gBokehKeep = 1.0 - coc0;

    // Radii are fractions of the output short side, so the preview and the export blur the same way.
    vec2 outPx = uCropSize * uCanvasSize;
    float outShort = min(outPx.x, outPx.y);
    vec2 toO = vec2(outShort) / outPx;
    // Every sample reaches out to the largest radius, so blur from a neighbour can spill onto an in-focus edge.
    float rMax = uBokehAmount * BOKEH_MAX_RADIUS;
    vec3 outC = c;
    if (rMax * outShort >= 0.25) {
        // Mip matched to the gap between neighbouring samples (about 0.22 of the radius for 64 samples), so no gaps show.
        float lod = max(log2(rMax * uShort * 0.22), 0.0);
        // Per-pixel rotation of the spiral: the fixed pattern would print itself as a dotted ball around each point light.
        float spin = 6.2831853 * hash(o * outPx);

        vec2 toC = (vec2(0.5) - o) * outPx;
        float toCLen = length(toC);
        vec2 radial = toCLen > 1e-4 ? toC / toCLen : vec2(1.0, 0.0);
        vec2 tangent = vec2(-radial.y, radial.x);
        vec2 catShift = radial * (0.6 * length(o - vec2(0.5)));

        // Field mip matching the colour LOD: a coarse sample that straddles a sharp subject then reads a smaller blur and
        // gets less weight, instead of smearing the subject's colour into the background.
        ivec2 fSize = textureSize(uBokehField, 0);
        float fieldLod = max(lod - log2(uShort / float(max(min(fSize.x, fSize.y), 1))), 0.0);
        // Highlights as light, not paint: expand each sample with e = x / (1 - a·max), average, then compress with the exact
        // inverse. An even area comes back unchanged while a bright spot keeps its energy and blooms into a ball.
        float hk = 0.85 * uBokehHighlight;
        // The centre counts only while the pixel is still fairly sharp; a blurred point light would keep a dot in its ball.
        float w0 = 1.0 - coc0 + 1e-3;
        vec3 acc = w0 * c / max(1.0 - hk * max(c.r, max(c.g, c.b)), 0.05);
        float wsum = w0;
        for (int i = 0; i < BOKEH_SAMPLES; i++) {
            float t = (float(i) + 0.5) / float(BOKEH_SAMPLES);
            float ang = float(i) * 2.39996323 + spin;
            vec2 p = sqrt(t) * vec2(cos(ang), sin(ang));
            // A sample at offset p lights this pixel when the pixel sits at -p from it: test -p so balls come out upright.
            if (!bokehInside(uBokehShape, -p)) continue;
            if (uBokehShape == 4 && length(-p - catShift) > 1.0) continue;
            // Swirl: along the tangent of the frame centre, squeezed across it.
            vec2 q = uBokehShape == 5 ? tangent * p.x + radial * (p.y * 0.35) : p;
            float dist = length(q) * rMax;
            vec2 su = outToSrc(o + q * (rMax * toO));
            float rs = bokehCoc(textureLod(uBokehField, su, fieldLod)) * rMax;
            // Scatter-as-gather: a sample only lands here if its own blur reaches this far, so a sharp subject never bleeds into the blurred background.
            float w = dist <= 1e-6 ? 1.0 : clamp((rs - dist * 0.85) / (dist * 0.15), 0.0, 1.0);
            if (w <= 0.0) continue;
            vec3 sc = uBokehUseFill && f0.g < 0.95 ? textureLod(uBokehFill, su, fieldLod).rgb : textureLod(uSrc, su, lod).rgb;
            sc /= max(1.0 - hk * max(sc.r, max(sc.g, sc.b)), 0.05);
            if (uBokehShape == 6 && length(p) > 0.75) w *= 3.0;
            acc += sc * w;
            wsum += w;
        }
        vec3 e = acc / wsum;
        vec3 blurred = clamp(e / (1.0 + hk * max(e.r, max(e.g, e.b))), 0.0, 1.0);
        // Below this the pixel keeps its exact source sample.
        outC = mix(c, blurred, smoothstep(0.0, 0.15, coc0 * uBokehAmount));

        // Point lights drawn as shaped balls (06 §6.5 step 4): the mip-averaged gather dilutes small lights to nothing.
        if (uBokehLightCount > 0 && uBokehHighlight > 0.0) {
            vec2 px1 = 1.0 / outPx;
            vec2 s0 = outToSrc(o);
            // Source uv per output pixel, inverted to put a light's source offset into output pixels (crop, turns, flips).
            mat2 J = mat2(outToSrc(o + vec2(px1.x, 0.0)) - s0, outToSrc(o + vec2(0.0, px1.y)) - s0);
            float det = J[0][0] * J[1][1] - J[1][0] * J[0][1];
            if (abs(det) > 1e-14) {
                mat2 Ji = mat2(J[1][1], -J[0][1], -J[1][0], J[0][0]) / det;
                vec3 add = vec3(0.0);
                for (int i = 0; i < BOKEH_MAX_LIGHTS; i++) {
                    if (i >= uBokehLightCount) break;
                    vec4 lp = uBokehLight[i * 2];
                    float cl = bokehCoc(vec4(lp.z, 0.0, 0.0, 0.0));
                    float rl = cl * rMax * outShort;
                    if (rl < 3.0) continue;
                    // This pixel's offset from the light in ball radii, output orientation (y down).
                    vec2 q = (Ji * (s0 - lp.xy)) / rl;
                    if (dot(q, q) > 1.21) continue;
                    // A sharp pixel nearer than the light hides it.
                    if (coc0 < 0.3 && f0.r > lp.z + 0.04) continue;
                    vec2 k = uBokehShape == 5 ? vec2(dot(q, tangent), dot(q, radial) / 0.35) : q;
                    if (!bokehInside(uBokehShape, k)) continue;
                    if (uBokehShape == 4 && length(q - catShift) > 1.0) continue;
                    float len = length(k);
                    float wgt = smoothstep(1.0, 1.0 - min(2.0 / rl, 0.5), len);
                    if (uBokehShape == 1 || uBokehShape == 2 || uBokehShape == 3) wgt = 1.0;
                    if (uBokehShape == 6) wgt *= len > 0.75 ? 1.6 : 0.45;
                    // Bigger balls spread the same light wider, so they are a little dimmer; in-focus lights stay points.
                    wgt *= (0.6 + 0.4 * clamp(12.0 / rl, 0.0, 1.0)) * smoothstep(0.15, 0.4, cl);
                    add += uBokehLight[i * 2 + 1].rgb * wgt;
                }
                outC = clamp(outC + add * uBokehHighlight * 0.55, 0.0, 1.0);
            }
        }
    }
    if (uBokehShow && coc0 < 0.2) outC = mix(outC, vec3(0.0, 1.0, 0.0), 0.3);
    return outC;
}
// <<< bokeh block

// >>> beauty block (batch 11 task 3, maskC batch 24): its uniforms (texture unit 9), gBeautyKeep and beautyFx only.
// 1 = untouched, lower on smoothed skin; read by main to fade the detail passes, which would put the skin texture back.
float gBeautyKeep = 1.0;

// Masks laid out like the source (source uv), RGBA8, already weighted by each face's own sliders (see FaceRender):
// A = (skin*smooth, skin*even, skin*(tone/2+0.5), underEye*darkCircles), B = (eyes*eyeBright, teeth*teeth, skin*texture, lines),
// C = (creases: tear trough / neck / chin fold, eye bags, fill light, 0). One array texture, layers 0..2 = A, B, C: all 16 units are taken.
uniform highp sampler2DArray uBeautyMasks;  // unit 9
uniform bool uBeautyOn;                 // false: no faces or every colour slider 0 -> beautyFx returns c, gBeautyKeep stays 1

// Mirrors BeautyLook.whitenTeeth: bright, low-saturation pixels only, so lips and gums stay put.
vec3 beautyTeeth(vec3 c, float amount) {
    float mx = max(c.r, max(c.g, c.b));
    float mn = min(c.r, min(c.g, c.b));
    float sat = (mx - mn) / (mx + 0.000001);
    float w = amount * smoothstep(0.4, 0.7, mx) * (1.0 - smoothstep(0.35, 0.65, sat));
    float l = dot(c, LUMA);
    vec3 d = c + (vec3(l) - c) * (0.6 * w);
    return clamp(d + (vec3(1.0) - d) * (0.25 * w), 0.0, 1.0);
}

// c = the source colour after bokeh, before any grading; uv = source uv.
vec3 beautyFx(vec3 c, vec2 uv) {
    if (!uBeautyOn) return c;
    vec4 mA = texture(uBeautyMasks, vec3(uv, 0.0));
    vec4 mB = texture(uBeautyMasks, vec3(uv, 1.0));
    vec4 mC = texture(uBeautyMasks, vec3(uv, 2.0));
    // 128 / 255 is "no change", so a dead zone keeps the encoding error from tinting the whole image.
    float skinTone = (mA.b - 0.5) * 2.0;
    skinTone = abs(skinTone) < 0.02 ? 0.0 : skinTone;
    if (mA.r + mA.g + abs(skinTone) + mA.a + mB.r + mB.g + mB.b + mB.a + mC.r + mC.g + mC.b < 0.01) return c;
    vec3 c0 = c;

    // Smooth: pull toward a low-pass sample where luma is close (edge-preserving), then give back 25 % of the fine detail.
    if (mA.r > 0.004) {
        vec3 low = textureLod(uSrc, uv, lodFor(0.006)).rgb;
        vec3 mid = textureLod(uSrc, uv, lodFor(0.0025)).rgb;
        float dl = dot(c, LUMA) - dot(low, LUMA);
        float x = dl / 0.08;
        float s = mA.r * 0.9 * exp(-x * x);
        c = mix(c, low, s) + (c0 - mid) * (0.25 * s);
        gBeautyKeep = 1.0 - 0.8 * mA.r;
    }

    // Even tone: keep the luma of the pixel, take the chroma of a wide neighbourhood.
    if (mA.g > 0.004) {
        vec3 ref = textureLod(uSrc, uv, lodFor(0.02)).rgb;
        vec3 target = ref + vec3(dot(c, LUMA) - dot(ref, LUMA));
        c = mix(c, clamp(target, 0.0, 1.0), mA.g * 0.8);
    }

    // Skin tone: fairer = lighter and slightly less saturated, darker = deeper and warmer (at most 12 % luma).
    if (skinTone != 0.0) {
        float l = dot(c, LUMA);
        if (skinTone > 0.0) {
            c = mix(vec3(l), c, 1.0 - 0.1 * skinTone) * (1.0 + 0.12 * skinTone);
        } else {
            float k = -skinTone;
            c = c * (1.0 - 0.12 * k) * vec3(1.0 + 0.04 * k, 1.0, 1.0 - 0.05 * k);
        }
        c = clamp(c, 0.0, 1.0);
    }

    // Dark circles: lift toward the luma of the surrounding skin, take out some of the blue / purple cast.
    if (mA.a > 0.004) {
        vec3 around = textureLod(uSrc, uv, lodFor(0.05)).rgb;
        float l = dot(c, LUMA);
        float gain = clamp(max(dot(around, LUMA), l) / (l + 0.001), 1.0, 1.8);
        vec3 lifted = c * gain;
        lifted.b -= max(lifted.b - lifted.g, 0.0) * 0.5;
        c = clamp(mix(c, lifted, mA.a), 0.0, 1.0);
    }

    // Lines (mirrors BeautyLook.smoothLines): lift dark creases fully, flatten bright ridges by 30 %, luma only.
    if (mB.a > 0.004) {
        float low = dot(textureLod(uSrc, uv, lodFor(0.012)).rgb, LUMA);
        float mid = dot(textureLod(uSrc, uv, lodFor(0.003)).rgb, LUMA);
        float d = mid - low;
        c = clamp(c + vec3(-d * (d < 0.0 ? 1.0 : 0.3)) * mB.a, 0.0, 1.0);
    }

    // Fine creases of maskC (tear trough, neck lines, chin fold): same maths as the lines above.
    if (mC.r > 0.004) {
        float low = dot(textureLod(uSrc, uv, lodFor(0.012)).rgb, LUMA);
        float mid = dot(textureLod(uSrc, uv, lodFor(0.003)).rgb, LUMA);
        float d = mid - low;
        c = clamp(c + vec3(-d * (d < 0.0 ? 1.0 : 0.3)) * mC.r, 0.0, 1.0);
    }

    // Eye bags: the same crease lift at a coarser scale, because a bag and its shadow are broader than a wrinkle.
    if (mC.g > 0.004) {
        float low = dot(textureLod(uSrc, uv, lodFor(0.025)).rgb, LUMA);
        float mid = dot(textureLod(uSrc, uv, lodFor(0.006)).rgb, LUMA);
        float d = mid - low;
        c = clamp(c + vec3(-d * (d < 0.0 ? 1.0 : 0.3)) * mC.g, 0.0, 1.0);
    }

    // Fill light (mirrors BeautyLook.fillLight): soft light with b = 0.5 + 0.15 w, midtones only.
    if (mC.b > 0.004) {
        float b = 0.5 + 0.15 * mC.b;
        c = clamp((1.0 - 2.0 * b) * c * c + 2.0 * b * c, 0.0, 1.0);
    }

    // Texture (mirrors BeautyLook.addTexture): give back pores the smoothing took out.
    if (mB.b > 0.004) {
        c = clamp(c + (c0 - textureLod(uSrc, uv, lodFor(0.0025)).rgb) * (0.6 * mB.b), 0.0, 1.0);
    }

    // Eyes: more contrast and a little brighter, slightly sharper.
    if (mB.r > 0.004) {
        vec3 mid = textureLod(uSrc, uv, lodFor(0.004)).rgb;
        vec3 e = (c - 0.5) * (1.0 + 0.4 * mB.r) + 0.5;
        e *= 1.0 + 0.06 * mB.r;
        e += (c - mid) * (0.5 * mB.r);
        c = clamp(e, 0.0, 1.0);
    }

    // Teeth.
    if (mB.g > 0.004) c = beautyTeeth(c, mB.g);
    return c;
}
// <<< beauty block

// >>> hair block (batch 13): its uniforms (texture unit 15) and hairFx only. Mirrors HairLook.
// uHairField laid out like the source: R = hair coverage, G = roots (0) -> tips (1). See HairUniforms for the vec4 packing.
uniform bool uHairOn;                   // false: no field, or colour amount and gloss both 0 -> hairFx returns c
uniform highp sampler2D uHairField;     // unit 15
uniform vec4 uHairA;                    // colour rgb, amount
uniform vec4 uHairB;                    // colour 2 rgb, gloss
uniform vec4 uHairC;                    // mode (0 solid, 1 gradient, 2 rainbow), mean luma under the hair, show mask (1 = tint green)
uniform vec4 uHairD;                    // batch 29: curl shading strength, curl waves (HairStyleWarp.WAVES), strand smoothing, 0

// c = colour after beauty, before the detail passes and makeup; uv = source uv.
vec3 hairSetLum(vec3 col, float l) {
    vec3 c = col + vec3(l - dot(col, LUMA));
    float ll = dot(c, LUMA);
    float n = min(c.r, min(c.g, c.b));
    float x = max(c.r, max(c.g, c.b));
    if (n < 0.0) c = vec3(ll) + (c - vec3(ll)) * ll / (ll - n);
    if (x > 1.0) c = vec3(ll) + (c - vec3(ll)) * (1.0 - ll) / (x - ll);
    return c;
}

vec3 hairHsv2rgb(float h, float s, float v) {
    vec3 k = clamp(abs(fract(vec3(h) + vec3(0.0, 2.0 / 3.0, 1.0 / 3.0)) * 6.0 - 3.0) - 1.0, 0.0, 1.0);
    return v * mix(vec3(1.0), k, s);
}

// Target colour at root -> tip position t.
vec3 hairTarget(vec3 col, vec3 col2, float mode, float t) {
    if (mode > 1.5) {
        float mx = max(col.r, max(col.g, col.b));
        float mn = min(col.r, min(col.g, col.b));
        float sat = mx > 0.0 ? (mx - mn) / mx : 0.0;
        return hairHsv2rgb(0.85 * t, max(0.6, sat), max(0.5, mx));
    }
    if (mode > 0.5) return mix(col, col2, smoothstep(0.15, 0.95, t));
    return col;
}

float hairL(vec2 p) { return dot(textureLod(uSrc, p, 0.0).rgb, LUMA); }

// Mean of 7 taps along the strand (across the structure-tensor gradient). Mirrors HairLook.soften.
vec3 hairSoften(vec3 c, vec2 uv) {
    vec2 px = 1.0 / uSrcSize;
    float jxx = 0.0;
    float jxy = 0.0;
    float jyy = 0.0;
    for (int i = 0; i < 5; i++) {
        vec2 o = i == 1 ? vec2(2.0, 0.0) : i == 2 ? vec2(-2.0, 0.0) : i == 3 ? vec2(0.0, 2.0) : i == 4 ? vec2(0.0, -2.0) : vec2(0.0);
        vec2 p = uv + o * px;
        float gx = hairL(p + vec2(px.x, 0.0)) - hairL(p - vec2(px.x, 0.0));
        float gy = hairL(p + vec2(0.0, px.y)) - hairL(p - vec2(0.0, px.y));
        jxx += gx * gx;
        jxy += gx * gy;
        jyy += gy * gy;
    }
    if (jxx + jyy < 1e-8) return c;
    // atan(0, 0) is undefined in GLSL; an isotropic tensor has no direction anyway.
    float th = (abs(jxy) < 1e-10 && abs(jxx - jyy) < 1e-10) ? 0.0 : 0.5 * atan(2.0 * jxy, jxx - jyy);
    vec2 d = vec2(-sin(th), cos(th)) * px * 1.5;
    vec3 sum = vec3(0.0);
    for (int k = -3; k <= 3; k++) sum += textureLod(uSrc, uv + d * float(k), 0.0).rgb;
    return sum / 7.0;
}

vec3 hairFx(vec3 c, vec2 uv) {
    if (!uHairOn) return c;
    vec4 f = texture(uHairField, uv);
    float cov = f.r;
    if (cov < 0.004) return c;
    if (uHairD.z > 0.0) c = mix(c, hairSoften(c, uv), uHairD.z * cov);
    if (uHairD.x > 0.0) {
        // Same phase as the curl warp (G = root -> tip position), so the waves get light and shade. Mirrors HairLook.curlShade.
        float ph = 6.2831853 * uHairD.y * f.g;
        c = clamp(c * (1.0 + uHairD.x * cov * smoothstep(0.05, 0.3, f.g) * (0.25 * cos(ph) - 0.05)), 0.0, 1.0);
    }
    float amount = uHairA.a * cov;
    if (amount > 0.0) {
        vec3 tg = hairTarget(uHairA.rgb, uHairB.rgb, uHairC.x, f.g);
        float ratio = clamp(dot(tg, LUMA) / max(uHairC.y, 0.04), 0.15, 4.0);
        float nl = clamp(dot(c, LUMA) * mix(1.0, ratio, 0.85), 0.0, 1.0);
        c = mix(c, hairSetLum(tg, nl), amount);
    }
    float gl = uHairB.a * cov;
    if (gl > 0.0) {
        vec3 blurred = textureLod(uSrc, uv, lodFor(0.01)).rgb;
        float d = dot(c, LUMA) - dot(blurred, LUMA);
        c = clamp(c + vec3(d * 0.8 * gl + max(d, 0.0) * 1.8 * gl), 0.0, 1.0);
    }
    if (uHairC.z > 0.5 && cov > 0.5) c = mix(c, vec3(0.2, 0.9, 0.3), 0.3);
    return c;
}
// <<< hair block

// >>> makeup block (batch 12): its uniforms (texture units 12, 13, 14) and makeupFx only. Mirrors MakeupLook.
// Three premultiplied RGBA8 layers over the box uMakeupBox (l, t, r, b in source uv), see MakeupRender:
// tint = hue/saturation with the pixel's own light and shade, light = soft light, over = normal alpha on top.
uniform bool uMakeupOn;                 // false: no makeup render or nothing to draw -> makeupFx returns c
uniform vec4 uMakeupBox;
uniform highp sampler2D uMakeupTint;    // unit 12
uniform highp sampler2D uMakeupLight;   // unit 13
uniform highp sampler2D uMakeupOver;    // unit 14

vec3 makeupSetLum(vec3 col, float l) {
    vec3 c = col + vec3(l - dot(col, LUMA));
    float ll = dot(c, LUMA);
    float n = min(c.r, min(c.g, c.b));
    float x = max(c.r, max(c.g, c.b));
    if (n < 0.0) c = vec3(ll) + (c - vec3(ll)) * ll / (ll - n);
    if (x > 1.0) c = vec3(ll) + (c - vec3(ll)) * (1.0 - ll) / (x - ll);
    return c;
}

vec3 makeupSoftLight(vec3 b, vec3 s) {
    vec3 d = mix(sqrt(b), ((16.0 * b - 12.0) * b + 4.0) * b, step(b, vec3(0.25)));
    return mix(b - (1.0 - 2.0 * s) * b * (1.0 - b), b + (2.0 * s - 1.0) * (d - b), step(vec3(0.5), s));
}

// c = colour after beauty and the detail passes, before the cover-up brush and every colour step; uv = source uv.
vec3 makeupFx(vec3 c, vec2 uv) {
    if (!uMakeupOn) return c;
    vec2 m = (uv - uMakeupBox.xy) / max(uMakeupBox.zw - uMakeupBox.xy, vec2(0.000001));
    if (any(lessThan(m, vec2(0.0))) || any(greaterThan(m, vec2(1.0)))) return c;
    vec4 t = texture(uMakeupTint, m);
    if (t.a > 0.004) {
        vec3 col = t.rgb / t.a;
        float l = dot(c, LUMA);
        float target = clamp(l * clamp(0.25 + 1.5 * dot(col, LUMA), 0.3, 1.15), 0.0, 1.0);
        c = mix(c, makeupSetLum(col, target), t.a);
    }
    vec4 g = texture(uMakeupLight, m);
    if (g.a > 0.004) c = mix(c, makeupSoftLight(c, clamp(g.rgb / g.a, 0.0, 1.0)), g.a);
    vec4 o = texture(uMakeupOver, m);
    if (o.a > 0.004) c = o.rgb + c * (1.0 - o.a);
    return clamp(c, 0.0, 1.0);
}
// <<< makeup block

// >>> cutout block (batch 9 task 2): its uniforms (texture unit 6) and cutoutFx only.
// Final colour -> RGBA: new background behind the subject, outline, shadow; alpha < 1 only for a transparent background
// (premultiplied when offscreen, checkerboard on screen). c: graded colour; uv: source uv (after warp); o: output coordinate.
uniform sampler2D uCutoutMask;   // RG8, source uv, mipmapped: R = mask (soft samples for the shadow), G = distance outside the subject (CutoutDistance)
uniform bool uCutoutOn;          // false: no mask or nothing to draw -> exactly vec4(c, 1.0)
uniform bool uCutoutShow;        // on screen with the cutout tool open: tint outside the mask
uniform int uCutoutBg;           // 0 keep, 1 transparent, 2 color, 3 gradient, 4 blur
uniform vec3 uCutoutColor;
uniform vec3 uCutoutColor2;
uniform float uCutoutAngle;      // radians, 0 = left to right
uniform float uCutoutBlur;       // 0..1
uniform float uCutoutShort;      // mask short side in texels
uniform float uOutlineW;         // 0..1
uniform vec3 uOutlineColor;
uniform float uShadow;           // 0..1
uniform vec4 uOutlineP;          // style index (CutoutLook.STYLES), outline 2 width 0..1, subject centroid (source uv)
uniform vec3 uOutlineColor2;
uniform vec4 uShadowP;           // offset x / y (output short-side fractions), softness 0..1, equivalent radius of the outline (mask short sides)
uniform vec3 uShadowColor;

const float CUT_DIST_MAX = 0.12;   // = CutoutDistance.MAX_FRACTION: G = 255 means this fraction of the mask short side

float cutoutHash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

// One-pixel antialiased step (mirror of CutoutLook.edge).
float cutEdge(float x) {
    return clamp(x + 0.5, 0.0, 1.0);
}

// Coverage of outline 1 at distance d (output pixels) outside the subject (mirror of CutoutLook.outlineCoverage).
float cutoutCover(int style, float d, float w, float turn, float count, float cellLen, float na, float nb) {
    if (d <= 0.0 || w <= 0.0) return 0.0;
    if (style == 2) return d < w ? pow(1.0 - d / w, 2.0) : 0.0;
    if (style == 3) return max(cutEdge(w / 3.0 - d), cutEdge(d - 2.0 * w / 3.0) * cutEdge(w - d));
    if (style == 4) return cutEdge(w * (0.8 + 0.4 * na) - d) * (nb > 0.3 ? 1.0 : 0.55);
    if (style == 5) {
        float u = (fract(turn * count) - 0.5) * cellLen;
        return cutEdge(0.5 * w - length(vec2(u, d - 0.5 * w)));
    }
    float k = cutEdge(w - d);
    if (style == 1) k *= 1.0 - step(0.5, fract(turn * count));
    return k;
}

// Straight-alpha "over": a transparent background keeps its own (empty) weight instead of darkening the colour.
void cutoutOver(inout vec3 bg, inout float bgA, vec3 col, float k) {
    float na = mix(bgA, 1.0, k);
    bg = (bg * bgA * (1.0 - k) + col * k) / max(na, 1e-4);
    bgA = na;
}

vec4 cutoutFx(vec3 c, vec2 uv, vec2 o) {
    if (!uCutoutOn) return vec4(c, 1.0);
    vec2 outPx = max(uCropSize * uCanvasSize, vec2(1.0));
    float outShort = min(outPx.x, outPx.y);
    float a = textureLod(uCutoutMask, uv, 0.0).r;

    // Background behind the subject (rgb, alpha); a transparent background starts empty.
    vec3 bg = c;
    float bgA = 1.0;
    if (uCutoutBg == 2) {
        bg = uCutoutColor;
    } else if (uCutoutBg == 3) {
        vec2 dir = vec2(cos(uCutoutAngle), sin(uCutoutAngle));
        float t = clamp(dot(o - vec2(0.5), dir) / max(abs(dir.x) + abs(dir.y), 1e-4) + 0.5, 0.0, 1.0);
        bg = mix(uCutoutColor, uCutoutColor2, t);
    } else if (uCutoutBg == 4) {
        bg = regrade(textureLod(uSrc, uv, lodFor(0.01 + 0.06 * uCutoutBlur)).rgb);
    } else if (uCutoutBg == 1) {
        bg = vec3(0.0);
        bgA = 0.0;
    }

    // Shadow: the blurred mask shifted by the chosen offset, tinted with the shadow colour behind the subject.
    if (uShadow > 0.0) {
        float lod = max(log2(max(0.06 * uCutoutShort * uShadowP.z, 1.0)), 0.0);
        vec2 off = uShadowP.xy * outShort / outPx;
        float sa = textureLod(uCutoutMask, outToSrc(o - off), lod).r;
        cutoutOver(bg, bgA, uShadowColor, 0.6 * uShadow * sa * (1.0 - a));
    }

    // Outlines: bands of the distance field outside the subject (distance in output pixels, so the width follows crop and zoom).
    if (uOutlineW > 0.0 || uOutlineP.y > 0.0) {
        vec2 m = vec2(textureSize(uCutoutMask, 0));
        float pxScale = max(0.5 * (length(dFdx(uv * m)) + length(dFdy(uv * m))), 1e-4);   // mask pixels per output pixel
        float g = textureLod(uCutoutMask, uv, 0.0).g;
        float d = g > 0.999 ? 1e6 : g * CUT_DIST_MAX * uCutoutShort / pxScale;
        int style = int(uOutlineP.x + 0.5);
        float w1 = uOutlineW * 0.02 * outShort;  // 0.02: the width old drafts were drawn with
        float w2 = uOutlineP.y * 0.02 * outShort;
        float gap = style == 3 ? 0.15 * w1 : 0.0;
        float inv = 1.0 - a;
        if (w2 > 0.0 && d > 0.0) {
            float start = w1 + gap;
            cutoutOver(bg, bgA, uOutlineColor2, cutEdge(d - start) * cutEdge(start + w2 - d) * inv);
        }
        if (w1 > 0.0) {
            // Angle around the centroid, in output-pixel units, for the dashes and dots; counts are whole so the seam closes.
            vec2 v = (uv - uOutlineP.zw) * m / pxScale;
            float turn = atan(v.y, v.x) * 0.15915494 + 0.5;
            float rOut = max(uShadowP.w * uCutoutShort / pxScale, 1.0);
            float period = style == 5 ? 2.0 * w1 : 6.0 * w1;
            float count = max(floor(6.2831853 * rOut / max(period, 1e-3)), 3.0);
            float cellLen = 6.2831853 * rOut / count;
            vec2 q = floor(o * outPx / outShort * 300.0);
            float k = cutoutCover(style, d, w1, turn, count, cellLen, cutoutHash(floor(q / 3.0)), cutoutHash(q + 7.0));
            cutoutOver(bg, bgA, uOutlineColor, k * inv);
        }
    }

    // Premultiplied composite of the subject over the background.
    vec3 p = c * a + bg * bgA * (1.0 - a);
    float alpha = a + bgA * (1.0 - a);
    if (uCutoutBg != 1) alpha = 1.0;

    vec4 outc;
    if (uCutoutBg == 1 && uOffscreen) {
        // Bitmap.copyPixelsFromBuffer treats the read-back bytes as premultiplied.
        outc = vec4(p, alpha);
    } else {
        if (uCutoutBg == 1) {
            vec2 cell = floor(o * outPx / 12.0);
            float chk = mod(cell.x + cell.y, 2.0) < 1.0 ? 0.80 : 0.62;
            p += vec3(chk) * (1.0 - alpha);
        }
        outc = vec4(p, 1.0);
    }
    if (uCutoutShow) {
        outc.rgb = mix(outc.rgb, vec3(1.0, 0.0, 0.0), 0.35 * (1.0 - step(0.5, a)));
    }
    return outc;
}
// <<< cutout block

// >>> light block (batch 7 task 1): its uniforms and lightFx only.
// c: graded colour; o: unstretched output coordinate; uv: source uv.
uniform bool uLightOn;
// Rays: origin in source uv, direction (radians), half-width (radians), reach in short sides, strength, colour.
uniform float uRayI;
uniform vec2 uRayPos;
uniform float uRayAngle;
uniform float uRaySpread;
uniform float uRayLen;
uniform vec3 uRayColor;
// Ambient wash: two colours, direction as a unit vector in output space, strength.
uniform float uAmbI;
uniform vec3 uAmbA;
uniform vec3 uAmbB;
uniform vec2 uAmbDir;
// Spots: centre in source uv, radius in short sides, (exposure, warmth).
uniform int uSpotN;
uniform vec2 uSpotPos[4];
uniform float uSpotRad[4];
uniform vec2 uSpotEW[4];
// Leak: shader code (0 = off), strength, anchor in source uv.
uniform int uLeakCode;
uniform float uLeakI;
uniform vec2 uLeakPos;

const float LIGHT_PI = 3.14159265;
const float LIGHT_TAU = 6.2831853;

// Screen blend: never darkens, so added light cannot tint shadows black.
vec3 lightScreen(vec3 c, vec3 add) {
    return 1.0 - (1.0 - c) * (1.0 - clamp(add, 0.0, 1.0));
}

// Distance in short sides between two source uvs, so circles stay round on any aspect.
float lightDist(vec2 a, vec2 b) {
    return length((a - b) * uSrcSize / uShort);
}

// Smooth random value around a ring of 32 cells (seamless at the wrap).
float lightStreak(float ang) {
    float a = (ang / LIGHT_TAU + 0.5) * 32.0;
    float i0 = mod(floor(a), 32.0);
    float i1 = mod(i0 + 1.0, 32.0);
    float f = smoothstep(0.0, 1.0, fract(a));
    return mix(hash(vec2(i0, 1.0)), hash(vec2(i1, 1.0)), f);
}

vec3 lightRays(vec3 c, vec2 uv, vec2 o) {
    vec2 dv = (uv - uRayPos) * uSrcSize / uShort;
    float dist = length(dv);
    if (dist < 0.0001) return c;
    float ang = atan(dv.y, dv.x);
    float da = abs(mod(ang - uRayAngle + LIGHT_PI, LIGHT_TAU) - LIGHT_PI);
    float halfW = max(uRaySpread, 0.05);
    float cone = 1.0 - smoothstep(0.5 * halfW, halfW, da);
    float atten = 1.0 - smoothstep(0.0, max(uRayLen, 0.05), dist);
    float w = cone * atten;
    if (w <= 0.001) return c;
    // Bright pixels between this one and the origin feed the shaft; jitter hides the 16-step banding.
    float acc = 0.0;
    float jitter = hash(floor(o * 997.0));
    for (int i = 0; i < 16; i++) {
        vec2 s = mix(uv, uRayPos, (float(i) + jitter) / 16.0);
        float l = dot(textureLod(uSrc, clamp(s, vec2(0.0), vec2(1.0)), lodFor(0.02)).rgb, LUMA);
        acc += smoothstep(0.55, 0.95, l);
    }
    float shaft = acc / 16.0;
    float streak = lightStreak(ang);
    float ray = w * (shaft * (0.4 + 0.6 * streak) + 0.3 * streak);
    return lightScreen(c, uRayColor * ray * uRayI * 1.2);
}

vec3 lightAmbient(vec3 c, vec2 o) {
    float t = clamp(dot(o - vec2(0.5), uAmbDir) + 0.5, 0.0, 1.0);
    vec3 col = mix(uAmbA, uAmbB, t);
    // Pegtop soft light, then a screen glow that is strongest at the colour A side.
    vec3 soft = (1.0 - 2.0 * col) * c * c + 2.0 * col * c;
    c = mix(c, clamp(soft, 0.0, 1.0), uAmbI * 0.6);
    return lightScreen(c, col * (1.0 - t * 0.6) * uAmbI * 0.3);
}

vec3 lightSpots(vec3 c, vec2 uv) {
    for (int i = 0; i < 4; i++) {
        if (i >= uSpotN) break;
        float r = max(uSpotRad[i], 0.01);
        float w = 1.0 - smoothstep(0.35 * r, r, lightDist(uv, uSpotPos[i]));
        c *= exp2(uSpotEW[i].x * w);
        c *= vec3(1.0 + 0.15 * uSpotEW[i].y * w, 1.0, 1.0 - 0.15 * uSpotEW[i].y * w);
    }
    return clamp(c, 0.0, 1.0);
}

vec3 lightLeak(vec3 c, vec2 uv) {
    vec2 d = (uv - uLeakPos) * uSrcSize / uShort;
    float r = length(d);
    vec3 add = vec3(0.0);
    if (uLeakCode == 1) {
        add = vec3(1.0, 0.5, 0.18) * (exp(-r * r * 2.5) * 0.9 + exp(-r * 1.2) * 0.25);
    } else if (uLeakCode == 2) {
        add = vec3(1.0, 0.35, 0.55) * (exp(-r * r * 3.0) * 0.8 + exp(-r) * 0.2);
    } else if (uLeakCode == 3) {
        // Diagonal band of hues through the anchor, fading with distance.
        float across = dot(d, vec2(-0.7071, 0.7071));
        float along = dot(d, vec2(0.7071, 0.7071));
        float band = exp(-across * across * 8.0) * exp(-r * 0.9);
        add = hsv2rgb(vec3(fract(along * 0.8 + 0.1), 0.8, 1.0)) * band * 0.9;
    } else if (uLeakCode == 4) {
        // Bright core plus ghost rings along the line from the anchor through the image centre.
        add = vec3(1.0, 0.95, 0.85) * exp(-r * r * 40.0) + vec3(1.0, 0.8, 0.5) * exp(-r * 4.0) * 0.5;
        vec2 axis = vec2(0.5) - uLeakPos;
        for (int i = 1; i <= 4; i++) {
            float f = float(i);
            float gr = 0.04 + 0.03 * f;
            float gd = lightDist(uv, uLeakPos + axis * f * 0.5);
            float ring = 1.0 - smoothstep(gr * 0.6, gr, gd);
            add += hsv2rgb(vec3(fract(0.08 * f + 0.55), 0.5, 1.0)) * ring * 0.25;
        }
    }
    return lightScreen(c, add * uLeakI);
}

vec3 lightFx(vec3 c, vec2 o, vec2 uv) {
    if (!uLightOn) return c;
    if (uSpotN > 0) c = lightSpots(c, uv);
    if (uAmbI > 0.0) c = lightAmbient(c, o);
    if (uRayI > 0.0) c = lightRays(c, uv, o);
    if (uLeakCode != 0 && uLeakI > 0.0) c = lightLeak(c, uv);
    return c;
}
// <<< light block

// >>> flash block (batch 25, 13 A3): its uniforms (texture unit 10) and flashFx only. Mirrors FlashMath.shade (keep in sync).
uniform sampler2D uFlashField;  // unit 10: R = person, G = behind the person (source uv)
uniform bool uFlashOn;
uniform float uFlash;
uniform float uFlashAmbient;

vec3 flashFx(vec3 c, vec2 uv) {
    if (!uFlashOn) return c;
    vec2 f = textureLod(uFlashField, uv, 0.0).rg;
    float l = uFlash * f.r;
    if (l > 0.0) {
        vec3 x = c * (1.0 + 0.9 * l) + 0.06 * l;
        c = (c + (x - c) * (1.0 - c)) * vec3(1.0 + 0.08 * l, 1.0, 1.0 - 0.1 * l);
    }
    float k = 0.7 * uFlashAmbient * (1.0 - f.r) * (0.35 + 0.65 * f.g);
    if (k < 0.0) c *= 1.0 + k;
    else if (k > 0.0) c += c * k * (1.0 - c);
    return clamp(c, 0.0, 1.0);
}
// <<< flash block

// >>> local tone block (batch 25, 13 A2): uLocalTone and localTone only. Mirrors LocalTone (keep in sync).
uniform float uLocalTone;

float ltLuma(vec2 uv, float lod) {
    return dot(tone(textureLod(uSrc, clamp(uv, vec2(0.0), vec2(1.0)), lod).rgb), LUMA);
}

vec3 localTone(vec3 c, vec2 uv) {
    // Edge-aware base: 3x3 coarse taps weighted by their likeness to a fine centre, so edges do not halo.
    float centre = ltLuma(uv, lodFor(0.006));
    float lod = lodFor(0.03);
    vec2 st = vec2(0.04 * uShort) / uSrcSize;
    float sum = 0.0;
    float wsum = 0.0;
    for (int j = -1; j <= 1; j++) {
        for (int i = -1; i <= 1; i++) {
            float l = ltLuma(uv + vec2(float(i), float(j)) * st, lod);
            float d = l - centre;
            float w = exp(-d * d / (2.0 * 0.1 * 0.1));
            sum += w * l;
            wsum += w;
        }
    }
    float b = clamp(sum / max(wsum, 1e-6), 1e-3, 1.0);
    float k = 12.0 * uLocalTone;
    float g = clamp((log(1.0 + k * b) / log(1.0 + k)) / b, 1.0, 1.0 + 3.0 * uLocalTone);
    return clamp(c * g, 0.0, 1.0);
}
// <<< local tone block

void main() {
    // o: output coordinate, origin top-left.
    vec2 o = stretchOut(vec2(vUv.x, uOffscreen ? vUv.y : 1.0 - vUv.y));
    vec2 uv = canvasToSrc((uCropMin + o * uCropSize) * uCanvasSize);
    if (any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    // After the outside-image test, so the black fill of a rotated canvas is not pulled into the picture.
    uv = warpUv(uv);

    vec3 c = lensTone(hairFx(beautyFx(bokehFx(liveBeauty(textureLod(uSrc, uv, 0.0).rgb, uv), uv, o), uv), uv), uv);

    if (uTexture != 0.0 || uClarity != 0.0 || uStructure != 0.0 || uDehaze != 0.0) {
        vec3 fine = textureLod(uSrc, uv, lodFor(0.004)).rgb;
        vec3 mid = textureLod(uSrc, uv, lodFor(0.02)).rgb;
        vec3 coarse = textureLod(uSrc, uv, lodFor(0.08)).rgb;
        if (uDehaze > 0.0) {
            // Haze estimate from the blurred dark channel; airlight assumed white.
            float haze = 0.85 * uDehaze * min(coarse.r, min(coarse.g, coarse.b));
            c = clamp((c - haze) / max(1.0 - haze, 0.25), 0.0, 1.0);
        } else if (uDehaze < 0.0) {
            c = mix(c, vec3(0.82), -uDehaze * 0.5);
        }
        float l0 = dot(c, LUMA);
        float dFine = l0 - dot(fine, LUMA);
        float dMid = l0 - dot(mid, LUMA);
        float dCoarse = l0 - dot(coarse, LUMA);
        // Soft-limit the coarse band so strong edges do not grow halos.
        dCoarse = dCoarse / (1.0 + 4.0 * abs(dCoarse));
        float midtone = 1.0 - abs(2.0 * l0 - 1.0) * 0.6;
        c = clamp(c + (dFine * uTexture * 1.6 + dMid * uClarity * midtone + dCoarse * uStructure * 1.2) * gBokehKeep * gBeautyKeep, 0.0, 1.0);
    }

    if (uSharpen > 0.0) {
        vec2 px = 1.0 / uSrcSize;
        vec3 blur = (textureLod(uSrc, uv + vec2(px.x, 0.0), 0.0).rgb + textureLod(uSrc, uv - vec2(px.x, 0.0), 0.0).rgb +
                     textureLod(uSrc, uv + vec2(0.0, px.y), 0.0).rgb + textureLod(uSrc, uv - vec2(0.0, px.y), 0.0).rgb) * 0.25;
        c = clamp(c + (c - blur) * uSharpen * 1.5 * gBokehKeep * gBeautyKeep, 0.0, 1.0);
    }

    // Makeup after the detail passes, which would otherwise sharpen the painted colour a second time.
    c = makeupFx(c, uv);

    // Cover-up brush: runs after the detail passes (they would re-add the hidden detail) and before every colour step.
    if (uUseMosaic) {
        float m = texture(uMask, uv).r;
        if (m > 0.0) {
            vec3 cover;
            if (uMosaicStyle == 0) {
                // Square cells in source pixels: cell count per axis = size in px / cell px.
                vec2 cells = max(uSrcSize / max(uMosaicSize * uShort, 1.0), vec2(1.0));
                vec2 cellIdx = min(floor(uv * cells), cells - vec2(1.0));
                cover = textureLod(uSrc, (cellIdx + 0.5) / cells, 0.0).rgb;
            } else {
                cover = textureLod(uSrc, uv, lodFor(uMosaicSize)).rgb;
            }
            c = mix(c, cover, smoothstep(0.35, 0.65, m));
        }
    }

    // Flash lights the scene before exposure and tone, like real light would.
    c = flashFx(c, uv);
    c = tone(c);
    // Light: lifts shadows and midtones while protecting highlights (and the reverse).
    if (uLight > 0.0) c = 1.0 - pow(1.0 - c, vec3(1.0 + 1.5 * uLight));
    else if (uLight < 0.0) c = pow(c, vec3(1.0 - uLight));
    c = clamp((c - 0.5) * (1.0 + uContrast) + 0.5, 0.0, 1.0);
    if (uLocalTone > 0.0) c = localTone(c, uv);

    float L = dot(c, LUMA);
    if (uShadows != 0.0 || uHighlights != 0.0) {
        // Local weighting: use the blurred, toned neighbourhood so large dark/bright areas drive the masks.
        float Lw = dot(tone(textureLod(uSrc, uv, lodFor(0.04)).rgb), LUMA);
        c += uShadows * 0.35 * (1.0 - smoothstep(0.0, 0.5, Lw));
        c += uHighlights * 0.35 * smoothstep(0.5, 1.0, Lw);
        c = clamp(c, 0.0, 1.0);
    }

    if (uLocalCount > 0) c = applyLocal(c, uv);
    if (uRegionN > 0) gSubjectW = textureLod(uCutoutMask, uv, 0.0).r;
    c = regionFx(c, uv, o);

    if (uUseHsl) c = applyHsl(c);
    if (uSelActive) c = applySelective(c);

    L = dot(c, LUMA);
    float sat = max(c.r, max(c.g, c.b)) - min(c.r, min(c.g, c.b));
    c = mix(vec3(L), c, 1.0 + uVibrance * (1.0 - sat));
    c = clamp(mix(vec3(L), c, 1.0 + uSaturation), 0.0, 1.0);

    if (uUseSplit) {
        float sl = dot(c, LUMA);
        float pivot = 0.5 + 0.3 * uSplitBalance;
        float ws = 1.0 - smoothstep(0.0, pivot + 0.15, sl);
        float wh = smoothstep(pivot - 0.15, 1.0, sl);
        vec3 sc = hsv2rgb(vec3(uSplitHue.x, 1.0, 1.0));
        vec3 hc = hsv2rgb(vec3(uSplitHue.y, 1.0, 1.0));
        c += (sc - dot(sc, LUMA)) * ws * uSplitAmount.x * 0.3 + (hc - dot(hc, LUMA)) * wh * uSplitAmount.y * 0.3;
        c = clamp(c, 0.0, 1.0);
    }
    c = wheelFx(c);

    if (uUseCurve) {
        vec3 t = c * (255.0 / 256.0) + 0.5 / 256.0;
        c = vec3(texture(uCurve, vec2(t.r, 0.5)).r, texture(uCurve, vec2(t.g, 0.5)).g, texture(uCurve, vec2(t.b, 0.5)).b);
    }

    if (uUseLut) {
        // Regions scale the filter strength; above 1 it extrapolates, so clamp. With no regions k == uLutMix: unchanged.
        float k = uRegionN > 0 ? uLutMix * regionFilterScale(uv) : uLutMix;
        vec3 lc = sampleLut(c);
        c = k > 1.0 ? clamp(c + (lc - c) * k, 0.0, 1.0) : mix(c, lc, k);
    }

    c = c * (1.0 - 0.2 * uFade) + 0.15 * uFade;

    c = lightFx(c, o, uv);

    if (uEffect != 0) {
        vec2 effPx = uCropSize * uCanvasSize;
        c = mix(c, clamp(artEffect(c, o, effPx), 0.0, 1.0), uEffectMix);
    }

    if (uGrain > 0.0) {
        // Grain cells are sized against the short side of the output, so the pattern
        // is the same in the preview and in the export.
        vec2 outPx = uCropSize * uCanvasSize;
        vec2 cell = floor(o * outPx / min(outPx.x, outPx.y) * 700.0);
        float n = hash(cell) + hash(cell + 17.0) - 1.0;
        float gl = dot(c, LUMA);
        c += n * uGrain * 0.2 * (1.0 - 0.6 * abs(2.0 * gl - 1.0));
    }

    // Vignette shape: roundness -1 rectangle, 0 ellipse following the frame, 1 true circle.
    vec2 vp = (o - 0.5) * 2.0;
    vec2 vOut = uCropSize * uCanvasSize;
    float vAspect = vOut.x / vOut.y;
    vec2 vq = vAspect >= 1.0 ? vec2(vp.x * vAspect, vp.y) : vec2(vp.x, vp.y / vAspect);
    float rEllipse = length(vp) * 0.707; // equals the old length(o - 0.5) * 1.414
    // 6-norm: a rounded rectangle without the diagonal creases of max(|x|, |y|).
    vec2 vp3 = vp * vp * vp;
    float rRect = pow(dot(vp3, vp3), 1.0 / 6.0);
    float rCircle = length(vq) / 1.414;
    float r = uVigRound < 0.0 ? mix(rEllipse, rRect, -uVigRound) : mix(rEllipse, rCircle, uVigRound);
    c *= 1.0 - uVignette * smoothstep(0.35 - 0.25 * uVigFeather, 1.0, r);

    fragColor = cutoutFx(clamp(c, 0.0, 1.0), uv, o);
}
"""
}
