package io.github.gaebobman.slidegyro.ui.theme

import androidx.compose.ui.graphics.Color

// ── SlideGyro palette: warm neutrals + a single clay accent ─────────────────
// Upstream (Linkpad) names are kept so every existing screen picks up the new
// palette without touching its code. Comments give the new meaning.

// Accents
val Clay                 = Color(0xFFD97757)   // primary accent
val ClayDeep             = Color(0xFFC6613F)   // pressed / light-theme text accent
val Sky                  = Color(0xFF6A9BCC)
val Olive                = Color(0xFF788C5D)
val Rose                 = Color(0xFFC46686)
val Brick                = Color(0xFFBF4D43)

val GlowPrimary          = Clay                // was electric violet
val GlowCyan             = Sky                 // was neon cyan
val GlowPink             = Rose                // was synth magenta
val NeonGreen            = Olive               // was teal-green
val SuccessGreen         = Olive
val ErrorRed             = Brick

// Dark theme (warm charcoal)
val BackgroundDark       = Color(0xFF1F1E1D)
val SurfaceDark          = Color(0xFF262624)
val SurfaceVariantDark   = Color(0xFF30302E)
val TextPrimary          = Color(0xFFF5F4EE)
val TextSecondary        = Color(0xFFA6A39A)
val DividerDark          = Color(0xFF3D3D3A)

// Neutral translucent fills that read on both light and dark backgrounds
val GlassDark            = Color(0x14858275)
val GlassBorderDark      = Color(0x33858275)
val GlassGradientTop     = Color(0x10858275)
val GlassGradientBottom  = Color(0x05858275)

// Touchpad surface (flat)
val TouchpadGradientStart = Color(0xFF2A2A28)
val TouchpadGradientEnd   = Color(0xFF262624)

// Light theme (ivory)
val BackgroundLight      = Color(0xFFF5F4EE)
val SurfaceLight         = Color(0xFFFAF9F5)
val SurfaceVariantLight  = Color(0xFFECEAE2)
val PrimaryBlueLight     = Clay                // light-theme primary
val TextPrimaryLight     = Color(0xFF1F1E1D)
val TextSecondaryLight   = Color(0xFF6B6A65)
val DividerColorLight    = Color(0xFFDDDBD1)
