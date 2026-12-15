package com.povacam.pro

enum class ColorProfile(
    val id: Int,
    val label: String,
    val contrast: Float,
    val saturation: Float,
    val warmth: Float
) {
    LEICA_CLASSIC(0, "LEICA", 1.18f, 1.08f, 0.04f),
    HASSELBLAD_NATURAL(1, "HASSEL", 1.08f, 1.12f, -0.02f),
    NEUTRAL(2, "NEUTRAL", 1.00f, 1.00f, 0.00f),
    LEICA_MONOCHROM(3, "MONO", 1.30f, 0.00f, 0.00f),
    CINE_TEAL_ORANGE(4, "TEAL+ORG", 1.15f, 1.15f, 0.02f),
    KODAK_PORTRA(5, "PORTRA", 1.04f, 1.05f, 0.06f),
    VIVID(6, "VIVID", 1.14f, 1.35f, 0.01f)
}
