package ph.jiln.attendance

import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ph.jiln.attendance.data.AppRepository
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.QrScanStatus
import ph.jiln.attendance.data.QrTokens
import ph.jiln.attendance.export.QrCardImageWriter
import ph.jiln.attendance.export.QrCardLayout
import ph.jiln.attendance.export.QrExportSpec
import java.time.LocalDate

/**
 * Bug 3 end-to-end path (minus the camera): create a member, export their
 * ID-card PNG, decode that exported image, look the token up by scanning it
 * in a gathering, and check the attendance mark. Also asserts the QR modules
 * in the exported image are pure black/white (no bilinear gray fringe),
 * which is what makes cards hard for a phone camera to read reliably.
 */
@RunWith(AndroidJUnit4::class)
class QrCardExportPathTest {

    private val context: android.content.Context =
        ApplicationProvider.getApplicationContext()
    private val repository = AppRepository(context)

    @Test
    fun exportedCardDecodesAndMarksAttendance() = runBlocking {
        val uuid = repository.addPerson(
            Person(
                uuid = "",
                name = "Qr Path Member",
                manualAge = 30,
                gender = "FEMALE",
                profile = "YA"
            )
        )
        try {
            val spec = QrExportSpec(QrCardLayout.WALLET, memberUuids = setOf(uuid))
            val cards = repository.loadQrCards(spec)
            assertEquals(1, cards.size)
            val (person, storedToken) = cards.single()
            assertEquals(uuid, person.uuid)

            val png = QrCardImageWriter.writeCard(person, storedToken, QrCardLayout.WALLET)
            val bitmap = BitmapFactory.decodeByteArray(png, 0, png.size)
            assertNotNull(bitmap)

            // The QR region must be crisp black/white only.
            val scale = QrCardImageWriter.DPI / 72f
            val layout = QrCardLayout.WALLET
            val qrXPt = layout.cardWidthPt - 86f - 12f
            val qrYPt = 50f
            val qrSizePx = (86f * scale).toInt()
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            var grayPixels = 0
            var checked = 0
            val graySamples = linkedMapOf<Int, Int>()
            for (y in (qrYPt * scale).toInt() + 4 until (qrYPt * scale).toInt() + qrSizePx - 4) {
                for (x in (qrXPt * scale).toInt() + 4 until (qrXPt * scale).toInt() + qrSizePx - 4) {
                    val rgb = pixels[y * bitmap.width + x]
                    val r = (rgb shr 16) and 0xFF
                    val g = (rgb shr 8) and 0xFF
                    val b = rgb and 0xFF
                    checked++
                    if (!(r == 0 && g == 0 && b == 0) && !(r == 255 && g == 255 && b == 255)) {
                        grayPixels++
                        val key = rgb and 0xFFFFFF
                        graySamples[key] = (graySamples[key] ?: 0) + 1
                    }
                }
            }
            val topGray = graySamples.entries.sortedByDescending { it.value }.take(5)
                .joinToString { "#${it.key.toString(16)} x${it.value}" }
            assertTrue(
                "QR modules must be pure black/white, found $grayPixels gray pixels of $checked [$topGray]",
                grayPixels == 0
            )

            // Decode the exported image exactly as a scanner payload.
            val source = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
            val decoded = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
            val token = QrTokens.tokenFromPayload(decoded)
            assertNotNull("Exported card must decode to a JILN1 payload: $decoded", token)
            assertEquals(storedToken, token)

            val gathering = repository.mainSundayGathering(LocalDate.of(2026, 12, 27).toEpochDay())
            val result = repository.scanQrTokenInGathering(token!!, gathering.uuid)
            assertEquals(QrScanStatus.PRESENT, result.status)
            assertEquals("Qr Path Member", result.memberName)

            val again = repository.scanQrTokenInGathering(token, gathering.uuid)
            assertEquals(QrScanStatus.ALREADY_PRESENT, again.status)
        } finally {
            repository.deletePerson(uuid)
        }
        Unit
    }
}
