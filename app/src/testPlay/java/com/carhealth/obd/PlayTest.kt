package com.carhealth.obd

import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.testing.TestCarContext
import com.carhealth.obd.auto.LinesScreen
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayTest : ScreensTest() {
    @Test fun `android auto screen from the play store`() {
        connectDemo()
        val context = TestCarContext.createCarContext(app)
        for (root in listOf(true, false)) {
            val list = (LinesScreen(context, "Car Health", root).onGetTemplate() as ListTemplate).singleList!!.items.map { it as Row }
            assertTrue(list.size in 2..6)
            assertTrue("every row has a picture", list.all { it.image != null })
        }
    }
}
