package com.example.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class ChangelogMarkdownTest {

    @Test
    fun removesHiddenCommentsImagesAndExtraBlankLines() {
        val body = "<!-- generated -->\r\n## What's new\r\n\r\n\r\n\r\n- Fixed **snooze**\r\n![logo](https://x/y.png)\r\n"
        assertEquals("## What's new\n\n- Fixed **snooze**", changelogMarkdown(body))
    }

    @Test
    fun emptyOrCommentOnlyBodyGivesNothingToShow() {
        assertEquals("", changelogMarkdown("  \n "))
        assertEquals("", changelogMarkdown("<!-- only a comment -->"))
    }

    @Test
    fun keepsLinksSoTheRendererCanOpenSafeOnes() {
        assertEquals("See [notes](https://example.com)", changelogMarkdown("See [notes](https://example.com)"))
    }
}
