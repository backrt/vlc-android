package org.videolan.television.util

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun tvRepositoryRoot(): File = generateSequence(File(".").canonicalFile) { it.parentFile }
    .first { it.resolve("gradle/libs.versions.toml").isFile && it.resolve("application/television").isDirectory }

class NativeSourceBoundaryTest {
    @Test
    fun repositoryKeepsNativeSourcesAndBuildConfiguration() {
        val root = tvRepositoryRoot()
        val ignoredDirectories = setOf(".git", ".gradle", ".kotlin", ".idea", "build", "node_modules", "out")
        val sourceExtensions = setOf("kt", "kts", "java", "groovy", "gradle", "toml", "xml", "properties", "pro", "yml", "yaml", "lockfile")
        val forbidden = Regex(
            """androidx[.](?:\w+[.])*[c]ompose\b|@[C]omposable\b|\b[s]etContent\b|\b[C]omposeView\b|""" +
                """\b[n]avigation3\b|\b[t]v[-.]material\b|\b[t]v[-.]foundation\b|""" +
                """\b(?:\w+[-.])+[c]ompose\b|\b[c]ompose\s*=""",
        )
        val legacyPath = Regex("""(?:^|/)[c]ompose(?:/|$)""")
        val failures = mutableListOf<String>()
        root.walkTopDown()
            .onEnter { it.name !in ignoredDirectories && !Files.isSymbolicLink(it.toPath()) }
            .filter { it.isFile && it.extension in sourceExtensions }
            .forEach { file ->
                val path = file.relativeTo(root).invariantSeparatorsPath
                if (legacyPath.containsMatchIn(path)) failures += path
                file.useLines { lines ->
                    lines.forEachIndexed { index, line ->
                        if (forbidden.containsMatchIn(line)) failures += "$path:${index + 1}"
                    }
                }
            }
        assertTrue("Unexpected UI framework references:\n${failures.joinToString("\n")}", failures.isEmpty())
    }
}
