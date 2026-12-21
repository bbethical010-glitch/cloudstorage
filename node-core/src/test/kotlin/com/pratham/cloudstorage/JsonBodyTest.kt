package com.pratham.cloudstorage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/** The answers Android's org.json gives, which phones relied on before the routes moved here. */
class JsonBodyTest {
    private val body = JsonBody.parse("""{"text":"a","number":7,"half":"2.9","yes":true,"word":"TRUE","none":null,"list":[{"name":"x"}],"one":1}""")

    @Test fun readsTextLikeAndroid() {
        assertEquals(listOf("a", "7", "true", "null", "", "d"),
            listOf(body.optString("text"), body.optString("number"), body.optString("yes"), body.optString("none"), body.optString("missing"), body.optString("missing", "d")))
    }

    @Test fun readsNumbersAndSwitchesLikeAndroid() {
        assertEquals(listOf(7, 2, 5, 5, 5), listOf(body.optInt("number", 5), body.optInt("half", 5), body.optInt("text", 5), body.optInt("yes", 5), body.optInt("missing", 5)))
        assertEquals(listOf(true, true, false, false, true), listOf(body.optBoolean("yes", false), body.optBoolean("word", false), body.optBoolean("one", false), body.optBoolean("missing", false), body.optBoolean("text", true)))
    }

    @Test fun readsItemsAndRefusesOtherShapes() {
        assertEquals(listOf("x"), body.items("list").map { it.optString("name") })
        assertEquals(0, body.items("text").size)
        for (bad in listOf("", "[1]", "nope", "3")) assertFails(bad) { JsonBody.parse(bad) }
        for (bad in listOf("{}", "[1]", "")) assertFails(bad) { JsonBody.parseItems(bad) }
    }
}
