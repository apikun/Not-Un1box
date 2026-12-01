package org.un1box.android

import android.app.ActivityManager
import android.content.Context
import java.io.File

/**
 * What class of phone this is, decided the same way the engine's own affinity code reads the
 * hardware, so the two never disagree.
 *
 * The project's measured phones are a Poco F3 (8 GB, four fast cores) and a Pixel 10 (Tensor G5);
 * both comfortably back the guest's RAM with transparent huge pages and run everything at once.
 * A budget phone of the Galaxy A05 class is a different machine: four gigabytes of RAM shared with
 * a heavy One UI, two fast cores (a 2+6 Helio G85 layout), and zram standing between the engine
 * and the rest of the phone. Nothing here changes the frame-rate path, which is measured work on
 * the test phones; the low-end profile only spends less memory, which is the resource a 4 GB phone
 * runs out of first. Every decision is one the engine's own documented A/B knobs can undo
 * (files/debug-env on a debug build), and every trigger is one the test phones cannot hit.
 */
object DeviceProfile {
    /** Below this the phone is treated as memory-tight. A 4 GB phone reports ~3.4-3.8 GiB of
     *  usable RAM; a 6 GB one reports ~5.5 GiB or more, so this line sits between the two and the
     *  project's 8 GB Poco F3 cannot reach it. */
    private const val LOW_END_RAM_BYTES: Long = 5L * 1024 * 1024 * 1024

    class Profile(
        val totalRamBytes: Long,
        val lowRamDevice: Boolean,
        val bigCores: Int,
        val totalCores: Int,
    ) {
        /** The switches this drives. Core counts are reported but never switch anything on their
         *  own: capacity tables vary too much between vendors (a Tensor's mid cluster reads close
         *  to its prime core, a Helio's does not), and the engine's affinity code already acts on
         *  the same files with its own, measured rule. */
        val lowEnd: Boolean get() = lowRamDevice || totalRamBytes < LOW_END_RAM_BYTES

        fun describe(): String {
            val ram = "RAM ${(totalRamBytes + (1L shl 29)) / (1L shl 30)} GB" +
                (if (lowRamDevice) " (low-RAM device)" else "")
            val cores = if (bigCores > 0) "$bigCores fast of $totalCores cores" else "$totalCores cores (no capacity table)"
            return "$ram, $cores${if (lowEnd) ", low-end profile on" else ""}"
        }
    }

    fun of(context: Context): Profile {
        val manager = context.getSystemService(ActivityManager::class.java)
        val memory = ActivityManager.MemoryInfo().also { manager?.getMemoryInfo(it) }
        val (big, total) = bigCoreCount()
        return Profile(
            totalRamBytes = memory.totalMem,
            lowRamDevice = (manager?.isLowRamDevice ?: false) || memory.totalMem <= 0,
            bigCores = big,
            totalCores = total,
        )
    }

    /**
     * Cores whose capacity is at least three quarters of the fastest one, the same share
     * Android/app/src/main/cpp/cpu_affinity.h uses for the vCPU mask; a phone that publishes no
     * capacities reports (0, its core count) and only its RAM is known.
     */
    private fun bigCoreCount(): Pair<Int, Int> {
        var best = 0L
        var total = 0
        val capacities = mutableListOf<Long>()
        for (cpu in 0 until 32) {
            val file = File("/sys/devices/system/cpu/cpu$cpu/cpu_capacity")
            if (!file.exists()) break
            val value = file.readText().trim().toLongOrNull() ?: 0L
            capacities += value
            total++
            if (value > best) best = value
        }
        if (best <= 0) return 0 to Runtime.getRuntime().availableProcessors()
        return capacities.count { it * 4 >= best * 3 } to total
    }
}
