package com.ammar.tvtracker.profile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.buildJsonObject
import java.util.UUID

data class ListDetailsState(
    val showTitle: Boolean = true,
    val showSummary: Boolean = false,
    val showRating: Boolean = false,
    val showDuration: Boolean = false,
    val showPersonalRating: Boolean = false,
    val showDate: Boolean = false,
    val showGenres: Boolean = false,
    val showAudience: Boolean = false,
    val showOrder: Boolean = false,
    val showNetwork: Boolean = false,
    val showEpisodeCount: Boolean = false,
    val showSeasonCount: Boolean = false,
    val showSeasonNumber: Boolean = false,
    val showEpisodeFullNumber: Boolean = false,
    val showSeriesName: Boolean = false,
    val showCharacterName: Boolean = true,
    val showActorName: Boolean = true,
    val showCharacterWorkName: Boolean = true,
)

@Composable
fun CreateListDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, viewType: String, contentType: String, detailsJson: String, type: String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("list") }
    var viewType by remember { mutableStateOf("cards") }
    var contentType by remember { mutableStateOf("series") }
    var details by remember { mutableStateOf(ListDetailsState()) }
    var nameError by remember { mutableStateOf(false) }

    fun contentTypeKind(): String = when (contentType) {
        "episodes" -> "episode"
        "seasons" -> "season"
        "movies" -> "movie"
        "characters" -> "character"
        else -> "series"
    }

    fun kindIncludes(kinds: String): Boolean {
        val kind = contentTypeKind()
        return kinds.split(" ").any { it == kind }
    }

    fun buildDetailsJson(): String {
        val map = buildJsonObject {
            put("title", details.showTitle)
            put("summary", details.showSummary)
            put("rating", details.showRating)
            put("duration", details.showDuration)
            put("personalRating", details.showPersonalRating)
            put("date", details.showDate)
            put("genres", details.showGenres)
            put("audience", details.showAudience)
            put("order", details.showOrder)
            put("network", details.showNetwork)
            put("episodeCount", details.showEpisodeCount)
            put("seasonCount", details.showSeasonCount)
            put("seasonNumber", details.showSeasonNumber)
            put("episodeNumber", details.showEpisodeFullNumber)
            put("showSeriesName", details.showSeriesName)
            put("characterName", details.showCharacterName)
            put("actorName", details.showActorName)
            put("characterWorkName", details.showCharacterWorkName)
        }
        return map.toString()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("إنشاء جديد", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; nameError = false },
                    label = { Text("الاسم") },
                    isError = nameError,
                    supportingText = if (nameError) {{ Text("الرجاء إدخال اسم") }} else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text("النوع", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = type == "list",
                        onClick = { type = "list" },
                        label = { Text("قائمة") },
                    )
                    FilterChip(
                        selected = type == "folder",
                        onClick = { type = "folder" },
                        label = { Text("مجلد") },
                    )
                }

                if (type == "list") {
                    Text("نوع العرض", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = viewType == "cards",
                            onClick = { viewType = "cards" },
                            label = { Text("بطاقات") },
                        )
                        FilterChip(
                            selected = viewType == "list",
                            onClick = { viewType = "list" },
                            label = { Text("قوائم") },
                        )
                    }

                    Text("نوع المحتوى", style = MaterialTheme.typography.labelLarge)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        listOf(
                            "series" to "مسلسلات",
                            "movies" to "أفلام",
                            "episodes" to "حلقات",
                            "seasons" to "مواسم",
                            "characters" to "شخصيات",
                        ).forEach { (value, label) ->
                            FilterChip(
                                selected = contentType == value,
                                onClick = { contentType = value },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }

                    Text("التفاصيل المعروضة", style = MaterialTheme.typography.labelLarge)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        data class DetailOption(val key: String, val label: String, val kinds: String)
                        val options = listOf(
                            DetailOption("showTitle", "العنوان", "series season episode movie"),
                            DetailOption("showSummary", "الملخص", "series season episode movie"),
                            DetailOption("showRating", "التقييم العام", "series season episode movie"),
                            DetailOption("showDuration", "المدة", "episode character movie"),
                            DetailOption("showPersonalRating", "تقييمي", ""),
                            DetailOption("showDate", "التاريخ", "series season episode movie"),
                            DetailOption("showGenres", "التصنيفات", "series movie"),
                            DetailOption("showAudience", "الجمهور", "series season episode movie"),
                            DetailOption("showNetwork", "الشبكة", ""),
                            DetailOption("showSeasonNumber", "رقم الموسم", "season"),
                            DetailOption("showEpisodeFullNumber", "رقم الحلقة", "episode"),
                            DetailOption("showSeriesName", "اسم المسلسل", "episode"),
                            DetailOption("showEpisodeCount", "عدد الحلقات", "season series"),
                            DetailOption("showSeasonCount", "عدد المواسم", "series"),
                            DetailOption("showOrder", "الترتيب بالأرقام", ""),
                            DetailOption("showCharacterName", "اسم الشخصية", "character"),
                            DetailOption("showActorName", "اسم الممثل", "character"),
                            DetailOption("showCharacterWorkName", "اسم العمل", "character"),
                        )

                        options.forEach { opt ->
                            val visible = opt.kinds.isEmpty() || kindIncludes(opt.kinds)
                            if (visible) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Checkbox(
                                        checked = getDetailValue(details, opt.key),
                                        onCheckedChange = { checked ->
                                            details = setDetailValue(details, opt.key, checked)
                                        },
                                    )
                                    Text(opt.label, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }

                    HorizontalDivider()

                    Text("معاينة", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = name.ifBlank { "اسم القائمة" },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.height(4.dp))
                            val viewLabel = if (viewType == "cards") "بطاقات" else "قوائم"
                            val contentLabels = mapOf(
                                "series" to "مسلسلات", "movies" to "أفلام",
                                "episodes" to "حلقات", "seasons" to "مواسم",
                                "characters" to "شخصيات",
                            )
                            Text(
                                text = "نوع العرض: $viewLabel — المحتوى: ${contentLabels[contentType] ?: contentType}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isBlank()) {
                        nameError = true
                        return@Button
                    }
                    onCreate(name.trim(), viewType, contentType, buildDetailsJson(), type)
                },
            ) {
                Text("إنشاء")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        },
    )
}

private fun getDetailValue(state: ListDetailsState, key: String): Boolean = when (key) {
    "showTitle" -> state.showTitle
    "showSummary" -> state.showSummary
    "showRating" -> state.showRating
    "showDuration" -> state.showDuration
    "showPersonalRating" -> state.showPersonalRating
    "showDate" -> state.showDate
    "showGenres" -> state.showGenres
    "showAudience" -> state.showAudience
    "showOrder" -> state.showOrder
    "showNetwork" -> state.showNetwork
    "showEpisodeCount" -> state.showEpisodeCount
    "showSeasonCount" -> state.showSeasonCount
    "showSeasonNumber" -> state.showSeasonNumber
    "showEpisodeFullNumber" -> state.showEpisodeFullNumber
    "showSeriesName" -> state.showSeriesName
    "showCharacterName" -> state.showCharacterName
    "showActorName" -> state.showActorName
    "showCharacterWorkName" -> state.showCharacterWorkName
    else -> false
}

private fun setDetailValue(state: ListDetailsState, key: String, value: Boolean): ListDetailsState = when (key) {
    "showTitle" -> state.copy(showTitle = value)
    "showSummary" -> state.copy(showSummary = value)
    "showRating" -> state.copy(showRating = value)
    "showDuration" -> state.copy(showDuration = value)
    "showPersonalRating" -> state.copy(showPersonalRating = value)
    "showDate" -> state.copy(showDate = value)
    "showGenres" -> state.copy(showGenres = value)
    "showAudience" -> state.copy(showAudience = value)
    "showOrder" -> state.copy(showOrder = value)
    "showNetwork" -> state.copy(showNetwork = value)
    "showEpisodeCount" -> state.copy(showEpisodeCount = value)
    "showSeasonCount" -> state.copy(showSeasonCount = value)
    "showSeasonNumber" -> state.copy(showSeasonNumber = value)
    "showEpisodeFullNumber" -> state.copy(showEpisodeFullNumber = value)
    "showSeriesName" -> state.copy(showSeriesName = value)
    "showCharacterName" -> state.copy(showCharacterName = value)
    "showActorName" -> state.copy(showActorName = value)
    "showCharacterWorkName" -> state.copy(showCharacterWorkName = value)
    else -> state
}
