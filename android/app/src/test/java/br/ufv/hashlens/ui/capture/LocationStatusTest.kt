package br.ufv.hashlens.ui.capture

import br.ufv.hashlens.data.location.LocationFix
import br.ufv.hashlens.data.location.LocationPermission
import io.kotest.matchers.shouldBe
import java.time.Instant
import org.junit.jupiter.api.Test

/**
 * 030/T009: estados da localização na câmera (030 data-model §6, research R6) e quando o disparador
 * fica habilitado (FR-012).
 */
class LocationStatusTest {
    private fun status(
        optIn: Boolean = true,
        permission: LocationPermission = LocationPermission.Precise,
        serviceEnabled: Boolean = true,
        lastFix: LocationFix? = FIX,
        now: Long = FIX.elapsedRealtimeNanos + ONE_SECOND
    ) = LocationStatus.of(optIn, permission, serviceEnabled, lastFix, now)

    @Test
    fun `opção desligada é Off, qualquer que seja o resto`() {
        status(optIn = false) shouldBe LocationStatus.Off
        status(optIn = false, permission = LocationPermission.None, serviceEnabled = false, lastFix = null) shouldBe
            LocationStatus.Off
    }

    @Test
    fun `opção ligada sem permissão pede a permissão`() {
        status(permission = LocationPermission.None) shouldBe LocationStatus.NeedsPermission
    }

    @Test
    fun `serviço de localização desligado`() {
        status(serviceEnabled = false) shouldBe LocationStatus.ServiceDisabled
    }

    @Test
    fun `última localização simulada não é confiável`() {
        status(lastFix = FIX.copy(isMock = true)) shouldBe LocationStatus.Untrusted
    }

    @Test
    fun `sem localização válida procura`() {
        status(lastFix = null) shouldBe LocationStatus.Searching
        status(lastFix = FIX.copy(accuracyMeters = null)) shouldBe LocationStatus.Searching
    }

    @Test
    fun `localização válida fica pronta, precisa ou aproximada conforme a permissão`() {
        status() shouldBe LocationStatus.Ready(accuracyMeters = 8.4f, approximate = false)
        status(permission = LocationPermission.Approximate) shouldBe
            LocationStatus.Ready(accuracyMeters = 8.4f, approximate = true)
    }

    @Test
    fun `Ready vira Searching quando a última localização passa de 30 s`() {
        status(now = FIX.elapsedRealtimeNanos + THIRTY_SECONDS) shouldBe
            LocationStatus.Ready(accuracyMeters = 8.4f, approximate = false)
        status(now = FIX.elapsedRealtimeNanos + THIRTY_SECONDS + 1) shouldBe LocationStatus.Searching
    }

    @Test
    fun `disparador habilitado só em Off e Ready`() {
        LocationStatus.Off.allowsShutter shouldBe true
        LocationStatus.Ready(accuracyMeters = 8.4f, approximate = false).allowsShutter shouldBe true
        LocationStatus.Ready(accuracyMeters = 1600f, approximate = true).allowsShutter shouldBe true
        LocationStatus.NeedsPermission.allowsShutter shouldBe false
        LocationStatus.ServiceDisabled.allowsShutter shouldBe false
        LocationStatus.Untrusted.allowsShutter shouldBe false
        LocationStatus.Searching.allowsShutter shouldBe false
    }

    private companion object {
        const val ONE_SECOND = 1_000_000_000L
        const val THIRTY_SECONDS = 30 * ONE_SECOND
        val FIX = LocationFix(
            latitude = -20.757125,
            longitude = -42.874461,
            accuracyMeters = 8.4f,
            elapsedRealtimeNanos = 500 * ONE_SECOND,
            fixedAt = Instant.parse("2026-12-10T13:05:07Z"),
            isMock = false
        )
    }
}
