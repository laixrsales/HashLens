package br.ufv.hashlens.domain.model

import java.time.Instant

/**
 * Localização válida no momento da captura (030 data-model §1), gravada no arquivo antes do
 * SHA-256 (030 contracts/exif-location.md §2).
 *
 * Só é criada a partir de uma localização do sistema que passa nas regras de validade
 * (exif-location §3: no máximo 30 s, não simulada, com precisão). Não é persistida.
 *
 * @property latitude graus decimais, −90..90.
 * @property longitude graus decimais, −180..180.
 * @property accuracyMeters precisão horizontal informada pelo sistema, em metros; maior que zero.
 * @property fixedAt horário em que o sistema obteve a posição (não o da captura).
 */
data class CaptureLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val fixedAt: Instant
) {
    init {
        require(latitude in LATITUDE_RANGE) { "latitude fora de −90..90: $latitude" }
        require(longitude in LONGITUDE_RANGE) { "longitude fora de −180..180: $longitude" }
        require(accuracyMeters > 0f) { "precisão deve ser maior que zero: $accuracyMeters" }
    }

    companion object {
        /** Latitudes válidas, em graus. */
        val LATITUDE_RANGE = -90.0..90.0

        /** Longitudes válidas, em graus. */
        val LONGITUDE_RANGE = -180.0..180.0
    }
}
