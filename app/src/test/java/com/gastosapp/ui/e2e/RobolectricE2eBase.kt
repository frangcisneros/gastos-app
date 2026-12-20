package com.gastosapp.ui.e2e

import android.content.Context
import android.graphics.Rect
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import com.gastosapp.data.AppContainer
import com.gastosapp.data.feedback.DeviceInfo
import com.gastosapp.data.feedback.FeedbackRepository
import com.gastosapp.data.feedback.FeedbackRequestPayload
import com.gastosapp.data.feedback.FeedbackTransport
import com.gastosapp.data.feedback.FeedbackTransportResult
import com.gastosapp.data.feedback.PendingFeedback
import com.gastosapp.data.feedback.PendingFeedbackStore
import com.gastosapp.data.local.AppDatabase
import com.gastosapp.data.preferences.UserPreferencesRepository
import com.gastosapp.ui.GastosAppScaffold
import com.gastosapp.ui.theme.GastosAppTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Base for fast JVM UI E2E tests (Robolectric + Compose UI Test + Room in-memory, no emulator).
 * Inspired by gym-app's RobolectricE2eBase harness.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class RobolectricE2eBase {

    data class Nodo(
        val id: Int,
        val rootIdx: Int,
        val text: String,
        val desc: String,
        val bounds: Rect,
        val clickable: Boolean,
        val editable: Boolean,
        val enabled: Boolean,
        val focused: Boolean,
        val checked: Boolean,
        val scrollable: Boolean,
        val parentId: Int?,
    )

    class ControllableFeedbackTransport : FeedbackTransport {
        var online: Boolean = true
        var nextIssueNumber: Int = 1
        val sentPayloads = mutableListOf<FeedbackRequestPayload>()

        override suspend fun send(payload: FeedbackRequestPayload): FeedbackTransportResult {
            return if (online) {
                sentPayloads.add(payload)
                val issue = nextIssueNumber++
                FeedbackTransportResult.Success(
                    issueNumber = issue,
                    issueUrl = "https://github.com/frangcisneros/gastos-app/issues/$issue",
                )
            } else {
                FeedbackTransportResult.RetryableFailure("Sin conexión a Internet")
            }
        }
    }

    class InMemoryPendingFeedbackStore : PendingFeedbackStore {
        private val items = MutableStateFlow<List<PendingFeedback>>(emptyList())
        override val pendingItems: Flow<List<PendingFeedback>> = items.asStateFlow()

        override suspend fun getAll(): List<PendingFeedback> = items.value

        override suspend fun enqueue(item: PendingFeedback) {
            items.value = items.value.filterNot { it.id == item.id } + item
        }

        override suspend fun remove(id: String) {
            items.value = items.value.filterNot { it.id == id }
        }

        override suspend fun updateError(id: String, error: String?) {
            items.value = items.value.map { if (it.id == id) it.copy(lastError = error) else it }
        }
    }

    private class TestViewModelStoreOwner : ViewModelStoreOwner {
        override val viewModelStore: ViewModelStore = ViewModelStore()
    }

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    protected lateinit var context: Context
    protected lateinit var db: AppDatabase
    protected lateinit var preferences: UserPreferencesRepository
    protected lateinit var fakeFeedbackTransport: ControllableFeedbackTransport
    protected lateinit var pendingFeedbackStore: InMemoryPendingFeedbackStore
    protected lateinit var feedbackRepository: FeedbackRepository
    protected lateinit var container: AppContainer

    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var prefsFile: File
    private var ownerState by mutableStateOf<TestViewModelStoreOwner?>(null)

    protected val displayWidth: Int get() = context.resources.displayMetrics.widthPixels
    protected val displayHeight: Int get() = context.resources.displayMetrics.heightPixels
    protected val uiDensity: Float get() = context.resources.displayMetrics.density

    protected open fun autoLaunchMainApp(): Boolean = true

    @Before
    fun setUpBase() {
        ShadowToast.reset()
        context = ApplicationProvider.getApplicationContext()
        db = AppDatabase.buildInMemory(context)

        dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        prefsFile = File(context.cacheDir, "e2e_prefs_${UUID.randomUUID()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = dataStoreScope) { prefsFile }
        preferences = UserPreferencesRepository(dataStore)

        fakeFeedbackTransport = ControllableFeedbackTransport()
        pendingFeedbackStore = InMemoryPendingFeedbackStore()
        feedbackRepository = FeedbackRepository(
            endpoint = "https://feedback.example.workers.dev/feedback",
            transport = fakeFeedbackTransport,
            store = pendingFeedbackStore,
            deviceInfoProvider = {
                DeviceInfo(
                    appVersion = "0.1.0",
                    versionCode = 100,
                    deviceModel = "Pixel 8",
                    androidVersion = "15",
                    locale = "es_AR",
                )
            },
        )
        container = AppContainer(
            context = context,
            databaseOverride = db,
            preferencesOverride = preferences,
            feedbackRepositoryOverride = feedbackRepository,
        )

        if (autoLaunchMainApp()) {
            ownerState = TestViewModelStoreOwner()
            compose.setContent {
                val owner = ownerState ?: return@setContent
                CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                    key(owner) {
                        GastosAppTheme {
                            GastosAppScaffold(container = container)
                        }
                    }
                }
            }
            waitForIdle()
        }
    }

    @After
    fun tearDownBase() {
        val currentOwner = ownerState
        if (currentOwner != null) {
            runCatching {
                compose.runOnUiThread { currentOwner.viewModelStore.clear() }
            }
        }
        runCatching { dataStoreScope.cancel() }
        runCatching { db.close() }
        runCatching { prefsFile.delete() }
    }

    protected fun waitForIdle() {
        compose.waitForIdle()
        Thread.sleep(20)
        compose.waitForIdle()
    }

    protected fun sleep(ms: Long) {
        Thread.sleep(ms)
        waitForIdle()
    }

    protected fun relaunchApp() {
        val prev = ownerState
        val next = TestViewModelStoreOwner()
        ownerState = next
        waitForIdle()
        if (prev != null) {
            compose.runOnUiThread { prev.viewModelStore.clear() }
        }
    }

    private fun collect(
        node: SemanticsNode,
        rootIdx: Int,
        parentIdx: Int?,
        counter: IntArray,
        out: MutableList<Nodo>,
    ) {
        val idx = counter[0]++
        val b = node.boundsInRoot
        val rect = if (node.parent == null) {
            Rect(0, 0, displayWidth, displayHeight)
        } else {
            Rect(
                b.left.roundToInt(),
                b.top.roundToInt(),
                b.right.roundToInt(),
                b.bottom.roundToInt(),
            )
        }
        val texts = node.config.getOrNull(SemanticsProperties.Text)
            ?.joinToString(" ") { it.text } ?: ""
        val editableText = node.config.getOrNull(SemanticsProperties.EditableText)?.text ?: ""
        val descs = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ") ?: ""
        val editable = node.config.contains(SemanticsActions.SetText) || editableText.isNotEmpty()
        val text = texts.ifBlank { editableText }
        val toggleable = node.config.getOrNull(SemanticsProperties.ToggleableState)
        val checked = toggleable == androidx.compose.ui.state.ToggleableState.On
        val scrollable = node.config.contains(SemanticsActions.ScrollBy) ||
            node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null ||
            node.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null
        if (text.isNotBlank() || descs.isNotBlank() || editable ||
            node.config.contains(SemanticsActions.OnClick) || scrollable || toggleable != null
        ) {
            out.add(
                Nodo(
                    id = idx,
                    rootIdx = rootIdx,
                    text = text,
                    desc = descs,
                    bounds = rect,
                    clickable = node.config.contains(SemanticsActions.OnClick),
                    editable = editable,
                    enabled = !node.config.contains(SemanticsProperties.Disabled),
                    focused = node.config.getOrNull(SemanticsProperties.Focused) == true,
                    checked = checked,
                    scrollable = scrollable,
                    parentId = parentIdx,
                )
            )
        }
        node.children.forEach { collect(it, rootIdx, idx, counter, out) }
    }

    protected fun nodes(): List<Nodo> {
        waitForIdle()
        val rootNodes = compose.onAllNodes(isRoot(), useUnmergedTree = true)
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
        if (rootNodes.isEmpty()) return emptyList()
        val out = mutableListOf<Nodo>()
        val counter = intArrayOf(0)
        rootNodes.forEachIndexed { rootIdx, rootNode ->
            collect(rootNode, rootIdx, null, counter, out)
        }
        return out
    }

    protected fun allTexts(): List<String> =
        nodes().flatMap { listOf(it.text, it.desc) }.filter { it.isNotBlank() }

    private fun topLevelBranches(re: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var depth = 0
        for (ch in re) {
            when (ch) {
                '(' -> { if (depth > 0) cur.append(ch); depth++ }
                ')' -> { depth--; if (depth > 0) cur.append(ch) }
                '|' -> if (depth == 0) { out.add(cur.toString()); cur.clear() } else cur.append(ch)
                else -> cur.append(ch)
            }
        }
        out.add(cur.toString())
        return out
    }

    protected fun patternFor(re: String): Regex {
        val allAnchored = topLevelBranches(re).all {
            it.trim().startsWith("^") && it.trim().endsWith("$")
        }
        val body = if (allAnchored) re else ".*?(?:$re).*"
        return Regex(body, setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    }

    protected fun anyMatch(re: String): List<Nodo> {
        val p = patternFor(re)
        // Reverse root priority so foreground dialog/sheet nodes appear before background nodes
        return nodes()
            .sortedByDescending { it.rootIdx }
            .filter { p.matches(it.text) || p.matches(it.desc) }
            .distinctBy { "${it.rootIdx}|${it.bounds}|${it.text}|${it.desc}" }
    }

    protected fun hasAny(re: String, timeoutMs: Long = 0): Boolean = waitForAny(re, timeoutMs) != null

    protected fun waitForAny(re: String, timeoutMs: Long = 8_000): Nodo? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            anyMatch(re).firstOrNull()?.let { return it }
            if (System.currentTimeMillis() >= deadline) return null
            Thread.sleep(80)
            waitForIdle()
        }
    }

    protected fun requireAny(re: String, timeoutMs: Long = 8_000, what: String = re): Nodo =
        waitForAny(re, timeoutMs)
            ?: throw AssertionError("No apareció /$what/ en ${timeoutMs}ms. Visibles: ${allTexts().take(50)}")

    protected fun clickableTargetOf(n: Nodo): Nodo? {
        if (n.clickable) return n
        val map = nodes().associateBy { it.id }
        var cur: Nodo? = map[n.id]
        var hops = 0
        while (cur != null && !cur.clickable && hops < 8) {
            cur = cur.parentId?.let { map[it] }
            hops++
        }
        return cur?.takeIf { it.clickable } ?: n
    }

    protected fun tapAt(x: Int, y: Int, preferredRootIdx: Int? = null) {
        val roots = compose.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes()
        val idx = preferredRootIdx?.takeIf { it in roots.indices }
            ?: roots.indices
                .filter { i ->
                    val b = roots[i].boundsInRoot
                    x >= b.left && x <= b.right && y >= b.top && y <= b.bottom
                }
                .lastOrNull()
            ?: (roots.indices.maxByOrNull { i -> roots[i].boundsInRoot.width * roots[i].boundsInRoot.height } ?: 0)
        compose.onAllNodes(isRoot(), useUnmergedTree = true)[idx].performTouchInput {
            click(Offset(x.toFloat(), y.toFloat()))
        }
        waitForIdle()
    }

    protected fun tap(nodo: Nodo) {
        val target = clickableTargetOf(nodo) ?: nodo
        val b = target.bounds
        tapAt(b.centerX(), b.centerY(), preferredRootIdx = target.rootIdx)
    }

    protected fun tapAny(re: String, timeoutMs: Long = 8_000): Nodo {
        val nodo = requireAny(re, timeoutMs)
        tap(nodo)
        return nodo
    }

    protected fun tapIfAny(re: String, timeoutMs: Long = 0): Boolean {
        val nodo = waitForAny(re, timeoutMs) ?: return false
        tap(nodo)
        return true
    }

    protected fun enterTextByLabel(labelRegex: String, value: String, timeoutMs: Long = 5_000) {
        val p = patternFor(labelRegex)
        val matcher = SemanticsMatcher("editable($labelRegex)") { node ->
            if (!node.config.contains(SemanticsActions.SetText)) return@SemanticsMatcher false
            val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty()
            val editable = node.config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
            p.matches(text) || p.matches(editable)
        }
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            val matches = compose.onAllNodes(matcher, useUnmergedTree = false)
            val count = matches.fetchSemanticsNodes(atLeastOneRootRequired = false).size
            if (count > 0) {
                val target = matches[count - 1]
                runCatching { target.performScrollTo() }
                target.performTextReplacement(value)
                waitForIdle()
                return
            }
            if (System.currentTimeMillis() >= deadline) {
                throw AssertionError(
                    "No se encontró campo editable /$labelRegex/ en ${timeoutMs}ms. Visibles: ${allTexts().take(50)}"
                )
            }
            Thread.sleep(80)
            waitForIdle()
        }
    }

    protected fun scrollAndTap(re: String, maxSwipes: Int = 5) {
        val p = patternFor(re)
        val matcher = SemanticsMatcher("clickable($re)") { node ->
            if (!node.config.contains(SemanticsActions.OnClick)) return@SemanticsMatcher false
            val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty()
            val desc = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty()
            p.matches(text) || p.matches(desc)
        }
        for (attempt in 0..maxSwipes) {
            val matches = compose.onAllNodes(matcher, useUnmergedTree = false)
            val count = matches.fetchSemanticsNodes(atLeastOneRootRequired = false).size
            if (count > 0) {
                val target = matches[count - 1]
                runCatching { target.performScrollTo() }
                target.performClick()
                waitForIdle()
                return
            }
            if (attempt < maxSwipes) {
                swipeUp()
            }
        }
        throw AssertionError("No se encontró elemento clickable /$re/ tras $maxSwipes scrolls. Visibles: ${allTexts().take(50)}")
    }

    protected fun scrollToFind(re: String, maxSwipes: Int = 5): Nodo {
        waitForAny(re, 300)?.let { return it }
        repeat(maxSwipes) {
            swipeUp()
            waitForAny(re, 250)?.let { return it }
        }
        return requireAny(re, 2_000)
    }

    protected fun swipePx(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long = 150) {
        val roots = compose.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes()
        val idx = roots.indices.lastOrNull() ?: 0
        compose.onAllNodes(isRoot(), useUnmergedTree = true)[idx].performTouchInput {
            swipe(Offset(x1.toFloat(), y1.toFloat()), Offset(x2.toFloat(), y2.toFloat()), durationMs)
        }
        waitForIdle()
    }

    protected fun swipeUp() = swipePx(
        displayWidth / 2, (displayHeight * 0.72).toInt(),
        displayWidth / 2, (displayHeight * 0.28).toInt(), 80
    )

    protected fun swipeDown() = swipePx(
        displayWidth / 2, (displayHeight * 0.28).toInt(),
        displayWidth / 2, (displayHeight * 0.78).toInt(), 80
    )

    protected fun navigateToTab(label: String) {
        tapAny("^$label$")
    }

    protected fun latestToastText(): String? = ShadowToast.getTextOfLatestToast()

    // ---------- DB ----------
    protected fun dbQueryInt(sql: String, fallback: Int = 0): Int =
        db.openHelper.readableDatabase.query(sql).use { c -> if (c.moveToFirst()) c.getInt(0) else fallback }

    protected fun waitDb(timeoutMs: Long = 5_000, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            waitForIdle()
            if (runCatching(predicate).getOrDefault(false)) return
            Thread.sleep(60)
        }
        waitForIdle()
        if (!predicate()) throw AssertionError("Condición de DB no se cumplió en ${timeoutMs}ms")
    }

    // ---------- Legibility checks (ported from gym-app) ----------
    protected fun pxToDp(px: Int): Float = px / uiDensity

    private val navOrSystem = Regex(
        "^\\s*(inicio|an[aá]lisis|ahorros|ajustes|feedback|feedback\\s*\\(\\d+\\)|" +
            "cancelar|guardar|enviar|eliminar|aceptar|ok|ars|usd|gasto|ingreso|interna|" +
            "bug|idea|otro|separado|todo\\s+en\\s+ars|todo\\s+en\\s+usd|reintentar\\s+env[ií]o)\\s*$",
        RegexOption.IGNORE_CASE,
    )

    protected fun assertTextsLegible(scope: String, allowEllipsis: Boolean = false): List<String> {
        val visibles = nodes().filter {
            (it.text.isNotBlank() || it.desc.isNotBlank()) && it.bounds.width() > 0 && it.bounds.height() > 0
        }
        val problems = mutableListOf<String>()
        for (n in visibles) {
            val label = n.text.ifBlank { n.desc }
            val wDp = pxToDp(n.bounds.width())
            val hDp = pxToDp(n.bounds.height())
            val where = "\"${label.take(60)}\" ${String.format("%.1f", wDp)}x${String.format("%.1f", hDp)} dp"
            if (!allowEllipsis && (n.text.contains("…") || n.text.contains("..."))) {
                problems.add("ellipsis: $where")
            }
            if (label.trim().length > 1 && hDp > 1.6 * wDp) problems.add("apilado: $where")
            if (n.bounds.height() > displayHeight * 0.35) problems.add("desbordado: $where")
            val atEdge = n.bounds.left <= 1 || n.bounds.right >= displayWidth - 1
            if (atEdge && !navOrSystem.matches(label.trim())) problems.add("borde: $where")
        }
        println("[legible] $scope: ${visibles.size - problems.size} nodos ok")
        if (problems.isNotEmpty()) {
            throw AssertionError("[legible] $scope: ${problems.size} problema(s):\n" + problems.joinToString("\n"))
        }
        return problems
    }
}
