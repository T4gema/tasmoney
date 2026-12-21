@file:OptIn(ExperimentalForeignApi::class)

package app.budgetmensile

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSString
import platform.UIKit.NSFontAttributeName
import platform.UIKit.UIColor
import platform.UIKit.UIFont
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIRectFill
import platform.UIKit.drawAtPoint

class ReadTextTest {
    @Test fun readsAnImageFromTheTop() {
        val image = UIGraphicsImageRenderer(CGSizeMake(800.0, 600.0)).PNGDataWithActions { _ ->
            UIColor.whiteColor.setFill()
            UIRectFill(CGRectMake(0.0, 0.0, 800.0, 600.0))
            val font = mapOf<Any?, Any>(NSFontAttributeName to UIFont.systemFontOfSize(48.0))
            @Suppress("CAST_NEVER_SUCCEEDS")
            listOf("Panetteria" to 60.0, "12,50" to 400.0).forEach { (text, y) ->
                (text as NSString).drawAtPoint(CGPointMake(60.0, y), withAttributes = font)
            }
        }
        var problem = "nessun errore, immagine di ${image.length} byte"
        val boxes = readText(image) { problem = it }.orEmpty()
        assertEquals(listOf("Panetteria", "12,50"), boxes.sortedBy { it.top }.map { it.text }, problem)
        assertTrue(boxes.all { it.top in 0..it.bottom && it.left in 0..it.right }, boxes.toString())
    }
}
