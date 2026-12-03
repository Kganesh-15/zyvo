package com.zyvo.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal enum class ZyvoAuthMode {
    SignIn,
    Register
}

@Composable
internal fun ZyvoAuthScreen(
    mode: ZyvoAuthMode,
    loading: Boolean,
    error: String?,
    onSubmit: (usernameOrEmail: String, email: String, displayName: String, password: String) -> Unit,
    onSwitchMode: () -> Unit
) {
    var usernameOrEmail by remember(mode) { mutableStateOf("") }
    var email by remember(mode) { mutableStateOf("") }
    var displayName by remember(mode) { mutableStateOf("") }
    var password by remember(mode) { mutableStateOf("") }
    val registering = mode == ZyvoAuthMode.Register

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZyvoBackground)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        ZyvoBrandMark(64.dp)
        Spacer(Modifier.height(12.dp))
        Text("Zyvo", color = ZyvoTextPrimary, fontSize = 38.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(6.dp))
        Text(
            if (registering) "Create your account" else "Welcome back",
            color = ZyvoMuted,
            fontSize = 15.sp
        )
        Spacer(Modifier.height(24.dp))

        if (registering) {
            ZyvoInput(displayName, { displayName = it }, "Display name")
            Spacer(Modifier.height(10.dp))
            ZyvoInput(usernameOrEmail, { usernameOrEmail = it }, "Username")
            Spacer(Modifier.height(10.dp))
            ZyvoInput(email, { email = it }, "Email", singleLine = true)
        } else {
            ZyvoInput(usernameOrEmail, { usernameOrEmail = it }, "Username or email", singleLine = true)
        }
        Spacer(Modifier.height(10.dp))
        ZyvoInput(
            password,
            { password = it },
            "Password",
            singleLine = true,
            visualTransformation = PasswordVisualTransformation()
        )

        if (error != null) {
            Spacer(Modifier.height(12.dp))
            Text(error, color = Color(0xFFFF7C8B), fontSize = 13.sp, modifier = Modifier.fillMaxWidth())
        }

        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {
                onSubmit(
                    usernameOrEmail.trim(),
                    email.trim(),
                    displayName.trim(),
                    password
                )
            },
            enabled = !loading,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(vertical = 14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ZyvoPurple)
        ) {
            if (loading) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.height(20.dp)
                )
            } else {
                Text(if (registering) "Create account" else "Sign in", fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            if (registering) "Already have an account? Sign in" else "New to Zyvo? Create an account",
            color = ZyvoBlue,
            fontSize = 13.sp,
            modifier = Modifier.padding(10.dp).clickable(enabled = !loading, onClick = onSwitchMode)
        )
    }
}

@Composable
private fun ZyvoInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    singleLine: Boolean = false,
    visualTransformation: androidx.compose.ui.text.input.VisualTransformation =
        androidx.compose.ui.text.input.VisualTransformation.None
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = singleLine,
        visualTransformation = visualTransformation,
        modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = ZyvoTextPrimary,
            unfocusedTextColor = ZyvoTextPrimary,
            focusedBorderColor = ZyvoPurple,
            unfocusedBorderColor = ZyvoPanelLight,
            focusedLabelColor = ZyvoBlue,
            unfocusedLabelColor = ZyvoMuted,
            cursorColor = ZyvoBlue
        )
    )
}
