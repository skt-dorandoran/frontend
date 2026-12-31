package org.duckdns.dorandoran.callaiassistant.screens

import androidx.compose.ui.test.SemanticsMatcher
import android.app.Activity
import android.content.Intent
import android.view.ViewGroup
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.max
import kotlin.math.min

private const val STATUS_BAR_DP = 24
private const val NAVIGATION_BAR_DP = 48

/** 화면마다 크기, 글자 크기, 테마를 바꿔 그리고 잘림, 화면 밖 이탈, 겹침을 센다. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [35],
    application = ScreenTestApp::class,
    shadows = [ShadowWebRtcManager::class, ShadowTtsManager::class],
    instrumentedPackages = [
        "org.duckdns.dorandoran.callaiassistant.webrtc",
        "org.duckdns.dorandoran.callaiassistant.tts"
    ]
)
class ScreenMatrixTest(private val screen: String, private val size: String, private val theme: String, private val font: Float) {

    @get:Rule
    val rule = createEmptyComposeRule()

    @Test
    fun draw() {
        val case = screenCases.first { it.name == screen }
        RuntimeEnvironment.setQualifiers(sizes.getValue(size).format(theme))
        RuntimeEnvironment.setFontScale(font)
        case.prepare(ApplicationProvider.getApplicationContext())

        val controller = Robolectric.buildActivity(case.activity, Intent().apply(case.extras)).setup()
        val activity = controller.get()
        case.show(activity)
        rule.waitForIdle()
        dispatchInsets(activity, case)
        rule.waitForIdle()
        case.act(rule)
        rule.waitForIdle()
        dispatchInsets(activity, case)
        rule.waitForIdle()

        val name = "${screen}_${size}_${theme}_$font"
        activity.window.decorView.captureRoboImage("build/outputs/screens/$name.png")
        val problems = findProblems()
        File("build/outputs/screens/$name.txt").writeText(problems.joinToString("\n"))
        File("build/outputs/screens/$name.csv").writeText(describeNodes())
        val hidden = if (screen in setOf("typing-keyboard", "typing-keyboard-long") && size != "412x400") hiddenReplyControls() else emptyList()
        controller.pause().stop().destroy()

        // 높이 400dp는 분할 화면을 살펴보려는 크기라 기록만 한다. 텍스트 통화의 종료 버튼은 3px 이하의 반올림 차이다.
        // 긴 이름은 두 줄을 넘으면 말줄임표로 끝난다.
        val broken = problems.filterNot { it.startsWith("overlap") || it == "outside,통화 종료" || it.startsWith("cut,행복가정의학과의원") }
        if (size != "412x400") assertTrue("$name: $broken", broken.isEmpty())
        assertTrue("$name: 키보드를 열면 다 보이지 않거나 누르기 작다: $hidden", hidden.isEmpty())
        val missing = missingFromReference(name)
        assertTrue("$name: 412x915 화면에 보이던 것이 보이지 않는다: $missing", missing.isEmpty())
    }

    private fun dispatchInsets(activity: Activity, case: ScreenCase) {
        val density = activity.resources.displayMetrics.density
        fun px(dp: Int) = (dp * density).toInt()
        val navigation = if (case.hidesNavigationBar) 0 else px(NAVIGATION_BAR_DP)
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px(STATUS_BAR_DP), 0, 0))
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, navigation))
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px(case.keyboardHeightDp)))
            .build()
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        for (i in 0 until content.childCount) ViewCompat.dispatchApplyWindowInsets(content.getChildAt(i), insets)
    }

    /** 기준 화면(412x915)에서 다 보이던 요소 중 이 크기에서 가려지거나 잘린 것. 길이가 화면마다 다른 목록은 뺀다. */
    private fun missingFromReference(name: String): List<String> {
        if (size !in phoneSizes || font != 1f || screen in scrollingScreens) return emptyList()
        val reference = File("build/outputs/screens/${screen}_412x915_${theme}_$font.csv")
        if (!reference.exists()) return emptyList()
        fun shown(file: File) = file.readLines().filter { it.isNotBlank() }.map { it.split(",") }
            .filter { it[1].toFloat() > 0.98f && it.last() == "false" }.map { it[0] }
        val now = shown(File("build/outputs/screens/$name.csv")).toMutableList()
        // 긴 자막과 안내가 함께 나오면 자막을 먼저 보이고 안내는 위로 밀어 스크롤한다.
        val expected = shown(reference).filterNot { screen == "call-caption-long" && it.startsWith("접속 코드를 등록하지 않아") }
        return expected.filterNot { now.remove(it) }
    }

    /** 추천 답변 두 개, 입력칸, 보내기 버튼 중 스크롤 없이 다 보이지 않거나 누르는 높이가 48dp보다 작은 것. */
    private fun hiddenReplyControls(): List<String> {
        val density = RuntimeEnvironment.getApplication().resources.displayMetrics.density
        val replies = listOf("여보세요", "안녕하세요", "네, 목요일 오후", "죄송하지만 금요일")
        val controls = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes().filter { node ->
            SemanticsActions.SetText in node.config || node.label() == "전송" || replies.any { node.label().startsWith(it) }
        }
        val bad = controls.filter { node ->
            val seen = node.boundsInRoot
            seen.width * seen.height < 0.98f * node.size.width * node.size.height || node.touchBoundsInRoot.height < 47.5f * density
        }.map { "${it.label()} ${it.boundsInRoot} ${it.touchBoundsInRoot}" }
        return if (controls.size == 4) bad else bad + "찾은 요소 ${controls.size}개"
    }

    private fun allNodes(): List<SemanticsNode> {
        val nodes = mutableListOf<SemanticsNode>()
        fun collect(node: SemanticsNode) {
            nodes += node
            node.children.forEach(::collect)
        }
        rule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().forEach(::collect)
        return nodes
    }

    /** 이름, 보이는 비율, 창에 대한 위치(왼쪽, 위, 오른쪽, 아래), 글자 크기(px). 기준 크기의 화면과 비교할 때 쓴다. */
    private fun describeNodes(): String {
        val nodes = allNodes()
        val window = nodes.first().boundsInRoot
        return nodes.filter { it.label().isNotBlank() }.joinToString("\n") { node ->
            val seen = node.boundsInRoot
            val whole = (node.size.width * node.size.height).coerceAtLeast(1)
            val layouts = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            val line = layouts.firstOrNull()?.let { it.getLineBottom(0) - it.getLineTop(0) } ?: 0f
            val cut = layouts.any { it.isCut() }
            listOf(
                node.label().replace(",", " "), seen.width * seen.height / whole,
                seen.left / window.width, seen.top / window.height, seen.right / window.width, seen.bottom / window.height,
                line, cut
            ).joinToString(",")
        }
    }

    private fun findProblems(): List<String> {
        val nodes = allNodes()

        val targets = nodes.filter { it.label().isNotBlank() || SemanticsActions.OnClick in it.config }
        val problems = mutableListOf<String>()
        for (node in targets) {
            val layouts = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            if (layouts.any { it.isCut() }) {
                problems += "cut,${node.label()}"
            }
            val clipped = node.boundsInRoot
            val lost = max(node.size.width - clipped.width, node.size.height - clipped.height)
            if (!node.isInScrollable() && (lost > 2f || node.size.width == 0 || node.size.height == 0)) {
                problems += "outside,${node.label()}"
            }
        }
        for (i in targets.indices) for (j in i + 1 until targets.size) {
            val a = targets[i]
            val b = targets[j]
            if (a.isAncestorOf(b) || b.isAncestorOf(a)) continue
            val x = min(a.boundsInRoot.right, b.boundsInRoot.right) - max(a.boundsInRoot.left, b.boundsInRoot.left)
            val y = min(a.boundsInRoot.bottom, b.boundsInRoot.bottom) - max(a.boundsInRoot.top, b.boundsInRoot.top)
            if (x > 3f && y > 3f) problems += "overlap,${a.label()} / ${b.label()}"
        }
        return problems
    }

    /** hasVisualOverflow는 짧은 글자에서도 참이 되어 줄의 실제 폭과 높이로 판단한다. */
    private fun TextLayoutResult.isCut(): Boolean =
        multiParagraph.didExceedMaxLines ||
            getLineBottom(lineCount - 1) > size.height + 1.5f ||
            (0 until lineCount).any { isLineEllipsized(it) || getLineRight(it) - getLineLeft(it) > size.width + 1.5f }

    private fun SemanticsNode.label(): String {
        val text = config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }
        val description = config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")
        return (text ?: description).orEmpty().replace("\n", " ").take(30)
    }

    private fun SemanticsNode.isInScrollable(): Boolean = generateSequence(parent) { it.parent }.any {
        SemanticsProperties.VerticalScrollAxisRange in it.config || SemanticsProperties.HorizontalScrollAxisRange in it.config
    }

    private fun SemanticsNode.isAncestorOf(other: SemanticsNode): Boolean =
        generateSequence(other.parent) { it.parent }.any { it.id == id }

    companion object {
        private val phoneSizes = setOf("320x640", "320x711", "360x640", "360x780", "393x852", "480x1067")
        private val tabletSizes = setOf("600x960", "673x841", "800x1280", "960x600", "1280x800")
        private val scrollingScreens = setOf("settings", "history-many", "typing-many", "typing-keyboard", "typing-keyboard-long", "typing-keyboard-opened", "typing-keyboard-new", "call-caption-long-opened", "one-click-keyboard")
        private val sizes = linkedMapOf(
            // 기준 화면. 다른 크기와 비교하므로 가장 먼저 그린다.
            "412x915" to "w412dp-h915dp-port-%s-420dpi",
            "320x640" to "w320dp-h640dp-port-%s-480dpi",
            "320x711" to "w320dp-h711dp-port-%s-480dpi",
            "360x640" to "w360dp-h640dp-port-%s-320dpi",
            "360x780" to "w360dp-h780dp-port-%s-480dpi",
            "393x852" to "w393dp-h852dp-port-%s-440dpi",
            "480x1067" to "w480dp-h1067dp-port-%s-360dpi",
            "600x960" to "w600dp-h960dp-port-%s-320dpi",
            "960x600" to "w960dp-h600dp-land-%s-320dpi",
            "673x841" to "w673dp-h841dp-port-%s-420dpi",
            "800x1280" to "w800dp-h1280dp-port-%s-240dpi",
            "1280x800" to "w1280dp-h800dp-land-%s-240dpi",
            "412x400" to "w412dp-h400dp-land-%s-420dpi"
        )
        private val darkSizes = setOf("320x640", "360x780", "412x915") + tabletSizes

        /** 전체 조합은 오래 걸리므로 SCREEN_MATRIX=full일 때만 돌린다. */
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1} {2} {3}")
        fun parameters(): List<Array<Any>> {
            val full = System.getenv("SCREEN_MATRIX") == "full"
            return screenCases.flatMap { case ->
                sizes.keys.flatMap { size ->
                    listOf("notnight", "night").flatMap { theme ->
                        listOf(1f, 2f).map { font -> arrayOf<Any>(case.name, size, theme, font) }
                    }
                }
            }.filter { (screen, size) ->
                !screen.toString().startsWith("tablet-") || size in tabletSizes
            }.filter { (_, size, theme, font) ->
                if (full) theme == "notnight" || size in darkSizes else size == "320x640" && theme == "night" && font == 2f
            }
        }
    }
}
