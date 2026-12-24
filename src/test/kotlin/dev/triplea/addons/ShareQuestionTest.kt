package dev.triplea.addons

import com.google.gson.Gson
import dev.triplea.addons.config.AddonsConfig
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShareQuestionTest {

    private fun read(json: String) = Gson().fromJson(json, AddonsConfig.Data::class.java)

    @Test
    fun `nothing is shared before answering`() {
        for (d in listOf(AddonsConfig.Data(), read("{}"), read("""{"shareLook":true}"""))) {
            assertFalse(d.sharing)
            assertTrue(d.shareUnanswered)
        }
    }

    @Test
    fun `who had turned it off isn't asked`() {
        val d = read("""{"shareLook":false}""")
        assertFalse(d.sharing)
        assertFalse(d.shareUnanswered)
    }

    @Test
    fun `the answer is kept`() {
        val yes = read("""{"shareLook":true,"shareAnswered":true}""")
        assertTrue(yes.sharing)
        assertFalse(yes.shareUnanswered)
        assertFalse(read("""{"shareLook":false,"shareAnswered":true}""").sharing)
    }
}
