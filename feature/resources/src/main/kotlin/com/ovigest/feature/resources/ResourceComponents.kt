package com.ovigest.feature.resources

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.ovigest.core.common.format.Formatters
import com.ovigest.core.common.id.EntityTypes
import com.ovigest.core.common.interop.ExternalLinkKind
import com.ovigest.core.common.interop.ExternalLinks
import com.ovigest.core.designsystem.component.SelectorDialog
import com.ovigest.core.domain.model.Attachment
import com.ovigest.core.domain.model.AttachmentKind
import com.ovigest.core.domain.model.Resource
import com.ovigest.core.domain.model.ResourceKind
import com.ovigest.core.domain.model.TaskEntityTypes
import com.ovigest.core.designsystem.R as DesignR
import java.io.File
import java.time.ZoneId
import java.util.Locale

@StringRes
fun kindLabel(kind: ResourceKind): Int = when (kind) {
    ResourceKind.LINK -> R.string.resources_type_link
    ResourceKind.VIDEO -> R.string.resources_type_video
    ResourceKind.PLACE -> R.string.resources_type_place
    ResourceKind.NOTE -> R.string.resources_type_note
}

@StringRes
fun filterLabel(filter: ResourceFilterKind): Int = when (filter) {
    ResourceFilterKind.ALL -> R.string.resources_filter_all
    ResourceFilterKind.LINK -> R.string.resources_kind_link
    ResourceFilterKind.VIDEO -> R.string.resources_kind_video
    ResourceFilterKind.PLACE -> R.string.resources_kind_place
    ResourceFilterKind.NOTE -> R.string.resources_kind_note
    ResourceFilterKind.FILE -> R.string.resources_kind_file
}

@StringRes
fun ownerTypeLabel(type: String): Int = when (type) {
    EntityTypes.ANIMAL -> R.string.resources_owner_animal
    EntityTypes.LOT -> R.string.resources_owner_lot
    EntityTypes.LOCATION -> R.string.resources_owner_location
    TaskEntityTypes.PLAN -> R.string.resources_owner_task
    else -> R.string.resources_owner
}

/** LOT RESSOURCES+ — libellé du tri sélectionné. */
@StringRes
fun sortLabel(sort: ResourceSort): Int = when (sort) {
    ResourceSort.RECENT -> R.string.resources_sort_recent
    ResourceSort.OLDEST -> R.string.resources_sort_oldest
    ResourceSort.TITLE -> R.string.resources_sort_title
    ResourceSort.KIND -> R.string.resources_sort_kind
}

/** LOT RESSOURCES+ — taille de fichier localisée (Ko/Mo ; remplace le « Ko » codé en dur). */
@Composable
fun storageSizeText(bytes: Long): String {
    val locale = Locale.getDefault()
    return if (bytes >= 1024L * 1024L) {
        stringResource(R.string.resources_file_size_mb, Formatters.number(bytes / (1024.0 * 1024.0), locale, 1))
    } else {
        stringResource(R.string.resources_file_size_kb, Formatters.number(bytes / 1024.0, locale, 0))
    }
}

/** LOT RESSOURCES+ — bouton favori commun (pattern ContextualAdviceCard : cœur plein/vide). */
@Composable
private fun FavoriteButton(isFavorite: Boolean, onToggle: () -> Unit) {
    IconButton(onClick = onToggle) {
        Icon(
            if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            contentDescription = stringResource(
                if (isFavorite) R.string.resources_favorite_remove else R.string.resources_favorite_add,
            ),
            tint = if (isFavorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** LOT RESSOURCES+ — badges d'alerte doux (doublon / association supprimée), informationnels. */
@Composable
private fun LibraryBadges(isDuplicate: Boolean, isOrphan: Boolean) {
    if (!isDuplicate && !isOrphan) return
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (isDuplicate) {
            AssistChip(onClick = {}, label = { Text(stringResource(R.string.resources_duplicate_badge)) })
        }
        if (isOrphan) {
            AssistChip(onClick = {}, label = { Text(stringResource(R.string.resources_orphan_badge)) })
        }
    }
}

/**
 * Carte d'une ressource (lien / vidéo / lieu / note). URL et coordonnées affichées en LTR.
 * LOT RESSOURCES+ : favori épinglable, badges doublon/orphelin, puce d'association
 * cliquable (onOpenOwner non nul = navigation vers la fiche du propriétaire).
 * Paramètres additifs avec défauts neutres : appelants historiques source-compatibles.
 */
@Composable
fun ResourceCard(
    resource: Resource,
    ownerLabel: String?,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onNavigate: (() -> Unit)? = null,
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    isDuplicate: Boolean = false,
    isOrphan: Boolean = false,
    onOpenOwner: (() -> Unit)? = null,
) {
    val locale = Locale.getDefault()
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    resource.title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (onToggleFavorite != null) {
                    FavoriteButton(isFavorite, onToggleFavorite)
                }
            }
            Text(
                buildString {
                    append(stringResource(kindLabel(resource.kind)))
                    append(" · ").append(Formatters.date(resource.createdAt.atZone(ZoneId.systemDefault()).toLocalDate(), locale))
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (ownerLabel != null) {
                AssistChip(
                    onClick = { onOpenOwner?.invoke() },
                    label = { Text(ownerLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            LibraryBadges(isDuplicate, isOrphan)
            resource.url?.let { url ->
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        url,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val lat = resource.latitude
            val lng = resource.longitude
            if (lat != null && lng != null) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        Formatters.number(lat, locale, 5) + ", " + Formatters.number(lng, locale, 5),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            resource.note?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (resource.kind != ResourceKind.NOTE) {
                    TextButton(onClick = onOpen) { Text(stringResource(R.string.resources_open)) }
                }
                if (resource.kind == ResourceKind.PLACE && onNavigate != null) {
                    TextButton(onClick = onNavigate) { Text(stringResource(R.string.resources_directions)) }
                }
                TextButton(onClick = onShare) { Text(stringResource(R.string.resources_share)) }
                TextButton(onClick = onEdit) { Text(stringResource(DesignR.string.edit)) }
                TextButton(onClick = onDelete) { Text(stringResource(DesignR.string.delete)) }
            }
        }
    }
}

/**
 * Carte d'un fichier importé (table attachments).
 * LOT RESSOURCES+ : favori, badges, puce d'association (vue globale), édition des
 * métadonnées (nom + association) ; vignette photo et actions historiques conservées.
 */
@Composable
fun AttachmentCard(
    attachment: Attachment,
    file: File?,
    onOpen: (File) -> Unit,
    onShare: (File) -> Unit,
    onDelete: () -> Unit,
    ownerLabel: String? = null,
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    isDuplicate: Boolean = false,
    isOrphan: Boolean = false,
    onOpenOwner: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
) {
    val locale = Locale.getDefault()
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (attachment.kind == AttachmentKind.PHOTO && file != null) {
                    AsyncImage(
                        model = file,
                        contentDescription = attachment.fileName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)),
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(attachment.fileName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        storageSizeText(attachment.sizeBytes) + " · " +
                            Formatters.date(attachment.createdAt.atZone(ZoneId.systemDefault()).toLocalDate(), locale),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (onToggleFavorite != null) {
                    FavoriteButton(isFavorite, onToggleFavorite)
                }
            }
            if (ownerLabel != null) {
                AssistChip(
                    onClick = { onOpenOwner?.invoke() },
                    label = { Text(ownerLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            LibraryBadges(isDuplicate, isOrphan)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { file?.let(onOpen) }, enabled = file != null) { Text(stringResource(R.string.resources_open)) }
                TextButton(onClick = { file?.let(onShare) }, enabled = file != null) { Text(stringResource(R.string.resources_share)) }
                if (onEdit != null) {
                    TextButton(onClick = onEdit) { Text(stringResource(DesignR.string.edit)) }
                }
                TextButton(onClick = onDelete) { Text(stringResource(DesignR.string.delete)) }
            }
        }
    }
}

/** Dialogue de création / édition d'une ressource (lien, lieu, note) + association métier. */
@Composable
fun ResourceEditDialog(
    initial: Resource?,
    ownerOptions: List<ResourceOwnerDirectory.OwnerOption>,
    ownerNames: Map<String, String>,
    onSave: (ResourceKind, String, String?, Double?, Double?, String?, String?, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var kind by remember { mutableStateOf(initial?.kind ?: ResourceKind.LINK) }
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var url by remember { mutableStateOf(initial?.url ?: "") }
    var latitude by remember { mutableStateOf(initial?.latitude?.let { String.format(Locale.ROOT, "%.6f", it) } ?: "") }
    var longitude by remember { mutableStateOf(initial?.longitude?.let { String.format(Locale.ROOT, "%.6f", it) } ?: "") }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var ownerType by remember { mutableStateOf(initial?.ownerType) }
    var ownerId by remember { mutableStateOf(initial?.ownerId) }
    var showOwnerPicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial == null) R.string.resources_add else DesignR.string.edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (initial == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(ResourceKind.LINK, ResourceKind.PLACE, ResourceKind.NOTE).forEach { k ->
                            FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(stringResource(kindLabel(k))) })
                        }
                    }
                }
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.resources_field_title)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (kind == ResourceKind.LINK || kind == ResourceKind.VIDEO) {
                    OutlinedTextField(url, { url = it }, label = { Text(stringResource(R.string.resources_field_url)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                if (kind == ResourceKind.PLACE) {
                    OutlinedTextField(latitude, { latitude = it }, label = { Text(stringResource(R.string.resources_field_latitude)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(longitude, { longitude = it }, label = { Text(stringResource(R.string.resources_field_longitude)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                OutlinedTextField(note, { note = it }, label = { Text(stringResource(DesignR.string.notes)) }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                OutlinedButton(onClick = { showOwnerPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    val label = ownerType?.let { t -> ownerId?.let { i -> ownerNames["$t:$i"] } }
                    Text(stringResource(R.string.resources_owner) + " : " + (label ?: stringResource(DesignR.string.none)))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val effectiveKind =
                        if (kind == ResourceKind.LINK && ExternalLinks.classify(url.trim()) == ExternalLinkKind.YOUTUBE) ResourceKind.VIDEO
                        else kind
                    onSave(
                        effectiveKind, title,
                        url.trim().ifBlank { null },
                        latitude.trim().replace(',', '.').toDoubleOrNull(),
                        longitude.trim().replace(',', '.').toDoubleOrNull(),
                        note.trim().ifBlank { null },
                        ownerType, ownerId,
                    )
                    onDismiss()
                },
                enabled = title.isNotBlank(),
            ) { Text(stringResource(DesignR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )

    if (showOwnerPicker) {
        SelectorDialog(
            title = stringResource(R.string.resources_owner),
            options = ownerOptions.map { option -> option.key to (stringResource(ownerTypeLabel(option.type)) + " · " + option.label) },
            selectedId = ownerType?.let { t -> ownerId?.let { i -> "$t:$i" } },
            allowNone = true,
            onSelect = { key ->
                if (key == null) {
                    ownerType = null
                    ownerId = null
                } else {
                    val option = ownerOptions.firstOrNull { it.key == key }
                    ownerType = option?.type
                    ownerId = option?.id
                }
            },
            onDismiss = { showOwnerPicker = false },
        )
    }
}

/**
 * LOT RESSOURCES+ — édition des métadonnées d'un fichier : nom affiché + association.
 * Le contenu physique n'est JAMAIS touché (relativePath/SHA-256/taille inchangés).
 * « Aucune association » = exploitation générale (FARM/FARM, convention du module).
 */
@Composable
fun AttachmentEditDialog(
    initial: Attachment,
    ownerOptions: List<ResourceOwnerDirectory.OwnerOption>,
    ownerNames: Map<String, String>,
    onSave: (String, String?, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val isFarm = initial.ownerType == EntityTypes.FARM
    var fileName by remember { mutableStateOf(initial.fileName) }
    var ownerType by remember { mutableStateOf(if (isFarm) null else initial.ownerType) }
    var ownerId by remember { mutableStateOf(if (isFarm) null else initial.ownerId) }
    var showOwnerPicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.resources_file_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    fileName, { fileName = it },
                    label = { Text(stringResource(R.string.resources_field_filename)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(onClick = { showOwnerPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    val label = ownerType?.let { t -> ownerId?.let { i -> ownerNames["$t:$i"] } }
                        ?: stringResource(R.string.resources_owner_farm)
                    Text(stringResource(R.string.resources_owner) + " : " + label)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(fileName, ownerType, ownerId); onDismiss() },
                enabled = fileName.isNotBlank(),
            ) { Text(stringResource(DesignR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) } },
    )

    if (showOwnerPicker) {
        SelectorDialog(
            title = stringResource(R.string.resources_owner),
            options = ownerOptions.map { option -> option.key to (stringResource(ownerTypeLabel(option.type)) + " · " + option.label) },
            selectedId = ownerType?.let { t -> ownerId?.let { i -> "$t:$i" } },
            allowNone = true,
            onSelect = { key ->
                if (key == null) {
                    ownerType = null
                    ownerId = null
                } else {
                    val option = ownerOptions.firstOrNull { it.key == key }
                    ownerType = option?.type
                    ownerId = option?.id
                }
            },
            onDismiss = { showOwnerPicker = false },
        )
    }
}