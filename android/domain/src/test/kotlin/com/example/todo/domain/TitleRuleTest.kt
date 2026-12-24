package com.example.todo.domain

import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.Test

class TitleRuleTest {
    // Written out again from spec/README.md, so that a slip in the domain's list shows.
    private val specWhitespace: List<Int> =
        (0x09..0x0D) + 0x20 + 0x85 + 0xA0 + 0x1680 + (0x2000..0x200A) + 0x2028 + 0x2029 + 0x202F + 0x205F + 0x3000

    private fun assertInvalid(title: String) {
        assertFailsWith<TodoError.InvalidTitle> { cleanTitle(title) }
    }

    @Test
    fun `only the 25 whitespace characters are removed, and only at the ends`() {
        assertEquals(25, specWhitespace.size)
        // Every UTF-16 unit that can stand on its own in a title.
        for (code in (0x0000..0xFFFF) - (0xD800..0xDFFF)) {
            val c = code.toChar()
            val kept = "a${c}b"
            val expected = if (code in specWhitespace) kept else "$c$c$kept$c"
            assertEquals(expected, cleanTitle("$c$c$kept$c"), "U+%04X".format(code))
        }
    }

    @Test
    fun `a title of nothing or only whitespace is invalid`() {
        assertInvalid("")
        for (code in specWhitespace) assertInvalid(code.toChar().toString())
    }

    @Test
    fun `the length counts code points after trimming`() {
        for (letter in listOf("a", "가", "😀")) {
            assertEquals(letter.repeat(200), cleanTitle("  ${letter.repeat(200)}  "))
            assertInvalid(letter.repeat(201))
        }
    }

    @Test
    fun `half of a surrogate pair is invalid`() {
        for (title in listOf("\uD83D", "\uDE00", "a\uD83D", "\uD83Da", "a\uDE00b", "\uDE00\uD83D", "😀\uD83D")) {
            assertInvalid(title)
        }
    }
}
