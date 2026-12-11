package com.bigcart.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColors = lightColorScheme(
    primary = BcColor.Primary,
    onPrimary = BcColor.OnPrimary,
    primaryContainer = BcColor.InfoSurface,
    onPrimaryContainer = BcColor.Primary,
    secondary = BcColor.Navy,
    onSecondary = BcColor.OnPrimary,
    tertiary = BcColor.Accent,
    background = BcColor.Background,
    onBackground = BcColor.Text,
    surface = BcColor.Background,
    onSurface = BcColor.Text,
    surfaceVariant = BcColor.Surface,
    onSurfaceVariant = BcColor.Sub,
    surfaceContainer = BcColor.Background,
    surfaceContainerLow = BcColor.Background,
    outline = BcColor.Line,
    outlineVariant = BcColor.Line,
    error = BcColor.Error,
    errorContainer = BcColor.ErrorSurface,
    onErrorContainer = BcColor.ErrorText,
)

/**
 * Figma 디자인 시스템 기반 테마. 기획서 화면이 라이트 모드 기준이라 우선 라이트만 쓴다.
 * TODO: Figma darkPalette 토큰으로 다크 테마 추가.
 */
@Composable
fun BigCartTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = LightColors, typography = BcTypography, content = content)
}
