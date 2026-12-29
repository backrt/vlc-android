package org.videolan.vlc.gui.dialogs

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TvLayoutParamsTest {
    private val applications = generateSequence(File(".").canonicalFile) { it.parentFile }
        .map { it.resolve("application") }
        .first { it.resolve("vlc-android/src").isDirectory }
    private val vlcSources = applications.resolve("vlc-android/src/org/videolan/vlc/gui")
    private val remoteSources = applications.resolve("remote-access-server/src/main/java/org/videolan/vlc/remoteaccessserver/gui")
    private val tvSources = applications.resolve("television/src/main/java/org/videolan/television/ui")

    @Test
    fun networkServerUsesLinearParamsForTheReparentedPortInputAndItsField() {
        val form = vlcSource("dialogs/NetworkServerDialog").substringAfter("private fun createTvForm(")
            .substringBefore("override fun onViewCreated(")
        assertTrue("The XML port input must be detached before it is wrapped", ".removeView(it)" in form.substringBefore("tvPortField ="))
        val portField = form.substringAfter("tvPortField = TextInputLayout(context).apply {")
            .substringBefore("url.applyTvModalBody()")
        assertTrue(linearParamsFor("addView(editPort").containsMatchIn(portField))
        assertTrue(linearParamsFor("addView(tvPortField").containsMatchIn(form))
    }

    @Test
    fun allProgrammaticTextInputLayoutsPassLinearParamsToMaterial() {
        val constructor = Regex("""\bTextInputLayout\s*\(""")
        val constructions = sourceFiles().flatMap { file ->
            constructor.findAll(file.readText()).map { file.name }.toList()
        }.sorted().toList()
        assertEquals("Check the EditText insertion for each programmatic TextInputLayout",
            listOf("NetworkServerDialog.kt", "RenameDialog.kt"), constructions)

        val renameField = vlcSource("dialogs/RenameDialog").substringAfter("TextInputLayout(context).apply {")
            .substringBefore("val rename =")
        assertTrue(Regex("""addView\(TextInputEditText\(context\)\.apply\s*\{[^}]*},\s*LinearLayout\.LayoutParams\s*\(""")
            .containsMatchIn(renameField))
    }

    @Test
    fun drawerBodiesUseLinearParamsEvenWhenTheirChildIsARecyclerOrFragmentContainer() {
        assertTrue("val body = LinearLayout(context)" in vlcSource("view/TvPlayerDrawer"))
        val insertions = mapOf(
            "dialogs/SelectChapterDialog" to "drawer.body.addView(chapterList",
            "dialogs/VideoControlsSettingsDialog" to "drawer.body.addView(frame",
            "dialogs/TvVideoTracksView" to "root.body.addView(list",
            "helpers/TvVideoBookmarkDrawer" to "drawer.body.addView(listBody",
        )
        insertions.forEach { (file, call) ->
            assertTrue(file, linearParamsFor(call).containsMatchIn(vlcSource(file)))
        }
    }

    @Test
    fun modalColumnsUseLinearParamsForDynamicRowsAndActions() {
        val options = tvSources.resolve("nativeview/ItemOptions.kt").readText()
        val tools = tvSources.resolve("nativeview/CinemaToolDialog.kt").readText()
        assertTrue(linearParamsFor("addView(view").containsMatchIn(options))
        assertTrue(linearParamsFor("group.addView(view").containsMatchIn(tools))
        assertTrue(linearParamsFor("column.addView(view").containsMatchIn(tools))
        assertTrue(linearParamsFor("addView(button").containsMatchIn(vlcSource("TvDialogChrome")))
    }

    @Test
    fun frameConstraintAndRecyclerContainersReceiveTheirOwnParams() {
        assertTrue("addView(this@tvModalScroll, FrameLayout.LayoutParams(" in vlcSource("TvModalDialog"))
        assertTrue("root.addView(this, FrameLayout.LayoutParams(" in vlcSource("view/TvDrawerChrome"))
        assertTrue("addView(list, FrameLayout.LayoutParams(" in vlcSource("helpers/TvVideoBookmarkDrawer"))
        assertTrue("binding.resultDescription.addView(form, ConstraintLayout.LayoutParams(" in
            vlcSource("dialogs/SubtitleDownloaderDialogFragment"))
        assertTrue("layoutParams = RecyclerView.LayoutParams(" in vlcSource("view/TvPlayerDrawer"))
        assertTrue("layoutParams = RecyclerView.LayoutParams(" in vlcSource("helpers/BookmarkAdapter"))
    }

    @Test
    fun nativeUiDoesNotConstructGenericParamsForChildViews() {
        val genericParams = Regex("""\bViewGroup\s*\.\s*(?:Margin)?LayoutParams\s*\(""")
        val offenders = sourceFiles().flatMap { file ->
            // Leanback passes these dimensions to its LayoutManager before assigning the result to a child.
            val source = if (file == tvSources.resolve("nativeview/CinemaEdgeBoundary.kt")) {
                val source = file.readText()
                assertTrue("layoutManager?.generateLayoutParams(dimensions)" in source)
                source.replace("val dimensions = ViewGroup.LayoutParams(width, height)", "")
            } else {
                file.readText()
            }
            genericParams.findAll(source).map { match ->
                "${file.relativeTo(applications)}:${1 + source.take(match.range.first).count { it == '\n' }}"
            }
        }.toList()
        assertEquals("Use the receiving container's LayoutParams for child views", emptyList<String>(), offenders)
    }

    private fun linearParamsFor(call: String) =
        Regex(Regex.escape(call) + """\s*,\s*LinearLayout\.LayoutParams\s*\(""")

    private fun vlcSource(path: String) = vlcSources.resolve("$path.kt").readText()

    private fun sourceFiles() = sequenceOf(vlcSources, remoteSources, tvSources)
        .flatMap { it.walkTopDown() }
        .filter { it.isFile && it.extension in setOf("kt", "java") }
}
