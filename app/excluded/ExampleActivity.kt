package com.pratham.cloudstorage.designsystem.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.designsystem.EsctTheme
import com.pratham.cloudstorage.designsystem.components.*
import com.pratham.cloudstorage.designsystem.components.EscBadge.BadgeStatus
import com.pratham.cloudstorage.designsystem.components.EscInput.InputSize
import com.pratham.cloudstorage.designsystem.components.EscInput.InputVariant

/**
 * Example activity showing how to use the design system components
 */
class ExampleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ExampleApp()
        }
    }
}

@Composable
fun ExampleApp() {
    EsctTheme {
        ExampleScreen()
    }
}

@Composable
fun ExampleScreen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalSpacing = 24.dp
    ) {
        Text(
            text = "ESC Component Showcase",
            style = Typography.h4,
            color = Color.TextPrimary,
            modifier = Modifier
                .wrapContentWidth()
                .align(alignment = Alignment.Start)
        )

        EscSectionDivider(
            text = "Input Components",
            textColor = Color.TextSecondary
        )

        Card {
            Column(
                modifier = Modifier
                    .padding(16.dp)
            ) {
                Text("Text Input", style = Typography.bodyLarge)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    EscInput(
                        value = remember { mutableStateOf(TextFieldValue("")) },
                        onValueChange = { },
                        placeholder = "Enter text...",
                        label = "Username",
                        isSingleLine = true
                    )
                    EscInput(
                        value = remember { mutableStateOf(TextFieldValue("")) },
                        onValueChange = { },
                        placeholder = "Secure password...",
                        label = "Password",
                        isSingleLine = true
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                EscInput(
                    value = remember { mutableStateOf(TextFieldValue("")) },
                    onValueChange = { },
                    placeholder = "Multi-line textarea...",
                    label = "Description",
                    isSingleLine = false,
                    maxLines = 3
                )
            }
        }

        EscSectionDivider(
            text = "Button Components",
            textColor = Color.TextSecondary
        )

        Card {
            Column(
                modifier = Modifier
                    .padding(16.dp)
            ) {
                Text("Button Variants", style = Typography.bodyLarge)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EscButton(
                        onClick = { },
                        text = "Primary",
                        variant = ButtonVariant.Primary,
                        size = ButtonSize.Medium
                    )
                    EscButton(
                        onClick = { },
                        text = "Secondary",
                        variant = ButtonVariant.Secondary,
                        size = ButtonSize.Medium
                    )
                    EscButton(
                        onClick = { },
                        text = "Ghost",
                        variant = ButtonVariant.Ghost,
                        size = ButtonSize.Medium
                    )
                    EscButton(
                        onClick = { },
                        text = "Outline",
                        variant = ButtonVariant.Outline,
                        size = ButtonSize.Medium
                    )
                    EscButton(
                        onClick = { },
                        text = "Danger",
                        variant = ButtonVariant.Destructive,
                        size = ButtonSize.Medium
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text("Button Sizes", style = Typography.bodyLarge)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EscButton(
                        onClick = { },
                        text = "Small",
                        variant = ButtonVariant.Primary,
                        size = ButtonSize.Small
                    )
                    EscButton(
                        onClick = { },
                        text = "Medium",
                        variant = ButtonVariant.Primary,
                        size = ButtonSize.Medium
                    )
                    EscButton(
                        onClick = { },
                        text = "Large",
                        variant = ButtonVariant.Primary,
                        size = ButtonSize.Large
                    )
                }
            }
        }

        EscSectionDivider(
            text = "Selection Components",
            textColor = Color.TextSecondary
        )

        Card {
            Column(
                modifier = Modifier
                    .padding(16.dp)
            ) {
                Text("Toggle Controls", style = Typography.bodyLarge)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.Start
                    ) {
                        Text("Switch", style = Typography.bodyMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        EscSwitch(
                            checked = false,
                            onCheckedChange = { },
                            enabled = true
                        )
                    }
                    Column(
                        horizontalAlignment = Alignment.Start
                    ) {
                        Text("Checkbox", style = Typography.bodyMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        EscCheckbox(
                            checked = false,
                            onCheckedChange = { },
                            enabled = true
                        )
                    }
                    Column(
                        horizontalAlignment = Alignment.Start
                    ) {
                        Text("Radio Button", style = Typography.bodyMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        EscRadioButton(
                            selected = false,
                            onSelect = { },
                            enabled = true
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text("Radio Group", style = Typography.bodyLarge)
                Spacer(modifier = Modifier.height(8.dp))
                EscToggleGroup(
                    selected = "Option 2",
                    onValueChange = { },
                    options = listOf("Option 1", "Option 2", "Option 3"),
                    enabled = true,
                    vertical = false
                )
            }
        }

        EscSectionDivider(
            text = "Feedback Components",
            textColor = Color.TextSecondary
        )

        Card {
            Column(
                modifier = Modifier
                    .padding(16.dp)
            ) {
                Text("Badges & Tags", style = Typography.bodyLarge)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EscTag(
                        text = "New",
                        selected = true
                    )
                    EscTag(
                        text = "Premium",
                        selected = false
                    )
                    EscTag(
                        text = "Featured",
                        selected = true
                    )
                    EscTag(
                        text = "Standard",
                        selected = false
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EscStatusBadge(
                        status = BadgeStatus.Success,
                        label = "Success"
                    )
                    EscStatusBadge(
                        status = BadgeStatus.Warning,
                        label = "Warning"
                    )
                    EscStatusBadge(
                        status = BadgeStatus.Error,
                        label = "Error"
                    )
                    EscStatusBadge(
                        status = BadgeStatus.Info,
                        label = "Info"
                    )
                }
            }
        }

        EscSectionDivider(
            text = "Progress & Feedback",
            textColor = Color.TextSecondary
        )

        Card {
            Column(
                modifier = Modifier
                    .padding(16.dp)
            ) {
                Text("Progress Indicators", style = Typography.bodyLarge)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.Center
                    ) {
                        Text("Linear Progress", style = Typography.bodyMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        EscHorizontalProgress(
                            progress = 0.65f
                        )
                    }
                    Column(
                        horizontalAlignment = Alignment.Center
                    ) {
                        Text("Circular Progress", style = Typography.bodyMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        EscCircularProgress(
                            size = 24.dp
                        )
                    }
                    Column(
                        horizontalAlignment = Alignment.Center
                    ) {
                        Text("Indeterminate", style = Typography.bodyMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        EscIndeterminateProgress(
                            size = 24.dp
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text("Card Examples", style = Typography.bodyLarge)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    EscElevatedCard(
                        elevation = 2,
                        contentPadding = 12.dp
                    ) {
                        Column(
                            horizontalAlignment = Alignment.Start
                        ) {
                            Text("Elevated Card", style = Typography.titleMedium)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("This is an elevated card with subtle shadow.")
                        }
                    }
                    EscOutlinedCard(
                        contentPadding = 12.dp
                    ) {
                        Column(
                            horizontalAlignment = Alignment.Start
                        ) {
                            Text("Outlined Card", style = Typography.titleMedium)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("This is an outlined card with border only.")
                        }
                    }
                    EscFlatCard(
                        contentPadding = 12.dp
                    ) {
                        Column(
                            horizontalAlignment = Alignment.Start
                        ) {
                            Text("Flat Card", style = Typography.titleMedium)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("This is a flat card with no elevation.")
                        }
                    }
                }
            }
        }

        EscSectionDivider(
            text = "Layout Components",
            textColor = Color.TextSecondary
        )

        Card {
            Column(
                modifier = Modifier
                    .padding(16.dp)
            ) {
                Text("Dividers & Spacing", style = Typography.bodyLarge)
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    horizontalAlignment = Alignment.Start
                ) {
                    Text("Horizontal Divider", style = Typography.bodyMedium)
                    EscHorizontalDivider(
                        thickness = 1.dp,
                        color = Color.Border.Color
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Vertical Divider Example", style = Typography.bodyMedium)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text("Item 1")
                        EscVerticalDivider(
                            thickness = 1.dp,
                            color = Color.Border.Color
                        )
                        Text("Item 2")
                        EscVerticalDivider(
                            thickness = 1.dp,
                            color = Color.Border.Color
                        )
                        Text("Item 3")
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text("Section Divider with Text", style = Typography.bodyMedium)
                EscSectionDivider(
                    text = "User Profile Settings",
                    textColor = Color.TextSecondary
                )
            }
        }
    }
}