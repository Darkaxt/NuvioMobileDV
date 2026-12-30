package com.nuvio.tv.ui.components

import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.SuccessResult
import com.nuvio.tv.data.mdblist.MdbListScoresState
import com.nuvio.tv.data.mdblist.MdbListTitleRef
import com.nuvio.tv.data.mdblist.MdbListTitleScores
import com.nuvio.tv.data.mdblist.PosterScoresSource
import com.nuvio.tv.data.mdblist.ServerTitleNumbers
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog

/** [compose] with an activity the test application does not declare; the app's picture loader is reset afterwards. */
internal fun tvRules(compose: ComposeTestRule): RuleChain = RuleChain.outerRule(object : ExternalResource() {
    override fun before() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
    }

    @OptIn(DelicateCoilApi::class)
    override fun after() = SingletonImageLoader.reset()
}).around(compose)

/** An open dialog is a window of its own and receives the keys. */
internal fun ComposeTestRule.press(key: Key) {
    onAllNodes(isRoot()).onLast().performKeyInput { pressKey(key) }
    settle()
}

/**
 * [ComposeTestRule.waitForIdle], also with a text field in a dialog: such a field wants one more layout, which a device
 * does when it draws the window. Robolectric draws none, and the test would wait for it until it fails. The library only
 * asks the window for its layout again and again while it waits, so the missing part follows each of those.
 */
internal fun ComposeTestRule.settle() {
    repeat(20) {
        mainClock.advanceTimeByFrame()
        runOnUiThread {
            shadowOf(Looper.getMainLooper()).idle()
            val window = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView ?: return@runOnUiThread
            if (laidOut?.get() !== window) {
                laidOut = WeakReference(window)
                window.viewTreeObserver.addOnGlobalLayoutListener { window.layOutContent() }
            }
            window.layOutContent()
        }
    }
    waitForIdle()
}

private var laidOut: WeakReference<View>? = null

private fun View.layOutContent() {
    (this as? RootForTest)?.measureAndLayoutForTest()
    if (this is ViewGroup) for (index in 0 until childCount) getChildAt(index).layOutContent()
}

/** Scores by the number of "tt" ids; it counts how often a card came up and asked. */
internal class TestPosterScores(sites: List<String>?, vararg scores: Pair<Int, Map<String, Int>>) : PosterScoresSource {
    override val sites = MutableStateFlow(sites)
    override val state = MutableStateFlow(
        MdbListScoresState(scores = scores.associate { (id, values) -> ref(id) to MdbListTitleScores(values, givenAtEpochMs = 1) })
    )
    override val numbers = MutableStateFlow(ServerTitleNumbers.Known())
    val wants = AtomicInteger()

    override suspend fun show(visible: List<MdbListTitleRef>, loadedAround: List<MdbListTitleRef>): Nothing {
        wants.incrementAndGet()
        awaitCancellation()
    }

    fun answer(id: Int, values: Map<String, Int>) {
        state.value = state.value.let { it.copy(scores = it.scores + (ref(id) to MdbListTitleScores(values, givenAtEpochMs = 2))) }
    }

    private fun ref(id: Int) = MdbListTitleRef("imdb", "movie", "tt$id")
}

internal val isCard = SemanticsMatcher("card") { SemanticsActions.OnClick in it.config }

/** What a screen reader says about a card's pictures, in this order. */
internal fun SemanticsNode.spoken(): String = config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()

internal fun ComposeTestRule.spokenCards(): List<String> = onAllNodes(isCard).fetchSemanticsNodes().map { it.spoken() }

/** Software drawing of a screen under test. */
internal fun View.toBitmap(): Bitmap =
    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }

/** A busy picture, so a label has to stand out from more than one plain colour. */
internal fun testPoster(light: Boolean): Bitmap = Bitmap.createBitmap(500, 750, Bitmap.Config.ARGB_8888).also { bitmap ->
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val (top, bottom) = if (light) 0xFFFFF6D6.toInt() to 0xFFFAFAFA.toInt() else 0xFF2C303C.toInt() to 0xFF06070A.toInt()
    paint.shader = LinearGradient(0f, 0f, 500f, 750f, top, bottom, Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, 500f, 750f, paint)
    paint.shader = null
    for (index in 0 until 14) {
        val shade = if (light) 170 + index * 5 else 12 + index * 4
        paint.color = android.graphics.Color.rgb(shade, shade, (shade + 12).coerceAtMost(255))
        val x = 30f + index * 37 % 420
        val y = 250f + index * 71 % 470
        canvas.drawOval(x, y, x + 120, y + 90, paint)
    }
}

/** Every web picture is [picture]; returns an address for it. The app's own logos are still decoded. */
@OptIn(DelicateCoilApi::class)
internal fun showPicture(picture: Bitmap): String {
    val answer = Interceptor { chain ->
        if (chain.request.data is String) SuccessResult(picture.asImage(), chain.request, DataSource.MEMORY) else chain.proceed()
    }
    val app = ApplicationProvider.getApplicationContext<Application>()
    SingletonImageLoader.setUnsafe(ImageLoader.Builder(app).components { add(answer) }.build())
    return "https://example.org/poster.png"
}
