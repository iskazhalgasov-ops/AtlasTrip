package kz.atlastrip

import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class AppFlowTest {
    @Test fun offlineChecklistCanBeExtended() {
        val app=ApplicationProvider.getApplicationContext<AtlasApplication>()
        val device=UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val evidence=File(app.getExternalFilesDir(null),"evidence").apply {mkdirs()}
        runBlocking {
            app.repository.initialize()
            app.database.travelDao().deleteTrip("KAZ")
            app.database.travelDao().saveTrip("KAZ")
        }
        try {
            device.executeShellCommand("svc wifi disable")
            device.executeShellCommand("svc data disable")
            ActivityScenario.launch(MainActivity::class.java).use {
                assertTrue(device.wait(Until.hasObject(By.textContains("байланыс жоқ")),35000))
                device.findObject(By.text("Сапарларым")).click()
                assertTrue(device.wait(Until.hasObject(By.text("Қазақстан")),5000))
                device.takeScreenshot(File(evidence,"06-offline.png"))
                device.findObject(By.text("Қазақстан")).click()
                device.waitForIdle()
                device.swipe(device.displayWidth/2,device.displayHeight*3/4,device.displayWidth/2,device.displayHeight/4,40)
                assertTrue(device.wait(Until.hasObject(By.clazz("android.widget.EditText")),5000))
                device.findObject(By.clazz("android.widget.EditText")).text="Adapter"
                device.findObject(By.text("Тармақ қосу")).click()
                assertTrue(device.wait(Until.hasObject(By.text("Adapter")),5000))
                device.takeScreenshot(File(evidence,"07-offline-new-item.png"))
                device.pressBack()
                assertTrue(device.wait(Until.hasObject(By.textContains("Орындалды: 0 / 6")),5000))
            }
            device.executeShellCommand("wm size 720x1280")
            device.executeShellCommand("wm density 320")
            // Relaunch after display reconfiguration, so capture uses the new surface.
            ActivityScenario.launch(MainActivity::class.java).use {
                assertTrue(device.wait(Until.hasObject(By.text("Сапарларым")),10000))
                device.findObject(By.text("Сапарларым")).click()
                assertTrue(device.wait(Until.hasObject(By.textContains("Орындалды: 0 / 6")),5000))
                device.waitForIdle()
                assertTrue(device.findObject(By.text("Сапарларым")).visibleBounds.bottom<=device.displayHeight)
                device.takeScreenshot(File(evidence,"09-small-screen.png"))
            }
        } finally {
            device.executeShellCommand("wm size reset")
            device.executeShellCommand("wm density reset")
            device.executeShellCommand("svc wifi enable")
            device.executeShellCommand("svc data enable")
        }
    }

    @Test fun searchSaveChecklistAndRecreate() {
        val app=ApplicationProvider.getApplicationContext<AtlasApplication>()
        runBlocking { app.database.travelDao().deleteTrip("KAZ") }
        val device=UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val evidence=File(app.getExternalFilesDir(null),"evidence").apply {mkdirs()}
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertTrue(device.wait(Until.hasObject(By.text("Қайда барамыз?")),15000))
            device.wait(Until.hasObject(By.textContains("250 ел")),15000)
            device.takeScreenshot(File(evidence,"01-catalog.png"))
            device.findObject(By.clazz("android.widget.EditText")).text="KAZ"
            assertTrue(device.wait(Until.hasObject(By.text("Қазақстан")),5000))
            device.findObject(By.text("Қазақстан")).click()
            assertTrue(device.wait(Until.hasObject(By.text("Сапарға қосу")),5000))
            device.takeScreenshot(File(evidence,"02-country.png"))
            device.findObject(By.text("Сапарға қосу")).click()
            assertTrue(device.wait(Until.hasObject(By.text("Сапарлардан жою")),5000))
            device.swipe(device.displayWidth/2,device.displayHeight*3/4,device.displayWidth/2,device.displayHeight/3,40)
            assertTrue(device.wait(Until.hasObject(By.clazz("android.widget.CheckBox")),5000))
            device.findObject(By.clazz("android.widget.CheckBox")).click()
            assertTrue(device.wait(Until.hasObject(By.textContains("Орындалды: 1 / 5")),5000))
            device.takeScreenshot(File(evidence,"03-checklist.png"))
            scenario.recreate()
            assertTrue(device.wait(Until.hasObject(By.text("Ел туралы")),5000))
            device.pressBack()
            device.findObject(By.text("Сапарларым")).click()
            assertTrue(device.wait(Until.hasObject(By.text("Сапар жоспарлары")),5000))
            assertTrue(device.wait(Until.hasObject(By.textContains("Орындалды: 1 / 5")),5000))
            device.takeScreenshot(File(evidence,"04-trips.png"))
            repeat(5) {scenario.recreate();device.waitForIdle()}
        }
        // This is a scoped regression check, not a proof that every possible leak is absent.
        Thread.sleep(7000)
        Runtime.getRuntime().gc()
        Thread.sleep(2000)
        assertEquals("Retained Activity/View objects after recreation",0,leakcanary.AppWatcher.objectWatcher.retainedObjectCount)
        File(evidence,"memory-check.txt").writeText("AppWatcher retainedObjectCount=0 after 6 recreations and closing ActivityScenario. This covers only the tested scenario.")
    }
}
