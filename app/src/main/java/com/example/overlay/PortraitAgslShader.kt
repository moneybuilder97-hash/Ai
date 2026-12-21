package com.example.overlay

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect

internal data class PortraitFacialRig(
    val leftEyeX: Float,
    val leftEyeY: Float,
    val rightEyeX: Float,
    val rightEyeY: Float,
    val eyeRadiusX: Float,
    val eyeRadiusY: Float,
    val mouthCenterX: Float,
    val mouthCenterY: Float,
    val mouthRadiusX: Float,
    val mouthRadiusY: Float,
    val jawCenterX: Float,
    val jawCenterY: Float,
    val jawRadiusX: Float,
    val jawRadiusY: Float,
    val chestTopY: Float,
    val isLongHair: Boolean,
)

internal val AriaFacialRig = PortraitFacialRig(
    leftEyeX = 0.552f,
    leftEyeY = 0.311f,
    rightEyeX = 0.645f,
    rightEyeY = 0.313f,
    eyeRadiusX = 0.030f,
    eyeRadiusY = 0.016f,
    mouthCenterX = 0.610f,
    mouthCenterY = 0.434f,
    mouthRadiusX = 0.040f,
    mouthRadiusY = 0.016f,
    jawCenterX = 0.605f,
    jawCenterY = 0.472f,
    jawRadiusX = 0.084f,
    jawRadiusY = 0.056f,
    chestTopY = 0.558f,
    isLongHair = true,
)

internal val ArcherFacialRig = PortraitFacialRig(
    leftEyeX = 0.532f,
    leftEyeY = 0.386f,
    rightEyeX = 0.635f,
    rightEyeY = 0.379f,
    eyeRadiusX = 0.032f,
    eyeRadiusY = 0.017f,
    mouthCenterX = 0.604f,
    mouthCenterY = 0.500f,
    mouthRadiusX = 0.044f,
    mouthRadiusY = 0.018f,
    jawCenterX = 0.600f,
    jawCenterY = 0.548f,
    jawRadiusX = 0.090f,
    jawRadiusY = 0.060f,
    chestTopY = 0.630f,
    isLongHair = false,
)

/**
 * Android 13+ (API 33+) AGSL Fragment Shader driving:
 * 1. Strictly speech-only mouth, jaw, chin, and cheek micro-animation (100% still when silent/idle/listening).
 * 2. Natural human eye blinking (1.5–2.0s cadence, 110ms crisp close/open) with calm steady gaze in between.
 * 3. Lively organic breeze UV wave distortion on wavy hair strands + gentle chest/shoulder breathing.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class PortraitFacialShaderController {
    private val runtimeShader = RuntimeShader(FACIAL_ANIMATION_AGSL)

    fun buildRenderEffect(
        nodeWidthPx: Float,
        nodeHeightPx: Float,
        imageOriginX: Float,
        imageOriginY: Float,
        imageWidthPx: Float,
        imageHeightPx: Float,
        timeSec: Float,
        mouthOpen: Float,
        jawOpen: Float,
        lipSpread: Float,
        speakGlow: Float,
        blinkAmount: Float,
        breathAmount: Float,
        rig: PortraitFacialRig,
    ): RenderEffect? {
        if (nodeWidthPx <= 1f || nodeHeightPx <= 1f || imageWidthPx <= 1f || imageHeightPx <= 1f) {
            return null
        }

        runtimeShader.setFloatUniform("iNodeSize", nodeWidthPx, nodeHeightPx)
        runtimeShader.setFloatUniform("iImageOrigin", imageOriginX, imageOriginY)
        runtimeShader.setFloatUniform("iImageSize", imageWidthPx, imageHeightPx)
        runtimeShader.setFloatUniform("iTime", timeSec)
        runtimeShader.setFloatUniform("iMouthOpen", mouthOpen.coerceIn(0f, 1f))
        runtimeShader.setFloatUniform("iJawOpen", jawOpen.coerceIn(0f, 1f))
        runtimeShader.setFloatUniform("iLipSpread", lipSpread.coerceIn(-0.35f, 0.35f))
        runtimeShader.setFloatUniform("iSpeakGlow", speakGlow.coerceIn(0f, 1f))
        runtimeShader.setFloatUniform("iBlink", blinkAmount.coerceIn(0f, 1f))
        runtimeShader.setFloatUniform("iBreath", breathAmount.coerceIn(-1f, 1f))

        runtimeShader.setFloatUniform("iLeftEye", rig.leftEyeX, rig.leftEyeY)
        runtimeShader.setFloatUniform("iRightEye", rig.rightEyeX, rig.rightEyeY)
        runtimeShader.setFloatUniform("iEyeRadius", rig.eyeRadiusX, rig.eyeRadiusY)
        runtimeShader.setFloatUniform("iMouthCenter", rig.mouthCenterX, rig.mouthCenterY)
        runtimeShader.setFloatUniform("iMouthRadius", rig.mouthRadiusX, rig.mouthRadiusY)
        runtimeShader.setFloatUniform("iJawCenter", rig.jawCenterX, rig.jawCenterY)
        runtimeShader.setFloatUniform("iJawRadius", rig.jawRadiusX, rig.jawRadiusY)
        runtimeShader.setFloatUniform("iChestTopY", rig.chestTopY)
        runtimeShader.setFloatUniform("iIsLongHair", if (rig.isLongHair) 1f else 0f)

        return AndroidRenderEffect
            .createRuntimeShaderEffect(runtimeShader, "composable")
            .asComposeRenderEffect()
    }

    companion object {
        private const val FACIAL_ANIMATION_AGSL = """
            uniform shader composable;
            uniform float2 iNodeSize;
            uniform float2 iImageOrigin;
            uniform float2 iImageSize;
            uniform float iTime;
            uniform float iMouthOpen;
            uniform float iJawOpen;
            uniform float iLipSpread;
            uniform float iSpeakGlow;
            uniform float iBlink;
            uniform float iBreath;
            uniform float2 iLeftEye;
            uniform float2 iRightEye;
            uniform float2 iEyeRadius;
            uniform float2 iMouthCenter;
            uniform float2 iMouthRadius;
            uniform float2 iJawCenter;
            uniform float2 iJawRadius;
            uniform float iChestTopY;
            uniform float iIsLongHair;

            // Gentle chest & shoulder breathing rise-and-fall; strictly 0 above iChestTopY
            // so eyes, nose, mouth, and jaw remain 100% still while idle/listening.
            float2 applyChestBreathing(float2 uv) {
                if (uv.y <= iChestTopY) {
                    return uv;
                }
                float chestRise = smoothstep(iChestTopY, iChestTopY + 0.14, uv.y) *
                                  (1.0 - smoothstep(0.88, 0.99, uv.y));
                float horizChest = 1.0 - smoothstep(0.32, 0.50, abs(uv.x - 0.54));
                float breathMask = chestRise * horizChest;

                uv.y += iBreath * 0.0045 * breathMask;
                uv.x -= (uv.x - 0.54) * iBreath * 0.0052 * breathMask;
                return uv;
            }

            // Lively, organic UV breeze wave on outer and sweeping hair strands only.
            float evalHairMask(float2 uv) {
                if (iIsLongHair > 0.5) {
                    // Female 1:1 portrait: face center is shifted slightly right (~0.585, 0.370)
                    // while smoky wavy hair cascades dramatically to the left (x = 0.06..0.72).
                    float faceDist = length((uv - float2(0.585, 0.370)) / float2(0.135, 0.175));
                    float faceClear = smoothstep(0.86, 1.24, faceDist);

                    // Protect neck, draped shawl, and chest core
                    float centerMask = (1.0 - smoothstep(0.12, 0.22, abs(uv.x - 0.56))) *
                                       smoothstep(0.50, 0.60, uv.y);
                    float lowerBody = smoothstep(0.64, 0.78, uv.y) *
                                      smoothstep(0.24, 0.42, uv.x);
                    float bodyClear = clamp(1.0 - max(centerMask, lowerBody), 0.0, 1.0);

                    // Ramp breeze motion along left-sweeping outer locks and crown fringe
                    float leftSweep = 1.0 - smoothstep(0.18, 0.52, uv.x);
                    float rightEdge = smoothstep(0.68, 0.80, uv.x) * (1.0 - smoothstep(0.45, 0.62, uv.y));
                    float rootRamp = clamp(
                        leftSweep * 0.95 + rightEdge * 0.65 + smoothstep(0.26, 0.52, uv.y) * 0.55,
                        0.0,
                        1.0
                    );
                    float vertEnvelope = smoothstep(0.06, 0.13, uv.y) *
                                         (1.0 - smoothstep(0.70, 0.86, uv.y));
                    float horizEnvelope = smoothstep(0.04, 0.10, uv.x) *
                                          (1.0 - smoothstep(0.78, 0.90, uv.x));

                    return faceClear * bodyClear * rootRamp * vertEnvelope * horizEnvelope;
                } else {
                    // Male 1:1 portrait: tousled curly hair occupies x=0.22..0.78, y=0.08..0.44
                    // with face center around (0.560, 0.405).
                    float faceDist = length((uv - float2(0.560, 0.405)) / float2(0.145, 0.195));
                    float faceClear = smoothstep(0.86, 1.22, faceDist);

                    float hairBandY = smoothstep(0.06, 0.12, uv.y) *
                                      (1.0 - smoothstep(0.34, 0.46, uv.y));
                    float hairBandX = smoothstep(0.20, 0.28, uv.x) *
                                      (1.0 - smoothstep(0.72, 0.82, uv.x));
                    float crownTips = clamp(
                        smoothstep(0.10, 0.24, abs(uv.x - 0.52)) +
                        (1.0 - smoothstep(0.14, 0.25, uv.y)) * 0.85,
                        0.0,
                        1.0
                    );
                    return faceClear * hairBandY * hairBandX * crownTips;
                }
            }

            float2 applyHairSway(float2 uv) {
                float mask = evalHairMask(uv);
                if (mask <= 0.002) {
                    return uv;
                }
                float wave1 = sin(uv.y * 16.0 - iTime * 2.85 + uv.x * 5.5);
                float wave2 = cos(uv.y * 25.0 - iTime * 3.90 - uv.x * 8.0);
                float breeze = 0.65 * wave1 + 0.35 * wave2;

                float amp = (iIsLongHair > 0.5) ? 0.017 : 0.013;
                uv.x += breeze * amp * mask;
                uv.y += wave2 * (0.36 * amp) * mask;
                return uv;
            }

            // Returns float3(sampleOffsetY, lidShade, lashLine)
            float3 evalEyeBlink(float2 baseUv, float2 eyeCenter, float2 eyeRad) {
                if (iBlink <= 0.002) {
                    return float3(0.0);
                }
                float2 d = (baseUv - eyeCenter) / eyeRad;
                float distSq = dot(d, d);
                if (distSq >= 1.65) {
                    return float3(0.0);
                }

                float horizCurve = pow(clamp(1.0 - d.x * d.x, 0.0001, 1.0), 0.72) * step(abs(d.x), 1.0);
                float effectiveBlink = iBlink * horizCurve;
                float seamY = 0.22 * effectiveBlink;

                float upperMask = smoothstep(-1.15, -0.32, d.y) *
                                  (1.0 - smoothstep(seamY - 0.14, seamY + 0.32, d.y));
                float lowerMask = smoothstep(seamY - 0.08, seamY + 0.22, d.y) *
                                  (1.0 - smoothstep(0.32, 1.12, d.y));

                float upperPull = eyeRad.y * (1.10 * effectiveBlink) * upperMask;
                float lowerPull = eyeRad.y * (0.26 * effectiveBlink) * lowerMask;

                float eyeInterior = clamp(1.0 - smoothstep(0.62, 1.15, sqrt(max(distSq, 0.0001))), 0.0, 1.0);
                float lidShade = eyeInterior * effectiveBlink * 0.65;
                float seamDist = abs(d.y - seamY);
                float lashLine = exp(-seamDist * seamDist * 28.0) * horizCurve *
                                 smoothstep(0.20, 0.85, iBlink);

                return float3(-upperPull + lowerPull, lidShade, lashLine);
            }

            half4 main(float2 fragCoord) {
                float2 safeSize = max(iImageSize, float2(1.0));
                float2 uv = (fragCoord - iImageOrigin) / safeSize;

                if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) {
                    return composable.eval(fragCoord);
                }

                // 1. Subtle chest/shoulder breathing + organic outer/lower hair breeze sway
                float2 baseUv = applyChestBreathing(uv);
                baseUv = applyHairSway(baseUv);
                float2 sampleUv = baseUv;

                // 2. Natural human eye blinking (1.5-2.0s interval, 110ms close & open), steady gaze otherwise
                float3 leftBlink = evalEyeBlink(baseUv, iLeftEye, iEyeRadius);
                float3 rightBlink = evalEyeBlink(baseUv, iRightEye, iEyeRadius);
                sampleUv.y += leftBlink.x + rightBlink.x;
                float lidShade = max(leftBlink.y, rightBlink.y);
                float lashLine = max(leftBlink.z, rightBlink.z);

                // 3. Strictly speech-only mouth, jaw, chin & cheek micro-animation (0% motion when silent/idle)
                float cavityMask = 0.0;
                float teethHint = 0.0;
                float vocalGlow = 0.0;
                float chinShadow = 0.0;

                if (iMouthOpen > 0.002 || iJawOpen > 0.002) {
                    float2 m = (baseUv - iMouthCenter) / iMouthRadius;
                    float horizLip = pow(clamp(1.0 - m.x * m.x, 0.0001, 1.0), 0.72) *
                                     (1.0 - smoothstep(0.86, 1.04, abs(m.x)));

                    // Gentle upper-lip lift without distorting nose
                    float upperLipMask = smoothstep(-0.92, -0.28, m.y) *
                                         (1.0 - smoothstep(-0.08, 0.14, m.y));
                    sampleUv.y += iMouthRadius.y * (0.16 * iMouthOpen) * upperLipMask * horizLip;

                    // Lower lip + natural jaw/chin downward hinge drop
                    float2 j = (baseUv - iJawCenter) / iJawRadius;
                    float jawHoriz = pow(clamp(1.0 - j.x * j.x, 0.0001, 1.0), 0.82) *
                                     (1.0 - smoothstep(0.84, 1.04, abs(j.x)));
                    float jawVert = smoothstep(-0.68, -0.18, j.y) *
                                    (1.0 - smoothstep(0.35, 1.02, j.y));
                    float lowerDropMask = smoothstep(-0.06, 0.30, m.y) * jawHoriz * jawVert;
                    float jawDrop = (iMouthRadius.y * 0.76 * iJawOpen) + (iMouthRadius.y * 0.24 * iMouthOpen);
                    sampleUv.y -= jawDrop * lowerDropMask;

                    // Subtle mouth-corner & cheek micro-flex synced to syllables
                    float cornerDist = length((baseUv - float2(iMouthCenter.x, iMouthCenter.y + iMouthRadius.y * 0.15)) /
                                              float2(iMouthRadius.x * 1.65, iMouthRadius.y * 1.85));
                    float cheekMask = smoothstep(0.45, 0.95, cornerDist) *
                                      (1.0 - smoothstep(0.95, 1.55, cornerDist));
                    float cornerSign = (m.x >= 0.0) ? 1.0 : -1.0;
                    sampleUv.x -= cornerSign * (0.0026 * iMouthOpen * (0.5 + iLipSpread)) * cheekMask;
                    sampleUv.y += (0.0014 * iJawOpen) * cheekMask;

                    // Subtle under-lip chin crease micro-shadow during open jaw speech
                    float chinBand = smoothstep(0.35, 0.85, m.y) *
                                     (1.0 - smoothstep(1.10, 1.75, m.y)) * jawHoriz;
                    chinShadow = chinBand * iJawOpen * 0.14;

                    // Inner mouth cavity between parted lips
                    float openHalfH = iMouthRadius.y * (0.04 + 0.58 * iMouthOpen);
                    float openHalfW = iMouthRadius.x * (0.64 + 0.14 * iMouthOpen * (1.0 + iLipSpread));
                    float2 cavCenter = iMouthCenter + float2(0.0, openHalfH * 0.44);
                    float2 c = (baseUv - cavCenter) / float2(max(openHalfW, 0.001), max(openHalfH, 0.001));
                    float cavDist = dot(c, c);
                    cavityMask = (1.0 - smoothstep(0.45, 1.0, cavDist)) *
                                 smoothstep(0.03, 0.16, iMouthOpen);

                    // Soft upper-teeth luminance hint inside the open mouth
                    float ty = (c.y + 0.45) * 3.4;
                    float teethBand = exp(-(ty * ty)) * clamp(1.0 - c.x * c.x * 1.35, 0.0, 1.0);
                    teethHint = cavityMask * teethBand *
                                smoothstep(0.22, 0.72, iMouthOpen) * 0.55;

                    // Soft cyan vocal luminescence around the active lips only
                    float glowDist = dot(m * float2(0.72, 0.95), m * float2(0.72, 0.95));
                    vocalGlow = exp(-glowDist * 1.35) * iSpeakGlow;
                }

                sampleUv = clamp(sampleUv, float2(0.001), float2(0.999));
                float2 maxPx = max(iNodeSize - float2(0.5), float2(0.5));
                float2 samplePx = clamp(iImageOrigin + sampleUv * safeSize, float2(0.5), maxPx);
                half4 col = composable.eval(samplePx);

                if (lidShade > 0.001 || lashLine > 0.001) {
                    col.rgb *= half(1.0 - lidShade * 0.55);
                    col.rgb = mix(
                        col.rgb,
                        half3(0.01, 0.05, 0.08) * col.a,
                        half(clamp(lashLine * 0.90, 0.0, 0.9))
                    );
                }

                if (chinShadow > 0.001) {
                    col.rgb *= half(1.0 - chinShadow);
                }

                if (cavityMask > 0.001) {
                    half3 cavityColor = half3(0.004, 0.022, 0.034) * col.a;
                    half3 teethColor = half3(0.55, 0.88, 0.98) * col.a;
                    half3 interior = mix(cavityColor, teethColor, half(teethHint));
                    col.rgb = mix(col.rgb, interior, half(clamp(cavityMask * 0.92, 0.0, 0.95)));
                }

                if (vocalGlow > 0.001) {
                    half3 cyanGlow = half3(0.0, 0.88, 1.0) * col.a;
                    col.rgb += cyanGlow * half(vocalGlow * 0.20);
                }

                return col;
            }
        """
    }
}

