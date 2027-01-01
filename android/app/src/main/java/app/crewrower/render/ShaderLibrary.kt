package app.crewrower.render

import android.opengl.GLES30
import android.util.Log

/**
 * GLSL ES 3.0 shaders crafted to match the luminous Regatta Cockpit concept art:
 * - Clean airy alpine sky gradient with soft sunlit horizon haze
 * - Crisp sunlit low-poly terrain & athletic hero boat/rower with warm key & cool alpine fill
 * - Organic FBM-rippled emerald-turquoise Fresnel water (zero zebra stripes!), subtle mountain
 *   reflection tint, exact teardrop hull cutout, heading-aligned V-wake, and oar-blade splash rings
 * - Luminous cascading twin waterfalls with billowing mist plumes
 * - Glowing cyan holographic family ghost shells
 */
object ShaderLibrary {
    private const val TAG = "ShaderLibrary"

    val SKY_VERTEX = """
        #version 300 es
        precision highp float;
        layout(location = 0) in vec2 aPos;
        out vec2 vUv;
        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.9999, 1.0);
        }
    """.trimIndent()

    val SKY_FRAGMENT = """
        #version 300 es
        precision highp float;
        in vec2 vUv;
        uniform vec3 uZenith;
        uniform vec3 uHorizon;
        uniform vec3 uSunColor;
        out vec4 fragColor;
        void main() {
            float t = smoothstep(0.36, 0.98, vUv.y);
            vec3 sky = mix(uHorizon, uZenith, pow(t, 0.78));
            // Luminous alpine glacial mist band at the horizon
            float mistBand = exp(-abs(vUv.y - 0.46) * 7.5) * 0.38;
            sky = mix(sky, mix(uHorizon, vec3(0.96, 0.99, 1.0), 0.65), mistBand);
            // Soft upper-left/center sunlit atmospheric scatter (clean & airy, no sticker disc)
            vec2 sunPos = vec2(0.42, 0.78);
            float d = length((vUv - sunPos) * vec2(1.55, 1.0));
            float scatter = exp(-d * 2.6) * 0.32;
            sky = mix(sky, uSunColor, clamp(scatter, 0.0, 0.55));
            fragColor = vec4(sky, 1.0);
        }
    """.trimIndent()

    val LOWPOLY_VERTEX = """
        #version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec3 aColor;
        uniform mat4 uMvp;
        uniform mat4 uModel;
        out vec3 vNormal;
        out vec3 vColor;
        out vec3 vWorldPos;
        void main() {
            vec4 worldPos = uModel * vec4(aPos, 1.0);
            vWorldPos = worldPos.xyz;
            vNormal = normalize(mat3(uModel) * aNormal);
            vColor = aColor;
            gl_Position = uMvp * vec4(aPos, 1.0);
        }
    """.trimIndent()

    val LOWPOLY_FRAGMENT = """
        #version 300 es
        precision highp float;
        in vec3 vNormal;
        in vec3 vColor;
        in vec3 vWorldPos;
        uniform vec3 uLightDir;
        uniform vec3 uSunColor;
        uniform vec3 uFogColor;
        uniform float uFogDensity;
        uniform vec3 uCamPos;
        out vec4 fragColor;
        void main() {
            vec3 n = normalize(vNormal);
            vec3 l = normalize(uLightDir);
            vec3 viewDir = normalize(uCamPos - vWorldPos);

            // Crisp sunlit alpine key light + cool glacial sky fill + warm bounce
            float ndl = max(dot(n, l), 0.0);
            float backBounce = max(dot(n, normalize(vec3(-l.x, 0.22, -l.z))), 0.0) * 0.18;
            float hemi = clamp(n.y * 0.5 + 0.5, 0.0, 1.0);
            vec3 skyAmb = mix(vec3(0.30, 0.38, 0.48), vec3(0.60, 0.70, 0.80), hemi);
            vec3 lit = vColor * (skyAmb + uSunColor * (ndl * 0.90 + backBounce));

            // Crisp sunlit rim highlight so snow ridges & rower muscles read cleanly
            float rim = pow(1.0 - max(dot(n, viewDir), 0.0), 3.0) * 0.14;
            lit += uSunColor * rim * hemi;

            // Smooth aerial perspective fog (distant peaks fade softly into misty pale blue)
            float dist = length(vWorldPos - uCamPos);
            float fog = 1.0 - exp(-pow(dist * uFogDensity, 1.5));
            vec3 finalColor = mix(lit, uFogColor, clamp(fog, 0.0, 0.92));
            fragColor = vec4(finalColor, 1.0);
        }
    """.trimIndent()

    /**
     * Reflective emerald-turquoise fjord water.
     * `aNormal.x` = shore proximity [0..1], `aNormal.y` = rapids factor [0..1].
     */
    val WATER_VERTEX = """
        #version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec3 aColor;
        uniform mat4 uMvp;
        uniform float uTime;
        uniform float uFlowSpeed;
        uniform float uWaveHeight;
        uniform vec3 uBoatPos;
        out vec3 vColor;
        out vec3 vWorldPos;
        out float vWave;
        out float vShore;
        out float vRapids;
        void main() {
            float shoreDamp = 1.0 - clamp(aNormal.x * 0.60, 0.0, 0.60);
            float boatDamp = smoothstep(0.95, 3.8, length(aPos.xz - uBoatPos.xz));
            float w = (sin(aPos.z * 0.22 + uTime * uFlowSpeed * 1.9 + aPos.x * 0.29) * uWaveHeight
                    + cos(aPos.x * 0.44 - aPos.z * 0.17 - uTime * uFlowSpeed * 1.4) * (uWaveHeight * 0.48)) * shoreDamp * boatDamp;
            vec3 p = vec3(aPos.x, aPos.y + w, aPos.z);
            vWorldPos = p;
            vColor = aColor;
            vWave = w;
            vShore = clamp(aNormal.x, 0.0, 1.0);
            vRapids = clamp(aNormal.y, 0.0, 1.0);
            gl_Position = uMvp * vec4(p, 1.0);
        }
    """.trimIndent()

    val WATER_FRAGMENT = """
        #version 300 es
        precision highp float;
        in vec3 vColor;
        in vec3 vWorldPos;
        in float vWave;
        in float vShore;
        in float vRapids;
        uniform vec3 uFoamColor;
        uniform vec3 uSunColor;
        uniform vec3 uFogColor;
        uniform float uFogDensity;
        uniform vec3 uCamPos;
        uniform vec3 uBoatPos;
        uniform vec2 uBoatDir;
        uniform float uWakeStrength;
        uniform float uTime;
        out vec4 fragColor;

        // Lightweight organic 2D value noise for natural rippled water (zero corrugated stripes!)
        float hash21(vec2 p) {
            p = fract(p * vec2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        float vnoise(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            vec2 u = f * f * (3.0 - 2.0 * f);
            float a = hash21(i);
            float b = hash21(i + vec2(1.0, 0.0));
            float c = hash21(i + vec2(0.0, 1.0));
            float d = hash21(i + vec2(1.0, 1.0));
            return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        float waterRipple(vec2 p, float t) {
            // Rotate & stretch UV slightly across river for crisp naturalistic wavelets
            vec2 p1 = vec2(p.x * 0.55 + p.y * 0.22, p.y * 1.15 - p.x * 0.18) + vec2(t * 0.35, t * 0.72);
            vec2 p2 = vec2(p.x * 1.10 - p.y * 0.45, p.y * 2.10 + p.x * 0.35) + vec2(-t * 0.48, t * 0.95);
            vec2 p3 = vec2(p.x * 2.25 + p.y * 0.80, p.y * 3.60 - p.x * 0.60) + vec2(t * 0.65, -t * 0.85);
            return vnoise(p1) * 0.52 + vnoise(p2) * 0.32 + vnoise(p3) * 0.16;
        }

        void main() {
            // Boat-local coordinates: +fwd toward bow, side >= 0 lateral distance
            vec2 rel = vWorldPos.xz - uBoatPos.xz;
            float fwd = dot(rel, uBoatDir);
            float side = abs(rel.x * (-uBoatDir.y) + rel.y * uBoatDir.x);

            // Cut out exact racing-shell footprint so zero water ever clips into the cockpit
            if (fwd > -2.85 && fwd < 4.82) {
                float hullHalfW;
                if (fwd < -1.95) {
                    hullHalfW = mix(0.14, 0.30, (fwd + 2.85) / 0.90);
                } else if (fwd < 0.0) {
                    hullHalfW = mix(0.30, 0.44, (fwd + 1.95) / 1.95);
                } else if (fwd < 2.0) {
                    hullHalfW = mix(0.44, 0.36, fwd / 2.0);
                } else {
                    hullHalfW = mix(0.36, 0.01, (fwd - 2.0) / 2.82);
                }
                if (side < hullHalfW) {
                    discard;
                }
            }

            // Organic FBM water normal perturbation (crisp ripples up close, glassy reflection far)
            float dist = length(vWorldPos - uCamPos);
            float detailFade = 1.0 - smoothstep(28.0, 140.0, dist);
            vec2 wp = vWorldPos.xz;
            float hC = waterRipple(wp, uTime);
            float hX = waterRipple(wp + vec2(0.28, 0.0), uTime);
            float hZ = waterRipple(wp + vec2(0.0, 0.28), uTime);
            vec3 rippleN = normalize(vec3((hC - hX) * 1.45 * detailFade, 1.0, (hC - hZ) * 1.85 * detailFade));

            vec3 lightDir = normalize(vec3(-0.30, 0.72, -0.62));
            vec3 viewDir = normalize(uCamPos - vWorldPos);

            // Rich Fresnel sky & alpine peak reflection
            float ndv = clamp(dot(rippleN, viewDir), 0.0, 1.0);
            float fresnel = pow(1.0 - ndv, 2.6);
            float diff = max(dot(rippleN, lightDir), 0.0) * 0.35 + 0.68;

            vec3 halfVec = normalize(lightDir + viewDir);
            float spec = pow(max(dot(rippleN, halfVec), 0.0), 42.0) * 0.55;
            float glint = pow(max(dot(rippleN, halfVec), 0.0), 130.0) * 0.70;

            // Subtle sunlit wave crest tint & deep emerald-turquoise troughs
            vec3 emeraldTint = mix(vColor * 0.82, vColor * 1.18, smoothstep(0.32, 0.72, hC));
            vec3 skyReflect = mix(uFogColor, vec3(0.84, 0.95, 0.99), 0.45);
            // Darken reflections slightly right near steep mountain banks for true fjord depth
            vec3 bankShadowReflect = mix(skyReflect, vec3(0.16, 0.36, 0.40), smoothstep(0.55, 0.96, vShore) * 0.55);
            vec3 waterCol = mix(emeraldTint * diff, bankShadowReflect, clamp(fresnel * 0.62, 0.0, 0.72));
            waterCol += uSunColor * (spec + glint * detailFade);

            // Crisp lacy V-wake, bow wave & oar-blade foam rings
            float behind = -fwd;
            float vCone = abs(side - max(0.0, behind + 4.3) * 0.24);
            float wake = smoothstep(0.55, 0.04, vCone) * smoothstep(-4.8, -1.4, behind) * smoothstep(20.0, 1.0, behind);
            float bowEdge = smoothstep(0.32, 0.02, abs(side - 0.38)) * smoothstep(1.2, 4.6, fwd) * smoothstep(5.0, 4.4, fwd) * 0.65;
            float oarDist = length(vec2(side - 2.65, fwd - 0.35));
            float oarRing = smoothstep(0.85, 0.15, oarDist) * smoothstep(0.38, 0.68, hC) * 0.62;
            float foamTex = smoothstep(0.36, 0.72, hC);

            // Shoreline lapping foam & whitewater rapids
            float shoreFoam = smoothstep(0.87, 0.99, vShore + (hC - 0.5) * 0.07) * 0.58;
            float rapidsFoam = vRapids * smoothstep(0.48, 0.76, hC + vWave) * 0.68;

            float foamMask = clamp(((wake * foamTex + bowEdge + oarRing) * uWakeStrength) + shoreFoam + rapidsFoam, 0.0, 0.88);
            waterCol = mix(waterCol, uFoamColor, foamMask);

            float fog = 1.0 - exp(-pow(dist * uFogDensity, 1.5));
            fragColor = vec4(mix(waterCol, uFogColor, clamp(fog, 0.0, 0.92)), 1.0);
        }
    """.trimIndent()

    val WATERFALL_FRAGMENT = """
        #version 300 es
        precision highp float;
        in vec3 vNormal;
        in vec3 vColor;
        in vec3 vWorldPos;
        uniform float uTime;
        uniform vec3 uFoamColor;
        uniform vec3 uFogColor;
        uniform float uFogDensity;
        uniform vec3 uCamPos;
        out vec4 fragColor;
        void main() {
            // Fast shimmering vertical whitewater ribbons + sunlit mist glow
            float s1 = 0.5 + 0.5 * sin(vWorldPos.y * 1.45 + uTime * 10.5 + vWorldPos.x * 0.85);
            float s2 = 0.5 + 0.5 * sin(vWorldPos.y * 2.95 + uTime * 16.0 - vWorldPos.z * 0.95);
            float s3 = 0.5 + 0.5 * cos(vWorldPos.x * 2.1 + vWorldPos.z * 1.7 + uTime * 6.5);
            float cascadeFoam = smoothstep(0.28, 0.82, s1 * 0.52 + s2 * 0.32 + s3 * 0.16);
            float poolPulse = (0.76 + 0.24 * sin(uTime * 6.5 + vWorldPos.x * 0.6)) * smoothstep(4.5, 0.2, vWorldPos.y);
            vec3 baseWater = mix(vec3(0.76, 0.92, 0.98), vec3(0.97, 0.99, 1.0), cascadeFoam * 0.78);
            vec3 col = mix(baseWater, uFoamColor, clamp(poolPulse * 0.92, 0.0, 0.96));
            float dist = length(vWorldPos - uCamPos);
            float fog = 1.0 - exp(-pow(dist * uFogDensity, 1.5));
            fragColor = vec4(mix(col, uFogColor, clamp(fog, 0.0, 0.90)), 1.0);
        }
    """.trimIndent()

    val GHOST_FRAGMENT = """
        #version 300 es
        precision highp float;
        in vec3 vNormal;
        in vec3 vColor;
        in vec3 vWorldPos;
        uniform vec3 uCamPos;
        uniform float uTime;
        out vec4 fragColor;
        void main() {
            vec3 viewDir = normalize(uCamPos - vWorldPos);
            float fresnel = pow(1.0 - abs(dot(normalize(vNormal), viewDir)), 1.8);
            float shimmer = 0.88 + 0.12 * sin(uTime * 4.0 + vWorldPos.y * 5.0);
            vec3 col = mix(vec3(0.18, 0.86, 0.96), vec3(0.90, 1.0, 1.0), fresnel * 0.85) * shimmer;
            float alpha = clamp(0.32 + fresnel * 0.62, 0.28, 0.92);
            fragColor = vec4(col, alpha);
        }
    """.trimIndent()

    fun linkProgram(vertSrc: String, fragSrc: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertSrc)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragSrc)
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        val status = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Program link failed: ${GLES30.glGetProgramInfoLog(prog)}")
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Shader compile failed: ${GLES30.glGetShaderInfoLog(shader)}")
        }
        return shader
    }
}
