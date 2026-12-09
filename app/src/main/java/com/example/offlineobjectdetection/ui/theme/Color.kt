package com.example.offlineobjectdetection.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// "Object AI" brand palette.
val BrandBackground = Color(0xFF101827) // app background
val PrimaryBlue = Color(0xFF243EAA)     // brand fills: buttons, selected states, gradients (white text on top)
val ElectricBlue = Color(0xFF3987FF)    // accents: icons, progress, accent text (readable on the background)

// Surface steps derived from the background (existing token names kept so all screens follow).
val Navy950 = BrandBackground           // app background
val Navy900 = Color(0xFF141E31)         // bars and surfaces
val Navy800 = Color(0xFF1A2640)         // cards
val Navy700 = Color(0xFF22304F)         // raised cards, chips
val Navy600 = Color(0xFF314266)         // borders and dividers

// Accents. AccentBlue is the electric blue; the others are kept for status colours.
val AccentBlue = ElectricBlue
val AccentCyan = Color(0xFF5FB4FF)      // light end of brand gradients
val AccentViolet = Color(0xFF6C63FF)    // Photo Detection accent
val AccentGreen = Color(0xFF34D399)     // success / offline status
val AccentAmber = Color(0xFFFBBF24)     // warnings

val TextPrimary = Color(0xFFFFFFFF)     // white primary text
val TextSecondary = Color(0xFFB4BFD3)   // light grey secondary text
val ErrorRed = Color(0xFFFF6B6B)

/** Gradient used for primary buttons and the main brand badges. */
val BrandGradientColors = listOf(PrimaryBlue, ElectricBlue)
val BrandGradient = Brush.linearGradient(BrandGradientColors)

/** Gradient for each home feature. */
val LiveDetectionGradient = listOf(PrimaryBlue, ElectricBlue)
val PhotoDetectionGradient = listOf(Color(0xFF3B33B8), AccentViolet)
val Scanner3DGradient = listOf(Color(0xFF0E6E8C), Color(0xFF22B8CF))
