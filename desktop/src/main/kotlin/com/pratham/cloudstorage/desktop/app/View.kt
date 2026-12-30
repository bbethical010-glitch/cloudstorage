package com.pratham.cloudstorage.desktop.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.MadeReport
import com.pratham.cloudstorage.SameWifi
import com.pratham.cloudstorage.WifiIdentity
import com.pratham.cloudstorage.nodeIdFromUserInput
import com.pratham.cloudstorage.ProblemKind
import com.pratham.cloudstorage.ListOrder
import com.pratham.cloudstorage.SetupAgreement
import com.pratham.cloudstorage.desktop.drives.DriveInfo
import com.pratham.cloudstorage.desktop.host.NewVersion
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import java.nio.file.Path

enum class Phase {
    /** Reading what Enablit keeps on this computer. */
    OPENING,
    /** That could not be read: nothing works until it can. */
    BROKEN, SETUP, OFF, ON
}
enum class Page { HOME, FILES, ACTIVITY, SHARING, MORE, BIN }
/** [AGE] and [PARENT]: who the cloud is for. In a report both have the same name, so that it never says the answer. */
enum class SetupStep { WELCOME, AGE, PARENT, DRIVE, FOLDER, ACCOUNT }

/** The drive as its card shows it. */
data class DriveCard(val name: String, val free: Long? = null, val total: Long? = null, val canRemove: Boolean = false, val smallFilesOnly: Boolean = false, val folder: Boolean = false)
data class HomeFolder(val name: String, val files: Int?)
/** One row that moves. [size]: "62 MB of 140 MB". [files]: how many files it stands for. [other]: the other device it comes from or goes to. [toGo]: the bytes still to come, null when not known. [pace]: how fast they come over a longer while, which the time left goes by. */
data class Moving(val id: String, val name: String, val percent: Int?, val leaving: Boolean, val left: String, val canStop: Boolean, val size: String = "", val speed: Long = 0, val files: Int = 1, val other: String? = null, val toGo: Long? = null, val pace: Long = speed)
data class NotFinished(val id: String, val name: String, val leaving: Boolean, val other: String? = null)
data class Happened(val icon: ImageVector, val tint: Int, val text: String, val at: Long, val place: String? = null)
data class Person(val id: String, val name: String, val right: Int, val you: Boolean, val signedIn: Boolean)
/** Something that is loading, here, or didn't come. */
sealed interface Loaded<out T> {
    object Loading : Loaded<Nothing>
    data class Here<T>(val value: T) : Loaded<T>
    data class Failed(val problem: AppProblem) : Loaded<Nothing>
}
val <T> Loaded<T>.orNull: T? get() = (this as? Loaded.Here)?.value

enum class Kind(val says: String) { ALL("All"), RECENT("Recent"), FAVORITES("Favorites"), PHOTOS("Photos"), DOCUMENTS("Documents");
    /** Comes in an order of its own: the newest file, or the newest favorite, first. */
    val ordered get() = this == RECENT || this == FAVORITES
}
enum class Mission { OPEN, SEND, SHARE }

sealed interface Ask {
    object How : Ask
    object TurnOffMoving : Ask
    object QuitMoving : Ask
    object FirstClose : Ask
    object Code : Ask
    object FirstCode : Ask
    object SendHelp : Ask
    object PhoneIsIn : Ask
    data class FileMenu(val file: CloudFile) : Ask
    data class Rename(val file: CloudFile) : Ask
    object NewFolder : Ask
    data class ShareFile(val file: CloudFile) : Ask
    data class StopFile(val item: Moving) : Ask
    object NewPassword : Ask
    object Sort : Ask
    data class Move(val files: List<CloudFile>) : Ask
    data class ToBin(val files: List<CloudFile>) : Ask
    /** Looking at files in this window, one after the other, beginning with the one at [at]. [device]: null is this computer. */
    data class Show(val files: List<CloudFile>, val at: Int, val device: DeviceCard?) : Ask
    object Invite : Ask
    data class Invited(val name: String, val password: String) : Ask
    data class InviteCode(val name: String, val password: String) : Ask
    data class ChangePerson(val person: Person) : Ask
    data class RemovePerson(val person: Person) : Ask
    /** [ours]: Enablit itself is still finishing something, rather than another program. */
    data class DriveBusy(val ours: Boolean) : Ask
    object AnotherDrive : Ask
    object PickDrive : Ask
    data class EmptyBin(val count: Int) : Ask
    object Password : Ask
    /** What this computer is called for others. */
    object NameThis : Ask
    /** The reports made so far. */
    object MyReports : Ask
    object Advanced : Ask
    /** What the check-ins tell us, and deleting it. */
    object Shares : Ask
    /** The parent or guardian takes their agreement back. */
    object Withdraw : Ask
    object NewLink : Ask
    object RemoveData : Ask
    object About : Ask
    object Licences : Ask
    /** The download page is open in the browser; the rest happens outside this window. */
    object Updating : Ask
    data class Report(val problem: AppProblem, val draft: ReportDraft = ReportDraft()) : Ask
    data class ReportDone(val outcome: Reports.Outcome, val of: Report, val text: String) : Ask
    /** At the next start, about what nobody could report when it happened. */
    data class Crashed(val problem: AppProblem) : Ask
}

/** A report while it is written. It stays the same one, with the same words and number, when it has to be tried again. */
class ReportDraft {
    val id: String = java.util.UUID.randomUUID().toString().replace("-", "")
    var note by mutableStateOf("")
    var withComputer by mutableStateOf(false)
}

/** What is wrong with what someone typed or picked. It can be reported like every other error: the app may be the one that is wrong. */
data class Wrong(val text: String, val problem: AppProblem)

/** Said at the bottom of the window for a moment. With a [problem] it stays longer and can be reported. [act]: something to do about it. */
data class Toast(val text: String, val problem: AppProblem? = null, val act: Pair<String, () -> Unit>? = null)

/** [newest]: null when that isn't known. */
data class About(val version: String, val ready: NewVersion? = null, val newest: Boolean? = null)

/** Everything on the screen. [AppModel] writes it; screens only read it and call [Acts]. */
class View {
    var phase by mutableStateOf(Phase.OPENING)
    /** The loading screen has drawn its word once. It stays longer while Enablit is still opening. */
    var welcomed by mutableStateOf(false)
    var broken by mutableStateOf<AppProblem?>(null)
    var brokenText by mutableStateOf("" to "")
    var stage by mutableStateOf<Stage>(Stage.Resting)
    /** Past the start screen while the cloud is off. */
    var looking by mutableStateOf(false)
    /** The app's pages are on the screen, with the cloud on or without it. */
    val inside get() = phase == Phase.ON || phase == Phase.OFF && looking
    private var whileOn by mutableStateOf(Face.ON)
    var face: Face
        get() = if (phase == Phase.OFF && looking) Face.OFF else whileOn
        set(now) { whileOn = now }
    /** Something the operator wants everyone to know. */
    var note by mutableStateOf<String?>(null)
    /** A newer Enablit to tell about. When it is needed, nothing else is shown. */
    var update by mutableStateOf<NewVersion?>(null)
    /** For "About Enablit": also what the person said "Later" to. */
    var about by mutableStateOf(About(""))
    /** The owner had this computer's record deleted. */
    var forgotten by mutableStateOf(false)
    /** Who the cloud is for, as it was answered in setup. */
    var agreement by mutableStateOf(SetupAgreement.State.UNANSWERED)
    /** That question lies over an app that is set up already; [step] is which of its two parts. The cloud stays as it is meanwhile. */
    var askAge by mutableStateOf(false)
    /** The cloud is off since a withdrawal: the question can be left, and the cloud stays off. */
    var mayLeaveAge by mutableStateOf(false)
    /** What the service has about this computer still has to be deleted. */
    var recordLeft by mutableStateOf(false)
    var page by mutableStateOf(Page.HOME)
    /** Settings is open over the start screen. */
    var restSettings by mutableStateOf(false)
    var ask by mutableStateOf<Ask?>(null)
    /** The question that is open is being carried out. */
    var working by mutableStateOf(false)
    /** What is wrong with what was typed. */
    var askProblem by mutableStateOf<Wrong?>(null)
    var toast by mutableStateOf<Toast?>(null)

    var owner by mutableStateOf("")
    var link by mutableStateOf<String?>(null)
    /** Others on the same Wi-Fi may find this computer. */
    var findable by mutableStateOf(false)
    /** Whether that works now: only while the cloud is on. */
    var door by mutableStateOf(SameWifi.Door.SHUT)
    /** What others compare before they sign in here for the first time. */
    /** Devices on the same Wi-Fi reach this computer now, also without internet. */
    val onWifi get() = door == SameWifi.Door.OPEN
    val ownCode get() = link?.let(::nodeIdFromUserInput)?.let(WifiIdentity::code)
    /** The reports made here so far, the newest first. */
    var reports by mutableStateOf<List<MadeReport>>(emptyList())
    /** What this computer is called for the people who may open it; null until its owner named it. */
    var deviceName by mutableStateOf<String?>(null)
    var drive by mutableStateOf(DriveCard(""))
    var ejecting by mutableStateOf(false)
    var driveHere by mutableStateOf(false)

    var step by mutableStateOf(SetupStep.WELCOME)
    var found by mutableStateOf<List<DriveInfo>>(emptyList())
    var pickedDrive by mutableStateOf<String?>(null)
    var setupProblem by mutableStateOf<Wrong?>(null)

    var homeFolders by mutableStateOf<Loaded<List<HomeFolder>>>(Loaded.Loading)
    var moving by mutableStateOf<List<Moving>>(emptyList())
    var notFinished by mutableStateOf<List<NotFinished>>(emptyList())
    /** Files on their way, counted one by one. */
    val movingFiles get() = moving.sumOf { it.files }
    /** Those of this computer's own cloud: they end with it. */
    val ownMoving get() = moving.filter { it.other == null }
    var happened by mutableStateOf<List<Happened>>(emptyList())
    var missions by mutableStateOf<Set<Mission>>(emptySet())
    var showMissions by mutableStateOf(false)

    var folder by mutableStateOf("")
    var files by mutableStateOf<Loaded<Listing>>(Loaded.Loading)
    var words by mutableStateOf("")
    var kind by mutableStateOf(Kind.ALL)
    var counts by mutableStateOf<(String) -> Int?>({ null })
    var order by mutableStateOf(ListOrder.NAME)
    /** Files as cards with their pictures instead of rows. */
    var asPictures by mutableStateOf(false)
    var favorites by mutableStateOf<Set<String>>(emptySet())
    /** Several files are being chosen, here or on the device that is open. */
    var choosing by mutableStateOf(false)
    var chosen by mutableStateOf<List<CloudFile>>(emptyList())
    /** Where to move something: a folder and the ones in it. */
    var target by mutableStateOf("")
    var targets by mutableStateOf<Loaded<List<String>>>(Loaded.Loading)
    /** The files of other devices. */
    val far = FarView()
    /** Files can be dropped now: on this computer's drive, or on the device that is open. */
    val takesFiles get() = ask == null && (phase == Phase.ON && driveHere || inside && page == Page.FILES && far.open != null)
    var bin by mutableStateOf<Loaded<List<BinnedFile>>>(Loaded.Loading)
    var people by mutableStateOf<List<Person>>(emptyList())
    var shared by mutableStateOf<Loaded<List<SharedFile>>>(Loaded.Loading)

    var look by mutableStateOf(ThemeMode.SYSTEM)
    var atLogin by mutableStateOf(false)
    var stayAwake by mutableStateOf(false)
    var tells by mutableStateOf(true)
    var mac by mutableStateOf(true)
}

/** Everything a person can do in the window. */
interface Acts {
    fun turnOn() {}
    fun turnOff(sure: Boolean = false) {}
    /** Into the app while the cloud stays off. */
    fun lookAround() {}
    fun go(page: Page) {}
    fun openSettings(open: Boolean) {}
    fun ask(what: Ask?) {}
    fun problem(problem: AppProblem) = ask(Ask.Report(problem))
    /** For what shows no error. */
    fun reportByHand() = problem(AppProblem("Reported by the owner", "MANUAL", ProblemKind.MANUAL))
    /** The person closed an error that was said without reporting it. */
    fun dismissed(problem: AppProblem) {}
    fun copyLink() {}
    fun copy(text: String, said: String) {}
    fun removeDrive() {}
    fun retryOpening() {}
    fun allowInSystem() {}

    fun step(step: SetupStep) {}
    /** From the first page of setup: to the question who the cloud is for, unless that is answered. */
    fun begin() {}
    fun answerAge(under18: Boolean) {}
    fun parentAgrees() {}
    fun leaveAge() {}
    fun withdraw() {}
    fun deleteRecordLeft() {}
    fun pick(driveId: String) {}
    fun useDrive() {}
    fun pickFolder() {}
    fun setUp(name: String, password: String) {}
    fun hideMissions() {}
    fun showMissions() {}

    fun openFolder(path: String) {}
    fun search(words: String) {}
    fun filter(kind: Kind) {}
    fun more() {}
    fun reload() {}
    fun pickFiles() {}
    fun addFiles(files: List<Path>) {}
    /** Shows it in this window when it can, with the others in [among] to go on to; else opens it as [openFile] does. */
    fun open(file: CloudFile, among: List<CloudFile>, device: DeviceCard?) {}
    /** In the program this computer uses for it. */
    fun openFile(file: CloudFile) {}
    /** What to show of a file. Null only where there is no app behind the screen. */
    suspend fun look(file: CloudFile, device: DeviceCard?): Shown? = null
    /** The small picture of a photo, if it has one. */
    suspend fun small(file: CloudFile, device: DeviceCard?): ImageBitmap? = null
    fun sortBy(order: ListOrder) {}
    fun showPictures(on: Boolean) {}
    fun favorite(file: CloudFile, on: Boolean) {}
    fun choosing(on: Boolean) {}
    /** Into the chosen ones, or out again. */
    fun choose(file: CloudFile) {}
    fun chooseAll(files: List<CloudFile>) {}
    /** The folders to choose from, for moving something. */
    fun folders(folder: String) {}
    fun move(files: List<CloudFile>, folder: String) {}
    fun toBin(files: List<CloudFile>) {}
    fun showInFolder(file: CloudFile) {}
    /** The drive in the computer's own file window. */
    fun showDrive() {}
    fun rename(file: CloudFile, name: String) {}
    fun makeFolder(name: String) {}
    fun toBin(file: CloudFile) {}
    fun share(file: CloudFile, hours: Int) {}
    fun stopSharing(file: SharedFile) {}
    fun putBack(file: BinnedFile) {}
    fun emptyBin() {}
    fun stopMoving(id: String) {}

    /** Null is this computer. */
    fun openDevice(id: String?) {}
    fun findDevice(link: String) {}
    /** One that was found on this Wi-Fi. */
    fun meetDevice(id: String) {}
    /** Whether others on the same Wi-Fi may find this computer. */
    fun setFindable(on: Boolean) {}
    fun signInDevice(to: FarAsk.SignIn, name: String, password: String, called: String) {}
    fun signInAgain() {}
    fun nameDevice(device: DeviceCard, name: String) {}
    fun removeDevice(device: DeviceCard) {}
    fun farFolder(path: String) {}
    fun farReload() {}
    fun farMakeFolder(to: FarAsk.NewFolder, name: String) {}
    fun farRename(what: FarAsk.Rename, name: String) {}
    /** The folders to choose from, for moving something. */
    fun farFolders(device: DeviceCard, folder: String) {}
    fun farMove(what: FarAsk.Move, folder: String) {}
    fun farDelete(what: FarAsk.Delete) {}
    /** [again]: also when it was saved before. */
    fun save(device: DeviceCard, file: CloudFile, again: Boolean = false) {}
    fun saveAll(device: DeviceCard, files: List<CloudFile>) {}
    fun openCopy(device: DeviceCard, file: CloudFile) {}
    fun showCopy(device: DeviceCard, file: CloudFile) {}
    fun forgetNotFinished(id: String) {}

    fun invite(name: String, right: Int) {}
    fun copyInvitation(name: String) {}
    fun changeRight(person: Person, right: Int) {}
    fun removePerson(person: Person) {}
    fun changePassword(now: String, next: String) {}
    /** For an owner who forgot the one they have. The system asks first whether it is really them. */
    fun newPassword(next: String, again: String) {}
    fun nameThis(name: String) {}
    fun chooseLook(mode: ThemeMode) {}
    fun setAtLogin(on: Boolean) {}
    fun setStayAwake(on: Boolean) {}
    /** Messages of the system while the window isn’t in front. */
    fun setTells(on: Boolean) {}
    fun newLink() {}
    fun removeData() {}
    fun deleteRecord() {}
    fun shareAgain() {}
    fun getUpdate() {}
    fun laterUpdate() {}
    fun help() {}
    fun privacy() {}
    fun terms() {}
    fun sendReport(report: Ask.Report) {}
    /** Into the Downloads folder, to send it another way. */
    fun closeWindow() {}
    fun quit(sure: Boolean = false) {}
}

/** Screens drawn without an app behind them. */
object NoActs : Acts
