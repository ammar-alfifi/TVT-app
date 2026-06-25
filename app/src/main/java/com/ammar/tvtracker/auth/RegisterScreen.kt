package com.ammar.tvtracker.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ammar.tvtracker.core.ui.components.CinematiqueButton
import com.ammar.tvtracker.core.ui.theme.CinematiqueColors
import com.ammar.tvtracker.core.ui.theme.CinematiqueSpacing

@Composable
fun RegisterScreen(
    onRegister: (String, String) -> Unit,
    onSwitchToLogin: () -> Unit,
    isLoading: Boolean,
    error: String?,
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CinematiqueColors.CosmicBlack)
            .padding(horizontal = CinematiqueSpacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "TVTracker",
            style = MaterialTheme.typography.displayLarge,
            color = CinematiqueColors.ActiveAccent,
        )
        Spacer(Modifier.height(CinematiqueSpacing.sm))
        Text(
            text = "\u062A\u0637\u0628\u064A\u0642 \u0644\u062A\u062A\u0628\u0639 \u0648\u062A\u0642\u064A\u064A\u0645 \u0627\u0644\u0623\u0641\u0644\u0627\u0645 \u0648\u0627\u0644\u0645\u0633\u0644\u0633\u0644\u0627\u062A",
            style = MaterialTheme.typography.bodyLarge,
            color = CinematiqueColors.SlateSilver,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(48.dp))
        Text(
            text = "\u0625\u0646\u0634\u0627\u0621 \u062D\u0633\u0627\u0628 \u062C\u062F\u064A\u062F",
            style = MaterialTheme.typography.headlineMedium,
            color = CinematiqueColors.ActiveAccent,
        )
        Spacer(Modifier.height(CinematiqueSpacing.xl))

        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("\u0627\u0633\u0645 \u0627\u0644\u0645\u0633\u062A\u062E\u062F\u0645") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            enabled = !isLoading,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CinematiqueColors.ActiveAccent,
                unfocusedBorderColor = CinematiqueColors.GlassBorder,
                focusedLabelColor = CinematiqueColors.ActiveAccent,
                unfocusedLabelColor = CinematiqueColors.SlateSilver,
                cursorColor = CinematiqueColors.ActiveAccent,
                focusedTextColor = CinematiqueColors.ActiveAccent,
                unfocusedTextColor = CinematiqueColors.ActiveAccent,
            ),
        )
        Spacer(Modifier.height(CinematiqueSpacing.md))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("\u0643\u0644\u0645\u0629 \u0627\u0644\u0645\u0631\u0648\u0631") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Next,
            ),
            enabled = !isLoading,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CinematiqueColors.ActiveAccent,
                unfocusedBorderColor = CinematiqueColors.GlassBorder,
                focusedLabelColor = CinematiqueColors.ActiveAccent,
                unfocusedLabelColor = CinematiqueColors.SlateSilver,
                cursorColor = CinematiqueColors.ActiveAccent,
                focusedTextColor = CinematiqueColors.ActiveAccent,
                unfocusedTextColor = CinematiqueColors.ActiveAccent,
            ),
        )
        Spacer(Modifier.height(CinematiqueSpacing.md))
        OutlinedTextField(
            value = confirmPassword,
            onValueChange = { confirmPassword = it },
            label = { Text("\u062A\u0623\u0643\u064A\u062F \u0643\u0644\u0645\u0629 \u0627\u0644\u0645\u0631\u0648\u0631") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
            ),
            enabled = !isLoading,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CinematiqueColors.ActiveAccent,
                unfocusedBorderColor = CinematiqueColors.GlassBorder,
                focusedLabelColor = CinematiqueColors.ActiveAccent,
                unfocusedLabelColor = CinematiqueColors.SlateSilver,
                cursorColor = CinematiqueColors.ActiveAccent,
                focusedTextColor = CinematiqueColors.ActiveAccent,
                unfocusedTextColor = CinematiqueColors.ActiveAccent,
            ),
        )

        val displayError = localError ?: error
        if (displayError != null) {
            Spacer(Modifier.height(CinematiqueSpacing.md))
            Text(
                text = displayError,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(Modifier.height(CinematiqueSpacing.xl))
        CinematiqueButton(
            text = "\u0625\u0646\u0634\u0627\u0621 \u0627\u0644\u062D\u0633\u0627\u0628",
            onClick = {
                localError = null
                if (password != confirmPassword) {
                    localError = "\u0643\u0644\u0645\u0629 \u0627\u0644\u0645\u0631\u0648\u0631 \u063A\u064A\u0631 \u0645\u062A\u0637\u0627\u0628\u0642\u0629"
                    return@CinematiqueButton
                }
                onRegister(username.trim(), password)
            },
            enabled = username.isNotBlank() && password.isNotBlank()
                    && confirmPassword.isNotBlank() && !isLoading,
        )
        Spacer(Modifier.height(CinematiqueSpacing.lg))
        TextButton(onClick = onSwitchToLogin) {
            Text(
                "\u0644\u062F\u064A\u0643 \u062D\u0633\u0627\u0628 \u0628\u0627\u0644\u0641\u0639\u0644\u061F \u062A\u0633\u062C\u064A\u0644 \u0627\u0644\u062F\u062E\u0648\u0644",
                color = CinematiqueColors.SlateSilver,
            )
        }
    }
}
