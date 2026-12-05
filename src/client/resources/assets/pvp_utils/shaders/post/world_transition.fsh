#version 330

uniform sampler2D MainSampler;
uniform sampler2D MainDepthSampler;

layout(std140) uniform WorldTransitionUniforms {
    mat4 InverseViewProjection;
    vec4 CameraGrid;
    vec4 CameraFromOrigin;
    vec4 Wave;
    vec4 PreviousOrigin;
    vec4 Presentation;
};

in vec2 texCoord;
out vec4 fragColor;

float hashCell(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.x + p.y) * p.z);
}

float ringAt(vec3 position, float radius) {
    float distanceToOrigin = length(position * vec3(1.0, 1.15, 1.0));
    return min(0.9, 1.0 - exp(-distanceToOrigin / max(16.0, radius * 0.28)));
}

float restoreAt(float elapsed) {
    return smoothstep(0.74, 1.32, elapsed);
}

float buildAge(vec3 position, float radius, float elapsed) {
    return (elapsed - ringAt(position, radius) * 0.58) / 0.14;
}

vec3 worldPosition(vec2 uv, float depth) {
    vec4 position = InverseViewProjection * vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    return position.xyz / position.w;
}

void main() {
    vec3 original = texture(MainSampler, texCoord).rgb;
    float depth = texture(MainDepthSampler, texCoord).r;
    float elapsed = Wave.x;
    float mode = Wave.y;
    if (mode < 0.5) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    bool collapsing = mode < 1.5;
    float restore = collapsing ? 0.0 : restoreAt(elapsed);
    float hologram = collapsing ? smoothstep(0.0, 0.11, elapsed) : 1.0 - restore;
    if (collapsing && PreviousOrigin.w >= 0.0) {
        hologram = max(hologram, 1.0 - restoreAt(PreviousOrigin.w));
    }
    if (depth >= 0.999999) {
        fragColor = vec4(original * (1.0 - hologram), 1.0);
        return;
    }

    vec3 relativePosition = worldPosition(texCoord, depth);
    vec3 gridPosition = relativePosition + CameraGrid.xyz;
    vec3 normal = cross(dFdx(relativePosition), dFdy(relativePosition));
    normal /= max(length(normal), 0.000001);
    if (dot(normal, -relativePosition) < 0.0) normal = -normal;
    vec3 cell = floor(gridPosition - normal * 0.012);
    vec3 positionFromOrigin = relativePosition + CameraFromOrigin.xyz;
    float age;
    float visibility;
    float surfaceHologram;
    if (collapsing) {
        age = (elapsed - 0.04 - (1.0 - ringAt(positionFromOrigin, Wave.z)) * 0.30) / 0.14;
        visibility = 1.0 - smoothstep(0.35, 1.0, age);
        surfaceHologram = smoothstep(-0.65, 0.05, age);
        if (PreviousOrigin.w >= 0.0) {
            float previousAge = buildAge(positionFromOrigin + PreviousOrigin.xyz, Presentation.x, PreviousOrigin.w);
            visibility *= smoothstep(0.0, 0.55, previousAge);
            surfaceHologram = max(surfaceHologram, 1.0 - restoreAt(PreviousOrigin.w));
        }
    } else {
        age = buildAge(positionFromOrigin, Wave.z, elapsed);
        visibility = smoothstep(0.0, 0.55, age);
        surfaceHologram = hologram;
    }

    vec3 normalWeight = abs(normal);
    vec2 surfacePosition = normalWeight.y >= max(normalWeight.x, normalWeight.z) ? gridPosition.xz
            : normalWeight.x > normalWeight.z ? gridPosition.zy : gridPosition.xy;
    vec2 uv = fract(surfacePosition);
    float antialias = clamp(max(fwidth(surfacePosition.x), fwidth(surfacePosition.y)), 0.001, 0.12);

    float gridDistance = min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y));
    float grid = 1.0 - smoothstep(0.006, 0.006 + antialias * 0.7, gridDistance);
    vec2 starCell = floor(surfacePosition * 4.0);
    float starSeed = hashCell(vec3(mod(starCell, 4096.0), mod(dot(cell, vec3(1.0)), 1024.0)));
    vec2 starCenter = vec2(fract(starSeed * 13.37), fract(starSeed * 71.19)) * 0.6 + 0.2;
    vec2 starOffset = abs(fract(surfacePosition * 4.0) - starCenter);
    float starDistance = max(starOffset.x, starOffset.y);
    float stars = (1.0 - smoothstep(0.025, 0.025 + antialias * 3.0, starDistance)) * step(0.88, starSeed);
    stars *= 0.65 + 0.35 * sin(elapsed * 5.0 + starSeed * 64.0);

    float purple = 0.5 + 0.5 * sin(dot(gridPosition, vec3(0.17, 0.13, 0.19)));
    vec3 blue = vec3(0.075, 0.19, 0.46);
    vec3 violet = vec3(0.24, 0.10, 0.37);
    float shade = 0.72 + 0.28 * normalWeight.y;
    vec3 holographic = mix(blue, violet, purple) * shade + original * 0.12;
    holographic += vec3(0.24, 0.53, 0.78) * grid * 0.30;
    holographic += mix(vec3(0.5, 0.96, 1.0), vec3(0.86, 0.59, 1.0), starSeed) * stars * 0.85;

    float cyanBand = exp(-pow((age - 0.40) * 4.2, 2.0));
    float amberBand = exp(-pow((age - 0.70) * 6.0, 2.0));
    vec3 glow = vec3(0.08, 0.87, 1.0) * cyanBand * 1.10
            + vec3(1.0, 0.49, 0.045) * amberBand * 0.95;
    vec3 shaded = mix(original, holographic, surfaceHologram);
    shaded += glow * (0.65 + grid * 0.35) * surfaceHologram;
    fragColor = vec4(shaded * visibility, 1.0);
}
