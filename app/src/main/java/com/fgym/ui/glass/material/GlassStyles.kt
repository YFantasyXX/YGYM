// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package com.fgym.ui.glass.material

import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.Color

/**
 * Predefined glass styles.
 *
 * 原本这里外采了 35 套预设，但本项目实际只用到浅色/深色两套（见 GlassDefaults），
 * 其余 33 套零引用——v201 瘦身时删掉，只保留在用的两套与 [forTheme]。
 */
object GlassStyles {

    /** Medium, regular common glass style for light themes. */
    @Stable
    val CommonMediumRegularLowLight: GlassStyle = GlassStyle(
        blend = GlassBlend(
            curveA = 0.5f,
            curveB = 1.0f,
            curveC = 0.0f,
            curveD = 1.0f,
            amount = 0.2f,
            saturation = 2.0f,
            brightness = 0.2f,
            darker = 0.0f,
            darkerStart = 0.6f,
            darkerEnd = 0.8f,
        ),
        inner = GlassInner(
            bottom = 0.04f,
            tint = Color(0.9f, 0.9f, 0.9f),
            tintStrength = 1.0f,
            colorWhite = 0.0f,
            colorMix = 1.0f,
            colorPow = 1.0f,
            alpha = 1.0f,
        ),
        edge = GlassEdge(
            width = 60.0f,
            pow = 4.0f,
            thickness = 80.0f,
            reflectOffset = 600.0f,
        ),
        reflect = GlassReflect(lighten = 1.0f, strength = 0.8f),
        light = GlassLight(
            directionX = -0.4f,
            directionY = 0.6f,
            directionZ = -0.8f,
            intensity = 1.4f,
            oppositeIntensity = 0.8f,
            angleRange = 1.4f,
        ),
        refract = GlassRefract(ior = 3.0f),
        background = GlassBackground(
            saturation = 0.0f,
            brightness = 0.0f,
            burn = 0.0f,
            unShade = 0.0f,
        ),
        blur = GlassBlur(small = 36.0f, big = 500.0f),
    )

    /** Medium, regular common glass style for dark themes. */
    @Stable
    val CommonMediumRegularDark: GlassStyle = GlassStyle(
        blend = GlassBlend(
            curveA = 0.5f,
            curveB = 1.0f,
            curveC = 0.0f,
            curveD = 1.0f,
            amount = 0.2f,
            saturation = 3.0f,
            brightness = 0.2f,
            darker = 0.0f,
            darkerStart = 0.6f,
            darkerEnd = 0.8f,
        ),
        inner = GlassInner(
            bottom = 0.04f,
            tint = Color(0.06f, 0.06f, 0.06f),
            tintStrength = 0.4f,
            colorWhite = 0.0f,
            colorMix = 0.8f,
            colorPow = 1.5f,
            alpha = 1.0f,
        ),
        edge = GlassEdge(
            width = 60.0f,
            pow = 4.0f,
            thickness = 80.0f,
            reflectOffset = 600.0f,
        ),
        reflect = GlassReflect(lighten = 1.0f, strength = 0.8f),
        light = GlassLight(
            directionX = -0.4f,
            directionY = 0.6f,
            directionZ = -0.8f,
            intensity = 2.4f,
            oppositeIntensity = 1.6f,
            angleRange = 1.4f,
        ),
        refract = GlassRefract(ior = 3.0f),
        background = GlassBackground(
            saturation = 0.0f,
            brightness = 0.0f,
            burn = 0.0f,
            unShade = 0.0f,
        ),
        blur = GlassBlur(small = 36.0f, big = 500.0f),
    )

    /**
     * Picks the light or the dark half of a theme pair.
     *
     * @param isDark True to return [dark].
     * @param light The style for a light theme.
     * @param dark The style for a dark theme.
     */
    @Stable
    fun forTheme(isDark: Boolean, light: GlassStyle, dark: GlassStyle): GlassStyle = if (isDark) dark else light
}
