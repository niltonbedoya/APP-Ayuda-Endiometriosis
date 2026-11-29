package com.ayudaendo.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.ayudaendo.app.R

object WellnessNoticeTags {
    const val NOTICE = "wellness_notice"
}

/**
 * WEL-1: the small, calm note that Marea is a wellness and habits tool, shown on the menu, movement and calendar
 * screens. It cannot be dismissed and never depends on what the user recorded.
 */
@Composable
fun WellnessNotice(modifier: Modifier = Modifier) {
    SupportingText(stringResource(R.string.wellness_notice), modifier = modifier.testTag(WellnessNoticeTags.NOTICE))
}
