package br.ufv.hashlens.core.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import br.ufv.hashlens.domain.model.CaptureLocation
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import java.io.ByteArrayInputStream
import java.io.File
import java.time.Instant
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 030/T004: tags de localização do arquivo final (030 contracts/exif-location.md §2, §4 e §6).
 *
 * Cada vetor é gravado num JPEG temporário, relido por `ExifInterface` e conferido tag a tag. As
 * tags entram no arquivo antes do SHA-256, então o formato é fixo (Princípio IV).
 *
 * `ExifInterface.getAttribute` devolve `GPSTimeStamp` como `HH:mm:ss`; no arquivo, a tag fica como
 * os racionais `h/1,m/1,s/1` do contrato. Valores do vetor "Viçosa" conferidos uma vez fora do app
 * nos bytes gravados (IFD GPS lido pelo Pillow 12.1.1): `GPSVersionID` `02 03 00 00`,
 * `GPSLatitude` `20/1 45/1 25650/1000` `S`, `GPSLongitude` `42/1 52/1 28060/1000` `W`,
 * `GPSHPositioningError` `44/10`, `GPSTimeStamp` `13/1 5/1 7/1`, `GPSDateStamp` `2026:12:10`,
 * `GPSMapDatum` `WGS-84`, e nenhuma outra tag no IFD GPS.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// Application simples: o HashLensApp carrega o OpenCV nativo, que não existe na JVM
@Config(application = Application::class)
class ExifLocationTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun `Viçosa, hemisférios S e W`() {
        val exif = reread(written(VICOSA))

        exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE_REF) shouldBe "S"
        exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE) shouldBe "20/1,45/1,25650/1000"
        exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF) shouldBe "W"
        exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE) shouldBe "42/1,52/1,28060/1000"
        exif.getAttribute(ExifInterface.TAG_GPS_H_POSITIONING_ERROR) shouldBe "44/10"
        exif.getAttribute(ExifInterface.TAG_GPS_DATESTAMP) shouldBe "2026:12:10"
        // segundos truncados: 13:05:07.9 → 7
        exif.getAttribute(ExifInterface.TAG_GPS_TIMESTAMP) shouldBe "13:05:07"
        exif.getAttributeBytes(ExifInterface.TAG_GPS_VERSION_ID) shouldBe byteArrayOf(2, 3, 0, 0)
        exif.getAttribute(ExifInterface.TAG_GPS_MAP_DATUM) shouldBe "WGS-84"
    }

    @Test
    fun `hemisférios N e E, precisão inteira e meia-noite UTC`() {
        val exif = reread(written(PARIS))

        exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE_REF) shouldBe "N"
        exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE) shouldBe "48/1,51/1,30132/1000"
        exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF) shouldBe "E"
        exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE) shouldBe "2/1,17/1,40132/1000"
        exif.getAttribute(ExifInterface.TAG_GPS_H_POSITIONING_ERROR) shouldBe "120/10"
        exif.getAttribute(ExifInterface.TAG_GPS_DATESTAMP) shouldBe "2026:01:01"
        exif.getAttribute(ExifInterface.TAG_GPS_TIMESTAMP) shouldBe "00:00:00"
    }

    @Test
    fun `arredondamento a 60 segundos propaga para minutos e graus`() {
        val exif = reread(written(ROUNDING))

        exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE_REF) shouldBe "N"
        exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE) shouldBe "11/1,0/1,0/1000"
        exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF) shouldBe "E"
        exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE) shouldBe "0/1,0/1,0/1000"
    }

    @Test
    fun `precisão arredondada para cima sem ruído de ponto flutuante`() {
        reread(written(VICOSA.copy(accuracyMeters = 4.3f)))
            .getAttribute(ExifInterface.TAG_GPS_H_POSITIONING_ERROR) shouldBe "43/10"
        reread(written(VICOSA.copy(accuracyMeters = 0.01f)))
            .getAttribute(ExifInterface.TAG_GPS_H_POSITIONING_ERROR) shouldBe "1/10"
        reread(written(VICOSA.copy(accuracyMeters = 1500f)))
            .getAttribute(ExifInterface.TAG_GPS_H_POSITIONING_ERROR) shouldBe "15000/10"
    }

    @Test
    fun `grava só as tags do contrato no IFD GPS`() {
        val exif = reread(written(VICOSA))

        ALL_GPS_TAGS.filter { exif.getAttribute(it) != null } shouldContainExactlyInAnyOrder listOf(
            ExifInterface.TAG_GPS_VERSION_ID,
            ExifInterface.TAG_GPS_LATITUDE_REF,
            ExifInterface.TAG_GPS_LATITUDE,
            ExifInterface.TAG_GPS_LONGITUDE_REF,
            ExifInterface.TAG_GPS_LONGITUDE,
            ExifInterface.TAG_GPS_H_POSITIONING_ERROR,
            ExifInterface.TAG_GPS_DATESTAMP,
            ExifInterface.TAG_GPS_TIMESTAMP,
            ExifInterface.TAG_GPS_MAP_DATUM
        )
        exif.getAttribute(ExifInterface.TAG_GPS_ALTITUDE).shouldBeNull()
        exif.getAttribute(ExifInterface.TAG_GPS_SPEED).shouldBeNull()
        exif.getAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION).shouldBeNull()
        exif.getAttribute(ExifInterface.TAG_GPS_PROCESSING_METHOD).shouldBeNull()
    }

    @Test
    fun `lê de volta os vetores gravados`() {
        ExifLocation.read(written(VICOSA)).shouldNotBeNull().run {
            latitude shouldBe (-20.757125 plusOrMinus ONE_MILLI_ARCSECOND)
            longitude shouldBe (-42.874461 plusOrMinus ONE_MILLI_ARCSECOND)
            accuracyMeters shouldBe 4.4f
            fixedAt shouldBe Instant.parse("2026-12-10T13:05:07Z")
        }
        ExifLocation.read(written(PARIS)).shouldNotBeNull().run {
            latitude shouldBe (48.858370 plusOrMinus ONE_MILLI_ARCSECOND)
            longitude shouldBe (2.294481 plusOrMinus ONE_MILLI_ARCSECOND)
            accuracyMeters shouldBe 12f
            fixedAt shouldBe Instant.parse("2026-01-01T00:00:00Z")
        }
    }

    @Test
    fun `sem latitude e longitude não há localização`() {
        ExifLocation.read(jpeg()).shouldBeNull()
        ExifLocation.read(
            withTags(
                ExifInterface.TAG_GPS_LATITUDE to "20/1,45/1,25650/1000",
                ExifInterface.TAG_GPS_LATITUDE_REF to "S"
            )
        ).shouldBeNull()
    }

    @Test
    fun `referência inválida não vira localização`() {
        ExifLocation.read(
            withTags(
                ExifInterface.TAG_GPS_LATITUDE to "20/1,45/1,25650/1000",
                ExifInterface.TAG_GPS_LATITUDE_REF to "X",
                ExifInterface.TAG_GPS_LONGITUDE to "42/1,52/1,28060/1000",
                ExifInterface.TAG_GPS_LONGITUDE_REF to "W"
            )
        ).shouldBeNull()
    }

    @Test
    fun `precisão e horário são opcionais na leitura`() {
        val coordinates = arrayOf(
            ExifInterface.TAG_GPS_LATITUDE to "20/1,45/1,25650/1000",
            ExifInterface.TAG_GPS_LATITUDE_REF to "S",
            ExifInterface.TAG_GPS_LONGITUDE to "42/1,52/1,28060/1000",
            ExifInterface.TAG_GPS_LONGITUDE_REF to "W"
        )

        ExifLocation.read(withTags(*coordinates)).shouldNotBeNull().run {
            latitude shouldBe (-20.757125 plusOrMinus ONE_MILLI_ARCSECOND)
            longitude shouldBe (-42.874461 plusOrMinus ONE_MILLI_ARCSECOND)
            accuracyMeters.shouldBeNull()
            fixedAt.shouldBeNull()
        }
        // só a data, sem a hora: horário desconhecido
        ExifLocation.read(withTags(*coordinates, ExifInterface.TAG_GPS_DATESTAMP to "2026:12:10"))
            .shouldNotBeNull().fixedAt.shouldBeNull()
    }

    @Test
    fun `bytes que não são JPEG não têm localização`() {
        ExifLocation.read(byteArrayOf(1, 2, 3)).shouldBeNull()
    }

    /** JPEG pequeno com as tags de [location] gravadas por [ExifLocation.write]. */
    private fun written(location: CaptureLocation): ByteArray = edit { ExifLocation.write(this, location) }

    private fun withTags(vararg tags: Pair<String, String>): ByteArray = edit {
        tags.forEach { (tag, value) -> setAttribute(tag, value) }
    }

    private fun edit(block: ExifInterface.() -> Unit): ByteArray {
        val file = File.createTempFile("exif-location-", ".jpg", context.cacheDir)
        try {
            file.writeBytes(jpeg())
            ExifInterface(file).apply {
                block()
                saveAttributes()
            }
            return file.readBytes()
        } finally {
            file.delete()
        }
    }

    private fun jpeg(): ByteArray = java.io.ByteArrayOutputStream().also { out ->
        Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
            .compress(Bitmap.CompressFormat.JPEG, JpegEncoder.QUALITY, out)
    }.toByteArray()

    private fun reread(bytes: ByteArray) = ExifInterface(ByteArrayInputStream(bytes))

    private companion object {
        /** 0,001″ em graus. */
        const val ONE_MILLI_ARCSECOND = 0.001 / 3600

        val VICOSA = CaptureLocation(-20.757125, -42.874461, 4.32f, Instant.parse("2026-12-10T13:05:07.900Z"))
        val PARIS = CaptureLocation(48.858370, 2.294481, 12.0f, Instant.parse("2026-01-01T00:00:00Z"))
        val ROUNDING = CaptureLocation(10.9999999, 0.0, 3.0f, Instant.parse("2026-12-10T13:05:07Z"))

        /** Todas as tags do IFD GPS que o `ExifInterface` conhece. */
        val ALL_GPS_TAGS: List<String> = ExifInterface::class.java.fields
            .filter { it.name.startsWith("TAG_GPS_") && it.type == String::class.java }
            .map { it.get(null) as String }
    }
}
