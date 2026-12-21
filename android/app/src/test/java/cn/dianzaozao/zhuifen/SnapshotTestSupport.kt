package cn.dianzaozao.zhuifen

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import cn.dianzaozao.zhuifen.ui.theme.ChasingPointsTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import cn.dianzaozao.zhuifen.ui.theme.ThemeMode
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.robolectric.shadows.ShadowLooper

/** 供 Robolectric `@Config(qualifiers = SNAPSHOT_DEVICE_QUALIFIERS)` 复用的标准手机视口（393x852dp @ xhdpi）。 */
const val SNAPSHOT_DEVICE_QUALIFIERS = "w393dp-h852dp-xhdpi"

private const val SNAPSHOT_DIR_PROPERTY = "chasingpoints.snapshot.dir"
private const val DEFAULT_SNAPSHOT_DIR = "build/outputs/snapshots"

fun snapshotOutputDir(): File {
    val configured = System.getProperty(SNAPSHOT_DIR_PROPERTY)?.trim().orEmpty()
    val directory = if (configured.isNotEmpty()) File(configured) else File(DEFAULT_SNAPSHOT_DIR)
    if (!directory.exists()) {
        directory.mkdirs()
    }
    return directory
}

/**
 * 分别在 [ThemeMode.LIGHT] 与 [ThemeMode.DARK] 下渲染 [content]，断言成功渲染且非全透明，
 * 并将 PNG 落盘到 `<snapshotDir>/<name>_light.png` 与 `<snapshotDir>/<name>_dark.png`。
 *
 * 调用方测试类应标注 `@RunWith(RobolectricTestRunner::class)`、`@GraphicsMode(GraphicsMode.Mode.NATIVE)`
 * 及 `@Config(sdk = [35], qualifiers = SNAPSHOT_DEVICE_QUALIFIERS)`。
 */
fun captureLightAndDarkSnapshots(
    composeRule: ComposeContentTestRule,
    name: String,
    content: @Composable () -> Unit,
) {
    val safeName = name
        .filter { it.isLetterOrDigit() || it == '_' || it == '-' }
        .ifEmpty { "snapshot" }
    val outputDir = snapshotOutputDir()

    var currentMode by mutableStateOf(ThemeMode.LIGHT)
    var generation by mutableIntStateOf(0)
    var hostView: View? = null

    composeRule.setContent {
        hostView = LocalView.current
        key(currentMode, generation) {
            ChasingPointsTheme(themeMode = currentMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(LocalAppPalette.current.page),
                ) {
                    content()
                }
            }
        }
    }

    composeRule.waitForIdle()
    val lightFile = File(outputDir, "${safeName}_light.png")
    captureViewBitmapAndSave(composeRule = composeRule, viewProvider = { hostView }, targetFile = lightFile)

    composeRule.runOnUiThread {
        currentMode = ThemeMode.DARK
        generation += 1
    }
    composeRule.waitForIdle()
    val darkFile = File(outputDir, "${safeName}_dark.png")
    captureViewBitmapAndSave(composeRule = composeRule, viewProvider = { hostView }, targetFile = darkFile)
}

private fun captureViewBitmapAndSave(
    composeRule: ComposeContentTestRule,
    viewProvider: () -> View?,
    targetFile: File,
) {
    var captured: Bitmap? = null
    composeRule.runOnUiThread {
        ShadowLooper.idleMainLooper()
        val view = viewProvider()?.rootView ?: viewProvider()
        assertNotNull("未获取到 Compose 宿主 View: ${targetFile.name}", view)
        val root = view!!
        if (root.width <= 0 || root.height <= 0) {
            val metrics = root.resources.displayMetrics
            root.measure(
                View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY),
            )
            root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        }
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        root.draw(canvas)
        captured = bitmap
    }

    val bitmap = requireNotNull(captured) { "快照渲染为空: ${targetFile.name}" }
    assertTrue("快照宽度应大于 0: ${targetFile.name}", bitmap.width > 0)
    assertTrue("快照高度应大于 0: ${targetFile.name}", bitmap.height > 0)
    assertTrue("快照不应为全透明: ${targetFile.name}", hasNonTransparentPixel(bitmap))

    targetFile.parentFile?.mkdirs()
    FileOutputStream(targetFile).use { stream ->
        val encoded = bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        assertTrue("PNG 编码写入失败: ${targetFile.absolutePath}", encoded)
    }
    assertTrue("快照文件应存在且非空: ${targetFile.absolutePath}", targetFile.isFile && targetFile.length() > 0L)
}

private fun hasNonTransparentPixel(bitmap: Bitmap): Boolean {
    val width = bitmap.width
    val height = bitmap.height
    val row = IntArray(width)
    val stepY = maxOf(1, height / 64)
    val stepX = maxOf(1, width / 64)
    var y = 0
    while (y < height) {
        bitmap.getPixels(row, 0, width, 0, y, width, 1)
        var x = 0
        while (x < width) {
            if ((row[x] ushr 24) > 0) {
                return true
            }
            x += stepX
        }
        y += stepY
    }
    return false
}
