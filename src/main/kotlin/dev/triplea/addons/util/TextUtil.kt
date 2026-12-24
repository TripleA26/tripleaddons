package dev.triplea.addons.util

/** Hypixel puts literal `§x` / `&x` color codes inside the text, so they must be stripped before matching. */
private val COLOR_CODES = Regex("[§&][xX](?:[§&][0-9a-fA-F]){6}|[§&][0-9a-fk-orA-FK-OR]")

fun String.stripCodes(): String = COLOR_CODES.replace(this, "")
