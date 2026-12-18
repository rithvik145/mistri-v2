package com.example.mistri

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MachineWords(
    val title: String,
    val myMachine: String,
    val learned: String,
    val notLearned: String,
    val watching: String,
    val add: String,
    val rename: String,
    val delete: String,
    val namePlaceholder: String,
    val save: String,
    val cancel: String,
    val deleteQuestion: (String) -> String,
    val change: String,
)

fun machineWords(lang: Lang): MachineWords = when (lang) {
    Lang.ENGLISH -> MachineWords(
        title = "My machines",
        myMachine = "My machine",
        learned = "Learned",
        notLearned = "Not learned yet",
        watching = "Watching now",
        add = "Add a machine",
        rename = "Rename",
        delete = "Delete",
        namePlaceholder = "Name, for example: Water pump",
        save = "Save",
        cancel = "Cancel",
        deleteQuestion = { "Delete $it and everything Mistri learned about it?" },
        change = "Change",
    )
    Lang.HINDI -> MachineWords(
        title = "मेरी मशीनें",
        myMachine = "मेरी मशीन",
        learned = "सीख लिया",
        notLearned = "अभी सीखा नहीं",
        watching = "अभी इस पर नज़र है",
        add = "नई मशीन जोड़ें",
        rename = "नाम बदलें",
        delete = "हटाएँ",
        namePlaceholder = "नाम, जैसे: पानी का पंप",
        save = "सेव करें",
        cancel = "रहने दें",
        deleteQuestion = { "$it और उसके बारे में सीखी हर बात हटाएँ?" },
        change = "बदलें",
    )
    Lang.TAMIL -> MachineWords(
        title = "என் மெஷின்கள்",
        myMachine = "என் மெஷின்",
        learned = "கத்துக்கிட்டாச்சு",
        notLearned = "இன்னும் கத்துக்கல",
        watching = "இப்போ இதை கவனிக்கிறேன்",
        add = "புது மெஷின் சேருங்க",
        rename = "பேர் மாத்துங்க",
        delete = "நீக்குங்க",
        namePlaceholder = "பேர், உதாரணம்: தண்ணி மோட்டார்",
        save = "Save பண்ணுங்க",
        cancel = "வேண்டாம்",
        deleteQuestion = { "$it-ஐயும் அதைப் பத்தி கத்துக்கிட்டதையும் நீக்கணுமா?" },
        change = "மாத்துங்க",
    )
}

fun machineName(lang: Lang, machine: Machine) = machine.name.ifBlank { machineWords(lang).myMachine }

private val Surface = Color(0xFF141B25)
private val Yellow = Color(0xFFEAB308)
private val Muted = Color(0xFF9CA3AF)

@Composable
fun MachinesScreen(
    lang: Lang,
    machines: Machines,
    onSelect: (String) -> Unit,
    onAdd: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onBack: () -> Unit,
    onNameplate: (String) -> Unit = {},
) {
    val w = machineWords(lang)
    // Which dialog is open: "add", "rename:<id>" or "delete:<id>".
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0F14))
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(w.title, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        for (machine in machines.list) {
            val selected = machine.id == machines.selectedId
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Surface, RoundedCornerShape(20.dp))
                    .then(if (selected) Modifier.border(2.dp, Yellow, RoundedCornerShape(20.dp)) else Modifier)
                    .clickable { onSelect(machine.id) }
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(machineName(lang, machine), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(
                    listOfNotNull(
                        if (machine.learned != null) w.learned else w.notLearned,
                        w.watching.takeIf { selected },
                    ).joinToString(" · "),
                    color = if (selected) Yellow else Muted,
                    fontSize = 14.sp,
                )
                machine.nameplate?.let { Text(nameplateSummary(it), color = Muted, fontSize = 13.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { onNameplate(machine.id) }) { Text(nameplateWords(lang).link, color = Yellow) }
                    TextButton(onClick = { dialog = "rename:${machine.id}" }) { Text(w.rename, color = Muted) }
                    if (machines.list.size > 1) {
                        TextButton(onClick = { dialog = "delete:${machine.id}" }) { Text(w.delete, color = Color(0xFFFCA5A5)) }
                    }
                }
            }
        }
        BigButton(w.add, Yellow, Color.Black) { dialog = "add" }
        BigButton(words(lang).back, Surface, Color.White, onBack)
    }

    val open = dialog ?: return
    val id = open.substringAfter(':', "")
    val machine = machines.list.firstOrNull { it.id == id }
    when {
        open == "add" -> NameDialog(lang, "", onSave = { onAdd(it); dialog = null }, onDismiss = { dialog = null })
        open.startsWith("rename:") && machine != null ->
            NameDialog(lang, machine.name, onSave = { onRename(id, it); dialog = null }, onDismiss = { dialog = null })
        open.startsWith("delete:") && machine != null -> AlertDialog(
            onDismissRequest = { dialog = null },
            text = { Text(w.deleteQuestion(machineName(lang, machine)), fontSize = 17.sp) },
            confirmButton = {
                TextButton(onClick = { onDelete(id); dialog = null }) { Text(w.delete, color = Color(0xFFDC2626)) }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text(w.cancel) } },
        )
        else -> dialog = null
    }
}

@Composable
private fun NameDialog(lang: Lang, start: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val w = machineWords(lang)
    var name by rememberSaveable { mutableStateOf(start) }
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                placeholder = { Text(w.namePlaceholder) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Yellow, cursorColor = Yellow),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(name) }) { Text(w.save, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(w.cancel) } },
    )
}

/** The small pill on the home screen that says which machine is being watched. */
@Composable
fun MachineChip(lang: Lang, machine: Machine, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Surface, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(machineName(lang, machine), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Text(machineWords(lang).change + " ›", color = Yellow, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}
