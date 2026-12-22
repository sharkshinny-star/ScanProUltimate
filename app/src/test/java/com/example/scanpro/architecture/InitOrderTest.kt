package com.example.scanpro.architecture

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Kotlin sets up a class's properties and runs its `init` blocks in the order they are written. Anything an `init` block
 * touches (itself, or through a coroutine it starts, or a function it calls) must therefore be declared above it: a
 * property declared lower down is still null at that moment.
 *
 * A coroutine launched on `Dispatchers.Main.immediate` (viewModelScope) runs at once, inside the constructor, so
 * Settings crashed on a OnePlus with a NullPointerException in `SettingsViewModel.refreshUnfinishedImports` (F698).
 * One started on another thread races the constructor and fails only now and then, which is worse.
 *
 * This reads every source file, follows each `init` block into the same file's functions it calls, and fails if any of
 * them uses a property of the same class that is declared after that `init` block.
 */
class InitOrderTest {

    private val sourceRoot: File =
        listOf("src/main/java", "app/src/main/java").map(::File).first { it.isDirectory }

    @Test
    fun init_blocks_use_only_properties_declared_above_them() {
        val problems = sourceRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file -> findProblems(file.readText()).map { "${file.relativeTo(sourceRoot)}: $it" } }
            .toList()
        assertTrue(
            "Move these properties above the init block that uses them (it runs before they are set up):\n" +
                problems.joinToString("\n"),
            problems.isEmpty()
        )
    }

    @Test
    fun the_check_finds_the_settings_crash_pattern() {
        val crashing = """
            class SettingsViewModel : ViewModel() {
                init {
                    viewModelScope.launch { refreshUnfinishedImports() }
                }

                private val _unfinishedImports = MutableStateFlow<Int?>(null)

                private suspend fun refreshUnfinishedImports() {
                    _unfinishedImports.value = 1
                }
            }
        """.trimIndent()
        val fixed = """
            class SettingsViewModel : ViewModel() {
                private val _unfinishedImports = MutableStateFlow<Int?>(null)

                init {
                    viewModelScope.launch { refreshUnfinishedImports() }
                }

                private suspend fun refreshUnfinishedImports() {
                    _unfinishedImports.value = 1
                }
            }
        """.trimIndent()
        assertTrue(findProblems(crashing).single().contains("_unfinishedImports"))
        assertTrue(findProblems(fixed).isEmpty())
    }

    /**
     * Start-up order (performance audit 14): OpenCV's native libraries are loaded from the handler that runs when the
     * main thread is first idle, like the PDF fonts, not from the first line of `Application.onCreate`. Nothing may
     * start the load earlier, and the load must not run at the lowest priority: it holds the lock that every OpenCV
     * caller waits on in `ensureLoaded`, so a starved loader would stall the camera. A caller that needs OpenCV before
     * the handler has run does the load itself, which is why `ensureLoaded` has to stay a load-on-first-call.
     */
    @Test
    fun opencv_is_loaded_once_the_main_thread_is_idle_and_never_at_the_lowest_priority() {
        val application = stripComments(File(sourceRoot, "com/example/scanpro/ScanProApplication.kt").readText())
        val idle = braceBlock(application, application.indexOf('{', application.indexOf("addIdleHandler")))
        assertTrue("the OpenCV load starts from the idle handler", idle.contains(OPENCV_PRELOAD))
        assertTrue("the PDF fonts still load from the idle handler", idle.contains("PdfStandardFonts.load()"))
        assertTrue("the handler runs once", idle.trimEnd('}', ' ', '\n').endsWith("false"))
        val early = sourceRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "OpenCvRuntime.kt" }
            .filter { stripComments(it.readText()).replace(idle, "").contains(OPENCV_PRELOAD) }
            .map { it.relativeTo(sourceRoot).path }
            .toList()
        assertTrue("OpenCV is preloaded outside the idle handler in $early", early.isEmpty())

        val runtime = stripComments(File(sourceRoot, "com/example/scanpro/imaging/OpenCvRuntime.kt").readText())
        assertTrue("ensureLoaded loads on the first call, whoever makes it", Regex("""loaded: Boolean by lazy""").containsMatchIn(runtime))
        assertTrue("ensureLoaded returns that load", Regex("""fun ensureLoaded\(\): Boolean = loaded""").containsMatchIn(runtime))
        assertTrue("the loader thread keeps the default priority", !runtime.contains("priority"))
    }

    private fun findProblems(source: String): List<String> {
        val text = stripComments(source)
        val functions = functionBodies(text)
        val problems = ArrayList<String>()
        for (init in INIT.findAll(text)) {
            val open = text.indexOf('{', init.range.first)
            val body = braceBlock(text, open)
            val later = propertiesDeclaredAfter(text, open + body.length)
            if (later.isEmpty()) continue
            val reached = StringBuilder(body)
            val seen = HashSet<String>()
            val queue = ArrayDeque(listOf(body))
            while (queue.isNotEmpty()) {
                val part = queue.removeFirst()
                for (call in CALL.findAll(part)) {
                    val name = call.groupValues[1].ifEmpty { call.groupValues[2] }
                    if (seen.add(name)) functions[name]?.forEach { queue.add(it); reached.append(it) }
                }
            }
            val used = later.filter { Regex("""\b${Regex.escape(it)}\b""").containsMatchIn(reached) }
            if (used.isNotEmpty()) {
                val line = text.substring(0, init.range.first).count { it == '\n' } + 1
                problems += "init block at line $line uses ${used.sorted()}"
            }
        }
        return problems
    }

    /** Properties with an initialiser or delegate declared in the same class body after [from], up to its end. */
    private fun propertiesDeclaredAfter(text: String, from: Int): List<String> {
        val names = ArrayList<String>()
        var depth = 0
        for (line in text.substring(from).lineSequence()) {
            if (depth == 0) PROPERTY.find(line)?.let { names += it.groupValues[1] }
            for (c in line) if (c == '{') depth++ else if (c == '}') depth--
            if (depth < 0) break
        }
        return names
    }

    private fun functionBodies(text: String): Map<String, List<String>> {
        val bodies = HashMap<String, MutableList<String>>()
        for (match in FUN.findAll(text)) {
            val close = matchingParen(text, match.range.last) ?: continue
            val brace = text.indexOf('{', close)
            val equals = text.indexOf('=', close)
            val newline = text.indexOf('\n', close).let { if (it < 0) text.length else it }
            val body = when {
                brace >= 0 && (equals < 0 || brace < equals) && brace <= newline -> braceBlock(text, brace)
                equals in 0 until newline -> {
                    val lineEnd = text.indexOf('\n', equals).let { if (it < 0) text.length else it }
                    val inner = text.indexOf('{', equals)
                    if (inner in 0 until lineEnd) text.substring(equals, inner) + braceBlock(text, inner)
                    else text.substring(equals, lineEnd)
                }
                else -> continue
            }
            bodies.getOrPut(match.groupValues[1]) { ArrayList() } += body
        }
        return bodies
    }

    private fun matchingParen(text: String, open: Int): Int? {
        var depth = 0
        for (i in open until text.length) {
            if (text[i] == '(') depth++ else if (text[i] == ')' && --depth == 0) return i
        }
        return null
    }

    private fun braceBlock(text: String, open: Int): String {
        var depth = 0
        for (i in open until text.length) {
            if (text[i] == '{') depth++ else if (text[i] == '}' && --depth == 0) return text.substring(open, i + 1)
        }
        return text.substring(open)
    }

    private fun stripComments(source: String): String =
        source.replace(Regex("""/\*[\s\S]*?\*/"""), " ").replace(Regex("""(?m)(^|[^:"])//[^\n]*"""), "$1")

    private companion object {
        const val OPENCV_PRELOAD = "OpenCvRuntime.preloadInBackground()"
        val INIT = Regex("""(?m)^[ \t]*init\s*\{""")
        val FUN = Regex("""\bfun\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?(\w+)\s*\(""")
        val CALL = Regex("""\b(\w+)\s*\(|::(\w+)""")
        val PROPERTY = Regex(
            """^\s*(?:@\w+\s+)*(?:(?:private|internal|protected|public|override|open|lateinit|@Volatile)\s+)*(?:val|var)\s+(\w+)\b[^\n{]*(?:=|\bby\b)"""
        )
    }
}
