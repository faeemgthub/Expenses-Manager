package com.example.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device / CI Macrobenchmark suite measuring Cold Startup and Compose scroll frame timings
 * for the Expense Manager app. Requires a physical device or API 29+ emulator:
 * `./gradlew :benchmark:connectedBenchmarkAndroidTest`
 */
@RunWith(AndroidJUnit4::class)
class StartupAndScrollBenchmark {

    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    fun coldStartup() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.COLD,
        compilationMode = CompilationMode.Partial()
    ) {
        pressHome()
        startActivityAndWait()
    }

    @Test
    fun scrollHomeAndActivityLists() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
        setupBlock = {
            pressHome()
            startActivityAndWait()
        }
    ) {
        device.wait(Until.hasObject(By.pkg(TARGET_PACKAGE).depth(0)), 5_000)
        val width = device.displayWidth
        val height = device.displayHeight

        // Scroll Home screen vertically
        repeat(2) {
            device.swipe(width / 2, (height * 0.75f).toInt(), width / 2, (height * 0.25f).toInt(), 18)
            device.waitForIdle()
        }

        // Switch to Activity tab if visible and scroll its transaction list
        val activityTab = device.findObject(By.textContains("Activity"))
        if (activityTab != null) {
            activityTab.click()
            device.waitForIdle()
            val list = device.findObject(By.scrollable(true))
            if (list != null) {
                list.setGestureMargin(device.displayWidth / 6)
                list.fling(Direction.DOWN)
                device.waitForIdle()
                list.fling(Direction.UP)
            } else {
                device.swipe(width / 2, (height * 0.7f).toInt(), width / 2, (height * 0.2f).toInt(), 20)
            }
        }
    }

    companion object {
        private const val TARGET_PACKAGE = "com.aistudio.expensemanager.vkxrtm"
    }
}
