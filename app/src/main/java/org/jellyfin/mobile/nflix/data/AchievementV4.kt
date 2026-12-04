package org.jellyfin.mobile.nflix.data

import androidx.compose.runtime.Immutable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/*
 * Achievements 3.3 (Nflix): challenges with a board, detailed comparison, metric catalogue of the
 * badge editor, core admin settings, custom badges with several conditions, drawable cosmetics.
 */

@Immutable
data class ChallengeRow(val position: Int, val userId: String, val name: String, val progress: Int, val completed: Boolean, val isMe: Boolean)

@Immutable
data class ChallengeView(
    val id: String,
    val title: String,
    val description: String,
    val icon: String?,
    val rarity: String,
    val rarityLabel: String?,
    val metricLabel: String,
    val unit: String,
    val parameter: String? = null,
    val target: Int,
    val progress: Int,
    val completed: Boolean,
    val completedAt: String?,
    /** upcoming, active or ended. */
    val status: String,
    val start: String?,
    val end: String?,
    val reward: Int,
    val rank: Int?,
    val participants: Int,
    val finishers: Int,
    val board: List<ChallengeRow>,
) {
    val fraction: Float get() = if (target > 0) (progress.toFloat() / target).coerceIn(0f, 1f) else 0f

    companion object {
        fun parse(o: JsonObject) = ChallengeView(
            id = PJ.str(o, "Id").orEmpty(),
            title = PJ.str(o, "Title") ?: "Défi",
            description = PJ.str(o, "Description").orEmpty(),
            icon = PJ.str(o, "Icon"),
            rarity = PJ.str(o, "Rarity") ?: "Rare",
            rarityLabel = PJ.str(o, "RarityLabel"),
            metricLabel = PJ.str(o, "MetricLabel").orEmpty(),
            unit = PJ.str(o, "Unit").orEmpty(),
            parameter = PJ.str(o, "MetricParameter"),
            target = PJ.int(o, "Target").coerceAtLeast(1),
            progress = PJ.int(o, "Progress").coerceAtLeast(0),
            completed = PJ.bool(o, "Completed"),
            completedAt = PJ.str(o, "CompletedAt"),
            status = PJ.str(o, "Status") ?: "active",
            start = PJ.str(o, "Start"),
            end = PJ.str(o, "End"),
            reward = PJ.int(o, "RewardScore"),
            rank = PJ.field(o, "Rank")?.let { PJ.int(o, "Rank").takeIf { it > 0 } },
            participants = PJ.int(o, "Participants"),
            finishers = PJ.int(o, "Finishers"),
            board = PJ.objects(o, "Board").map {
                ChallengeRow(PJ.int(it, "Position"), PJ.str(it, "UserId").orEmpty(), PJ.str(it, "Name") ?: "Membre", PJ.int(it, "Progress"), PJ.bool(it, "Completed"), PJ.bool(it, "IsMe"))
            },
        )
    }
}

/** Equipped shop cosmetics of a member, by slot. */
@Immutable
data class CosmeticSet(
    val theme: String? = null,
    val background: String? = null,
    val border: String? = null,
    val avatar: String? = null,
    val frame: String? = null,
    val title: String? = null,
) {
    fun with(kind: String, id: String?): CosmeticSet = when (kind) {
        "ProfileTheme" -> copy(theme = id)
        "Background" -> copy(background = id)
        "ProfileBorder" -> copy(border = id)
        "Avatar" -> copy(avatar = id)
        "BadgeFrame" -> copy(frame = id)
        "RankTitle" -> copy(title = id)
        else -> this
    }

    fun of(kind: String): String? = when (kind) {
        "ProfileTheme" -> theme
        "Background" -> background
        "ProfileBorder" -> border
        "Avatar" -> avatar
        "BadgeFrame" -> frame
        "RankTitle" -> title
        else -> null
    }

    companion object {
        fun parse(o: JsonObject?) = CosmeticSet(
            PJ.str(o, "Theme"), PJ.str(o, "Background"), PJ.str(o, "Border"), PJ.str(o, "Avatar"), PJ.str(o, "Frame"), PJ.str(o, "Title"),
        )

        fun from(equipped: Map<String, String?>) = CosmeticSet(
            equipped["ProfileTheme"], equipped["Background"], equipped["ProfileBorder"], equipped["Avatar"], equipped["BadgeFrame"], equipped["RankTitle"],
        )
    }
}

@Immutable
data class CompareSideV4(val userId: String, val name: String, val unlocked: Int, val total: Int, val xp: Long, val look: CosmeticSet)

@Immutable
data class CompareStat(val label: String, val unit: String, val me: Long, val them: Long)

@Immutable
data class CompareCategory(val category: String, val label: String, val total: Int, val me: Int, val them: Int)

@Immutable
data class MiniBadge(val id: String, val title: String, val icon: String?, val rarity: String, val rarityLabel: String?)

@Immutable
data class CompareDetail(
    val me: CompareSideV4,
    val them: CompareSideV4,
    val both: Int,
    val wins: Int,
    val losses: Int,
    val stats: List<CompareStat>,
    val categories: List<CompareCategory>,
    val onlyMe: List<MiniBadge>,
    val onlyThem: List<MiniBadge>,
) {
    companion object {
        private fun side(o: JsonObject?) = CompareSideV4(
            PJ.str(o, "UserId").orEmpty(), PJ.str(o, "Name") ?: "Membre", PJ.int(o, "Unlocked"), PJ.int(o, "Total"), PJ.long(o, "Xp"), CosmeticSet.parse(PJ.obj(o, "Look")),
        )

        private fun minis(o: JsonObject, key: String) = PJ.objects(o, key).map {
            MiniBadge(PJ.str(it, "Id").orEmpty(), PJ.str(it, "Title").orEmpty(), PJ.str(it, "Icon"), PJ.str(it, "Rarity") ?: "Common", PJ.str(it, "RarityLabel"))
        }

        fun parse(o: JsonObject) = CompareDetail(
            side(PJ.obj(o, "Me")), side(PJ.obj(o, "Them")), PJ.int(o, "Both"), PJ.int(o, "Wins"), PJ.int(o, "Losses"),
            PJ.objects(o, "Stats").map { CompareStat(PJ.str(it, "Label").orEmpty(), PJ.str(it, "Unit").orEmpty(), PJ.long(it, "Me"), PJ.long(it, "Them")) },
            PJ.objects(o, "Categories").map { CompareCategory(PJ.str(it, "Category").orEmpty(), PJ.str(it, "Label") ?: PJ.str(it, "Category").orEmpty(), PJ.int(it, "Total"), PJ.int(it, "Me"), PJ.int(it, "Them")) },
            minis(o, "OnlyMe"), minis(o, "OnlyThem"),
        )
    }
}

@Immutable
data class MetricOption(val id: String, val label: String, val unit: String, val parameter: String?, val parameterLabel: String?, val usableInChallenge: Boolean)

@Immutable
data class MetricGroup(val name: String, val metrics: List<MetricOption>)

@Immutable
data class MetricCatalogue(
    val groups: List<MetricGroup>,
    /** Suggested values by parameter kind (genre, studio, person, decade, music-genre, mira-group). */
    val suggestions: Map<String, List<String>>,
    /** Days of the week: stored value → French label. */
    val days: List<Pair<String, String>>,
    val miraDirectory: Boolean,
) {
    val all: List<MetricOption> get() = groups.flatMap { it.metrics }

    fun find(id: String?): MetricOption? = all.firstOrNull { it.id.equals(id, true) }

    fun groupOf(id: String?): String? = groups.firstOrNull { g -> g.metrics.any { it.id.equals(id, true) } }?.name

    /** Values offered for a parameter kind; days come with their French label. */
    fun choices(kind: String?): List<Pair<String, String>> = choicesRaw(kind).filter { it.first.isNotBlank() }.distinctBy { it.first }

    private fun choicesRaw(kind: String?): List<Pair<String, String>> = when (kind) {
        null -> emptyList()
        "day" -> days
        "decade" -> suggestions[kind].orEmpty().map { it to (it.toIntOrNull()?.let { y -> if (y >= 2000) "Années $y" else "Années ${y % 100}" } ?: it) }
        else -> suggestions[kind].orEmpty().map { it to it }
    }

    companion object {
        fun parse(o: JsonObject?): MetricCatalogue {
            val suggestions = PJ.obj(o, "Suggestions")
            return MetricCatalogue(
                groups = PJ.objects(o, "Groups").map { g ->
                    MetricGroup(PJ.str(g, "Name").orEmpty(), PJ.objects(g, "Metrics").map {
                        MetricOption(PJ.str(it, "Id").orEmpty(), PJ.str(it, "Label").orEmpty(), PJ.str(it, "Unit").orEmpty(), PJ.str(it, "Parameter"), PJ.str(it, "ParameterLabel"), PJ.bool(it, "UsableInChallenge", true))
                    })
                },
                suggestions = suggestions?.keys?.filter { it != "day" }?.associateWith { k -> PJ.arr(suggestions, k).mapNotNull { (it as? JsonPrimitive)?.content } }.orEmpty(),
                days = PJ.objects(suggestions, "day").map { (PJ.str(it, "Value").orEmpty()) to (PJ.str(it, "Label").orEmpty()) },
                miraDirectory = PJ.bool(o, "MiraDirectory"),
            )
        }
    }
}

/** One condition of a custom badge: metric (+ parameter) reaches threshold. */
@Immutable
data class BadgeCondition(
    val metric: String,
    val parameter: String? = null,
    val threshold: Int = 1,
    val raw: JsonObject? = null,
    /** Stable identity of the row in the editor (never sent). */
    val uid: Long = kotlin.random.Random.nextLong(),
)

/**
 * A custom badge as the editor sees it: conditions joined by ET (all) or OU (any). Trees deeper than
 * one level (made elsewhere) keep their original criteria unless the admin edits the conditions.
 */
@Immutable
data class CustomBadgeDraft(
    val id: String? = null,
    val name: String = "",
    val description: String = "",
    val icon: String = "emoji_events",
    val rarity: String = "Rare",
    val category: String = "Custom",
    val enabled: Boolean = true,
    val all: Boolean = true,
    val conditions: List<BadgeCondition> = listOf(BadgeCondition("TotalItemsWatched", null, 10)),
    /** True when the stored criteria were too complex for this editor. */
    val complex: Boolean = false,
    val raw: JsonObject? = null,
) {
    fun toJson(): JsonObject {
        val criteria = if (conditions.size == 1) {
            leaf(conditions.first())
        } else {
            buildJsonObject {
                put("Operator", if (all) "And" else "Or")
                put("Children", JsonArray(conditions.map(::leaf)))
            }
        }
        val base = raw.orEmpty().filterKeys { k -> k !in setOf("Name", "Description", "IconUrl", "Rarity", "Category", "Enabled", "Criteria", "Id", "RarityLabel") }
        return JsonObject(
            base + mapOf(
                "Name" to JsonPrimitive(name.trim()),
                "Description" to JsonPrimitive(description.trim()),
                "IconUrl" to JsonPrimitive(icon),
                "Rarity" to JsonPrimitive(rarity),
                "Category" to JsonPrimitive(category.ifBlank { "Custom" }),
                "Enabled" to JsonPrimitive(enabled),
                "Criteria" to (if (complex && raw != null) (PJ.obj(raw, "Criteria") ?: criteria) else criteria),
            ) + (if (raw == null) mapOf("Media" to JsonPrimitive("Multi")) else emptyMap()),
        )
    }

    /** Server fields of the leaf the editor does not know are kept as they were. */
    private fun leaf(c: BadgeCondition): JsonObject {
        val known = buildJsonObject {
            put("Metric", c.metric)
            c.parameter?.takeIf { it.isNotBlank() }?.let { put("MetricParameter", it.trim()) }
            put("Threshold", c.threshold.coerceIn(1, 1_000_000))
        }
        val kept = c.raw.orEmpty().filterKeys { k -> k !in setOf("Metric", "MetricParameter", "Threshold", "Operator", "Children") }
        return JsonObject(kept + known)
    }

    companion object {
        fun parse(o: JsonObject): CustomBadgeDraft {
            val criteria = PJ.obj(o, "Criteria")
            val children = PJ.objects(criteria, "Children")
            val leafOf = { c: JsonObject -> PJ.str(c, "Metric")?.let { BadgeCondition(it, PJ.str(c, "MetricParameter"), PJ.int(c, "Threshold").coerceAtLeast(1), c) } }
            val isLeaf = criteria != null && PJ.str(criteria, "Metric") != null
            val conditions = if (isLeaf) listOfNotNull(leafOf(criteria!!)) else children.mapNotNull(leafOf)
            val operator = PJ.str(criteria, "Operator")
            // Anything this flat editor cannot express exactly is kept untouched (see toJson).
            val complex = !isLeaf && (
                operator == null || !(operator.equals("And", true) || operator.equals("Or", true)) ||
                    children.isEmpty() || children.size > 8 || conditions.size != children.size ||
                    children.any { PJ.str(it, "Operator") != null || PJ.arr(it, "Children").isNotEmpty() }
                )
            return CustomBadgeDraft(
                id = PJ.str(o, "Id"),
                name = PJ.str(o, "Name").orEmpty(),
                description = PJ.str(o, "Description").orEmpty(),
                icon = PJ.str(o, "IconUrl")?.takeIf { it.isNotBlank() } ?: "emoji_events",
                rarity = PJ.str(o, "Rarity") ?: "Common",
                category = PJ.str(o, "Category") ?: "Custom",
                enabled = PJ.bool(o, "Enabled", true),
                all = !PJ.str(criteria, "Operator").equals("Or", true),
                conditions = conditions.ifEmpty { listOf(BadgeCondition("TotalItemsWatched", null, 10)) },
                complex = complex,
                raw = o,
            )
        }
    }
}

private fun JsonObject?.orEmpty(): JsonObject = this ?: JsonObject(emptyMap())
