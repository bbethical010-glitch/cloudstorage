package com.pratham.cloudstorage

import java.security.SecureRandom

/** How inviting someone went. */
sealed interface Invited {
    /** [message] is what to send. [password] isn't in it. */
    data class Yes(val name: String, val password: String, val message: String) : Invited
    data class No(val why: String, val problem: AppProblem) : Invited
}

/** Gives [name] a sign-in of their own, and the message that brings them to [link]. The owner's own password stays out of it. */
fun invite(accounts: KeyValueStore, link: String?, name: String, role: VaultRole): Invited {
    if (link == null) return Invited.No("Your link isn't ready yet. Turn your cloud on, then try again.", AppProblem("Couldn't invite someone", "INVITE NO_LINK"))
    return try {
        val password = EasyPassword.of(SecureRandom()::nextInt)
        val person = ProfileManager(accounts).create(name, role.roleName, password)
        Invited.Yes(person.displayName, password, Invitation.write(NodeSecurity.getStoredUsername(accounts), link, person.displayName))
    } catch (error: RuntimeException) {
        // A name that is taken, or an owner setup that isn't finished.
        DebugEventLogger.failure("INVITE", error)
        Invited.No(if (error is IllegalArgumentException) error.message ?: "Try another name." else "Finish setting up your own name and password, then try again.",
            AppProblem("Couldn't invite someone", "INVITE ${error.javaClass.simpleName}"))
    }
}
