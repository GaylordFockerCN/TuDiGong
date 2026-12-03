#version 150

in vec2 vUv;
in vec4 vData;
in vec3 vViewPos;
in vec3 vViewNormal;

uniform float GameTime;
uniform vec4 ColorModulator;

out vec4 fragColor;

const float TWO_PI = 6.28318530718;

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

float hash31(vec3 p) {
    p = fract(p * vec3(443.8975, 397.2973, 491.1871));
    p += dot(p.zxy, p.yxz + 19.19);
    return fract(p.x * p.y * p.z);
}

float vnoise3(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float n000 = hash31(i + vec3(0.0, 0.0, 0.0));
    float n100 = hash31(i + vec3(1.0, 0.0, 0.0));
    float n010 = hash31(i + vec3(0.0, 1.0, 0.0));
    float n110 = hash31(i + vec3(1.0, 1.0, 0.0));
    float n001 = hash31(i + vec3(0.0, 0.0, 1.0));
    float n101 = hash31(i + vec3(1.0, 0.0, 1.0));
    float n011 = hash31(i + vec3(0.0, 1.0, 1.0));
    float n111 = hash31(i + vec3(1.0, 1.0, 1.0));
    float nx00 = mix(n000, n100, f.x);
    float nx10 = mix(n010, n110, f.x);
    float nx01 = mix(n001, n101, f.x);
    float nx11 = mix(n011, n111, f.x);
    return mix(mix(nx00, nx10, f.y), mix(nx01, nx11, f.y), f.z);
}

float fbm3(vec3 p) {
    float v = 0.0;
    float a = 0.54;
    for (int i = 0; i < 3; i++) {
        v += a * vnoise3(p);
        p = p * 2.02 + vec3(2.3, 5.7, 3.1);
        a *= 0.48;
    }
    return v;
}

void main() {
    // vData encoding (vertex color 0..1):
    //   r: seed
    //   g: mode (<0.125=trail smoke tube, <0.375=additive gold filament tube,
    //            <0.625=vortex smoke shell, <0.875=cloud puff billboard, >=0.875=additive 4-pt star spark)
    //   b: extra (spinDir for vortex shell, goldRim weight for cloud puff)
    //   a: opacity
    float seed = vData.r * 17.3;
    float mode = vData.g;
    float extra = vData.b;
    float opacity = vData.a * 1.05;
    float goldRatio = 0.68;
    float wispSharpness = 0.62;

    // GameTime wraps 0..1 per 24000 ticks (1200s)
    float t = GameTime * 1200.0;

    // MODE 4: Additive 4-point twinkling gold-leaf star spark (strict zero-at-boundary falloff)
    if (mode >= 0.875) {
        vec2 p = vUv * 2.0 - 1.0;
        float r2 = dot(p, p);
        if (r2 > 1.0) discard;
        float sparkSeed = vData.r * 23.1;
        float core = exp(-15.0 * r2);
        float rayX = exp(-44.0 * p.y * p.y) * exp(-5.0 * p.x * p.x);
        float rayY = exp(-44.0 * p.x * p.x) * exp(-5.0 * p.y * p.y);
        float star = clamp(core + (rayX + rayY) * 0.62, 0.0, 1.3);
        float rimZero = pow(max(0.0, 1.0 - r2), 1.8);
        float twinkle = 0.65 + 0.35 * sin(t * 6.5 + sparkSeed * 4.0);
        float a = clamp(star * rimZero * twinkle * opacity, 0.0, 1.0) * ColorModulator.a;
        if (a < 0.01) discard;
        vec3 col = mix(vec3(1.00, 0.78, 0.32), vec3(1.00, 0.98, 0.88), clamp(core * 1.4, 0.0, 1.0));
        fragColor = vec4(col * ColorModulator.rgb * a, a);
        return;
    }

    // MODE 3: Translucent soft cloud puff billboard (strict zero-at-boundary falloff)
    if (mode >= 0.625) {
        vec2 p = vUv * 2.0 - 1.0;
        float r2 = dot(p, p);
        if (r2 > 1.0) discard;
        float puffSeed = vData.r * 23.1;
        float n1 = vnoise(p * 2.3 + vec2(t * 0.28 + puffSeed, -t * 0.22));
        float n2 = vnoise(p * 4.8 - vec2(t * 0.35, puffSeed * 0.7));
        float n = n1 * 0.65 + n2 * 0.35;
        float rimZero = pow(max(0.0, 1.0 - r2), 2.3);
        float soft = rimZero * exp(-1.5 * r2) * smoothstep(0.14, 0.84, n + 0.26 * (1.0 - r2));
        float topLit = clamp(0.5 + p.y * 0.55 + (n - 0.5) * 0.4, 0.0, 1.0);
        vec3 underside = vec3(0.84, 0.90, 0.91);
        vec3 litCloud  = vec3(0.99, 0.96, 0.88);
        vec3 goldRim   = vec3(1.00, 0.84, 0.45);
        vec3 col = mix(underside, litCloud, topLit);
        col = mix(col, goldRim, clamp(topLit * extra * goldRatio * 0.65, 0.0, 0.75));
        float a = clamp(soft * opacity * 0.74, 0.0, 0.84) * ColorModulator.a;
        if (a < 0.008) discard;
        fragColor = vec4(col * ColorModulator.rgb, a);
        return;
    }

    float u = vUv.x;
    float ang = vUv.y * TWO_PI;
    bool isVortex = mode >= 0.375;
    bool isGoldTube = mode >= 0.125 && !isVortex;

    float headFade = smoothstep(0.0, isVortex ? 0.16 : 0.10, u);
    float tailFade = 1.0 - smoothstep(isVortex ? 0.58 : 0.68, 1.0, u);
    float ends = headFade * tailFade;
    if (ends < 0.002) discard;

    // Smooth volumetric rim fade using view-space surface normal vs view vector
    vec3 N = vViewNormal / max(length(vViewNormal), 1e-4);
    vec3 V = -vViewPos / max(length(vViewPos), 1e-4);
    float ndv = abs(dot(N, V));

    // MODE 1: Additive Luminous Liquid-Gold 3D Filament Tube
    if (isGoldTube) {
        float twistAng = ang + u * 5.0 - t * 1.4;
        vec3 np = vec3(u * 6.5 - t * 2.4 + seed, cos(twistAng) * 1.35, sin(twistAng) * 1.35);
        float streak = fbm3(np);
        float core = pow(ndv, 2.8);
        float halo = pow(ndv, 1.25) * 0.46;
        float surge = 0.62 + 0.38 * sin(u * 13.0 - t * 4.8 + seed);
        float pulse = exp(-10.0 * sq(fract(u * 0.85 - t * 0.40 + vData.r) - 0.5));
        float erode = smoothstep(0.08 + u * 0.36, 0.86, streak + 0.42);
        float lum = (core * (0.95 + 0.75 * pulse) + halo * (0.65 + 0.35 * streak)) * surge * erode;
        float a = clamp(lum * ends * opacity * (0.52 + goldRatio * 0.85), 0.0, 1.0) * ColorModulator.a;
        if (a < 0.006) discard;
        vec3 deepGold = vec3(0.94, 0.62, 0.18);
        vec3 brightGold = vec3(1.00, 0.86, 0.46);
        vec3 hotWhite = vec3(1.00, 0.98, 0.88);
        vec3 col = mix(deepGold, brightGold, clamp(ndv * 1.25, 0.0, 1.0));
        col = mix(col, hotWhite, clamp(core * 1.35 + pulse * 0.35, 0.0, 1.0));
        fragColor = vec4(col * ColorModulator.rgb * a, a);
        return;
    }

    // MODE 2: Translucent 3D Flared Summon Vortex Smoke Shell
    if (isVortex) {
        float spinDir = extra > 0.5 ? -1.0 : 1.0;
        float swirlAng = ang + (u * 5.2 - t * 1.35) * spinDir;
        vec3 baseCoord = vec3(
            cos(swirlAng) * (1.35 + wispSharpness * 0.45),
            sin(swirlAng) * (1.35 + wispSharpness * 0.45),
            u * (2.6 + wispSharpness * 1.2) - t * 0.95 * spinDir + seed
        );
        vec3 q = vec3(
            fbm3(baseCoord),
            fbm3(baseCoord + vec3(3.1, 1.7, 2.4)),
            fbm3(baseCoord + vec3(1.4, 4.8, 0.9))
        ) - 0.5;
        float curl = fbm3(baseCoord + (1.05 + wispSharpness * 0.65) * q);
        float band = 0.5 + 0.5 * sin(swirlAng * 2.0 + u * 6.5 + q.x * 4.5);
        float fine = fbm3(baseCoord * 1.85 + vec3(0.0, 0.0, -t * 0.8 * spinDir));
        float density = curl * 0.56 + fine * 0.34 + band * 0.24;
        float erode = smoothstep(0.32 + u * 0.26, 0.84, density);
        float volSoft = pow(ndv, 1.45);
        float goldStreak = smoothstep(0.60, 0.92, fine * 0.65 + band * 0.45) * goldRatio;
        vec3 coolPearl = vec3(0.87, 0.93, 0.93);
        vec3 warmIvory = vec3(0.99, 0.96, 0.89);
        vec3 champGold = vec3(0.99, 0.82, 0.42);
        vec3 col = mix(coolPearl, warmIvory, smoothstep(0.28, 0.78, curl));
        col = mix(col, champGold, clamp(goldStreak * 0.82, 0.0, 0.80));
        float alpha = clamp(erode * volSoft * ends * opacity * 0.78, 0.0, 0.86) * ColorModulator.a;
        if (alpha < 0.008) discard;
        fragColor = vec4(col * ColorModulator.rgb, alpha);
        return;
    }

    // MODE 0: Translucent Volumetric 3D Silk Smoke Trail Tube
    float twistAng = ang + u * 4.2 - t * 0.85;
    float radialFreq = 1.15 + wispSharpness * 0.55;
    vec3 p = vec3(
        u * (3.2 + wispSharpness * 1.5) - t * 1.15 + seed,
        cos(twistAng) * radialFreq,
        sin(twistAng) * radialFreq
    );
    vec3 q = vec3(
        fbm3(p),
        fbm3(p + vec3(4.1, 1.3, 2.7)),
        fbm3(p + vec3(1.9, 5.2, 0.6))
    ) - 0.5;
    float curl = fbm3(p + vec3(-t * 0.42, 0.0, 0.0) + (1.15 + wispSharpness * 0.65) * q);
    float fine = fbm3(vec3(u * 7.8 - t * 2.1 + seed * 0.7, cos(twistAng) * 2.3 + q.y * 1.9, sin(twistAng) * 2.3 + q.z * 1.9));
    float densityField = curl * 0.60 + fine * 0.48;
    float thresh = mix(0.26, 0.54, smoothstep(0.32, 1.0, u));
    float wisp = smoothstep(thresh, thresh + 0.42, densityField);
    float volSoft = pow(ndv, 1.55);
    float goldRim = smoothstep(0.56, 0.90, fine) * pow(ndv, 1.8) * goldRatio;
    vec3 coolPearl = vec3(0.87, 0.93, 0.93);
    vec3 warmIvory = vec3(0.99, 0.96, 0.89);
    vec3 champGold = vec3(0.99, 0.82, 0.44);
    vec3 col = mix(coolPearl, warmIvory, smoothstep(0.30, 0.82, curl * 0.68 + fine * 0.42));
    col = mix(col, champGold, clamp(goldRim * 0.85, 0.0, 0.80));
    float alpha = clamp(wisp * volSoft * ends * opacity * 0.72, 0.0, 0.84) * ColorModulator.a;
    if (alpha < 0.008) discard;
    fragColor = vec4(col * ColorModulator.rgb, alpha);
}
