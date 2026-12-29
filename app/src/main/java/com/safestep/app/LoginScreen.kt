package com.safestep.app

import android.util.Patterns
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.safestep.routes.Mark
import com.safestep.routes.Symbol

// Açık kartın metin kontrastı haritanın gece temasından bağımsızdır.
private val loginColors = lightColorScheme(
    primary = Color(0xFF1052A1), onPrimary = Color.White,
    surface = Color(0xFFF8FCFF), onSurface = Color(0xFF102846),
    onSurfaceVariant = Color(0xFF405672), outline = Color(0xFF647D94)
)

@Composable
fun LoginScreen(
    model: SafeStepModel,
    startInRegistration: Boolean = false,
    onGuest: () -> Unit = model::continueAsGuest
) {
    val background = remember {
        Brush.verticalGradient(0f to Color(0xFF081D3B), .58f to Color(0xFF144D79), 1f to Color(0xFFC9EEFF))
    }
    Box(Modifier.fillMaxSize().background(background)) {
        val ice = Color(0xFFBDEAFF)
        val flakes = remember {
            listOf(.09f to .12f, .91f to .22f, .04f to .62f, .94f to .84f, .18f to .95f)
        }
        flakes.forEachIndexed { i, (x, y) ->
            Box(Modifier.align(BiasAlignment(x * 2 - 1, y * 2 - 1))) {
                Mark(Symbol.Snow, Color.White.copy(alpha = .12f), if (i % 2 == 0) 36 else 62)
            }
        }
        Column(
            Modifier.align(Alignment.Center).safeDrawingPadding().imePadding()
                .widthIn(max = 460.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.size(72.dp)) {
                Box(Modifier.align(Alignment.BottomStart)) { Mark(Symbol.Route, Color.White, 58) }
                Box(Modifier.align(Alignment.TopEnd)) { Mark(Symbol.Snow, ice, 32) }
            }
            Spacer(Modifier.height(8.dp))
            Text("SafeStep", color = Color.White, style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text("Rotanı planla, her adımda daha güvenli yürü.", color = ice,
                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp, bottom = 24.dp))
            MaterialTheme(colorScheme = loginColors) {
                Surface(shape = RoundedCornerShape(28.dp), color = loginColors.surface) {
                    LoginForm(model, startInRegistration, onGuest)
                }
            }
        }
    }
}

@Composable
private fun LoginForm(model: SafeStepModel, startInRegistration: Boolean, onGuest: () -> Unit) {
    var address by rememberSaveable { mutableStateOf("") }
    // Şifreyi kaydedilen ekran durumuna dahil etme.
    var password by remember { mutableStateOf("") }
    var register by rememberSaveable { mutableStateOf(startInRegistration) }
    var visible by remember { mutableStateOf(false) }
    val enabled = model.canLogin && !model.busy
    val field = Modifier.fillMaxWidth()
    val shape = RoundedCornerShape(16.dp)

    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (register) "Yeni hesap oluştur" else "Hoş geldin",
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (model.guest && !register) {
            Text("Hesap ve tehlike bildirimleri için giriş yap.", color = loginColors.onSurfaceVariant)
        }
        if (!model.canLogin) {
            Text("Bu sürümde Firebase yapılandırılmamış. Harita, rota ve buzlanma riskini misafir olarak kullanabilirsin.")
        }
        OutlinedTextField(address, { address = it; model.error = null }, field,
            enabled = enabled, singleLine = true, shape = shape,
            label = { Text("E-posta") },
            leadingIcon = { Icon(Icons.Outlined.Email, null) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        OutlinedTextField(password, { password = it; model.error = null }, field,
            enabled = enabled, singleLine = true, shape = shape,
            label = { Text("Şifre") },
            leadingIcon = { Icon(Icons.Outlined.Lock, null) },
            trailingIcon = {
                val action = if (visible) "Şifreyi gizle" else "Şifreyi göster"
                IconButton(onClick = { visible = !visible }, enabled = enabled,
                    modifier = Modifier.size(48.dp).semantics { contentDescription = action }) {
                    val tint = LocalContentColor.current
                    Canvas(Modifier.size(24.dp)) {
                        val stroke = Stroke(2.dp.toPx())
                        drawOval(tint, Offset(0f, size.height / 5), size.copy(height = size.height * .6f), style = stroke)
                        drawCircle(tint, 3.dp.toPx())
                        if (visible) drawLine(tint, Offset.Zero, Offset(size.width, size.height), stroke.width)
                    }
                }
            },
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        model.error?.let {
            Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = loginColors.error)
        }
        Button(
            onClick = {
                when {
                    !Patterns.EMAIL_ADDRESS.matcher(address.trim()).matches() ->
                        model.error = "Geçerli bir e-posta adresi gir."
                    password.isEmpty() -> model.error = "Şifreni gir."
                    register && password.length < 6 -> model.error = "Şifre en az 6 karakter olmalı."
                    else -> model.login(address, password, register)
                }
            },
            modifier = field.heightIn(min = 54.dp), enabled = enabled, shape = shape
        ) {
            Text(when {
                model.busy -> "Yükleniyor…"
                register -> "Hesap oluştur"
                else -> "Giriş yap"
            })
        }
        OutlinedButton(onClick = onGuest, modifier = field.heightIn(min = 50.dp),
            shape = shape, enabled = !model.busy) {
            Text("Misafir devam et")
        }
        TextButton(onClick = {
            register = !register
            visible = false
            model.error = null
        }, modifier = field.heightIn(min = 48.dp), enabled = enabled) {
            Text(if (register) "Zaten hesabın var mı? Giriş yap" else "Hesabın yok mu? Kayıt ol",
                textAlign = TextAlign.Center)
        }
    }
}
