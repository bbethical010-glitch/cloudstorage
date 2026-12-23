package com.pratham.cloudstorage

enum class ProblemKind { ERROR, CRASH, MANUAL }

/**
 * One problem as it gets reported. [title] and [code] are the app's own fixed words, so reports of the same problem
 * can be counted together: never put a message, a name, a path or a number that changes in them.
 */
data class AppProblem(
    val title: String,
    val code: String,
    val kind: ProblemKind = ProblemKind.ERROR,
    val happenedAt: Long? = null,
    /** What the app had logged before it closed; only for [ProblemKind.CRASH]. */
    val logBefore: List<String> = emptyList(),
    val screen: String? = null,
)
