package ch.vitomaiocchi.navidromeclient.ui.util

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import ch.vitomaiocchi.navidromeclient.ui.AppPage
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppIcons

@Composable
internal fun SearchTitle(
    page: AppPage.SortableList,
    title: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (page.editingQuery) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }

            BackHandler {
                page.query = ""
                page.editingQuery = false
            }

            BasicTextField(
                value = page.query,
                onValueChange = { page.query = it },
                singleLine = true,
                textStyle = style.copy(color = AppColors.primary),
                cursorBrush = SolidColor(AppColors.primary),
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
            IconButton(
                onClick = {
                    page.query = ""
                    page.editingQuery = false
                },
            ) {
                Icon(AppIcons.Close, contentDescription = "Close search", tint = AppColors.primary)
            }
        } else {
            Text(title, style = style, maxLines = 1, modifier = Modifier.weight(1f))
            IconButton(onClick = { page.editingQuery = true }) {
                Icon(AppIcons.Search, contentDescription = "Search", tint = AppColors.primary)
            }
        }
    }
}