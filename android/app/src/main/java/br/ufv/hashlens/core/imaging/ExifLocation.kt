package br.ufv.hashlens.core.imaging

import androidx.exifinterface.media.ExifInterface
import br.ufv.hashlens.domain.model.CaptureLocation
import br.ufv.hashlens.domain.model.FileLocation
import java.io.ByteArrayInputStream
import java.io.IOException
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Tags de localização do arquivo final (030 contracts/exif-location.md).
 *
 * Grava só as tags do §2, com os valores escritos explicitamente, sem `ExifInterface.setGpsInfo`,
 * que também gravaria altitude, velocidade e o nome do provedor (030 research R4). Como as tags
 * entram no arquivo antes do SHA-256, o formato é fixo e coberto por vetores (`ExifLocationTest`).
 */
object ExifLocation {
    /** Acrescenta as tags de [location] a [exif]; quem chama faz o `saveAttributes()`. */
    fun write(exif: ExifInterface, location: CaptureLocation) {
        val fixedAt = location.fixedAt.atOffset(ZoneOffset.UTC)
        exif.apply {
            setAttribute(ExifInterface.TAG_GPS_VERSION_ID, VERSION_ID)
            setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, if (location.latitude >= 0) "N" else "S")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, degreesMinutesSeconds(location.latitude))
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, if (location.longitude >= 0) "E" else "W")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE, degreesMinutesSeconds(location.longitude))
            setAttribute(ExifInterface.TAG_GPS_H_POSITIONING_ERROR, decimeters(location.accuracyMeters))
            setAttribute(ExifInterface.TAG_GPS_DATESTAMP, fixedAt.format(DATE_STAMP))
            // ExifInterface recebe HH:mm:ss e grava os racionais h/1,m/1,s/1 (segundos truncados)
            setAttribute(ExifInterface.TAG_GPS_TIMESTAMP, fixedAt.format(TIME_STAMP))
            setAttribute(ExifInterface.TAG_GPS_MAP_DATUM, MAP_DATUM)
        }
    }

    /**
     * Localização gravada em [bytes] (§4), ou `null` se latitude, longitude e as referências não
     * existem ou são inválidas. Precisão e horário são opcionais.
     */
    fun read(bytes: ByteArray): FileLocation? {
        val exif = try {
            ExifInterface(ByteArrayInputStream(bytes))
        } catch (_: IOException) {
            null
        }
        // getLatLong devolve null se uma das quatro tags falta ou não pode ser convertida
        val coordinates = exif?.latLong?.takeIf { (latitude, longitude) ->
            latitude in CaptureLocation.LATITUDE_RANGE && longitude in CaptureLocation.LONGITUDE_RANGE
        }
        return if (exif == null || coordinates == null) {
            null
        } else {
            FileLocation(
                latitude = coordinates[0],
                longitude = coordinates[1],
                accuracyMeters = exif.getAttributeDouble(ExifInterface.TAG_GPS_H_POSITIONING_ERROR, Double.NaN)
                    .takeIf { it.isFinite() && it > 0 }
                    ?.toFloat(),
                fixedAt = fixedAt(exif)
            )
        }
    }

    /** `|graus|` como `g/1,m/1,s/1000`, com os segundos arredondados a 0,001″ e o excesso propagado. */
    private fun degreesMinutesSeconds(degrees: Double): String {
        // arredondar o total em milésimos de segundo já propaga 60″ para minutos e graus
        val total = (abs(degrees) * MILLIS_PER_DEGREE).roundToLong()
        val whole = total / MILLIS_PER_DEGREE
        val minutes = total % MILLIS_PER_DEGREE / MILLIS_PER_MINUTE
        val millis = total % MILLIS_PER_MINUTE
        return "$whole/1,$minutes/1,$millis/1000"
    }

    /**
     * Precisão em décimos de metro, arredondada para cima (`d/10`). Parte da representação decimal
     * do `Float` (4.3f → "4.3"), para que o ruído binário não suba um décimo.
     */
    private fun decimeters(meters: Float): String =
        "${BigDecimal(meters.toString()).movePointRight(1).setScale(0, RoundingMode.CEILING).toPlainString()}/10"

    private fun fixedAt(exif: ExifInterface) = try {
        val date = exif.getAttribute(ExifInterface.TAG_GPS_DATESTAMP)?.let { LocalDate.parse(it, DATE_STAMP) }
        val time = exif.getAttribute(ExifInterface.TAG_GPS_TIMESTAMP)?.let { LocalTime.parse(it, TIME_STAMP) }
        if (date == null || time == null) null else date.atTime(time).toInstant(ZoneOffset.UTC)
    } catch (_: DateTimeParseException) {
        null
    }

    /** `GPSVersionID` 2.3.0.0: o `ExifInterface` grava os caracteres como os bytes da tag BYTE. */
    private const val VERSION_ID = "\u0002\u0003\u0000\u0000"
    private const val MAP_DATUM = "WGS-84"
    private const val MILLIS_PER_MINUTE = 60_000L
    private const val MILLIS_PER_DEGREE = 60 * MILLIS_PER_MINUTE
    private val DATE_STAMP = DateTimeFormatter.ofPattern("yyyy:MM:dd")
    private val TIME_STAMP = DateTimeFormatter.ofPattern("HH:mm:ss")
}
