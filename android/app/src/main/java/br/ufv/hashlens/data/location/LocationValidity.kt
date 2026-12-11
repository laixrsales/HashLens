package br.ufv.hashlens.data.location

import br.ufv.hashlens.domain.model.CaptureLocation
import java.time.Duration

/**
 * Se uma leitura pode ir para o arquivo no toque do disparador (030 research R3,
 * contracts/exif-location.md §3): recebida há no máximo [MAX_AGE] pelo relógio monotônico, não
 * simulada e com precisão informada.
 */
object LocationValidity {
    val MAX_AGE: Duration = Duration.ofSeconds(30)

    sealed interface Result {
        data class Valid(val location: CaptureLocation) : Result

        /** Marcada como simulada pelo sistema: nunca é gravada (FR-010). */
        data object Mock : Result

        /** Mais antiga que [MAX_AGE]. */
        data object Stale : Result

        /** Sem precisão, precisão não positiva ou coordenadas fora do intervalo. */
        data object Unusable : Result
    }

    /** @param nowElapsedRealtimeNanos agora, no mesmo relógio monotônico de [LocationFix.elapsedRealtimeNanos]. */
    fun check(fix: LocationFix, nowElapsedRealtimeNanos: Long): Result {
        val accuracy = fix.accuracyMeters
        return when {
            fix.isMock -> Result.Mock
            accuracy == null ||
                accuracy <= 0f ||
                fix.latitude !in CaptureLocation.LATITUDE_RANGE ||
                fix.longitude !in CaptureLocation.LONGITUDE_RANGE -> Result.Unusable
            nowElapsedRealtimeNanos - fix.elapsedRealtimeNanos > MAX_AGE.toNanos() -> Result.Stale
            else -> Result.Valid(CaptureLocation(fix.latitude, fix.longitude, accuracy, fix.fixedAt))
        }
    }
}
