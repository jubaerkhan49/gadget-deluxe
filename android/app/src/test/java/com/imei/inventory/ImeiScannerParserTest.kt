package com.imei.inventory

import com.imei.inventory.ui.dialogs.BarcodeInfo
import com.imei.inventory.ui.dialogs.OcrLineInfo
import com.imei.inventory.ui.dialogs.extractPrimaryImeiFromFrame
import com.imei.inventory.ui.dialogs.isValidLuhn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImeiScannerParserTest {

    private val imei1 = "354673790882720"
    private val imei2 = "354673790912345"

    @Test
    fun luhnValidationWorks() {
        assertTrue(isValidLuhn(imei1))
        assertTrue(isValidLuhn(imei2))
    }

    @Test
    fun iosSettingsTwoColumnExtractsOnlyImei1() {
        val ocrLines = listOf(
            OcrLineInfo("EID", left = 40, top = 100, right = 120, bottom = 130),
            OcrLineInfo("89049032005008882600083606233548", left = 260, top = 100, right = 900, bottom = 130),
            OcrLineInfo("IMEI", left = 40, top = 200, right = 140, bottom = 230),
            OcrLineInfo("35 467379 088272 0", left = 500, top = 200, right = 900, bottom = 230),
            OcrLineInfo("IMEI2", left = 40, top = 300, right = 160, bottom = 330),
            OcrLineInfo("35 467379 091234 5", left = 500, top = 300, right = 900, bottom = 330)
        )

        val result = extractPrimaryImeiFromFrame(ocrLines)
        assertNotNull(result)
        assertEquals(imei1, result?.primaryImei)
        assertNull(result?.secondaryImei)
    }

    @Test
    fun rejectsFrameContainingOnlyImei2() {
        val ocrLines = listOf(
            OcrLineInfo("IMEI2", left = 40, top = 300, right = 160, bottom = 330),
            OcrLineInfo("35 467379 091234 5", left = 500, top = 300, right = 900, bottom = 330)
        )
        val barcodes = listOf(
            BarcodeInfo(imei2, left = 480, top = 335, right = 900, bottom = 410)
        )

        val result = extractPrimaryImeiFromFrame(ocrLines, barcodes)
        assertNull(result)
    }

    @Test
    fun barcodeSelectionPrefersImei1EvenWhenImei2BarcodeAppearsFirstInList() {
        val ocrLines = listOf(
            OcrLineInfo("IMEI", left = 50, top = 120, right = 150, bottom = 150),
            OcrLineInfo("IMEI2", left = 50, top = 280, right = 170, bottom = 310)
        )
        // Simulate ML Kit returning IMEI2 barcode first in list
        val barcodes = listOf(
            BarcodeInfo(imei2, left = 50, top = 315, right = 600, bottom = 390),
            BarcodeInfo(imei1, left = 50, top = 155, right = 600, bottom = 230)
        )

        val result = extractPrimaryImeiFromFrame(ocrLines, barcodes)
        assertNotNull(result)
        assertEquals(imei1, result?.primaryImei)
    }

    @Test
    fun ignoresInvalidLuhnAndExtractsValidPrimaryImei() {
        val ocrLines = listOf(
            OcrLineInfo("Serial No: 354673790882729", left = 40, top = 100, right = 500, bottom = 130),
            OcrLineInfo("IMEI1: $imei1", left = 40, top = 180, right = 500, bottom = 210),
            OcrLineInfo("IMEI2: $imei2", left = 40, top = 250, right = 500, bottom = 280)
        )

        val result = extractPrimaryImeiFromFrame(ocrLines)
        assertNotNull(result)
        assertEquals(imei1, result?.primaryImei)
    }

    @Test
    fun handlesSingleLineContainingBothImeiAndImei2() {
        val ocrLines = listOf(
            OcrLineInfo("IMEI: $imei1 IMEI2: $imei2", left = 20, top = 100, right = 900, bottom = 140)
        )

        val result = extractPrimaryImeiFromFrame(ocrLines)
        assertNotNull(result)
        assertEquals(imei1, result?.primaryImei)
    }
}
