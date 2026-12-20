package com.rangam.fahrtenbuch.core

import java.security.MessageDigest

/** Result of checking the logbook's hash chain. */
data class IntegrityReport(
    val isIntact: Boolean,
    val revisionsChecked: Int,
    /** seq of the first revision whose hash or link is wrong, or null when intact. */
    val firstBrokenSeq: Long?,
    /** Hash of the newest revision: print it on exports so a later copy can be compared. */
    val headHash: String,
    val message: String,
)

/**
 * SHA-256 hash chain over all revisions. A revision's hash covers its own content and the
 * hash of the revision before it, so changing, reordering or deleting any row is detectable.
 */
object HashChain {
    const val GENESIS = "0000000000000000000000000000000000000000000000000000000000000000"

    /** A stable text form of everything a revision says, in a fixed order. */
    fun canonical(
        seq: Long,
        entryId: Long,
        revision: Int,
        kind: RevisionKind,
        content: TripContent,
        source: TripSource,
        reason: String,
        createdAtMillis: Long,
        prevHash: String,
    ): String =
        listOf(
            "seq=$seq",
            "entry=$entryId",
            "rev=$revision",
            "kind=${kind.name}",
            "date=${content.date}",
            "start=${content.startTime.orEmpty()}",
            "end=${content.endTime.orEmpty()}",
            "from=${content.startAddress.orEmpty()}",
            "to=${content.destination}",
            "purpose=${content.purpose}",
            "partner=${content.businessPartner}",
            "type=${content.type?.name.orEmpty()}",
            // Fixed precision so a Double's text form can't vary between devices.
            "km=${"%.3f".format(java.util.Locale.ROOT, content.distanceKm)}",
            "odoStart=${content.odometerStart}",
            "odoEnd=${content.odometerEnd}",
            "odoSource=${content.odometerSource.name}",
            "source=${source.name}",
            "reason=$reason",
            "at=$createdAtMillis",
            "prev=$prevHash",
        ).joinToString("\u001F") // unit separator: can't be typed in a text field

    fun sha256(text: String): String =
        MessageDigest
            .getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    fun hashOf(
        seq: Long,
        entryId: Long,
        revision: Int,
        kind: RevisionKind,
        content: TripContent,
        source: TripSource,
        reason: String,
        createdAtMillis: Long,
        prevHash: String,
    ): String = sha256(canonical(seq, entryId, revision, kind, content, source, reason, createdAtMillis, prevHash))

    fun hashOf(r: TripRevision): String =
        hashOf(r.seq, r.entryId, r.revision, r.kind, r.content, r.source, r.reason, r.createdAtMillis, r.prevHash)

    /** Checks every revision in order of [TripRevision.seq]. */
    fun verify(revisions: List<TripRevision>): IntegrityReport {
        val sorted = revisions.sortedBy { it.seq }
        var expectedPrev = GENESIS
        sorted.forEachIndexed { index, r ->
            val expectedSeq = index + 1L
            val problem =
                when {
                    r.seq != expectedSeq -> "Row $expectedSeq is missing (found ${r.seq} instead)."
                    r.prevHash != expectedPrev -> "Row ${r.seq} doesn't link to the row before it."
                    hashOf(r) != r.hash -> "Row ${r.seq} was changed after it was written."
                    else -> null
                }
            if (problem != null) {
                val brokenSeq = if (r.seq != expectedSeq) expectedSeq else r.seq
                return IntegrityReport(false, index, brokenSeq, expectedPrev, problem)
            }
            expectedPrev = r.hash
        }
        return IntegrityReport(true, sorted.size, null, expectedPrev, "All ${sorted.size} rows are intact.")
    }
}
