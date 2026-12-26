package com.pratham.cloudstorage.desktop.secrets

import com.sun.jna.Callback
import com.sun.jna.CallbackReference
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.platform.win32.Advapi32
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.Ole32
import com.sun.jna.platform.win32.WinNT
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import java.awt.Window
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/** What came of asking whether it is really the owner of this computer account. Only [YES] is a proof. */
enum class OwnerAnswer { YES, NO,
    /** The account has no password, so there is nothing to prove it with. */
    NO_PASSWORD }

/**
 * The system itself asks, in its own window: Touch ID, Apple Watch or the Mac's password; Windows Hello or the Windows
 * password. A Mac tells Enablit only the answer; what Windows hands over goes straight back to Windows to be checked, and
 * is wiped. Waits for the person, so never on the window's thread. Anything but a clear
 * answer is an [IOException], never a yes.
 */
fun askOwner(over: Window?): OwnerAnswer = asking {
    if (onMac) when (val code = MacOwner.ask("set a new password for your cloud", mayAsk = true)) {
        0L -> OwnerAnswer.YES
        // Not accepted, Cancel, the system's own end (a locked screen, say), ended by the app.
        -1L, -2L, -4L, -9L -> OwnerAnswer.NO
        // LAError.h; the second is what a Mac without a password has been seen to say.
        -5L, -1000L -> OwnerAnswer.NO_PASSWORD
        else -> throw IOException("The Mac couldn't ask who it is ($code)")
    } else WindowsOwner.ask(over)
}

/** The same calls without a window and without a person, for the check of the built app: it has to end in a clean "no". */
object OwnerCheckCheck {
    fun run(): String = asking {
        if (onMac) MacOwner.ask("check Enablit", mayAsk = false).let { check(it != 0L) { "said yes without asking" }; "refused=$it" }
        else WindowsOwner.tryNobody().let { check(it == WindowsOwner.LOGON_FAILURE) { "answered $it" }; "refused=$it" }
    }
}

private val onMac = System.getProperty("os.name").orEmpty().startsWith("Mac")
/** A missing part of the system is a failure to report, like any other. */
private fun <T> asking(work: () -> T): T = try { work() } catch (missing: LinkageError) { throw IOException("This system can't ask who it is", missing) }

/** LocalAuthentication. */
private object MacOwner {
    private fun interface Reply : Callback { fun invoke(block: Pointer?, yes: Byte, error: Pointer?) }

    private const val DEVICE_OWNER = 2L // Touch ID or Apple Watch, or else the password.
    private const val BLOCK_IS_GLOBAL = 1 shl 28
    private const val BLOCK_HAS_SIGNATURE = 1 shl 30
    /** The system may look at a block once more after it was called. They are small, and few are ever made. */
    private val kept = CopyOnWriteArrayList<Any>()

    /** 0 for yes, else the code of LAError.h. Without [mayAsk] nothing is shown and it is always a no. */
    fun ask(reason: String, mayAsk: Boolean): Long {
        NativeLibrary.getInstance("LocalAuthentication")
        val objc = NativeLibrary.getInstance("objc"); val send = objc.getFunction("objc_msgSend")
        fun kind(name: String) = objc.getFunction("objc_getClass").invokePointer(arrayOf(name)) ?: throw IOException("$name is missing")
        fun say(name: String) = objc.getFunction("sel_registerName").invokePointer(arrayOf(name))
        fun make(name: String) = send.invokePointer(arrayOf(kind(name), say("alloc")))
        val answer = CompletableFuture<Long>()
        val reply = Reply { _, yes, error ->
            answer.complete(if (yes.toInt() != 0) 0L else error?.let { send.invokeLong(arrayOf(it, say("code"))) }?.takeIf { it != 0L } ?: Long.MIN_VALUE)
        }
        val context = send.invokePointer(arrayOf(make("LAContext"), say("init"))) ?: throw IOException("LAContext is missing")
        // UTF-8 whatever the computer's own encoding is.
        val words = send.invokePointer(arrayOf(make("NSString"), say("initWithUTF8String:"), Memory(reason.toByteArray().size + 1L).apply { setString(0, reason, "UTF-8") })) ?: throw IOException("No text")
        try {
            if (!mayAsk) send.invokeVoid(arrayOf(context, say("setInteractionNotAllowed:"), 1.toByte()))
            send.invokeVoid(arrayOf(context, say("evaluatePolicy:localizedReason:reply:"), DEVICE_OWNER, words, block(reply)))
            return if (mayAsk) answer.get() else answer.get(20, TimeUnit.SECONDS)
        } finally {
            for (made in listOf(words, context)) send.invokeVoid(arrayOf(made, say("release")))
        }
    }

    /** An Objective-C block that holds nothing, laid out as in clang's "Block Implementation Specification". */
    private fun block(reply: Reply): Pointer {
        val signature = Memory(32).apply { setString(0, "v20@?0B8@\"NSError\"12", "US-ASCII") }
        val descriptor = Memory(24).apply { setLong(0, 0); setLong(8, 32); setPointer(16, signature) }
        val block = Memory(32).apply {
            setPointer(0, NativeLibrary.getInstance("System").getGlobalVariableAddress("_NSConcreteGlobalBlock"))
            setInt(8, BLOCK_IS_GLOBAL or BLOCK_HAS_SIGNATURE); setInt(12, 0)
            setPointer(16, CallbackReference.getFunctionPointer(reply)); setPointer(24, descriptor)
        }
        kept.addAll(listOf(reply, signature, descriptor, block))
        return block
    }
}

/** The window of Windows for signing in, then a sign-in with what it gave, which has to be of this very account. */
internal object WindowsOwner {
    const val LOGON_FAILURE = 1326 // winerror.h
    private const val CANCELLED = 1223
    /** What an empty password gets: Windows takes one at its own screen only. */
    private const val ACCOUNT_RESTRICTION = 1327
    private const val CURRENT_USER_ONLY = 0x200 // CREDUIWIN_ENUMERATE_CURRENT_USER
    private const val PROTECTED = 1 // CRED_PACK_PROTECTED_CREDENTIALS
    private const val INTERACTIVE = 2
    private const val NAME = "Enablit"

    fun ask(over: Window?): OwnerAnswer {
        val me = me(); var problem = 0
        val words = wide("Enablit wants to be sure that it’s you before it sets a new password for your cloud."); val title = wide(NAME)
        // CREDUI_INFOW: its size, the window it belongs to, the text, the title, a picture.
        val info = Memory(40).apply { clear(); setInt(0, 40); setPointer(8, over?.takeIf { it.isDisplayable }?.let(Native::getWindowPointer)); setPointer(16, words); setPointer(24, title) }
        while (true) {
            val way = IntByReference(0); val given = PointerByReference(); val size = IntByReference(0)
            val asked = CredUi.it.CredUIPromptForWindowsCredentialsW(info, problem, way, null, 0, given, size, null, CURRENT_USER_ONLY)
            try {
                if (asked == CANCELLED) return OwnerAnswer.NO
                if (asked != 0) throw IOException("Windows couldn't ask who it is ($asked)")
                val typed = given.value ?: throw IOException("Windows asked but gave nothing")
                val signedIn = signIn(way.value, typed, size.value)
                if (signedIn.problem == ACCOUNT_RESTRICTION || signedIn.problem == 0 && isEmpty(typed, size.value)) return OwnerAnswer.NO_PASSWORD
                if (signedIn.problem == 0 && signedIn.who == me) return OwnerAnswer.YES
                // It asks again and says why; somebody else's password is as good as a wrong one.
                problem = if (signedIn.problem == 0) LOGON_FAILURE else signedIn.problem
            } finally { given.value?.let { it.clear(size.value.toLong()); Ole32.INSTANCE.CoTaskMemFree(it) } }
        }
    }

    /** [who]: the account that signed in, null when it wasn't let in. */
    class SignedIn(val problem: Int, val who: String?)

    fun signIn(way: Int, typed: Pointer, size: Int): SignedIn = trusted { lsa, name ->
        val source = Memory(16).apply { clear(); write(0, NAME.toByteArray(), 0, NAME.length) } // TOKEN_SOURCE
        if (!Advapi.it.AllocateLocallyUniqueId(source.share(8))) throw IOException("No number for the sign-in")
        val profile = PointerByReference(); val token = PointerByReference(); val limits = Memory(48)
        val status = Lsa.it.LsaLogonUser(lsa, name, INTERACTIVE, way, typed, size, null, source, profile, IntByReference(), Memory(8), token, limits, IntByReference())
        profile.value?.let { Lsa.it.LsaFreeReturnBuffer(it) }
        if (status != 0) SignedIn(Advapi.it.LsaNtStatusToWinError(status), null)
        else WinNT.HANDLE(token.value).let { try { SignedIn(0, sid(it)) } finally { Kernel32.INSTANCE.CloseHandle(it) } }
    }

    /** What the window of Windows would give for this name, with the computer's or the domain's before it, and password. */
    fun packed(user: String, password: String): Memory {
        val size = IntByReference(0)
        CredUi.it.CredPackAuthenticationBufferW(0, WString(user), WString(password), null, size)
        if (size.value <= 0) throw IOException("Windows can't pack a sign-in")
        return Memory(size.value.toLong()).also { if (!CredUi.it.CredPackAuthenticationBufferW(0, WString(user), WString(password), it, size)) throw IOException("Windows can't pack a sign-in") }
    }

    /** Some Windows would let an empty password in, and that proves nothing. A PIN or a face can't be unpacked: not empty. */
    fun isEmpty(typed: Pointer, size: Int): Boolean {
        val user = Memory(1030); val domain = Memory(1030); val password = Memory(1030)
        fun room() = IntByReference(514)
        return try { CredUi.it.CredUnPackAuthenticationBufferW(PROTECTED, typed, size, user, room(), domain, room(), password, room()) && password.getChar(0) == '\u0000' } finally { password.clear() }
    }

    /** Which package a packed name and password are for. The window says it by itself. */
    fun negotiate(): Int = trusted { lsa, _ ->
        val way = IntByReference()
        val status = Lsa.it.LsaLookupAuthenticationPackage(lsa, lsaString("Negotiate"), way)
        if (status != 0) throw IOException("Windows has no way to sign in ($status)")
        way.value
    }

    fun tryNobody(): Int { me(); return packed("enablit-nobody", "not a password").let { check(!isEmpty(it, it.size().toInt())) { "seen as empty" }; signIn(negotiate(), it, it.size().toInt()).problem } }

    /** The account Enablit runs as. */
    fun me(): String {
        val token = WinNT.HANDLEByReference()
        if (!Advapi32.INSTANCE.OpenProcessToken(Kernel32.INSTANCE.GetCurrentProcess(), WinNT.TOKEN_QUERY, token)) throw IOException("Windows doesn't say whose program this is")
        return try { sid(token.value) } finally { Kernel32.INSTANCE.CloseHandle(token.value) }
    }

    private fun sid(token: WinNT.HANDLE): String {
        // The account's number lies behind the structure, so the room is larger than the structure itself.
        val room = 1024; val user = WinNT.TOKEN_USER(room)
        if (!Advapi32.INSTANCE.GetTokenInformation(token, WinNT.TOKEN_INFORMATION_CLASS.TokenUser, user, room, IntByReference())) throw IOException("Windows doesn't say whose sign-in this is")
        return Advapi32Util.convertSidToStringSid(user.User.Sid)
    }

    private fun <T> trusted(work: (Pointer, Pointer) -> T): T {
        val lsa = PointerByReference(); val status = Lsa.it.LsaConnectUntrusted(lsa)
        if (status != 0) throw IOException("Windows doesn't take a sign-in ($status)")
        return try { work(lsa.value, lsaString(NAME)) } finally { Lsa.it.LsaDeregisterLogonProcess(lsa.value) }
    }

    /** LSA_STRING, with its letters right behind it. */
    private fun lsaString(text: String) = Memory(16L + text.length + 1).apply {
        clear(); setShort(0, text.length.toShort()); setShort(2, (text.length + 1).toShort()); setPointer(8, share(16)); setString(16, text, "US-ASCII")
    }
    private fun wide(text: String) = Memory((text.length + 1) * 2L).apply { setWideString(0, text) }

    @Suppress("FunctionName")
    private interface CredUi : Library {
        fun CredUIPromptForWindowsCredentialsW(info: Pointer, problem: Int, way: IntByReference, known: Pointer?, knownSize: Int, given: PointerByReference, givenSize: IntByReference, save: Pointer?, flags: Int): Int
        fun CredPackAuthenticationBufferW(flags: Int, user: WString, password: WString, packed: Pointer?, size: IntByReference): Boolean
        fun CredUnPackAuthenticationBufferW(flags: Int, packed: Pointer, size: Int, user: Pointer, userRoom: IntByReference, domain: Pointer, domainRoom: IntByReference, password: Pointer, passwordRoom: IntByReference): Boolean
        companion object { val it: CredUi by lazy { Native.load("credui", CredUi::class.java) } }
    }
    @Suppress("FunctionName")
    private interface Lsa : Library {
        fun LsaConnectUntrusted(lsa: PointerByReference): Int
        fun LsaDeregisterLogonProcess(lsa: Pointer): Int
        fun LsaLookupAuthenticationPackage(lsa: Pointer, name: Pointer, way: IntByReference): Int
        fun LsaLogonUser(lsa: Pointer, origin: Pointer, type: Int, way: Int, typed: Pointer, size: Int, groups: Pointer?, source: Pointer, profile: PointerByReference, profileSize: IntByReference, id: Pointer, token: PointerByReference, limits: Pointer, more: IntByReference): Int
        fun LsaFreeReturnBuffer(buffer: Pointer): Int
        companion object { val it: Lsa by lazy { Native.load("secur32", Lsa::class.java) } }
    }
    @Suppress("FunctionName")
    private interface Advapi : Library {
        fun AllocateLocallyUniqueId(id: Pointer): Boolean
        fun LsaNtStatusToWinError(status: Int): Int
        companion object { val it: Advapi by lazy { Native.load("advapi32", Advapi::class.java) } }
    }
}
