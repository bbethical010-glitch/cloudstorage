package com.pratham.cloudstorage.desktop.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.desktop.drives.DriveInfo
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

/** What comes next on the left, the one thing to do now on the right. Turning it on is the start screen itself. */
@Composable
fun SetupScreen(view: View, acts: Acts) {
    val c = GraphiteTheme.colors
    val number = when (view.step) { SetupStep.WELCOME -> 0; SetupStep.AGE, SetupStep.PARENT -> 1; SetupStep.DRIVE, SetupStep.FOLDER -> 2; SetupStep.ACCOUNT -> 3 }
    Row(Modifier.fillMaxSize().background(c.bg)) {
        Column(Modifier.width(400.dp).fillMaxHeight().background(c.tintBlue).padding(34.dp, 30.dp), Arrangement.spacedBy(20.dp)) {
            Head("Enablit", 26f, Modifier.padding(bottom = 8.dp), FontWeight.Bold)
            listOf("Say who will use it", "Choose your drive", "Choose a name and password", "Turn on your cloud").forEachIndexed { index, name ->
                val done = index + 1 < number; val now = index + 1 == number
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    StepMark(done, now, "${index + 1}", 36.dp); Head(name, 18f, color = if (now) c.text else c.text2)
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { PluggedIn(view.step == SetupStep.ACCOUNT || view.step == SetupStep.DRIVE && view.found.isNotEmpty()) }
            Btn("Report a problem", acts::reportByHand, kind = BtnKind.LINK, size = 15f, pad = PaddingValues(0.dp, 4.dp))
        }
        Box(Modifier.width(Line).fillMaxHeight().background(c.outline))
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(56.dp, 34.dp), Arrangement.spacedBy(18.dp, Alignment.CenterVertically)) {
            Column(Modifier.widthIn(max = 620.dp).rises(view.step), Arrangement.spacedBy(18.dp)) {
                when (view.step) {
                    SetupStep.WELCOME -> Welcome(acts)
                    SetupStep.AGE -> AgeStep(view, acts)
                    SetupStep.PARENT -> ParentStep(view, acts)
                    SetupStep.DRIVE -> DriveStep(view, acts)
                    SetupStep.FOLDER -> FolderStep(view, acts)
                    SetupStep.ACCOUNT -> AccountStep(view, acts)
                }
                view.setupProblem?.let { Red(it, acts) }
            }
        }
    }
}

@Composable
private fun Title(text: String) = Head(text, 36f, weight = FontWeight.Bold, line = 1.12f)
@Composable
private fun Lead(text: String) = Say(text, 17.5f, Modifier.widthIn(max = 490.dp))

@Composable
private fun ColumnScope.Welcome(acts: Acts) {
    Title("Hi! Let’s put your drive online.")
    Lead("Plug a USB stick, hard drive or memory card into this computer, wherever you are. While Enablit is on, you and the people you invite can open it from anywhere.")
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Btn("Let’s go", acts::begin, kind = BtnKind.PRIMARY, big = true); Btn("How does it work?", { acts.ask(Ask.How) }, kind = BtnKind.LINK)
    }
    Say("Takes about 2 minutes", 14.5f)
}

/** The question who the cloud is for, over an app that was set up before it was asked. The cloud stays as it is, on or off. */
@Composable
fun AgeScreen(view: View, acts: Acts) {
    val c = GraphiteTheme.colors
    Column(Modifier.fillMaxSize().background(c.bg).verticalScroll(rememberScrollState()).padding(56.dp, 34.dp), Arrangement.spacedBy(18.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 620.dp).rises(view.step), Arrangement.spacedBy(18.dp)) { if (view.step == SetupStep.PARENT) ParentStep(view, acts) else AgeStep(view, acts) }
        Btn("Report a problem", acts::reportByHand, kind = BtnKind.LINK, size = 15f, pad = PaddingValues(0.dp, 4.dp))
    }
}

private const val AGREE = "Agree to the Terms and go on"

@Composable
private fun ColumnScope.AgeStep(view: View, acts: Acts) {
    // Nothing is chosen in advance.
    var under18 by remember { mutableStateOf<Boolean?>(null) }
    Title("Who will use this cloud?")
    Rows(listOf(false to "I’m 18 or older", true to "Someone under 18").map { (child, words) ->
        { ListRow(selected = under18 == child, role = Role.RadioButton, onClick = { under18 = child }) { Radio(under18 == child); Head(words, 18f) } }
    })
    Lead("Every few hours this computer checks in with Enablit: the code in its link, its Enablit and ${if (view.mac) "macOS" else "Windows"} version, and how much data was moved. It never sends your files or their names, and for someone under 18 it doesn’t check in at all.")
    Legal(acts)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        // Someone under 18 doesn't agree to the Terms here: their parent or guardian does, on the next page.
        Btn(if (under18 == true) "Go on with a parent or guardian" else AGREE, { under18?.let(acts::answerAge) }, kind = BtnKind.PRIMARY, big = true, enabled = under18 != null && !view.working)
        if (view.mayLeaveAge) Btn("Not now", acts::leaveAge, kind = BtnKind.LINK)
    }
}

/**
 * The parent's or guardian's part. It takes their word: two boxes and a button. **It does not verify who they are**, as Rule 10
 * of India's DPDP Rules 2025 describes it, so nothing may say that it does (docs/production/UNDER_18.md).
 */
@Composable
private fun ColumnScope.ParentStep(view: View, acts: Acts) {
    var isParent by remember { mutableStateOf(false) }; var allows by remember { mutableStateOf(false) }
    Title("Ask your parent or guardian to do this part")
    Rows(listOf({ Tick("I’m 18 or older, and I’m their parent or guardian", isParent) { isParent = it } }, { Tick("I allow them to use Enablit", allows) { allows = it } }))
    Lead("This computer doesn’t check in with us. While the cloud is on, our online service still uses the code in its link and its internet address to connect people to it. You can take this back at any time under More, Advanced, What Enablit shares.")
    Legal(acts)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Btn(AGREE, acts::parentAgrees, kind = BtnKind.PRIMARY, big = true, enabled = isParent && allows && !view.working)
        Btn("Back", { acts.step(SetupStep.AGE) }, kind = BtnKind.LINK)
    }
}

@Composable
private fun Tick(words: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val c = GraphiteTheme.colors
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox, onValueChange = onChange).padding(18.dp, 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(Modifier.size(24.dp).clip(RoundedCornerShape(5.dp)).background(if (on) c.secondary else c.surface).border(2.dp, if (on) c.outline else c.controlBorder, RoundedCornerShape(5.dp)), Alignment.Center) {
            if (on) androidx.compose.material3.Icon(Lucide.Check, null, Modifier.size(16.dp), c.onSecondary)
        }
        Head(words, 17f)
    }
}

@Composable
private fun Legal(acts: Acts) = Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
    Btn("Privacy Policy", acts::privacy, kind = BtnKind.LINK, size = 15f, pad = PaddingValues(0.dp)); Btn("Terms", acts::terms, kind = BtnKind.LINK, size = 15f, pad = PaddingValues(0.dp))
}

fun freeWords(drive: DriveInfo) = Words.size(drive.freeBytes) + " free" + if (drive.maxFileBytes != null) ". Files must be smaller than 4 GB." else ""

@Composable
private fun ColumnScope.DriveStep(view: View, acts: Acts) {
    val c = GraphiteTheme.colors
    when (view.found.size) {
        0 -> {
            Title("Plug in your drive")
            Lead("A USB stick, hard drive or memory card.")
            Dashed(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(24.dp, 22.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) { Tile(ComputerIcons.Usb); Column { Head("Waiting for your drive…", 19f); Say("It shows up here by itself.", 14.5f) } }
            }
            Btn("I don’t have a drive", { acts.step(SetupStep.FOLDER) }, kind = BtnKind.LINK)
        }
        1 -> {
            Title("Found your drive")
            Rows(listOf { ListRow(selected = true) { Tile(Lucide.HardDrive); TwoLines(view.found[0].name, freeWords(view.found[0])); Ic(Lucide.Check, 24.dp) } })
            Lead("Your files stay on the drive. Only this drive goes online, nothing else on your computer.")
            Btn("Use this drive", notAtOnce(acts::useDrive), kind = BtnKind.PRIMARY, big = true, enabled = !view.working)
            Say("Your computer may ask for permission. Choose Allow.", 14.5f)
        }
        else -> {
            Title("Which drive?")
            Lead("This one goes online. You can change it later.")
            DrivePicker(view, acts)
            Btn("Use this drive", notAtOnce(acts::useDrive), kind = BtnKind.PRIMARY, big = true, enabled = !view.working)
        }
    }
}

@Composable
fun DrivePicker(view: View, acts: Acts) = Rows(view.found.map { drive ->
    { ListRow(selected = drive.id == view.pickedDrive, role = Role.RadioButton, onClick = { acts.pick(drive.id) }) { Radio(drive.id == view.pickedDrive); TwoLines(drive.name, freeWords(drive)) } }
})

@Composable
private fun ColumnScope.FolderStep(view: View, acts: Acts) {
    Title("Use a folder instead")
    Lead("Pick a folder on this computer. You can switch to a drive later.")
    Dashed(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(24.dp, 22.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) { Tile(Lucide.Folder); Column { Head("No folder picked yet", 19f); Say("Only this folder goes online, nothing else.", 14.5f) } }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Btn("Pick a folder", acts::pickFolder, kind = BtnKind.PRIMARY, big = true, enabled = !view.working); Btn("Back", { acts.step(SetupStep.DRIVE) }, kind = BtnKind.LINK)
    }
}

@Composable
private fun ColumnScope.AccountStep(view: View, acts: Acts) {
    val c = GraphiteTheme.colors
    var name by remember { mutableStateOf(System.getProperty("user.name").orEmpty().takeIf { it.length in 1..24 }?.lowercase().orEmpty()) }
    var password by remember { mutableStateOf("") }
    var hidden by remember { mutableStateOf(false) }
    val good = name.isNotBlank() && password.length >= 8 && password.isNotBlank()
    val next = { if (good && !view.working) acts.setUp(name, password) }
    Title("Choose a name and password")
    Lead("You’ll type these on your phone or laptop to open your files.")
    Field("Your name", name, { name = it }, Modifier.fillMaxWidth(), limit = 64, onEnter = next)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Field("Password", password, { password = it }, Modifier.fillMaxWidth(), hidden = hidden, limit = 1024, onEnter = next) { Btn(if (hidden) "Show" else "Hide", { hidden = !hidden }, kind = BtnKind.LINK, size = 14.5f, pad = androidx.compose.foundation.layout.PaddingValues(4.dp, 0.dp), color = c.text2) }
        Say(if (password.length >= 8) "Good. At least 8 characters." else "At least 8 characters.", 14.5f, color = if (password.length >= 8) c.success else c.text2)
    }
    Btn("Next", next, kind = BtnKind.PRIMARY, big = true, enabled = good && !view.working)
}

/** A cable and a drive, apart or together. */
@Composable
private fun PluggedIn(on: Boolean) {
    val c = GraphiteTheme.colors
    Canvas(Modifier.size(250.dp, 120.dp)) {
        val u = 1.dp.toPx()
        fun box(x: Float, y: Float, w: Float, h: Float, r: Float, fill: androidx.compose.ui.graphics.Color, line: Boolean = true) {
            drawRoundRect(fill, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(r * u)); if (line) drawRoundRect(c.outline, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(r * u), Stroke(3 * u))
        }
        drawLine(c.outline, Offset(0f, 60 * u), Offset((if (on) 86 else 66) * u, 60 * u), 7 * u, StrokeCap.Round)
        box(if (on) 78f else 52f, 44f, 30f, 32f, 4f, c.secondary)
        box(112f, 16f, 134f, 92f, 12f, c.hardShadow, false); box(107f, 11f, 134f, 92f, 12f, c.surface)
        drawCircle(if (on) c.success else c.surface3, 7 * u, Offset(222 * u, 84 * u)); drawCircle(c.outline, 7 * u, Offset(222 * u, 84 * u), style = Stroke(2.5f * u))
        drawLine(c.outline.copy(alpha = .55f), Offset(124 * u, 32 * u), Offset(182 * u, 32 * u), 3 * u, StrokeCap.Round)
    }
}
