#version 150

in vec2 vUv;
in vec4 vData;

uniform float GameTime;
uniform vec4 ColorModulator;

out vec4 fragColor;

float sq(float x) {
    return x * x;
}

float hash21(vec2 p) {
    p = fract(p * vec2(127.1, 311.7));
    p += dot(p, p + 34.53);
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
    vec2 p = vUv * 2.0 - 1.0;
    float r = length(p);
    if (r > 1.02) discard;

    float t = GameTime * 1200.0;
    float reveal = vData.r;
    float dirSign = vData.g > 0.5 ? -1.0 : 1.0;
    float pulsePhase = vData.b;
    float opacity = vData.a * 1.05;
    float goldRatio = 0.68;

    float unfurlMask = 1.0 - smoothstep(max(0.01, reveal - 0.18), reveal + 0.04, r);
    if (unfurlMask < 0.005) discard;

    float a = atan(p.y, p.x);

    // Crisp concentric gilded rings
    float ringOuter  = exp(-480.0 * sq(r - 0.92));
    float ringOuter2 = exp(-620.0 * sq(r - 0.87));
    float ringMid    = exp(-520.0 * sq(r - 0.72));
    float ringInner  = exp(-460.0 * sq(r - 0.45));
    float ringCore   = exp(-520.0 * sq(r - 0.24));

    // 24-Mountain Luo-Pan compass ticks
    float tickAngle = mod(a - t * 0.18 * dirSign + 6.2831853, 6.2831853);
    float tickWave = smoothstep(0.84, 0.97, abs(cos(tickAngle * 12.0)));
    float ticks = tickWave * smoothstep(0.865, 0.875, r) * (1.0 - smoothstep(0.915, 0.925, r)) * 0.72;

    // Cloud-scroll wave & 8 diamond knots
    float cloudA = a + t * 0.26 * dirSign;
    float cloudCurve = 0.79 + 0.036 * sin(cloudA * 8.0) * cos(cloudA * 4.0);
    float cloudRing = exp(-420.0 * sq(r - cloudCurve)) * 0.78;
    float knotWave = pow(max(0.0, cos(cloudA * 4.0)), 24.0);
    float knots = knotWave * exp(-220.0 * sq(r - 0.79)) * 0.95;

    // Rotating 8-fold Bagua trigrams
    float rotA = a + t * 0.34 * dirSign;
    float octF = mod(rotA + 6.2831853, 6.2831853) / (6.2831853 / 8.0);
    int oct = int(floor(octF));
    float f = fract(octF);
    float seg = smoothstep(0.14, 0.19, f) * (1.0 - smoothstep(0.81, 0.86, f));
    float yinGap = 1.0 - smoothstep(0.43, 0.46, f) * (1.0 - smoothstep(0.54, 0.57, f));

    float b0 = exp(-760.0 * sq(r - 0.64))  * seg * (((oct % 2) == 1) ? yinGap : 1.0);
    float b1 = exp(-760.0 * sq(r - 0.575)) * seg * ((((oct / 2) % 2) == 1) ? yinGap : 1.0);
    float b2 = exp(-760.0 * sq(r - 0.51))  * seg * ((((oct / 4) % 2) == 1) ? yinGap : 1.0);
    float trigrams = (b0 + b1 + b2) * 1.15;

    // Swirling spirit mist core
    float swirlA = a - r * 3.8 - t * 0.85 * dirSign;
    float mistN = vnoise(vec2(cos(swirlA), sin(swirlA)) * 2.4 + vec2(r * 3.0 - t * 0.5, t * 0.3));
    float centerGlow = exp(-4.8 * r * r) * (0.36 + 0.44 * mistN);

    // Expanding shockwave pulse
    float shock = exp(-140.0 * sq(r - pulsePhase * 0.95)) * (1.0 - pulsePhase) * 0.85;

    float lineWork = clamp(ringOuter + ringOuter2 * 0.65 + ringMid * 0.85 + ringInner * 0.8 + ringCore * 0.55 + ticks + cloudRing + knots + trigrams + shock, 0.0, 1.4);
    float inkShadow = exp(-6.5 * sq(r - 0.60)) * 0.25 + exp(-3.5 * r * r) * 0.20;

    vec3 warmGold = vec3(0.98, 0.81, 0.38);
    vec3 ivoryHot = vec3(1.00, 0.97, 0.86);
    vec3 jadeTint = vec3(0.76, 0.93, 0.88);

    vec3 col = mix(jadeTint, warmGold, clamp(0.45 + goldRatio * 0.55, 0.0, 1.0));
    col = mix(col, ivoryHot, clamp(lineWork * 0.65 + shock, 0.0, 1.0));
    col = mix(vec3(0.12, 0.09, 0.06), col, clamp((lineWork * 1.3 + centerGlow) * 1.15, 0.0, 1.0));

    float edgeFade = 1.0 - smoothstep(0.90, 1.0, r);
    float totalAlpha = clamp((lineWork * 0.92 + centerGlow * 0.52 + inkShadow * 0.35) * edgeFade * unfurlMask * opacity, 0.0, 1.0) * ColorModulator.a;
    if (totalAlpha < 0.008) discard;
    fragColor = vec4(col * ColorModulator.rgb, totalAlpha);
}
