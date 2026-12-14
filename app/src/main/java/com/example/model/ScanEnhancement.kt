package com.example.model

import android.graphics.Bitmap
import android.graphics.ColorMatrix
import androidx.annotation.StringRes
import com.example.R
import kotlin.math.abs
import kotlin.math.roundToInt

enum class ScanPreset(
    val label: String,
    @StringRes val labelRes: Int
) {
    ORIGINAL("Original", R.string.scan_preset_original),
    CLEAN("Clean", R.string.scan_preset_clean),
    OLD_PAPER("Old paper", R.string.scan_preset_old_paper)
}

object ScanEnhancementUtils {
    // Constantes de ajuste por preset en un solo lugar para fácil calibración
    const val MIN_CONTRAST = 0.80f
    const val MAX_CONTRAST = 1.40f
    const val CONTRAST_STEP = 0.05f
    const val DEFAULT_CONTRAST = 1.00f

    // Preset Limpio: sube ligeramente contraste, blancos y nitidez sin alterar los colores
    const val CLEAN_CONTRAST = 1.12f
    const val CLEAN_BRIGHTNESS = 0.04f
    const val CLEAN_SHARPNESS = 0.25f

    // Preset Papel viejo: quita tono amarillento/marrón, aclara el fondo y sube más el contraste
    const val OLD_PAPER_CONTRAST = 1.25f
    const val OLD_PAPER_BRIGHTNESS = 0.08f
    const val OLD_PAPER_RG_SELF = 0.94f
    const val OLD_PAPER_RG_CROSS = 0.06f
    const val OLD_PAPER_BLUE_SCALE = 1.08f
    const val OLD_PAPER_OFFSET = 5f

    fun sanitizeContrast(contrast: Float): Float {
        if (contrast.isNaN() || contrast.isInfinite()) return DEFAULT_CONTRAST
        val stepped = ((contrast / CONTRAST_STEP).roundToInt() * CONTRAST_STEP)
        return stepped.coerceIn(MIN_CONTRAST, MAX_CONTRAST)
    }

    fun isIdentity(preset: ScanPreset, userContrast: Float): Boolean {
        return preset == ScanPreset.ORIGINAL && abs(userContrast - DEFAULT_CONTRAST) < 0.01f
    }

    fun createColorMatrix(preset: ScanPreset, userContrast: Float): ColorMatrix {
        val matrix = ColorMatrix()

        when (preset) {
            ScanPreset.ORIGINAL -> {
                // Identidad: página tal cual viene en el archivo
            }
            ScanPreset.CLEAN -> {
                matrix.setContrast(CLEAN_CONTRAST)
                matrix.setBrightness(CLEAN_BRIGHTNESS * 255f)
            }
            ScanPreset.OLD_PAPER -> {
                matrix.setContrast(OLD_PAPER_CONTRAST)
                matrix.setBrightness(OLD_PAPER_BRIGHTNESS * 255f)
                // Balancea rojo/verde y refuerza azul para neutralizar papel amarillento/marrón
                val yellowRemoval = ColorMatrix(
                    floatArrayOf(
                        OLD_PAPER_RG_SELF, OLD_PAPER_RG_CROSS, 0.0f, 0f, OLD_PAPER_OFFSET,
                        OLD_PAPER_RG_CROSS, OLD_PAPER_RG_SELF, 0.0f, 0f, OLD_PAPER_OFFSET,
                        0.0f, 0.0f, OLD_PAPER_BLUE_SCALE, 0f, OLD_PAPER_OFFSET,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                matrix.postConcat(yellowRemoval)
            }
        }

        val clampedContrast = userContrast.coerceIn(MIN_CONTRAST, MAX_CONTRAST)
        if (abs(clampedContrast - DEFAULT_CONTRAST) >= 0.01f) {
            val userMatrix = ColorMatrix()
            userMatrix.setContrast(clampedContrast)
            matrix.postConcat(userMatrix)
        }

        return matrix
    }

    /**
     * Realce de nitidez leve usando aritmética entera (kernel en cruz 4-vecinos)
     * solo sobre el bitmap de la página actual, sin librerías externas.
     */
    fun applySubtleSharpen(source: Bitmap, amount: Float = CLEAN_SHARPNESS): Bitmap? {
        if (amount <= 0.01f || source.isRecycled) return null
        val w = source.width
        val h = source.height
        if (w < 3 || h < 3) return null

        return try {
            val src = IntArray(w * h)
            source.getPixels(src, 0, w, 0, 0, w, h)
            val dst = src.copyOf()
            // Escala fija x256 para evitar flotantes dentro del bucle de píxeles
            val scaleFixed = (amount * 256f).roundToInt().coerceIn(0, 256)

            for (y in 1 until h - 1) {
                val rowOffset = y * w
                for (x in 1 until w - 1) {
                    val idx = rowOffset + x
                    val c = src[idx]
                    val top = src[idx - w]
                    val bottom = src[idx + w]
                    val left = src[idx - 1]
                    val right = src[idx + 1]

                    val a = c ushr 24
                    val cr = (c ushr 16) and 0xFF
                    val cg = (c ushr 8) and 0xFF
                    val cb = c and 0xFF

                    val avgR = (((top ushr 16) and 0xFF) + ((bottom ushr 16) and 0xFF) +
                        ((left ushr 16) and 0xFF) + ((right ushr 16) and 0xFF)) shr 2
                    val avgG = (((top ushr 8) and 0xFF) + ((bottom ushr 8) and 0xFF) +
                        ((left ushr 8) and 0xFF) + ((right ushr 8) and 0xFF)) shr 2
                    val avgB = ((top and 0xFF) + (bottom and 0xFF) +
                        (left and 0xFF) + (right and 0xFF)) shr 2

                    val nr = (cr + (((cr - avgR) * scaleFixed) shr 8)).coerceIn(0, 255)
                    val ng = (cg + (((cg - avgG) * scaleFixed) shr 8)).coerceIn(0, 255)
                    val nb = (cb + (((cb - avgB) * scaleFixed) shr 8)).coerceIn(0, 255)

                    dst[idx] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
                }
            }

            Bitmap.createBitmap(dst, w, h, Bitmap.Config.ARGB_8888)
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Throwable) {
            null
        }
    }
}

fun ColorMatrix.setContrast(contrast: Float) {
    val scale = contrast
    val translate = (-0.5f * scale + 0.5f) * 255f
    this.set(
        floatArrayOf(
            scale, 0f, 0f, 0f, translate,
            0f, scale, 0f, 0f, translate,
            0f, 0f, scale, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        )
    )
}

fun ColorMatrix.setBrightness(brightness: Float) {
    val brightMatrix = ColorMatrix(
        floatArrayOf(
            1f, 0f, 0f, 0f, brightness,
            0f, 1f, 0f, 0f, brightness,
            0f, 0f, 1f, 0f, brightness,
            0f, 0f, 0f, 1f, 0f
        )
    )
    this.postConcat(brightMatrix)
}
