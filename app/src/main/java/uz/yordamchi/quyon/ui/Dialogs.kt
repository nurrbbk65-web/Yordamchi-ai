package uz.yordamchi.quyon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import uz.yordamchi.quyon.ChatMessage
import uz.yordamchi.quyon.voice.TtsStatus
import uz.yordamchi.quyon.voice.openTtsSettings

@Composable
private fun DialogHeader(title: String, onClose: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            color = QuyonColors.Ink,
            fontSize = 20.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(QuyonColors.Lavender)
                .clickable(onClick = onClose),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Yopish",
                tint = QuyonColors.Ink,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

// -------------------------------------------------------------------------
// History
// -------------------------------------------------------------------------

@Composable
fun HistoryDialog(
    messages: List<ChatMessage>,
    onDismiss: () -> Unit,
    onClear: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.93f)
                .heightIn(max = 620.dp),
            shape = RoundedCornerShape(28.dp),
            color = QuyonColors.Card,
            shadowElevation = 12.dp
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                DialogHeader(title = "Suhbat tarixi", onClose = onDismiss)
                Spacer(Modifier.height(12.dp))

                if (messages.isEmpty()) {
                    Text(
                        text = "Hozircha suhbat yo‘q.",
                        color = QuyonColors.MutedInk,
                        fontSize = 14.sp
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(messages, key = { it.id }) { message ->
                            HistoryBubble(message)
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                OutlinedButton(
                    onClick = onClear,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = QuyonColors.CoralDark
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Tarixni tozalash")
                }
            }
        }
    }
}

@Composable
private fun HistoryBubble(message: ChatMessage) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.fromUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 280.dp),
            shape = RoundedCornerShape(18.dp),
            color = if (message.fromUser) {
                QuyonColors.Coral.copy(alpha = 0.18f)
            } else {
                QuyonColors.Lavender
            }
        ) {
            Text(
                text = message.text,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                color = QuyonColors.Ink,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        }
    }
}

// -------------------------------------------------------------------------
// Settings
// -------------------------------------------------------------------------

@Composable
fun SettingsDialog(
    tts: TtsStatus,
    speakReplies: Boolean,
    onDismiss: () -> Unit,
    onToggleSpeakReplies: (Boolean) -> Unit,
    onTestVoice: () -> Unit,
    onClearHistory: () -> Unit
) {
    val context = LocalContext.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.93f)
                .heightIn(max = 660.dp),
            shape = RoundedCornerShape(28.dp),
            color = QuyonColors.Card,
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                DialogHeader(title = "Sozlamalar", onClose = onDismiss)
                Spacer(Modifier.height(12.dp))

                // Speak replies switch
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(QuyonColors.Lavender.copy(alpha = 0.65f))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Ovozli javoblar",
                            color = QuyonColors.Ink,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Javoblar ovoz bilan o‘qiladi",
                            color = QuyonColors.MutedInk,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = speakReplies,
                        onCheckedChange = onToggleSpeakReplies,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = QuyonColors.Teal,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = Color(0xFFCFC9E6),
                            uncheckedBorderColor = Color.Transparent
                        )
                    )
                }

                Spacer(Modifier.height(12.dp))

                // TTS status card
                val tone = when {
                    !tts.ready -> Color(0xFFFFF0D9)
                    tts.uzbek && tts.offlineVoice -> Color(0xFFDFF6F2)
                    tts.uzbek -> Color(0xFFE8F1FF)
                    else -> Color(0xFFFFF0D9)
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(tone)
                        .padding(14.dp)
                ) {
                    Text(
                        text = "Ovoz holati",
                        color = QuyonColors.Ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = tts.message,
                        color = QuyonColors.Ink,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                    if (tts.ready) {
                        Spacer(Modifier.height(8.dp))
                        StatusLine(
                            label = "Til",
                            value = if (tts.uzbek) "O‘zbekcha (uz)" else "O‘zbekcha emas (zaxira ovoz)"
                        )
                        StatusLine(
                            label = "Oflayn ovoz",
                            value = if (tts.offlineVoice) "Ha, internetsiz ishlaydi" else "Yo‘q, internet kerak bo‘lishi mumkin"
                        )
                        if (tts.engineLabel.isNotBlank()) {
                            StatusLine(label = "TTS xizmati", value = tts.engineLabel)
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onTestVoice,
                        enabled = tts.ready,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = QuyonColors.Teal,
                            contentColor = Color.White,
                            disabledContainerColor = Color(0xFFCFC9E6),
                            disabledContentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VolumeUp,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Ovozni sinash", fontSize = 13.sp, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { openTtsSettings(context) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = QuyonColors.TealDark
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("TTS sozlamalari", fontSize = 13.sp, maxLines = 1)
                    }
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    text = "Oflayn ishlash haqida",
                    color = QuyonColors.Ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Bu ilova internetsiz ishlaydi va hech qanday API kalitdan foydalanmaydi. " +
                        "Javoblar telefon ichida tayyorlanadi. Ovoz va nutqni tanish esa telefoningizning " +
                        "tizim xizmatlariga bog‘liq: to‘liq oflayn o‘zbekcha ovoz va nutqni tanish uchun " +
                        "qurilma sozlamalarida o‘zbekcha TTS ovozi hamda oflayn nutq paketini o‘rnatib qo‘ying.",
                    color = QuyonColors.MutedInk,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )

                if (!tts.uzbek || !tts.offlineVoice) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Maslahat: «TTS sozlamalari» bo‘limida o‘zbek tilini tanlang yoki nutq " +
                            "xizmatini yangilang. Agar qurilmada o‘zbekcha ovoz bo‘lmasa, quyon zaxira " +
                            "ovozda gapiradi, yozma javoblar esa baribir o‘zbekcha bo‘ladi.",
                        color = QuyonColors.CoralDark,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }

                Spacer(Modifier.height(14.dp))

                OutlinedButton(
                    onClick = onClearHistory,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = QuyonColors.CoralDark
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Suhbat tarixini tozalash")
                }
            }
        }
    }
}

@Composable
private fun StatusLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        Text(
            text = label,
            modifier = Modifier.width(92.dp),
            color = QuyonColors.MutedInk,
            fontSize = 12.sp
        )
        Text(
            text = value,
            modifier = Modifier.weight(1f),
            color = QuyonColors.Ink,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
