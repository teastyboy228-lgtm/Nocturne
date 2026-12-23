package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TtmlLyricsTest {
    private fun tt(body: String) =
        """<tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata"><body><div>$body</div></body></tt>"""

    @Test
    fun wordTimedLinesBecomeLrc() {
        val result = TtmlLyrics.parse(
            tt("""<p begin="0:01.500" end="3.0"><span begin="1.5">Hel</span><span begin="2">lo</span> <span begin="2.5">world</span><span ttm:role="x-translation">мир</span></p>""")
        )!!

        assertEquals(LrcParser.formatTag(1500) + "Hello world", result.synced)
        assertEquals(3000L, result.lastMs)
    }

    @Test
    fun untimedIsPlain() {
        assertEquals("a\nb", TtmlLyrics.parse(tt("<p>a</p><p>b</p>"))!!.plain)
    }

    @Test
    fun badInputIsRejected() {
        assertNull(TtmlLyrics.parse("not xml"))
        assertNull(TtmlLyrics.parse("<!DOCTYPE x><tt/>"))
    }
}
