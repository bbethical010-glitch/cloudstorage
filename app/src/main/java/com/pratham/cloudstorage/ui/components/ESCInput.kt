package com.pratham.cloudstorage.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ui.theme.FrostWhite
import com.pratham.cloudstorage.ui.theme.FrostWhiteMuted
import com.pratham.cloudstorage.ui.theme.GlassBorderLight
import com.pratham.cloudstorage.ui.theme.PremiumGold

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ESCInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    errorMessage: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        isError = isError,
        supportingText = if (isError && errorMessage != null) { { Text(errorMessage) } } else null,
        keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation,
        shape = RoundedCornerShape(12.dp),
        colors = TextFieldDefaults.outlinedTextFieldColors(
            focusedBorderColor = PremiumGold,
            unfocusedBorderColor = GlassBorderLight,
            focusedLabelColor = PremiumGold,
            unfocusedLabelColor = FrostWhiteMuted,
            cursorColor = PremiumGold,
            focusedTextColor = FrostWhite,
            unfocusedTextColor = FrostWhite
        )
    )
}

@Composable
fun ESCPasswordInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String = "Password",
    modifier: Modifier = Modifier
) {
    var passwordVisible by remember { mutableStateOf(false) }

    ESCInput(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = modifier,
        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
    )
}
