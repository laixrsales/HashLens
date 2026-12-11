package br.ufv.hashlens.data.location

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/** Localização do aparelho para a câmera (030 research R2). */
interface DeviceLocationSource {
    /**
     * Leituras contínuas enquanto o `Flow` é coletado; parar a coleta para as atualizações.
     * Exige a permissão de localização (quem coleta confere antes).
     */
    fun updates(): Flow<LocationFix>

    /** Se a localização do aparelho está ligada nas configurações, atualizado quando muda. */
    fun isEnabled(): Flow<Boolean>

    /** Agora no relógio monotônico das leituras ([LocationFix.elapsedRealtimeNanos]). */
    fun elapsedRealtimeNanos(): Long
}

/**
 * [DeviceLocationSource] pelo `LocationManager` do sistema, sem Google Play Services (princípio VII).
 *
 * Usa o provedor `fused` quando o aparelho o expõe (API 31+); senão, `gps` e `network` juntos, e a
 * tela fica com a leitura mais recente. Começa pelas últimas leituras conhecidas, que só valem se
 * tiverem até 30 s (`LocationValidity`), para não esperar o primeiro intervalo.
 */
class AndroidDeviceLocationSource @Inject constructor(@ApplicationContext private val context: Context) :
    DeviceLocationSource {
    private val manager: LocationManager = checkNotNull(context.getSystemService(LocationManager::class.java))

    // A tela só coleta com a permissão concedida (CaptureViewModel)
    @SuppressLint("MissingPermission")
    override fun updates(): Flow<LocationFix> = callbackFlow {
        val listener = LocationListenerCompat { trySend(LocationFix.from(it)) }
        val providers = providers()
        providers.forEach { provider ->
            manager.getLastKnownLocation(provider)?.let { trySend(LocationFix.from(it)) }
            LocationManagerCompat.requestLocationUpdates(
                manager,
                provider,
                REQUEST,
                ContextCompat.getMainExecutor(context),
                listener
            )
        }
        awaitClose { LocationManagerCompat.removeUpdates(manager, listener) }
    }

    override fun isEnabled(): Flow<Boolean> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(LocationManagerCompat.isLocationEnabled(manager))
            }
        }
        trySend(LocationManagerCompat.isLocationEnabled(manager))
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(LocationManager.PROVIDERS_CHANGED_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        awaitClose { context.unregisterReceiver(receiver) }
    }.distinctUntilChanged()

    override fun elapsedRealtimeNanos(): Long = SystemClock.elapsedRealtimeNanos()

    private fun providers(): List<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        LocationManagerCompat.hasProvider(manager, LocationManager.FUSED_PROVIDER)
    ) {
        listOf(LocationManager.FUSED_PROVIDER)
    } else {
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { LocationManagerCompat.hasProvider(manager, it) }
    }

    private companion object {
        const val INTERVAL_MS = 1_000L
        val REQUEST: LocationRequestCompat = LocationRequestCompat.Builder(INTERVAL_MS)
            .setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY)
            .build()
    }
}
