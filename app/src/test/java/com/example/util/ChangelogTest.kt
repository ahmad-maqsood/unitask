package com.example.util

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChangelogTest {

    @Test
    fun listsPublishedReleasesAndSkipsDraftsAndUntagged() {
        val list = Changelog.parseReleases(
            """[
              {"tag_name":"v4.8.0","name":"UniTask 4.8.0","body":"## What's new\r\n\r\n- A\r\n","published_at":"2026-11-20T10:00:00Z","html_url":"https://github.com/x/y/releases/tag/v4.8.0","draft":false,"prerelease":false},
              {"tag_name":"v4.9.0","name":"Soon","body":"x","draft":true},
              {"tag_name":"v4.7.0-beta.1","name":null,"body":null,"published_at":null,"html_url":"u","prerelease":true},
              {"tag_name":"  ","name":"No tag"}
            ]"""
        )
        assertEquals(2, list.size)
        assertEquals("v4.8.0", list[0].tag)
        assertEquals("UniTask 4.8.0", list[0].name)
        assertEquals("## What's new\n\n- A", list[0].body)
        assertEquals("2026-11-20T10:00:00Z", list[0].publishedAt)
        assertFalse(list[0].prerelease)
        // No title, body or date: the tag stands in for the title and the rest is empty.
        assertEquals("v4.7.0-beta.1", list[1].name)
        assertEquals("", list[1].body)
        assertEquals("", list[1].publishedAt)
        assertTrue(list[1].prerelease)
    }

    @Test
    fun emptyListIsFineButNonListsAreRejected() {
        assertTrue(Changelog.parseReleases("[]").isEmpty())
        assertFailsWithJson("not json")
        // GitHub answers an error with an object, not a list.
        assertFailsWithJson("""{"message":"Not Found"}""")
    }

    @Test
    fun installedVersionMatchesTheTagWithOrWithoutV() {
        assertTrue(Changelog.isInstalled("v4.8.0", "4.8.0"))
        assertTrue(Changelog.isInstalled("4.8.0", "v4.8.0"))
        assertTrue(Changelog.isInstalled("v4.8.0-beta.1", "4.8.0-beta.1"))
        assertFalse(Changelog.isInstalled("v4.8.0", "4.8.1"))
        assertFalse(Changelog.isInstalled("v4.8.0", "4.8.0-beta.1"))
    }

    private fun assertFailsWithJson(text: String) {
        try {
            Changelog.parseReleases(text)
            throw AssertionError("Expected a JSONException for: $text")
        } catch (_: JSONException) {
            // expected
        }
    }
}
