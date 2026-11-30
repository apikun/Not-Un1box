package org.un1box.android

import org.junit.Assert.*
import org.junit.Test

/** StorageAdmission: the prepare flow's numbers, and the one sentence a refusal is allowed to be. */
class StorageAdmissionTest {
    @Test fun theRequirementIsWhatThePrepareScreenPromises() {
        assertEquals(1_500_000_000L, StorageAdmission.flowBytes("n72ap"))
        assertEquals(10_000_000_000L, StorageAdmission.flowBytes("n42ap"))
        assertEquals(5_000_000_000L, StorageAdmission.flowBytes("n81ap"))
        assertEquals(5_000_000_000L, StorageAdmission.flowBytes("k48ap"))
        assertEquals(5_000_000_000L, StorageAdmission.flowBytes("aBoardNobodyMeasured"))
    }

    @Test fun thePreparationNeedDropsByTheIpswAlreadyOnDisk() {
        assertEquals(1_250_000_000L, StorageAdmission.preparationBytes("n72ap", 250_000_000L))
        assertEquals(8_000_000_000L, StorageAdmission.preparationBytes("n42ap", 2_000_000_000L))
        // The IPSW's size is unknown (or absurd): the whole flow's estimate, never less than the preparation itself.
        assertEquals(5_000_000_000L, StorageAdmission.preparationBytes("n81ap", 0L))
        assertEquals(500_000_000L, StorageAdmission.preparationBytes("n72ap", 9_000_000_000L))
    }

    @Test fun enoughRoomIsSilenceAndTooLittleIsTheSameSentenceEveryTime() {
        assertNull(StorageAdmission.refusal(10_000_000_000L, 10_000_000_000L))
        assertNull(StorageAdmission.refusal(10_000_000_001L, 10_000_000_000L))
        assertEquals("Not enough free space: this phone has 3.1 GB free, but preparing this iOS needs about 10 GB. " +
            "Free some space and try again.", StorageAdmission.refusal(3_100_000_000L, 10_000_000_000L))
    }

    @Test fun sizesReadTheWaySettingsWritesThem() {
        assertEquals("10 GB", StorageAdmission.describe(10_000_000_000L))
        assertEquals("5 GB", StorageAdmission.describe(5_000_000_000L))
        assertEquals("1.5 GB", StorageAdmission.describe(1_500_000_000L))
        assertEquals("3.1 GB", StorageAdmission.describe(3_100_000_000L))
        assertEquals("850 MB", StorageAdmission.describe(850_000_000L))
        assertEquals("0 MB", StorageAdmission.describe(0L))
    }

    /** The catalogues translate the refusal with one rule each; this pins the shape they match. */
    @Test fun theRefusalIsWhatTheCataloguesTranslate() {
        val rule = Regex("^Not enough free space: this phone has (\\d+(\\.\\d+)? (GB|MB)) free, " +
            "but preparing this iOS needs about (\\d+(\\.\\d+)? (GB|MB))\\. Free some space and try again\\.$")
        val refusal = StorageAdmission.refusal(400_000_000L, 5_000_000_000L)
        assertNotNull(refusal)
        val groups = rule.find(refusal!!)?.groupValues
        assertEquals("400 MB", groups?.get(1))
        assertEquals("5 GB", groups?.get(4))
    }
}
