package com.ciallo.ime.floating

import android.inputmethodservice.InputMethodService

/** 把 [InsetsSpec] 写入 InputMethodService.Insets（方案 3.2 第二、三步）。 */
object ImeInsetsController {
    fun apply(outInsets: InputMethodService.Insets, spec: InsetsSpec) {
        outInsets.contentTopInsets = spec.contentTop
        outInsets.visibleTopInsets = spec.visibleTop
        outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION
        outInsets.touchableRegion.setEmpty()
        if (spec.regionRight > spec.regionLeft && spec.regionBottom > spec.regionTop) {
            outInsets.touchableRegion.set(
                spec.regionLeft,
                spec.regionTop,
                spec.regionRight,
                spec.regionBottom,
            )
        }
    }
}
