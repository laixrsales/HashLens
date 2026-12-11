package br.ufv.hashlens.ui.capture

import br.ufv.hashlens.data.location.LocationFix
import br.ufv.hashlens.data.location.LocationPermission
import br.ufv.hashlens.data.location.LocationValidity

/**
 * Estado da localização na câmera (030 data-model §6, research R6, contracts/ui-states.md §1).
 *
 * O disparador só fica habilitado em [Off] e [Ready] (FR-012): com a opção ligada, nunca sai uma
 * foto sem localização válida.
 */
sealed interface LocationStatus {
    /** Opção desligada: a foto sai sem localização. */
    data object Off : LocationStatus

    /** Opção ligada, mas o app ainda não tem a permissão. */
    data object NeedsPermission : LocationStatus

    /** A localização do aparelho está desligada nas configurações. */
    data object ServiceDisabled : LocationStatus

    /** A última leitura é simulada: nunca é gravada (FR-010). */
    data object Untrusted : LocationStatus

    /** Ainda sem leitura válida (nenhuma, sem precisão ou mais antiga que 30 s). */
    data object Searching : LocationStatus

    /** Leitura válida; [approximate] quando só a permissão aproximada foi concedida. */
    data class Ready(val accuracyMeters: Float, val approximate: Boolean) : LocationStatus

    val allowsShutter: Boolean get() = this is Off || this is Ready

    companion object {
        /** @param nowElapsedRealtimeNanos agora, no relógio monotônico de [LocationFix.elapsedRealtimeNanos]. */
        fun of(
            optIn: Boolean,
            permission: LocationPermission,
            serviceEnabled: Boolean,
            lastFix: LocationFix?,
            nowElapsedRealtimeNanos: Long
        ): LocationStatus = when {
            !optIn -> Off
            permission == LocationPermission.None -> NeedsPermission
            !serviceEnabled -> ServiceDisabled
            lastFix == null -> Searching
            else -> when (val result = LocationValidity.check(lastFix, nowElapsedRealtimeNanos)) {
                LocationValidity.Result.Mock -> Untrusted
                is LocationValidity.Result.Valid ->
                    Ready(result.location.accuracyMeters, approximate = permission == LocationPermission.Approximate)
                LocationValidity.Result.Stale, LocationValidity.Result.Unusable -> Searching
            }
        }
    }
}
