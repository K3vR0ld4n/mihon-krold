package mihon.krold.extras.resolver

import java.text.Normalizer

object TitleCleaner {

    private val MANGADEX_UUID_REGEX = Regex(
        "([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})",
    )
    private val LEADING_TAG_REGEX = Regex(
        "^\\s*\\[(?:yuri|yaoi|raw|official|colored|web|manga|manhwa|manhua|oneshot|nsfw|r18)]\\s*",
        RegexOption.IGNORE_CASE,
    )
    private val TRAILING_NOISE_PAREN_REGEX = Regex(
        "\\s*\\((?:manga|web|webcomic|official|colored|fan colored|digital colored|raw|serialization)\\)\\s*$",
        RegexOption.IGNORE_CASE,
    )
    private val TRAILING_BRACKET_AUTHOR_REGEX = Regex("\\s*\\[[^\\]]{3,40}]\\s*$")
    private val COMBINING_MARKS_REGEX = Regex("\\p{Mn}+")
    private val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")
    private val BOORU_STRIP_REGEX = Regex("[\"'`“”‘’¿¡\\[\\]()~:,./\\\\]")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val FAN_OR_ANTHOLOGY_REGEX = Regex(
        "(?:fan\\s*colored|doujinshi|comic\\s*anthology|official\\s*anthology|\\banthology\\b)",
        RegexOption.IGNORE_CASE,
    )
    private val AUTHOR_NOISE_REGEX = Regex(
        "(?:author\\(s\\):|artista:|artist:|y artista)",
        RegexOption.IGNORE_CASE,
    )

    private val STOP_WORDS = setOf(
        "the", "a", "an", "of", "to", "in", "wa", "no", "ga", "wo", "ni", "de",
        "el", "la", "los", "las", "un", "una", "que", "y", "o", "is", "my", "i",
        "with", "and", "on", "at", "for",
    )

    fun extractMangaDexUuid(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return MANGADEX_UUID_REGEX.find(url)?.groupValues?.getOrNull(1)?.lowercase()
    }

    fun cleanTitle(raw: String, author: String? = null): String {
        var cleaned = raw.trim()
        cleaned = cleaned.replace(LEADING_TAG_REGEX, "")
        cleaned = cleaned.replace(TRAILING_NOISE_PAREN_REGEX, "")
        cleaned = cleaned.replace(TRAILING_BRACKET_AUTHOR_REGEX, "")

        // Remove trailing "(Author Name)" only when it matches the known author,
        // preserving legitimate title parentheticals such as "(Moto)" or "(Mobu)".
        val trailingParen = Regex("\\s*\\(([^()]{3,40})\\)\\s*$").find(cleaned)
        if (trailingParen != null && !author.isNullOrBlank()) {
            val inside = trailingParen.groupValues[1]
            if (f1Similarity(inside, author) >= 0.45) {
                cleaned = cleaned.removeRange(trailingParen.range)
            }
        }

        cleaned = cleaned.trimStart('¿', '¡').replace(WHITESPACE_REGEX, " ").trim()
        return cleaned.ifBlank { raw.trim() }
    }

    fun searchVariants(cleanedTitle: String): List<String> {
        val variants = linkedSetOf<String>()
        if (cleanedTitle.isNotBlank()) variants.add(cleanedTitle)

        val beforeSeparator = Regex("^([^~:]{6,})[~:]").find(cleanedTitle)?.groupValues?.getOrNull(1)?.trim()
        if (!beforeSeparator.isNullOrBlank()) variants.add(beforeSeparator)

        if (cleanedTitle.length > 45) {
            val shortPrefix = cleanedTitle.split(' ').take(5).joinToString(" ").trim()
            if (shortPrefix.length >= 6) variants.add(shortPrefix)
        }
        return variants.toList()
    }

    fun normalizeTokens(text: String?): Set<String> {
        if (text.isNullOrBlank()) return emptySet()
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        val ascii = COMBINING_MARKS_REGEX.replace(decomposed, "").lowercase()
        return NON_ALNUM_REGEX.split(ascii)
            .asSequence()
            .filter { it.length >= 2 && it !in STOP_WORDS }
            .toSet()
    }

    fun f1Similarity(a: String?, b: String?): Double {
        val ta = normalizeTokens(a)
        val tb = normalizeTokens(b)
        if (ta.isEmpty() || tb.isEmpty()) return 0.0
        val overlap = ta.count { it in tb }
        return (2.0 * overlap) / (ta.size + tb.size).toDouble()
    }

    /**
     * Compares two titles ignoring word-boundary differences (e.g. "nemurihime" vs "nemuri_hime").
     */
    fun compactSimilarity(a: String?, b: String?): Double {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return 0.0
        val ca = NON_ALNUM_REGEX.replace(
            COMBINING_MARKS_REGEX.replace(Normalizer.normalize(a, Normalizer.Form.NFD), "").lowercase(),
            "",
        )
        val cb = NON_ALNUM_REGEX.replace(
            COMBINING_MARKS_REGEX.replace(Normalizer.normalize(b, Normalizer.Form.NFD), "").lowercase(),
            "",
        )
        if (ca.length < 6 || cb.length < 6) return 0.0
        if (ca == cb) return 1.0
        val bigramsA = ca.windowed(2).groupingBy { it }.eachCount()
        val bigramsB = cb.windowed(2).groupingBy { it }.eachCount()
        var intersection = 0
        for ((k, countA) in bigramsA) {
            intersection += minOf(countA, bigramsB[k] ?: 0)
        }
        val total = (ca.length - 1) + (cb.length - 1)
        val score = if (total > 0) (2.0 * intersection) / total.toDouble() else 0.0
        return if (score >= 0.82) score else 0.0
    }

    fun buildDanbooruTokenWildcards(slug: String): List<String> {
        val tokens = slug.split('_')
            .map { it.replace(Regex("[^a-z0-9-]"), "") }
            .filter { it.length >= 4 && it !in STOP_WORDS }
        if (tokens.isEmpty()) return emptyList()

        val out = linkedSetOf<String>()
        if (tokens.size >= 2) {
            val tailTwo = tokens.takeLast(2)
            out.add("*${tailTwo[0]}*${tailTwo[1]}*")

            val longestTwo = tokens.sortedByDescending { it.length }.take(2)
            val orderedLongest = tokens.filter { it in longestTwo }.take(2)
            if (orderedLongest.size == 2) {
                val p0 = if (orderedLongest[0].length >= 9) orderedLongest[0].take(6) else orderedLongest[0]
                val p1 = if (orderedLongest[1].length >= 9) orderedLongest[1].take(6) else orderedLongest[1]
                out.add("*$p0*$p1*")
            }
        } else if (tokens[0].length >= 8) {
            out.add("*${tokens[0].take(6)}*")
        }
        return out.toList()
    }

    fun cleanAuthor(author: String?): String? {
        if (author.isNullOrBlank() || author.equals("N/A", ignoreCase = true)) return null
        val first = author.replace(AUTHOR_NOISE_REGEX, " ")
            .split(',', '/')
            .firstOrNull()
            ?.replace(WHITESPACE_REGEX, " ")
            ?.trim()
        return first?.takeIf { it.length >= 3 }
    }

    fun isSpinOffOrFanVariant(title: String): Boolean = FAN_OR_ANTHOLOGY_REGEX.containsMatchIn(title)

    fun toBooruSlug(text: String): String {
        return text.lowercase()
            .replace(BOORU_STRIP_REGEX, " ")
            .replace(WHITESPACE_REGEX, "_")
            .trim('_')
    }

    fun formatTagForDisplay(tag: String): String {
        val trimmed = tag.trim()
        if (trimmed.isBlank()) return trimmed
        if (!trimmed.contains('_') || trimmed.contains(' ')) return trimmed

        val words = trimmed.split('_').filter { it.isNotBlank() }
        if (words.isEmpty()) return trimmed

        return words.mapIndexed { index, raw ->
            val lower = raw.lowercase()
            when {
                index > 0 && lower in DISPLAY_LOWERCASE_WORDS -> lower
                else -> raw.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase() else ch.toString()
                }
            }
        }.joinToString(" ")
    }

    private val DISPLAY_LOWERCASE_WORDS = setOf(
        "the", "of", "in", "on", "at", "to", "for", "and", "or", "a", "an", "with", "by",
        "wa", "no", "ga", "wo", "ni", "de", "e",
    )

    fun buildBooruCandidates(titles: List<String>): List<String> {
        val out = linkedSetOf<String>()
        for (title in titles) {
            if (!title.any { it in 'a'..'z' || it in 'A'..'Z' }) continue
            val slug = toBooruSlug(title)
            if (slug.length >= 3) out.add(slug)

            val noPunct = slug.replace("!", "").replace("?", "").trim('_')
            if (noPunct.length >= 3) out.add(noPunct)

            val prefix = Regex("^([^:~]{4,})[:~]").find(title)?.groupValues?.getOrNull(1)
            if (!prefix.isNullOrBlank()) {
                val prefixSlug = toBooruSlug(prefix)
                if (prefixSlug.length >= 3) out.add(prefixSlug)
            }
        }
        return out.toList()
    }
}
