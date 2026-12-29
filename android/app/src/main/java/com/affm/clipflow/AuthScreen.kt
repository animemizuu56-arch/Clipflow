package com.affm.clipflow

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun AuthScreen(model: AppViewModel) {
    val p = LocalPalette.current
    var signup by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Alignment.Center) {
        Glass(Modifier.widthIn(max = 420.dp), radius = 28.dp, padding = 22.dp) {
            Brand()
            Spacer(Modifier.height(14.dp))
            H1(if (signup) "Buat akun gratis" else "Selamat datang kembali", 25)
            Txt(if (signup) "Ide dan naskahmu tersimpan di akun." else "Masuk untuk melanjutkan kontenmu.", color = p.muted)
            Spacer(Modifier.height(6.dp))
            Field(email, { email = it.trim() }, "Email", placeholder = "nama@email.com", keyboard = KeyboardType.Email)
            Field(
                password, { password = it }, "Kata sandi", placeholder = "Minimal 8 karakter", keyboard = KeyboardType.Password,
                visual = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                trailing = { IconBtn(if (show) Ic.EyeOff else Ic.Eye, if (show) "Sembunyikan kata sandi" else "Tampilkan kata sandi") { show = !show } },
            )
            Spacer(Modifier.height(4.dp))
            Btn(if (model.busy) "Memproses..." else if (signup) "Buat akun" else "Masuk", Modifier.fillMaxWidth(), enabled = !model.busy) {
                model.authenticate(email, password, signup)
            }
            if (model.authMessage.isNotEmpty()) {
                Txt(model.authMessage, 13, color = if (model.authSuccess) p.ok else p.bad, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Link(if (signup) "Sudah punya akun? Masuk" else "Belum punya akun? Daftar") {
                    signup = !signup
                    password = ""
                    model.authMessage = ""
                }
            }
            Btn("Lanjut sebagai tamu", Modifier.fillMaxWidth(), Style.SECONDARY) { model.startGuest() }
        }
    }
}
