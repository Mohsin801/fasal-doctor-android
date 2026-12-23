package pk.fasaldoctor.app.data.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pk.fasaldoctor.app.domain.model.District
import pk.fasaldoctor.app.domain.model.DistrictLocator
import pk.fasaldoctor.app.domain.model.LatLon
import pk.fasaldoctor.app.domain.model.Province
import java.io.File

/** Runs the on-device district lookup against the real bundled boundary file. */
class DistrictLocatorTest {

    private val shapes = DistrictGeoJsonParser.parse(File("src/main/assets/pk_districts.geojson").readText())
    private val locator = DistrictLocator(shapes)

    private fun at(lat: Double, lon: Double) = locator.locate(LatLon(lat, lon))?.name

    @Test
    fun assetHasEveryDistrict_withUniqueCodes_andUrduNames() {
        assertEquals(126, shapes.size)
        val districts = shapes.map { it.district }
        assertEquals(districts.size, districts.map { it.code }.toSet().size)
        assertTrue(districts.all { District.CODE_PATTERN.matches(it.code) })
        assertTrue(districts.all { it.nameUr.isNotBlank() && it.nameUr != it.name })
        val lahore = districts.first { it.name == "Lahore" }
        assertEquals(Province.PUNJAB, lahore.province)
        // Codes are stored in Firestore: they must never change.
        assertEquals("PK016", lahore.code)
    }

    @Test
    fun knownCities() {
        assertEquals("Lahore", at(31.5497, 74.3436))
        assertEquals("Multan", at(30.1968, 71.4782))
        assertEquals("Faisalabad", at(31.4180, 73.0790))
        assertEquals("Karachi", at(24.8608, 67.0104))
        assertEquals("Hyderabad", at(25.3960, 68.3578))
        assertEquals("Peshawar", at(34.0151, 71.5249))
        assertEquals("Quetta", at(30.1830, 66.9987))
        assertEquals("Islamabad Capital Territory", at(33.7294, 73.0758))
        assertEquals("Gilgit", at(35.9208, 74.3089))
    }

    @Test
    fun outsidePakistan_isNull() {
        assertNull(at(28.6139, 77.2090)) // New Delhi
        assertNull(at(34.5553, 69.2075)) // Kabul
        assertNull(at(23.0, 63.0)) // Arabian Sea
    }
}
