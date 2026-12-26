package com.pratham.cloudstorage

object EasyPassword {
    /** Easy to say on the phone: three words and a number. */
    fun of(pick: (Int) -> Int): String = "${FIRST[pick(FIRST.size)]}-${SECOND[pick(SECOND.size)]}-${THIRD[pick(THIRD.size)]}-${100 + pick(900)}"

    private val FIRST = ("amber brave bright calm clever cosy crisp daring early eager fair fancy fresh gentle glad golden grand happy honest jolly keen kind light little lively lucky " +
        "mellow merry mighty misty modest neat noble proud quick quiet rapid ready round royal shiny silver simple smart smooth snowy soft sunny swift tidy velvet warm wild wise witty young").split(" ")
    private val SECOND = ("apple autumn badger banjo beach berry bird blossom breeze bridge brook canyon castle cedar cherry cloud clover comet coral cricket desert dolphin eagle ember falcon " +
        "feather fern forest fox garden harbour hazel hill island jungle lake lantern lemon lily maple meadow moon mountain ocean olive orchard otter panda pebble pepper pine planet pony " +
        "rabbit rain river robin rocket rose sailor shell sparrow star stone sunset thunder tiger tulip valley violet walnut whale willow wind winter wolf").split(" ")
    private val THIRD = ("anchor arrow basket bell boat book bottle button candle carpet chair clock coin compass cup door drum engine flag flute glove guitar hammer hat jacket jar kettle key " +
        "kite ladder lamp letter map marble mirror needle orange paint paper pencil piano pillow plate pocket puzzle ribbon ring roof rope saddle scarf ship shoe spoon stamp table tent " +
        "ticket tower train trumpet umbrella wagon wheel whistle window").split(" ")
}
