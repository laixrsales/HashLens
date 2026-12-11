package br.ufv.hashlens.data.location

import android.app.Application
import android.location.Location
import android.location.LocationManager
import androidx.core.location.LocationCompat
import br.ufv.hashlens.domain.model.CaptureLocation
import io.kotest.matchers.shouldBe
import java.time.Instant
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 030/T010: validade da localização no toque do disparador (030 research R3,
 * contracts/exif-location.md §3): no máximo 30 s pelo relógio monotônico, não simulada, com
 * precisão. Usa `Location` real (Robolectric) para cobrir a conversão em [LocationFix].
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class LocationValidityTest {
    private fun location(accuracy: Float? = 4.32f, elapsedNanos: Long = FIXED_ELAPSED, mock: Boolean = false) =
        Location(LocationManager.GPS_PROVIDER).apply {
            latitude = -20.757125
            longitude = -42.874461
            accuracy?.let { this.accuracy = it }
            time = FIXED_AT.toEpochMilli()
            elapsedRealtimeNanos = elapsedNanos
            if (mock) LocationCompat.setMock(this, true)
        }

    private fun check(location: Location, now: Long) = LocationValidity.check(LocationFix.from(location), now)

    @Test
    fun `aceita com 30 s exatos e converte em CaptureLocation`() {
        check(location(), now = FIXED_ELAPSED + THIRTY_SECONDS) shouldBe LocationValidity.Result.Valid(
            CaptureLocation(
                latitude = -20.757125,
                longitude = -42.874461,
                accuracyMeters = 4.32f,
                fixedAt = FIXED_AT
            )
        )
    }

    @Test
    fun `recusa com 30 s e 1 ns`() {
        check(location(), now = FIXED_ELAPSED + THIRTY_SECONDS + 1) shouldBe LocationValidity.Result.Stale
    }

    @Test
    fun `recusa localização simulada`() {
        check(location(mock = true), now = FIXED_ELAPSED) shouldBe LocationValidity.Result.Mock
    }

    @Test
    fun `recusa sem precisão`() {
        val withoutAccuracy = location(accuracy = null)
        withoutAccuracy.hasAccuracy() shouldBe false

        check(withoutAccuracy, now = FIXED_ELAPSED) shouldBe LocationValidity.Result.Unusable
    }

    @Test
    fun `recusa precisão zero ou negativa`() {
        check(location(accuracy = 0f), now = FIXED_ELAPSED) shouldBe LocationValidity.Result.Unusable
        check(location(accuracy = -1f), now = FIXED_ELAPSED) shouldBe LocationValidity.Result.Unusable
    }

    @Test
    fun `o horário da localização vem de location time, não do relógio monotônico`() {
        val fix = LocationFix.from(location())

        fix.fixedAt shouldBe FIXED_AT
        fix.elapsedRealtimeNanos shouldBe FIXED_ELAPSED
    }

    private companion object {
        const val THIRTY_SECONDS = 30_000_000_000L
        const val FIXED_ELAPSED = 1_000_000_000_000L
        val FIXED_AT: Instant = Instant.parse("2026-12-10T13:05:07.900Z")
    }
}
