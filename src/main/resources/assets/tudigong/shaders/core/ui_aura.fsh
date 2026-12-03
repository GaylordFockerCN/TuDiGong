#version 150

in vec2 vUv;
in vec4 vColor;

uniform float GameTime;
uniform vec4 ColorModulator;

out vec4 fragColor;

float sq(float x) {
    return x * x;
}

float hash21(vec2 p) {
    p = fract(p * vec2(127.1, 311.7));
    p += dot(p, p + 34.5);
    return fract(p.x * p.y);
}

float vnoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0));
    float d = hash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

void main() {
    float t = GameTime * 1200.0;
    bool darkTheme = vColor.r > 0.5;

    // Mode 2 (vColor.b >= 0.66): Animated diagonal golden shimmer sweep for hovered choice ribbons & buttons
    if (vColor.b >= 0.66) {
        float sweepPos = fract(t * 0.42) * 2.2 - 0.6;
        float diag = vUv.x * 1.15 - vUv.y * 0.35;
        float sheen = exp(-28.0 * sq(diag - sweepPos));
        float centerY = max(0.001, 1.0 - abs(vUv.y * 2.0 - 1.0));
        float edgeGlow = pow(centerY, 0.35) * 0.16;
        float rightEdge = smoothstep(0.72, 1.0, vUv.x) * 0.32;
        float a = clamp((sheen * 0.42 + edgeGlow + rightEdge) * vColor.a, 0.0, 1.0) * ColorModulator.a;
        vec3 col = mix(vec3(0.96, 0.83, 0.52), vec3(1.0, 0.95, 0.80), sheen);
        fragColor = vec4(col * ColorModulator.rgb, a);
        return;
    }

    // Mode 1 (0.33 <= vColor.b < 0.66): Dialogue lower-veil drifting ink mist + floating golden motes
    if (vColor.b >= 0.33) {
        vec2 p1 = vec2(vUv.x * 4.2 - t * 0.065, vUv.y * 2.2 + sin(t * 0.14) * 0.08);
        vec2 p2 = vec2(vUv.x * 7.8 + t * 0.045, vUv.y * 3.8 - t * 0.035);
        float mist = vnoise(p1) * 0.64 + vnoise(p2) * 0.36;
        float vertMask = smoothstep(0.0, 0.32, vUv.y) * (1.0 - smoothstep(0.82, 1.0, vUv.y));
        float wisp = smoothstep(0.36, 0.88, mist) * vertMask;

        // Procedural drifting golden-leaf motes rising gently across the veil
        vec2 gridUv = vec2(vUv.x * 26.0 - t * 0.18, vUv.y * 5.2 + t * 0.22);
        vec2 cell = floor(gridUv);
        vec2 local = fract(gridUv);
        float rnd = hash21(cell);
        float mote = 0.0;
        if (rnd > 0.72) {
            vec2 center = vec2(0.25 + 0.5 * hash21(cell + 13.7), 0.25 + 0.5 * hash21(cell + 29.3));
            vec2 d = local - center;
            d.x *= 3.6;
            float r2 = dot(d, d);
            float twinkle = 0.45 + 0.55 * sin(t * 2.8 + rnd * 40.0);
            mote = exp(-32.0 * r2) * twinkle * smoothstep(0.05, 0.35, vUv.y);
        }

        vec3 mistCol = darkTheme ? vec3(0.92, 0.82, 0.60) : vec3(0.26, 0.48, 0.42);
        vec3 moteCol = darkTheme ? vec3(0.98, 0.86, 0.56) : vec3(0.68, 0.46, 0.18);
        float mistAlpha = wisp * (darkTheme ? 0.18 : 0.12);
        float moteAlpha = mote * (darkTheme ? 0.65 : 0.42);
        float totalA = clamp((mistAlpha + moteAlpha) * vColor.a, 0.0, 1.0) * ColorModulator.a;
        vec3 col = mix(mistCol, moteCol, clamp(moteAlpha / max(mistAlpha + moteAlpha, 0.001), 0.0, 1.0));
        fragColor = vec4(col * ColorModulator.rgb, totalA);
        return;
    }

    // Mode 0 (vColor.b < 0.33): Subtle drifting ink-mist inside ancient Chinese ledger panels
    vec2 p1 = vec2(vUv.x * 3.2 - t * 0.055, vUv.y * 2.4 + sin(t * 0.12) * 0.08);
    vec2 p2 = vec2(vUv.x * 6.0 + t * 0.04,  vUv.y * 4.2 - t * 0.03);
    float mist = vnoise(p1) * 0.65 + vnoise(p2) * 0.35;

    float topGlow = exp(-sq(vUv.y * 2.6)) * exp(-sq((vUv.x - 0.5) * 1.4));
    float mistBand = smoothstep(0.32, 0.88, mist) * smoothstep(0.0, 0.25, vUv.y) * (1.0 - smoothstep(0.75, 1.0, vUv.y));

    vec3 baseCol = darkTheme ? vec3(0.94, 0.88, 0.74) : vec3(0.24, 0.48, 0.42);
    vec3 glowCol = darkTheme ? vec3(0.96, 0.80, 0.48) : vec3(0.66, 0.48, 0.20);
    vec3 col = mix(baseCol, glowCol, clamp(topGlow * 0.85, 0.0, 1.0));
    float scale = darkTheme ? 1.0 : 0.62;
    float alpha = clamp((mistBand * 0.22 + topGlow * 0.18) * scale * vColor.a, 0.0, 1.0) * ColorModulator.a;
    fragColor = vec4(col * ColorModulator.rgb, alpha);
}
