package com.ayudaendo.app.ui.screens.movement

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ayudaendo.app.R
import com.ayudaendo.app.domain.workout.MovementDay
import com.ayudaendo.app.ui.components.QuestionTitle
import com.ayudaendo.app.ui.components.SecondaryButton
import com.ayudaendo.app.ui.components.SectionCard
import com.ayudaendo.app.ui.components.SupportingText
import com.ayudaendo.app.ui.theme.Marea
import com.ayudaendo.shared.model.ExerciseCategory
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.workout.CategoryFit
import com.ayudaendo.shared.workout.ExerciseCatalog
import com.ayudaendo.shared.workout.MovementRules
import com.ayudaendo.shared.workout.SessionExercise

/** The avatar circle is never smaller than this, so the figure or the photo reads on any screen. */
private val AVATAR_SIZE = 96.dp

/**
 * S8: the avatar at the top of "Ejercicios": the illustrated figure by default, or the user's own photo, picked with
 * the system photo picker (no storage permission). The image is decorative, so it has no description; the buttons
 * carry clear labels. The photo stays on this device and "Quitar foto" deletes it.
 */
@Composable
internal fun AvatarCard(photo: ByteArray?, failed: Boolean, actions: MovementActions) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) actions.savePhoto { context.contentResolver.openInputStream(uri) }
    }
    val bitmap = remember(photo) { photo?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }
    SectionCard(Modifier.testTag(MovementTags.AVATAR)) {
        QuestionTitle(stringResource(R.string.avatar_title))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(AVATAR_SIZE)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(AVATAR_SIZE).testTag(MovementTags.AVATAR_PHOTO),
                    )
                } else {
                    Image(
                        painter = painterResource(R.drawable.avatar_default),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.size(AVATAR_SIZE).testTag(MovementTags.AVATAR_DEFAULT),
                    )
                }
            }
        }
        SupportingText(stringResource(R.string.avatar_privacy))
        if (failed) {
            Text(
                text = stringResource(R.string.avatar_failed),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.testTag(MovementTags.AVATAR_FAILED),
            )
        }
        SecondaryButton(
            text = stringResource(R.string.avatar_choose),
            onClick = {
                actions.dismissPhotoFailure()
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            modifier = Modifier.testTag(MovementTags.AVATAR_CHOOSE),
        )
        if (photo != null) {
            SecondaryButton(
                text = stringResource(R.string.avatar_remove),
                onClick = actions::removePhoto,
                modifier = Modifier.testTag(MovementTags.AVATAR_REMOVE),
            )
        }
    }
}

/**
 * S7: "Explorar por tipo". The six categories of the catalog, each expandable to its exercises, with a short note for
 * today's traffic light (without a check-in the day counts as RED, like the session above). WEL-2: strength is
 * "no recomendada hoy" on a RED day and its exercises have no start button; the view model refuses it too.
 */
@Composable
internal fun ExploreSection(day: MovementDay, openCategory: String?, onToggle: (String) -> Unit, actions: MovementActions) {
    val catalog = ExerciseCatalog.DEFAULT
    Column(Modifier.testTag(MovementTags.EXPLORE), verticalArrangement = Arrangement.spacedBy(Marea.spacing.md)) {
        QuestionTitle(stringResource(R.string.explore_title))
        SupportingText(stringResource(R.string.explore_note_intro))
        Text(
            text = stringResource(
                when (day.status) {
                    TrafficLight.RED -> R.string.explore_note_red
                    TrafficLight.YELLOW -> R.string.explore_note_yellow
                    TrafficLight.GREEN -> R.string.explore_note_green
                },
            ),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.testTag(MovementTags.EXPLORE_NOTE),
        )
        ExerciseCategory.entries.forEach { category ->
            CategoryCard(category, day, catalog, expanded = openCategory == category.name, onToggle = { onToggle(category.name) }, actions = actions)
        }
    }
}

@Composable
private fun CategoryCard(
    category: ExerciseCategory,
    day: MovementDay,
    catalog: ExerciseCatalog,
    expanded: Boolean,
    onToggle: () -> Unit,
    actions: MovementActions,
) {
    val name = stringResource(ExerciseCopy.categoryName(category))
    val fit = MovementRules.categoryFit(category, day.checkIn)
    val fitText = stringResource(
        when (fit) {
            CategoryFit.SUGGESTED -> R.string.category_fit_suggested
            CategoryFit.FINE -> R.string.category_fit_fine
            CategoryFit.NOT_TODAY -> R.string.category_fit_not_today
        },
    )
    val toggleDescription = stringResource(if (expanded) R.string.category_collapse_cd else R.string.category_expand_cd, name, fitText)
    SectionCard(Modifier.testTag(MovementTags.category(category.name))) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Marea.spacing.touchTarget)
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics { contentDescription = toggleDescription }
                .testTag(MovementTags.categoryHeader(category.name)),
            verticalArrangement = Arrangement.spacedBy(Marea.spacing.xs),
        ) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            Text(
                text = fitText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(MovementTags.categoryFit(category.name)),
            )
        }
        if (fit == CategoryFit.NOT_TODAY) {
            Text(
                text = stringResource(R.string.category_not_today_reason),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.testTag(MovementTags.categoryReason(category.name)),
            )
        }
        if (expanded) {
            Text(stringResource(ExerciseCopy.categoryAbout(category)), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.width(Marea.spacing.xs))
            catalog.byCategory(category).forEach { entry ->
                val item = SessionExercise(entry.id, entry.defaultSets, entry.dose, entry.restSeconds, entry.modality, entry.loadTags)
                val startable = MovementRules.canStart(entry, day.checkIn)
                ExerciseCard(item, onStart = if (startable) ({ actions.startTimer(entry.id) }) else null, tagPrefix = "explore_")
            }
        }
    }
}
