package com.example.feature.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.theme.*

/**
 * Polished 6-digit OTP entry built over a single hidden BasicTextField so that
 * keyboard auto-advance, backspace, clipboard paste (4-6 digits), and SMS autofill
 * all work natively and reliably across Android devices.
 */
@Composable
fun OtpSixDigitInput(
    code: String,
    onCodeChange: (String) -> Unit,
    length: Int = 6,
    isError: Boolean = false,
    enabled: Boolean = true,
    onComplete: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val focusRequester = remember { FocusRequester() }
    val interactionSource = remember { MutableInteractionSource() }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled
            ) { focusRequester.requestFocus() }
    ) {
        BasicTextField(
            value = code,
            onValueChange = { raw ->
                val digitsOnly = raw.filter { it.isDigit() }.take(length)
                onCodeChange(digitsOnly)
                if (digitsOnly.length == length) {
                    onComplete?.invoke(digitsOnly)
                }
            },
            enabled = enabled,
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.NumberPassword,
                imeAction = ImeAction.Done
            ),
            cursorBrush = SolidColor(PrimaryBlue),
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .alpha(0.01f)
                .focusRequester(focusRequester)
                .semantics { contentDescription = "$length xonali SMS tasdiqlash kodi" }
                .testTag("otp_code_input")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            for (index in 0 until length) {
                val char = code.getOrNull(index)?.toString().orEmpty()
                val isFocusedSlot = index == code.length.coerceAtMost(length - 1) && enabled
                val borderColor = when {
                    isError -> ErrorRed
                    isFocusedSlot -> PrimaryBlue
                    char.isNotEmpty() -> PrimaryBlue.copy(alpha = 0.55f)
                    else -> BorderBlue
                }
                val bgColor = when {
                    isError -> ErrorSoft
                    char.isNotEmpty() -> SecondarySurface
                    else -> SurfaceWhite
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(bgColor)
                        .border(
                            BorderStroke(if (isFocusedSlot || isError) 2.dp else 1.dp, borderColor),
                            RoundedCornerShape(14.dp)
                        )
                        .clickable(enabled = enabled) { focusRequester.requestFocus() }
                        .testTag("otp_digit_box_$index"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = char,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (isError) ErrorRed else MainText,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
