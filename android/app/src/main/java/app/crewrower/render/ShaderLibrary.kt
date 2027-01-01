package app.crewrower.render

import android.opengl.GLES30
import android.util.Log

/**
 * GLSL ES 3.0 shaders for the alpine sky dome, crisp sunlit flat-shaded low-poly terrain
 * & hero boat/rower, reflective Fresnel fjord water with shoreline foam & V-wake,
 * animated cascading waterfalls, and luminous holographic family ghost shells.
 *
 * Uses matching `highp float` precision across vertex and fragment stages so strict
 * mobile GLSL ES 3.00 linkers (including PowerVR) link every uniform cleanly.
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
            float t = smoothstep(0.32, 0.98, vUv.y);
            vec3 sky = mix(uHorizon, uZenith, pow(t, 0.82));
            // Soft misty alpine horizon band
            float horizonBand = exp(-abs(vUv.y - 0.44) * 9.0) * 0.32;
            sky = mix(sky, mix(uHorizon, vec3(0.95, 0.98, 1.0), 0.55), horizonBand);
            // Soft sunlit atmospheric scatter (gentle, never a harsh sticker disc)
            vec2 sunPos = vec2(0.54, 0.68);
            float d = length((vUv - sunPos) * vec2(1.77, 1.0));
            float halo = exp(-d * 3.8) * 0.45;
            float core = exp(-d * 18.0) * 0.45;
            sky = mix(sky, uSunColor, clamp(halo + core, 0.0, 0.85));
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

            // Crisp sunlit low-poly key light + cool alpine shadow fill
            float ndl = max(dot(n, l), 0.0);
            float backBounce = max(dot(n, normalize(vec3(-l.x, 0.25, -l.z))), 0.0) * 0.16;
            float hemi = clamp(n.y * 0.5 + 0.5, 0.0, 1.0);
            vec3 skyAmb = mix(vec3(0.26, 0.34, 0.44), vec3(0.56, 0.65, 0.74), hemi);
            vec3 lit = vColor * (skyAmb + uSunColor * (ndl * 0.88 + backBounce));

            // Subtle grazing rim lift so faceted peaks & rower silhouette pop
            float rim = pow(1.0 - max(dot(n, viewDir), 0.0), 3.2) * 0.12;
            lit += uSunColor * rim * hemi;

            // Smooth atmospheric perspective haze into the fjord valley
            float dist = length(vWorldPos - uCamPos);
            float fog = 1.0 - exp(-pow(dist * uFogDensity, 1.55));
            vec3 finalColor = mix(lit, uFogColor, clamp(fog, 0.0, 0.94));
            fragColor = vec4(finalColor, 1.0);
        }
    """.trimIndent()

    /**
     * Reflective low-poly fjord water.
     * Uses `aNormal.x` as normalized shoreline proximity [0=center..1=bank] and
     * `aNormal.y` as rapids intensity [0..1], preserving the standard 9-float VBO stride.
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
            float shoreDamp = 1.0 - clamp(aNormal.x * 0.55, 0.0, 0.55);
            float boatDamp = smoothstep(0.9, 3.6, length(aPos.xz - uBoatPos.xz));
            float w = (sin(aPos.z * 0.28 + uTime * uFlowSpeed * 2.2 + aPos.x * 0.34) * uWaveHeight
                    + cos(aPos.x * 0.58 - aPos.z * 0.19 - uTime * uFlowSpeed * 1.6) * (uWaveHeight * 0.52)) * shoreDamp * boatDamp;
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
        void main() {
            // Boat-local coordinates: +fwd toward bow, side >= 0 lateral distance
            vec2 rel = vWorldPos.xz - uBoatPos.xz;
            float fwd = dot(rel, uBoatDir);
            float side = abs(rel.x * (-uBoatDir.y) + rel.y * uBoatDir.x);

            // Cut out exact sleek racing-shell footprint so zero water ever clips into the cockpit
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

            // Faceted wave normal + subtle procedural cross-chop ripples
            vec3 dx = dFdx(vWorldPos);
            vec3 dy = dFdy(vWorldPos);
            vec3 n = normalize(cross(dx, dy));
            if (n.y < 0.0) n = -n;

            float r1 = sin(vWorldPos.z * 1.35 + vWorldPos.x * 0.75 + uTime * 2.6);
            float r2 = cos(vWorldPos.z * 2.15 - vWorldPos.x * 1.45 - uTime * 2.1);
            vec3 rippleN = normalize(vec3(n.x + r1 * 0.08, max(n.y, 0.72), n.z + r2 * 0.08));

            vec3 lightDir = normalize(vec3(0.32, 0.74, -0.58));
            vec3 viewDir = normalize(uCamPos - vWorldPos);

            // Fresnel sky reflection: vivid turquoise down close, sky-glaze toward horizon
            float ndv = clamp(dot(rippleN, viewDir), 0.0, 1.0);
            float fresnel = pow(1.0 - ndv, 3.0);
            float diff = max(dot(rippleN, lightDir), 0.0) * 0.42 + 0.62;

            vec3 halfVec = normalize(lightDir + viewDir);
            float spec = pow(max(dot(rippleN, halfVec), 0.0), 48.0) * 0.62;
            float glint = pow(max(dot(rippleN, halfVec), 0.0), 120.0) * 0.55;

            // V-shaped boat wake & feathered stern trail aligned with boat heading
            float behind = -fwd;
            float vCone = abs(side - max(0.0, behind + 4.0) * 0.25);
            float wake = smoothstep(0.62, 0.06, vCone) * smoothstep(-4.6, -1.2, behind) * smoothstep(18.0, 1.0, behind);
            float sternWash = smoothstep(0.75, 0.0, side) * smoothstep(0.8, 2.8, behind) * smoothstep(11.0, 2.8, behind) * 0.45;
            float wakeRipple = 0.55 + 0.45 * sin(behind * 3.6 - uTime * 8.0 + side * 2.2);

            // Animated shoreline lapping foam & whitewater rapids crests
            float shoreWave = 0.5 + 0.5 * sin(vWorldPos.z * 0.9 - uTime * 3.2);
            float shoreFoam = smoothstep(0.84, 0.98, vShore + shoreWave * 0.04) * 0.52;
            float rapidsFoam = vRapids * smoothstep(0.06, 0.22, vWave + r1 * 0.08) * 0.58;
            float crestFoam = smoothstep(0.16, 0.30, vWave) * 0.14;

            float foamMask = clamp((wake * wakeRipple + sternWash) * uWakeStrength + shoreFoam + rapidsFoam + crestFoam, 0.0, 0.88);

            vec3 deepCol = vColor * diff;
            vec3 skyReflect = mix(uFogColor, vec3(0.76, 0.92, 0.98), 0.42);
            vec3 waterCol = mix(deepCol, skyReflect, fresnel * 0.52) + uSunColor * (spec + glint);
            waterCol = mix(waterCol, uFoamColor, foamMask);

            float dist = length(vWorldPos - uCamPos);
            float fog = 1.0 - exp(-pow(dist * uFogDensity, 1.55));
            fragColor = vec4(mix(waterCol, uFogColor, clamp(fog, 0.0, 0.94)), 1.0);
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
            // Fast downward-streaming aerated whitewater ribbons
            float s1 = 0.5 + 0.5 * sin(vWorldPos.y * 1.35 + uTime * 10.0 + vWorldPos.x * 0.85);
            float s2 = 0.5 + 0.5 * sin(vWorldPos.y * 2.75 + uTime * 15.5 - vWorldPos.z * 0.95);
            float s3 = 0.5 + 0.5 * cos(vWorldPos.x * 1.8 + vWorldPos.z * 1.8 + uTime * 6.0);
            float cascadeFoam = smoothstep(0.36, 0.86, s1 * 0.55 + s2 * 0.30 + s3 * 0.15);
            // Churning mist plume at splash base
            float poolPulse = (0.72 + 0.28 * sin(uTime * 6.8 + vWorldPos.x * 0.7)) * smoothstep(3.8, 0.2, vWorldPos.y);
            vec3 col = mix(vColor * 0.92, uFoamColor, clamp(cascadeFoam * 0.76 + poolPulse * 0.88, 0.0, 0.96));
            float dist = length(vWorldPos - uCamPos);
            float fog = 1.0 - exp(-pow(dist * uFogDensity, 1.55));
            fragColor = vec4(mix(col, uFogColor, clamp(fog, 0.0, 0.94)), 1.0);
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
            float fresnel = pow(1.0 - abs(dot(normalize(vNormal), viewDir)), 2.0);
            float shimmer = 0.84 + 0.16 * sin(uTime * 3.8 + vWorldPos.y * 4.5);
            vec3 col = mix(vColor * 0.92, vec3(0.86, 0.99, 1.0), fresnel * 0.82) * shimmer;
            float alpha = clamp(0.34 + fresnel * 0.56, 0.30, 0.88);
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
