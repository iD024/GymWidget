package com.gymwidget.app.widget

import android.graphics.Color
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.gymwidget.app.GymWidgetApplication
import com.gymwidget.app.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetPaletteAndLayoutTest {

    @Test
    fun `widget uses graphite and lime palette tokens`() {
        val app = ApplicationProvider.getApplicationContext<GymWidgetApplication>()
        assertEquals(Color.parseColor("#0D0F10"), ContextCompat.getColor(app, R.color.widget_surface))
        assertEquals(Color.parseColor("#191C1E"), ContextCompat.getColor(app, R.color.widget_surface_elevated))
        assertEquals(Color.parseColor("#F5F7F8"), ContextCompat.getColor(app, R.color.widget_text_primary))
        assertEquals(Color.parseColor("#C1F76A"), ContextCompat.getColor(app, R.color.widget_accent_primary))
        assertEquals(Color.parseColor("#B1CCFF"), ContextCompat.getColor(app, R.color.widget_accent_rest))
    }
}
