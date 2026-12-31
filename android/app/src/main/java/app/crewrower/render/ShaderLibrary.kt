package app.crewrower.render

import android.opengl.GLES30
import android.util.Log

/**
 * Clean GLSL ES 3.0 shaders for the low-poly sky dome, sunlit flat-shaded terrain &
 * boats, flowing faceted river water with wake foam, and holographic family ghost boats.
 */
object ShaderLibrary {
    private const val TAG = "ShaderLibrary"

    val SKY_VERTEX = """
        #version 300 es
        layout(location = 0) in vec2 aPos;
        out vec2 vUv;
        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.9999, 1.0);
        }
    """.trimIndent()

    val SKY_FRAGMENT = """
        #version 300 es
        precision mediump float;
        in vec2 vUv;
        uniform vec3 uZenith;
        uniform vec3 uHorizon;
        uniform vec3 uSunColor;
        out vec4 fragColor;
        void main() {
            float t = smoothstep(0.28, 0.98, vUv.y);
            vec3 sky = mix(uHorizon, uZenith, t);
            vec2 sunPos = vec2(0.54, 0.64);
            float d = length((vUv - sunPos) * vec2(1.77, 1.0));
            float glow = exp(-d * 5.5) * 0.42 + smoothstep(0.08, 0.04, d) * 0.65;
            sky = mix(sky, uSunColor, clamp(glow, 0.0, 0.95));
            fragColor = vec4(sky, 1.0);
        }
    """.trimIndent()

    val LOWPOLY_VERTEX = """
        #version 300 es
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
        precision mediump float;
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
            float ndl = max(dot(n, normalize(uLightDir)), 0.0);
            float hemi = clamp(n.y * 0.5 + 0.5, 0.0, 1.0);
            vec3 ambient = mix(vec3(0.24, 0.30, 0.38), vec3(0.54, 0.60, 0.66), hemi);
            vec3 lit = vColor * (ambient + uSunColor * ndl * 0.85);
            float dist = length(vWorldPos - uCamPos);
            float fog = 1.0 - exp(-pow(dist * uFogDensity, 1.65));
            vec3 finalColor = mix(lit, uFogColor, clamp(fog, 0.0, 0.96));
            fragColor = vec4(finalColor, 1.0);
        }
    """.trimIndent()

    val WATER_VERTEX = """
        #version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec3 aColor;
        uniform mat4 uMvp;
        uniform float uTime;
        uniform float uFlowSpeed;
        uniform float uWaveHeight;
        out vec3 vColor;
        out vec3 vWorldPos;
        out float vWave;
        void main() {
            float w = sin(aPos.z * 0.24 + uTime * uFlowSpeed * 2.4 + aPos.x * 0.35) * uWaveHeight
                    + cos(aPos.x * 0.55 - uTime * uFlowSpeed * 1.7) * (uWaveHeight * 0.5);
            vec3 p = vec3(aPos.x, aPos.y + w, aPos.z);
            vWorldPos = p;
            vColor = aColor;
            vWave = w;
            gl_Position = uMvp * vec4(p, 1.0);
        }
    """.trimIndent()

    val WATER_FRAGMENT = """
        #version 300 es
        precision mediump float;
        in vec3 vColor;
        in vec3 vWorldPos;
        in float vWave;
        uniform vec3 uFoamColor;
        uniform vec3 uSunColor;
        uniform vec3 uFogColor;
        uniform float uFogDensity;
        uniform vec3 uCamPos;
        uniform vec3 uBoatPos;
        uniform float uWakeStrength;
        uniform float uTime;
        out vec4 fragColor;
        void main() {
            vec3 dx = dFdx(vWorldPos);
            vec3 dy = dFdy(vWorldPos);
            vec3 n = normalize(cross(dx, dy));
            vec3 lightDir = normalize(vec3(0.35, 0.78, -0.52));
            vec3 viewDir = normalize(uCamPos - vWorldPos);
            float diff = max(dot(n, lightDir), 0.0) * 0.55 + 0.55;
            vec3 halfVec = normalize(lightDir + viewDir);
            float spec = pow(max(dot(n, halfVec), 0.0), 36.0) * 0.55;

            // V-shaped boat wake & oar splash ripples behind the bow
            vec2 rel = vWorldPos.xz - uBoatPos.xz;
            float behind = rel.y; // +Z is behind the boat
            float vCone = abs(abs(rel.x) - max(0.0, behind + 3.2) * 0.28);
            float wake = smoothstep(0.65, 0.05, vCone) * smoothstep(-3.8, -1.0, behind) * smoothstep(14.0, 1.5, behind);
            float ripple = 0.5 + 0.5 * sin(behind * 3.8 - uTime * 9.0);
            float foamMask = clamp(wake * ripple * uWakeStrength + smoothstep(0.14, 0.30, vWave) * 0.22, 0.0, 0.9);

            vec3 waterCol = vColor * diff + uSunColor * spec;
            waterCol = mix(waterCol, uFoamColor, foamMask);

            float dist = length(vWorldPos - uCamPos);
            float fog = 1.0 - exp(-pow(dist * uFogDensity, 1.65));
            fragColor = vec4(mix(waterCol, uFogColor, clamp(fog, 0.0, 0.96)), 1.0);
        }
    """.trimIndent()

    val WATERFALL_FRAGMENT = """
        #version 300 es
        precision mediump float;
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
            // Scroll bright foam streaks rapidly downward along world Y
            float streak1 = 0.5 + 0.5 * sin(vWorldPos.y * 1.45 + uTime * 9.5 + vWorldPos.x * 0.8);
            float streak2 = 0.5 + 0.5 * sin(vWorldPos.y * 2.6 + uTime * 14.0 - vWorldPos.z * 0.9);
            float cascadeFoam = smoothstep(0.42, 0.88, streak1 * 0.65 + streak2 * 0.35);
            // Extra churning mist at splash pool base
            float poolPulse = (0.7 + 0.3 * sin(uTime * 7.0 + vWorldPos.x)) * smoothstep(3.2, 0.2, vWorldPos.y);
            vec3 col = mix(vColor * 0.92, uFoamColor, clamp(cascadeFoam * 0.72 + poolPulse * 0.85, 0.0, 0.95));
            float dist = length(vWorldPos - uCamPos);
            float fog = 1.0 - exp(-pow(dist * uFogDensity, 1.65));
            fragColor = vec4(mix(col, uFogColor, clamp(fog, 0.0, 0.95)), 1.0);
        }
    """.trimIndent()

    val GHOST_FRAGMENT = """
        #version 300 es
        precision mediump float;
        in vec3 vNormal;
        in vec3 vColor;
        in vec3 vWorldPos;
        uniform vec3 uCamPos;
        uniform float uTime;
        out vec4 fragColor;
        void main() {
            vec3 viewDir = normalize(uCamPos - vWorldPos);
            float fresnel = pow(1.0 - abs(dot(normalize(vNormal), viewDir)), 2.2);
            float pulse = 0.78 + 0.22 * sin(uTime * 3.5);
            vec3 col = mix(vColor * 0.85, vec3(0.88, 0.99, 1.0), fresnel * 0.75) * pulse;
            float alpha = clamp(0.38 + fresnel * 0.48, 0.32, 0.85);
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
