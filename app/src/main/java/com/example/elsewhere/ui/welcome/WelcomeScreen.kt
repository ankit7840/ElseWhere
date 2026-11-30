package com.example.elsewhere.ui.welcome

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.elsewhere.ui.theme.EchoAmber
import com.example.elsewhere.ui.theme.MutedText
import com.example.elsewhere.ui.theme.Ground
import com.example.elsewhere.ui.theme.BeaconTeal
import com.example.elsewhere.ui.components.CrewAgent
import com.example.elsewhere.ui.components.Starfield

private const val PHONE_DIGITS = 10

/**
 * Phone sign-up (ONB-1). No name, photo or bio is ever asked for.
 * OTP verification and the age gate (ONB-2) come with the auth API.
 */
@Composable
fun WelcomeScreen(onSendCode: (phone: String) -> Unit, modifier: Modifier = Modifier) {
    var phone by rememberSaveable { mutableStateOf("") }

    Box(modifier.fillMaxSize()) {
        Starfield(modifier = Modifier.fillMaxSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.Center,
        ) {
        CrewAgent(accent = BeaconTeal, modifier = Modifier.height(92.dp).fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        Text("Elsewhere", style = MaterialTheme.typography.displaySmall, color = EchoAmber)
        Spacer(Modifier.height(12.dp))
        Text(
            "Leave your thoughts where they happened, and talk to the people right around you.",
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(40.dp))
        OutlinedTextField(
            value = phone,
            onValueChange = { input -> phone = input.filter(Char::isDigit).take(PHONE_DIGITS) },
            label = { Text("Phone number") },
            prefix = { Text("+91 ") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { onSendCode(phone) },
            enabled = phone.length == PHONE_DIGITS,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            Text("Send code")
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "Everything you post is anonymous. Your number is only used to keep the app safe.",
            style = MaterialTheme.typography.bodySmall,
            color = MutedText,
        )
        }
    }
}
