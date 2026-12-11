package br.ufv.hashlens.domain.model

import java.time.Instant

/**
 * Localização lida do arquivo verificado (030 data-model §2, contracts/exif-location.md §4).
 *
 * Latitude e longitude são obrigatórias; precisão e horário são opcionais na leitura, embora o
 * HashLens sempre os grave.
 *
 * @property accuracyMeters `GPSHPositioningError` em metros, ou `null` se a tag não existe.
 * @property fixedAt horário UTC de `GPSDateStamp` + `GPSTimeStamp`, ou `null` se um deles não existe.
 */
data class FileLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float? = null,
    val fixedAt: Instant? = null
)
