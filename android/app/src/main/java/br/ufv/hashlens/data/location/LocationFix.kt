package br.ufv.hashlens.data.location

import android.location.Location
import androidx.core.location.LocationCompat
import java.time.Instant

/**
 * Leitura de localização do sistema, só com o que a captura usa (030 research R3).
 *
 * Separada de `android.location.Location` para que os estados da câmera e a validade sejam
 * calculados sem Android.
 *
 * @property accuracyMeters precisão horizontal informada, ou `null` se o sistema não informou.
 * @property elapsedRealtimeNanos quando a posição foi obtida, no relógio monotônico do sistema.
 * @property fixedAt quando a posição foi obtida, no relógio de parede (vai para o arquivo).
 * @property isMock marcada pelo sistema como simulada.
 */
data class LocationFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val elapsedRealtimeNanos: Long,
    val fixedAt: Instant,
    val isMock: Boolean
) {
    companion object {
        fun from(location: Location) = LocationFix(
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMeters = if (location.hasAccuracy()) location.accuracy else null,
            elapsedRealtimeNanos = location.elapsedRealtimeNanos,
            fixedAt = Instant.ofEpochMilli(location.time),
            // Cobre isFromMockProvider (API < 31) e isMock (API 31+)
            isMock = LocationCompat.isMock(location)
        )
    }
}

/** Permissão de localização concedida ao app. */
enum class LocationPermission {
    None,

    /** Só `ACCESS_COARSE_LOCATION`: a localização funciona, marcada como aproximada. */
    Approximate,

    Precise
}
