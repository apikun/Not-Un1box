package org.un1box.android

import java.io.File
import java.util.Locale

/**
 * Storage admission for the prepare flow: the phone's free space, checked before minutes of
 * work are spent on a preparation that cannot finish.
 *
 * The numbers are the ones the prepare screen already promises ("needs about 1.5 GB free" and
 * its kin), measured on the reference phones: the preparation writes the prepared device beside
 * firmwarekit's cache while the IPSW itself sits next to them, and on a small phone — the
 * Galaxy A05 5G's 64 GB eMMC among them — that is the difference between a clear refusal now
 * and an out-of-space failure twenty minutes into writing. The check is best-effort, not a
 * quota: free space can change while a preparation runs, the requirement is an approximation,
 * and ENOSPC can still arrive; this only refuses what was already too little to try.
 */
internal object StorageAdmission {
    /** An IPSW larger than the flow's estimate still leaves the preparation itself this much to refuse on. */
    private const val PREPARATION_FLOOR = 500_000_000L

    /** What the whole flow needs free on the volume that holds the app's files, IPSW included, by board. */
    fun flowBytes(board: String): Long = when (board) {
        "n72ap" -> 1_500_000_000L   // iPod touch 2G: the prepare screen's "1.5 GB"
        "n42ap" -> 10_000_000_000L  // iPhone 5: measured peak 8.0 GB plus its 2.0 GB IPSW
        else -> 5_000_000_000L      // every other board: the prepare screen's "5 GB"
    }

    /** What a preparation still needs once its [ipswBytes] are already on this phone's storage. */
    fun preparationBytes(board: String, ipswBytes: Long): Long =
        (flowBytes(board) - ipswBytes.coerceAtLeast(0L)).coerceAtLeast(PREPARATION_FLOOR)

    /** Free bytes on the volume [dir] lives on; [dir] must exist. */
    fun freeBytes(dir: File): Long = dir.usableSpace

    /**
     * The refusal a reader sees when [free] cannot hold [needed], or null when there is room.
     * The sentence is one shape on purpose: I18nZh and I18nRu translate it with a rule each,
     * and the numbers inside it are the sizes Settings shows for the same storage.
     */
    fun refusal(free: Long, needed: Long): String? {
        if (needed <= free) return null
        return "Not enough free space: this phone has ${describe(free)} free, but preparing this iOS needs about " +
            "${describe(needed)}. Free some space and try again."
    }

    /** "3.1 GB", "10 GB", "850 MB": one decimal at most, the way Settings writes a size. */
    fun describe(bytes: Long): String {
        val gb = bytes / 1_000_000_000.0
        if (gb >= 1.0) return "%.1f".format(Locale.US, gb).removeSuffix(".0") + " GB"
        return "${bytes / 1_000_000} MB"
    }
}
