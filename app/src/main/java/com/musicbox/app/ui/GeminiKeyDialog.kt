package com.musicbox.app.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.musicbox.app.L
import com.musicbox.app.data.Settings
import com.musicbox.app.net.Gemini

private const val KEY_PAGE = "https://aistudio.google.com/apikey"

/** Прохання ввести власний ключ Gemini. Хрестик закриває вікно — тоді працює вшитий ключ. */
@Composable
fun GeminiKeyDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    var key by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        properties = DialogProperties(dismissOnClickOutside = false),
        containerColor = CCard,
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    L("Введіть свій ключ Gemini", "Enter your Gemini key", "Введите свой ключ Gemini", "Introduce tu clave de Gemini", "Insira sua chave Gemini"),
                    modifier = Modifier.weight(1f), color = CText, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                )
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = closeText(), tint = CText) }
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    L(
                        "Для коректної роботи програми потрібен ваш власний ключ. Gemini розпізнає пісні за фото й назвою, а вшитий ключ спільний для всіх і може вичерпати ліміт.",
                        "The app works best with your own key. Gemini recognises songs from photos and titles, and the built-in key is shared by everyone, so it can run out of quota.",
                        "Для корректной работы программы нужен ваш собственный ключ. Gemini распознаёт песни по фото и названию, а встроенный ключ общий для всех и может исчерпать лимит.",
                        "La app funciona mejor con tu propia clave. Gemini reconoce canciones por foto y título, y la clave incluida es compartida, así que puede agotar su límite.",
                        "O app funciona melhor com a sua própria chave. O Gemini reconhece músicas por foto e título, e a chave embutida é compartilhada e pode esgotar o limite.",
                    ),
                    color = CMuted, fontSize = 14.sp,
                )
                Text(
                    L(
                        "Як отримати:\n1. Натисніть «Отримати ключ».\n2. Увійдіть у свій акаунт Google.\n3. Натисніть «Create API key» і скопіюйте ключ.\n4. Вставте його сюди й натисніть «Зберегти».",
                        "How to get it:\n1. Tap “Get a key”.\n2. Sign in with your Google account.\n3. Tap “Create API key” and copy the key.\n4. Paste it here and tap “Save”.",
                        "Как получить:\n1. Нажмите «Получить ключ».\n2. Войдите в свой аккаунт Google.\n3. Нажмите «Create API key» и скопируйте ключ.\n4. Вставьте его сюда и нажмите «Сохранить».",
                        "Cómo obtenerla:\n1. Pulsa «Obtener clave».\n2. Inicia sesión con tu cuenta de Google.\n3. Pulsa «Create API key» y copia la clave.\n4. Pégala aquí y pulsa «Guardar».",
                        "Como obter:\n1. Toque em “Obter chave”.\n2. Entre na sua conta Google.\n3. Toque em “Create API key” e copie a chave.\n4. Cole aqui e toque em “Salvar”.",
                    ),
                    color = CText, fontSize = 14.sp,
                )
                OutlinedTextField(value = key, onValueChange = { key = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = key.isNotBlank(),
                onClick = {
                    Settings.userGeminiKey = key.trim()
                    Gemini.reset()
                    Toast.makeText(context, L("Ключ збережено", "Key saved", "Ключ сохранён", "Clave guardada", "Chave salva"), Toast.LENGTH_SHORT).show()
                    onClose()
                },
            ) { Text(L("Зберегти", "Save", "Сохранить", "Guardar", "Salvar")) }
        },
        dismissButton = {
            TextButton(onClick = {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(KEY_PAGE)))
                } catch (e: Exception) {
                    Toast.makeText(context, KEY_PAGE, Toast.LENGTH_LONG).show()
                }
            }) { Text(L("Отримати ключ", "Get a key", "Получить ключ", "Obtener clave", "Obter chave")) }
        },
    )
}
