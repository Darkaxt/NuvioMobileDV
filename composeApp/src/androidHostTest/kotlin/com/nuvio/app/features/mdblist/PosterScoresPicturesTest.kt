package com.nuvio.app.features.mdblist

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.SuccessResult
import com.nuvio.app.core.ui.NuvioTheme
import com.nuvio.app.core.ui.PosterCardStyleRepository
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.home.components.HomeContinueWatchingSection
import com.nuvio.app.features.home.components.HomePosterCard
import com.nuvio.app.features.rpdb.PosterScoresChoice
import com.nuvio.app.features.settings.PosterScoresChoiceRows
import com.nuvio.app.features.settings.mdbListServerSettings
import com.nuvio.app.features.tracking.WatchProgressSource
import com.nuvio.app.features.watchprogress.ContinueWatchingItem
import com.nuvio.app.features.watchprogress.ContinueWatchingSectionStyle
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.settings_scores_server_address
import nuvio.composeapp.generated.resources.settings_scores_server_address_invalid
import nuvio.composeapp.generated.resources.settings_scores_server_check
import nuvio.composeapp.generated.resources.settings_scores_server_wrong_key
import org.jetbrains.compose.resources.stringResource
import org.junit.After
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test

/** Pictures of the labels and their settings in build/poster-scores, for a look at them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h1100dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PosterScoresPicturesTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var view: View

    @BeforeTest
    fun initialize() {
        initializeScoresStorages()
        PosterCardStyleRepository.clearLocalState()
        MdbListSettingsRepository.onProfileChanged()
    }

    @OptIn(DelicateCoilApi::class)
    @After
    fun forgetPictures() {
        SingletonImageLoader.reset()
        PosterCardStyleRepository.clearLocalState()
    }

    private class Source(scores: Map<Int, Map<String, Int>>) : PosterScoresSource {
        override val sites = MutableStateFlow<List<String>?>(
            listOf("imdb", "tmdb", "trakt", "tomatoes", "metacritic", "letterboxd", "audience", "mal"),
        )
        override val state = MutableStateFlow(
            MdbListScoresState(
                scores = scores.entries.associate { (id, values) ->
                    MdbListTitleRef("imdb", "movie", "tt$id") to MdbListTitleScores(values, givenAtEpochMs = 1)
                },
            ),
        )
        override suspend fun show(visible: List<MdbListTitleRef>, loadedAround: List<MdbListTitleRef>): Nothing = awaitCancellation()
    }

    private val source = Source(
        mapOf(
            1 to mapOf("imdb" to 81),
            2 to mapOf("imdb" to 81, "tmdb" to 72),
            3 to mapOf("imdb" to 81, "tmdb" to 72, "trakt" to 100),
            4 to mapOf("tomatoes" to 93, "metacritic" to 64, "letterboxd" to 77),
            5 to mapOf("audience" to 38, "mal" to 85, "tomatoes" to 41),
        ),
    )

    private fun picture(name: String, content: @Composable () -> Unit) {
        compose.setContent {
            view = LocalView.current
            NuvioTheme { CompositionLocalProvider(LocalPosterScoresSource provides source, content = content) }
        }
        write(name)
    }

    private fun write(name: String) {
        repeat(5) {
            compose.waitForIdle()
            Thread.sleep(100)
        }
        val bitmap = compose.runOnIdle { view.toBitmap() }
        val file = File(File("build/poster-scores").apply { mkdirs() }, "$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The narrowest and the widest poster of a grid on a phone, the usual one of a row, and the widest one to choose. */
    private fun posters(light: Boolean, widthDp: Int) {
        val poster = showPicture(testPoster(light))
        PosterCardStyleRepository.setWidthDp(widthDp)
        picture("phone-${if (light) "light" else "dark"}-$widthDp") {
            Column(Modifier.fillMaxSize().background(Color.Black).padding(12.dp), Arrangement.spacedBy(6.dp)) {
                val cards = listOf(
                    Triple(1, 1f, null), Triple(2, 1f, null), Triple(3, 1f, null), Triple(4, 1f, null), Triple(5, 1f, null),
                    Triple(2, 1f, ListScore(null, 64)), Triple(3, 1.3f, null), Triple(3, 2f, null),
                )
                for (row in cards.chunked(4)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for ((id, fontScale, listScore) in row) {
                        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                            val kind = if (fontScale > 1f) "Text x$fontScale" else if (listScore != null) "Sorted list" else "Film $id"
                            HomePosterCard(MetaPreview("tt$id", "movie", kind, poster = poster), listScore = listScore)
                        }
                    }
                }
            }
        }
    }

    @Test @Config(qualifiers = "w700dp-h480dp-xhdpi") fun narrowOnLight() = posters(light = true, widthDp = 101)
    @Test @Config(qualifiers = "w700dp-h480dp-xhdpi") fun narrowOnDark() = posters(light = false, widthDp = 101)
    @Test @Config(qualifiers = "w700dp-h500dp-xhdpi") fun usualOnLight() = posters(light = true, widthDp = 126)
    @Test @Config(qualifiers = "w700dp-h500dp-xhdpi") fun usualOnDark() = posters(light = false, widthDp = 126)
    @Test @Config(qualifiers = "w900dp-h720dp-xhdpi") fun tabletGridOnLight() = posters(light = true, widthDp = 192)
    @Test @Config(qualifiers = "w900dp-h720dp-xhdpi") fun tabletGridOnDark() = posters(light = false, widthDp = 192)

    private fun continueWatching(light: Boolean) {
        val poster = showPicture(testPoster(light))
        val items = listOf(0.5f, 0f).mapIndexed { index, progress ->
            ContinueWatchingItem(
                parentMetaId = "tt${index + 2}", parentMetaType = "movie", videoId = "tt${index + 2}", title = "Film ${index + 2}",
                subtitle = "", imageUrl = poster, poster = poster, resumePositionMs = 60_000, durationMs = 6_000_000,
                progressFraction = progress,
            )
        }
        picture("continue-watching-${if (light) "light" else "dark"}") {
            Column(Modifier.fillMaxSize().background(Color.Black)) {
                HomeContinueWatchingSection(items, ContinueWatchingSectionStyle.Poster, WatchProgressSource.NUVIO_SYNC)
                HomeContinueWatchingSection(items, ContinueWatchingSectionStyle.Wide, WatchProgressSource.NUVIO_SYNC)
            }
        }
    }

    @Test @Config(qualifiers = "w411dp-h520dp-xhdpi") fun continueWatchingOnLight() = continueWatching(light = true)
    @Test @Config(qualifiers = "w411dp-h520dp-xhdpi") fun continueWatchingOnDark() = continueWatching(light = false)

    @Test
    fun settings() {
        lateinit var check: String
        lateinit var wrongKey: String
        lateinit var address: String
        lateinit var invalid: String
        MdbListSettingsRepository.setServer("https://scores.example", "made-up-key")
        picture("settings-server") {
            check = stringResource(Res.string.settings_scores_server_check)
            wrongKey = stringResource(Res.string.settings_scores_server_wrong_key)
            address = stringResource(Res.string.settings_scores_server_address)
            invalid = stringResource(Res.string.settings_scores_server_address_invalid)
            val settings by MdbListSettingsRepository.uiState.collectAsState()
            LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp)) {
                item { PosterScoresChoiceRows(PosterScoresChoice.OWN_LABELS, isTablet = false) }
                mdbListServerSettings(isTablet = false, settings = settings, check = { MdbListServerCheck.WRONG_KEY })
            }
        }
        compose.onNodeWithText(check).performClick()
        compose.onNodeWithText(wrongKey).assertExists()
        write("settings-server-wrong-key")
        compose.onNode(hasText(address) and hasSetTextAction()).performTextReplacement("http://scores.example")
        compose.onNodeWithText(invalid).assertExists()
        write("settings-server-address")
        MdbListSettingsRepository.setServer("", "")
    }
}

/** Software drawing of a screen under test; without shadows, which no label has. */
internal fun View.toBitmap(): Bitmap =
    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }

/** A busy picture, so a label has to stand out from more than one plain colour. */
internal fun testPoster(light: Boolean): Bitmap = Bitmap.createBitmap(500, 740, Bitmap.Config.ARGB_8888).also { bitmap ->
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val (top, bottom) = if (light) 0xFFFFF6D6.toInt() to 0xFFFAFAFA.toInt() else 0xFF2C303C.toInt() to 0xFF06070A.toInt()
    paint.shader = LinearGradient(0f, 0f, 500f, 740f, top, bottom, Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, 500f, 740f, paint)
    paint.shader = null
    for (index in 0 until 14) {
        val shade = if (light) 170 + index * 5 else 12 + index * 4
        paint.color = android.graphics.Color.rgb(shade, shade, (shade + 12).coerceAtMost(255))
        val x = 30f + index * 37 % 420
        val y = 250f + index * 71 % 470
        canvas.drawOval(x, y, x + 120, y + 90, paint)
    }
}

/** Every picture the app asks for is [picture]; returns an address for it. */
@OptIn(DelicateCoilApi::class)
internal fun showPicture(picture: Bitmap): String {
    val answer = object : Interceptor {
        override suspend fun intercept(chain: Interceptor.Chain) =
            SuccessResult(picture.asImage(), chain.request, DataSource.MEMORY)
    }
    val context: PlatformContext = RuntimeEnvironment.getApplication()
    SingletonImageLoader.setUnsafe(ImageLoader.Builder(context).components { add(answer) }.build())
    return "https://example.org/poster.png"
}
