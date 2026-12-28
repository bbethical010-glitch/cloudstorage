package com.pratham.cloudstorage

/** How good a new password is, for the bar under the field. Only advice: [NodeSecurity] decides what is accepted. */
enum class PasswordStrength(val label: String, /** Of three. */ val bars: Int) {
    TOO_SHORT("Too short", 0), WEAK("Easy to guess", 1), GOOD("Good", 2), STRONG("Strong", 3);

    companion object {
        const val LEAST = 8
        private val COMMON = listOf("password", "passwort", "12345678", "87654321", "qwerty", "asdfgh", "iloveyou", "admin", "welcome", "letmein", "enablit", "abcdefg", "11111111", "00000000")

        fun of(password: String, name: String = ""): PasswordStrength {
            if (password.length < LEAST) return TOO_SHORT
            val low = password.lowercase()
            val kinds = listOf<(Char) -> Boolean>({ it.isLowerCase() }, { it.isUpperCase() }, { it.isDigit() }, { !it.isLetterOrDigit() }).count(password::any)
            // What is left when the well-known part is taken out is all that has to be guessed.
            val known = (COMMON + name.trim().lowercase().takeIf { it.length >= 3 }).filterNotNull().filter { it in low }.maxOfOrNull { it.length } ?: 0
            val length = password.length - known; val different = low.toSet().size
            return when {
                length < 5 || different < 5 -> WEAK
                length >= 16 || length >= 12 && kinds >= 2 -> STRONG
                length >= 12 || length >= LEAST && kinds >= 3 || length >= 10 && kinds >= 2 -> GOOD
                else -> WEAK
            }
        }
    }
}
