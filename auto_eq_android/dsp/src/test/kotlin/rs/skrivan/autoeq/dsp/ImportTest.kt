package rs.skrivan.autoeq.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ImportTest {
    private fun at(r: Import.Result, f: Double) = Interp.logFrequency(r.bands, r.gains, doubleArrayOf(f))[0]

    @Test
    fun graphicEqRoundTripsOurOwnExport() {
        val bands = IsoBands.BANDS_31
        val g = DoubleArray(31) { if (it in 8..12) -6.0 else 0.0 }
        val r = Import.parse(Export.graphicEq(bands, g))
        assertEquals(Import.Kind.GRAPHIC_EQ, r.kind)
        assertEquals(127, r.filterCount)
        // naš izvoz pomera vrh na 0 dB — oblik mora ostati: 200 Hz je 6 dB niže od 2 kHz
        assertEquals(-6.0, at(r, 200.0) - at(r, 2000.0), 0.3)
    }

    @Test
    fun autoEqParametricWithShelves() {
        val txt = """
            Preamp: -6.2 dB
            Filter 1: ON LSC Fc 105 Hz Gain 6.4 dB Q 0.70
            Filter 2: ON PK Fc 2600 Hz Gain −3.5 dB Q 2.00
            Filter 3: OFF PK Fc 5000 Hz Gain 9.0 dB Q 1.00
            Filter 4: ON HSC Fc 10000 Hz Gain -2.0 dB Q 0.70
        """.trimIndent()
        val r = Import.parse(txt)
        assertEquals(Import.Kind.PARAMETRIC, r.kind)
        assertEquals(3, r.filterCount) // OFF se preskače
        assertEquals(-6.2, r.preampDb, 1e-9)
        assertTrue("bas shelf ≈ +6,4", abs(at(r, 25.0) - 6.4) < 0.5)
        assertTrue("PK na 2,6 kHz ≈ −3,5", abs(at(r, 2600.0) + 3.5) < 0.4)
        assertTrue("visoki shelf ≈ −2", abs(at(r, 19000.0) + 2.0) < 0.6)
        assertTrue("isključeni filtar ne utiče", abs(at(r, 5000.0)) < 1.5)
    }

    @Test
    fun ourPeaceExportCanBeImported() {
        val g = DoubleArray(31).also { it[17] = -4.0 }
        val r = Import.parse(Export.peace(IsoBands.BANDS_31, g))
        assertTrue(abs(at(r, 1000.0) + 4.0) < 0.3)
    }

    @Test(expected = Import.ImportException::class)
    fun garbageIsRejected() {
        Import.parse("ovo nije ekvilajzer")
    }
}
