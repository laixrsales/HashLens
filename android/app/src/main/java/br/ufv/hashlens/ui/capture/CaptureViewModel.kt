package br.ufv.hashlens.ui.capture

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.ufv.hashlens.R
import br.ufv.hashlens.config.ChainConfig
import br.ufv.hashlens.core.metrics.Metric
import br.ufv.hashlens.core.metrics.MetricsLogger
import br.ufv.hashlens.data.chain.RegistryReader
import br.ufv.hashlens.data.local.LocalImageDao
import br.ufv.hashlens.data.local.LocalImageEntity
import br.ufv.hashlens.data.location.DeviceLocationSource
import br.ufv.hashlens.data.location.LocationFix
import br.ufv.hashlens.data.location.LocationOptIn
import br.ufv.hashlens.data.location.LocationPermission
import br.ufv.hashlens.data.location.LocationValidity
import br.ufv.hashlens.data.wallet.WalletSession
import br.ufv.hashlens.data.wallet.WalletState
import br.ufv.hashlens.di.ApplicationScope
import br.ufv.hashlens.domain.model.CaptureLocation
import br.ufv.hashlens.domain.usecase.CaptureAndRegisterUseCase
import br.ufv.hashlens.domain.usecase.CaptureResult
import br.ufv.hashlens.domain.usecase.RegistrationProgress
import br.ufv.hashlens.domain.usecase.RetryRegistrationUseCase
import br.ufv.hashlens.ui.common.AddressFormat
import br.ufv.hashlens.ui.common.PermissionStatus
import br.ufv.hashlens.work.PendingTxReconciler
import br.ufv.hashlens.work.PendingTxScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class CameraLens { Back, Front }

/**
 * Estado do fluxo de captura: a câmera e, depois da foto, o Acompanhamento do registro.
 *
 * @property progress `null` enquanto a câmera está na tela.
 */
data class CaptureFlowUiState(
    val camera: CaptureUiState = CaptureUiState(),
    val lens: CameraLens = CameraLens.Back,
    val progress: RegistrationProgressUiState? = null
)

sealed interface CaptureEffect {
    data object Close : CaptureEffect

    data class OpenUrl(val url: String) : CaptureEffect

    /** Abre o Resultado da verificação do registro (foto que já estava registrada). */
    data class ViewRecord(val recordId: Long) : CaptureEffect

    /** Aviso curto (snackbar); [arg] preenche o `%1$s` do texto. */
    data class Notice(@StringRes val text: Int, val arg: String? = null) : CaptureEffect

    /** Pede `ACCESS_FINE_LOCATION` e `ACCESS_COARSE_LOCATION` juntas (030 research R5). */
    data object RequestLocationPermission : CaptureEffect

    /** Localização negada de vez: abre as configurações do app. */
    data object OpenAppSettings : CaptureEffect
}

/**
 * Câmera → registro → Acompanhamento (T057, ux.md §4.4 e §4.5), com os avisos de carteira durante
 * a operação (T058).
 *
 * O registro roda no [applicationScope]: sair da tela não cancela a espera pela carteira nem a
 * transação. Com a tela aberta, o acompanhamento consulta a rede a cada [POLL_INTERVAL_MS] pelo
 * [PendingTxReconciler]; fora dela, o `PendingTxWorker` segue o mesmo caminho.
 *
 * Localização opcional (030): com a opção ligada, a permissão concedida e a câmera visível, acompanha
 * a localização do aparelho e recalcula o [LocationStatus] a cada leitura e quando a última passa
 * de 30 s (`Ready` → `Searching`). No toque,
 * a localização é revalidada e vai para o caso de uso; sem localização válida, a foto não é tirada
 * (FR-012).
 */
// Coordena câmera, registro e acompanhamento; as conversões puras ficam em CaptureMappings.kt
@Suppress("TooManyFunctions")
@HiltViewModel
class CaptureViewModel @Inject constructor(
    private val captureAndRegister: CaptureAndRegisterUseCase,
    private val retryRegistration: RetryRegistrationUseCase,
    private val reconciler: PendingTxReconciler,
    private val images: LocalImageDao,
    private val reader: RegistryReader,
    private val session: WalletSession,
    private val scheduler: PendingTxScheduler,
    private val config: ChainConfig,
    private val clock: Clock,
    private val metrics: MetricsLogger,
    private val locationOptIn: LocationOptIn,
    private val locationSource: DeviceLocationSource,
    @ApplicationScope private val applicationScope: CoroutineScope
) : ViewModel() {
    private val _ui = MutableStateFlow(CaptureFlowUiState())
    val ui: StateFlow<CaptureFlowUiState> = _ui.asStateFlow()

    private val _effects = Channel<CaptureEffect>(Channel.BUFFERED)
    val effects: Flow<CaptureEffect> = _effects.receiveAsFlow()

    /** Registro em andamento: a imagem no acervo e a carteira que assina. */
    private var localId: Long? = null
    private var operationWallet: String? = null
    private var tracking: Job? = null

    /** Miniatura da foto do registro em andamento, para o Acompanhamento. */
    private var thumbnailOfRun: ImageBitmap? = null

    private val watcher = RegistrationWatcher(images, reconciler, reader, config, clock)

    // Localização (030): permissão e visibilidade vêm da rota; leituras e serviço, da fonte
    private val locationPermission = MutableStateFlow(LocationPermission.None)
    private val cameraVisible = MutableStateFlow(false)
    private var lastFix: LocationFix? = null
    private var serviceEnabled = true

    /** Localização revalidada no toque, para a foto que a câmera está tirando. */
    private var locationAtTap: CaptureLocation? = null

    /** Toque no disparador, para a métrica `captura_ate_galeria` (SC-004). */
    private var tappedAt: Instant? = null
    private var savedMetric: Pair<Instant, Boolean>? = null

    init {
        viewModelScope.launch { session.state.collect(::onWalletChanged) }
        viewModelScope.launch { locationOptIn.enabled.collect { refreshLocation() } }
        viewModelScope.launch {
            combine(locationOptIn.enabled, locationPermission, cameraVisible) { on, permission, visible ->
                on && permission != LocationPermission.None && visible
            }
                .distinctUntilChanged()
                // Desligar, perder a permissão ou sair da tela cancela a coleta e para o GPS
                .collectLatest { active -> if (active) watchLocation() }
        }
    }

    /**
     * Antes do disparo: com a localização ligada, ela precisa estar válida agora (revalidada, porque
     * pode ter envelhecido desde a última atualização da tela); e a foto só é tirada com uma carteira
     * conectada na Sepolia.
     */
    fun canTakePhoto(): Boolean {
        val status = refreshLocation()
        val walletReady = (session.state.value as? WalletState.Connected)?.isSepolia == true
        // Com o disparador bloqueado pela localização, a faixa já explica o que falta
        if (status.allowsShutter && !walletReady) notice(R.string.notice_wallet_not_ready)
        val ready = status.allowsShutter && walletReady
        if (ready) {
            locationAtTap = if (status is LocationStatus.Ready) validLocation() else null
            tappedAt = clock.instant()
        }
        return ready
    }

    /** A câmera está visível (entre `ON_START` e `ON_STOP`, sem o Acompanhamento por cima). */
    fun onCameraVisible(visible: Boolean) {
        cameraVisible.value = visible
    }

    /** Permissão atual, ao abrir a tela e ao voltar das configurações. */
    fun onLocationPermissionChanged(permission: LocationPermission) {
        locationPermission.value = permission
        // Retirada nas configurações com a opção ligada: volta a desligada, como na recusa
        if (permission == LocationPermission.None && locationOptIn.enabled.value) locationOptIn.set(false)
        refreshLocation()
    }

    /** Resposta ao pedido de permissão: concedida liga a opção; negada a desliga e avisa (FR-006). */
    fun onLocationPermissionResult(permission: LocationPermission, status: PermissionStatus) {
        locationPermission.value = permission
        if (permission == LocationPermission.None) {
            locationOptIn.set(false)
            val notice = if (status == PermissionStatus.PermanentlyDenied) status else PermissionStatus.Denied
            updateCamera { it.copy(locationNotice = notice) }
        } else {
            locationOptIn.set(true)
            updateCamera { it.copy(locationNotice = null) }
        }
        refreshLocation()
    }

    fun onCameraAction(action: CaptureAction) {
        when (action) {
            CaptureAction.ToggleFlash -> updateCamera { it.copy(flash = it.flash.next()) }
            CaptureAction.SwitchCamera ->
                _ui.update { it.copy(lens = if (it.lens == CameraLens.Back) CameraLens.Front else CameraLens.Back) }
            CaptureAction.Retry -> updateCamera { it.copy(camera = CameraState.Ready) }
            CaptureAction.Close -> send(CaptureEffect.Close)
            // Disparo e permissão dependem da câmera e da activity: ficam com a rota
            CaptureAction.TakePhoto, CaptureAction.PermissionAction -> Unit
            CaptureAction.ToggleLocation -> toggleLocation()
            CaptureAction.CaptureWithoutLocation -> locationOptIn.set(false)
            CaptureAction.ContinueLocationExplanation -> {
                updateCamera { it.copy(locationExplanation = false) }
                send(CaptureEffect.RequestLocationPermission)
            }
            CaptureAction.DismissLocationExplanation -> updateCamera { it.copy(locationExplanation = false) }
            CaptureAction.LocationPermissionAction -> send(
                if (_ui.value.camera.locationNotice == PermissionStatus.PermanentlyDenied) {
                    CaptureEffect.OpenAppSettings
                } else {
                    CaptureEffect.RequestLocationPermission
                }
            )
        }
    }

    fun onCameraError() = updateCamera { it.copy(camera = CameraState.Error) }

    fun onCameraBound(canSwitchCamera: Boolean) = updateCamera { it.copy(canSwitchCamera = canSwitchCamera) }

    /** Foto tirada: codifica, grava, confere e registra, mostrando cada etapa. */
    fun onPhotoTaken(photo: Bitmap, rotationDegrees: Int, thumbnail: ImageBitmap?) {
        val wallet = (session.state.value as? WalletState.Connected)?.address ?: return
        operationWallet = wallet
        updateCamera { it.copy(camera = CameraState.Processing) }
        _ui.update { it.copy(progress = null) }
        thumbnailOfRun = thumbnail
        val location = locationAtTap
        locationAtTap = null
        savedMetric = (tappedAt ?: clock.instant()) to (location != null)
        tappedAt = null
        run(retry = false) { captureAndRegister(photo, rotationDegrees, wallet, location, ::onProgress) }
    }

    fun onProgressAction(action: RegistrationProgressAction) {
        when (action) {
            RegistrationProgressAction.Close, RegistrationProgressAction.BackHome, RegistrationProgressAction.Done ->
                send(CaptureEffect.Close)
            RegistrationProgressAction.Retry -> retry()
            RegistrationProgressAction.RetakePhoto -> {
                localId = null
                _ui.update { it.copy(progress = null, camera = it.camera.copy(camera = CameraState.Ready)) }
            }
            RegistrationProgressAction.OpenFaucet -> send(CaptureEffect.OpenUrl(config.faucetUrl))
            is RegistrationProgressAction.ViewRecord -> send(CaptureEffect.ViewRecord(action.recordId))
            is RegistrationProgressAction.OpenUrl -> send(CaptureEffect.OpenUrl(action.url))
        }
    }

    private fun retry() {
        val id = localId ?: return
        val wallet = (session.state.value as? WalletState.Connected)?.address
        if (wallet == null) {
            notice(R.string.notice_wallet_not_ready)
            return
        }
        operationWallet = wallet
        run(retry = true) { retryRegistration(id, wallet, ::onProgress) }
    }

    /**
     * Roda o registro fora da tela e mostra o resultado; falha na galeria pede outra foto. Mede da foto
     * tirada (ou do "Tentar de novo", [retry]) até o fim do envio (SC-008, T096).
     */
    private fun run(retry: Boolean, block: suspend () -> CaptureResult) {
        val startedAt = clock.instant()
        applicationScope.launch {
            val result = try {
                block()
            } catch (_: IOException) {
                null
            }
            if (result ==
                null
            ) {
                showStage(RegistrationStage.Failed(RegistrationFailure.SaveFailed))
            } else {
                val outcome = result.metricOutcome() + if (retry) RETRY_SUFFIX else ""
                metrics.record(Metric.CAPTURE_TO_SUBMITTED, Duration.between(startedAt, clock.instant()), outcome)
                onResult(result)
            }
        }
    }

    private fun onProgress(progress: RegistrationProgress) {
        if (progress is RegistrationProgress.Saved) {
            localId = progress.localId
            savedMetric?.let { (startedAt, withLocation) ->
                val outcome = if (withLocation) OUTCOME_WITH_LOCATION else OUTCOME_WITHOUT_LOCATION
                metrics.record(Metric.CAPTURE_TO_SAVED, Duration.between(startedAt, clock.instant()), outcome)
            }
            savedMetric = null
        }
        showStage(progress.toStage())
    }

    private fun toggleLocation() {
        updateCamera { it.copy(locationNotice = null) }
        when {
            locationOptIn.enabled.value -> locationOptIn.set(false)
            locationPermission.value != LocationPermission.None -> locationOptIn.set(true)
            // Sem permissão: explica antes de pedir (FR-004)
            else -> updateCamera { it.copy(locationExplanation = true) }
        }
    }

    /**
     * Acompanha serviço e leituras enquanto ativo. Depois de cada leitura, espera o instante em que
     * ela deixa de valer e recalcula; uma leitura nova cancela a espera.
     */
    private suspend fun watchLocation(): Unit = coroutineScope {
        launch {
            locationSource.isEnabled().collect {
                serviceEnabled = it
                refreshLocation()
            }
        }
        locationSource.updates().collectLatest { fix ->
            lastFix = fix
            refreshLocation()
            val age = locationSource.elapsedRealtimeNanos() - fix.elapsedRealtimeNanos
            val remainingNanos = LocationValidity.MAX_AGE.toNanos() - age
            if (remainingNanos >= 0) {
                delay(remainingNanos / NANOS_PER_MILLI + 1)
                refreshLocation()
            }
        }
    }

    private fun refreshLocation(): LocationStatus {
        val status = LocationStatus.of(
            optIn = locationOptIn.enabled.value,
            permission = locationPermission.value,
            serviceEnabled = serviceEnabled,
            lastFix = lastFix,
            nowElapsedRealtimeNanos = locationSource.elapsedRealtimeNanos()
        )
        updateCamera { it.copy(location = status) }
        return status
    }

    private fun validLocation(): CaptureLocation? = lastFix
        ?.let { LocationValidity.check(it, locationSource.elapsedRealtimeNanos()) }
        .let { it as? LocationValidity.Result.Valid }
        ?.location

    private suspend fun onResult(result: CaptureResult) {
        when (result) {
            is CaptureResult.Submitted -> {
                localId = result.localId
                showStage(RegistrationStage.Pending)
                scheduler.trackPending()
                track(result.localId)
            }
            is CaptureResult.Failed -> {
                localId = result.localId
                showStage(RegistrationStage.Failed(result.reason.toFailure()))
            }
            is CaptureResult.InsufficientFunds -> {
                localId = result.localId
                showStage(result.cost.toStage())
            }
            // 020 US2: a foto ficou não registrada, sem abrir a carteira; "Tentar de novo" só na falha temporária
            is CaptureResult.NotEligible -> {
                localId = result.localId
                result.toStage()?.let(::showStage)
            }
            is CaptureResult.AttesterUnavailable -> {
                localId = result.localId
                result.toStage()?.let(::showStage)
            }
            is CaptureResult.AlreadyRegistered -> showStage(RegistrationStage.AlreadyRegistered(result.recordId))
            is CaptureResult.Confirmed -> images.getById(result.localId)?.let { confirmed(it) }
            is CaptureResult.WrongWallet ->
                notice(R.string.notice_wrong_wallet_retry, AddressFormat.short(result.expected))
        }
    }

    /**
     * Com a tela aberta, consulta a rede até o registro sair de `PENDING`. Roda no escopo da
     * aplicação, mas é cancelado quando a tela fecha: dali em diante, quem acompanha é o worker.
     */
    private fun track(localId: Long) {
        tracking?.cancel()
        val job = applicationScope.launch { watcher.watch(localId)?.let(::show) }
        tracking = job
        addCloseable { job.cancel() }
    }

    private suspend fun confirmed(image: LocalImageEntity) = show(watcher.confirmed(image))

    private fun show(watched: WatchedStage) = _ui.update {
        it.copy(
            progress = RegistrationProgressUiState(
                stage = watched.stage,
                thumbnail = thumbnailOfRun,
                technical = watched.technical
            )
        )
    }

    /** T058: a carteira mudou enquanto aguardava a aprovação; o pedido aberto não vai passar. */
    private fun onWalletChanged(state: WalletState) {
        val wallet = operationWallet ?: return
        walletNotice(_ui.value.progress?.stage, wallet, state)?.let(::send)
    }

    private fun showStage(stage: RegistrationStage) {
        _ui.update {
            it.copy(
                camera = it.camera.copy(camera = CameraState.Ready),
                progress = RegistrationProgressUiState(stage = stage, thumbnail = thumbnailOfRun)
            )
        }
    }

    private fun updateCamera(change: (CaptureUiState) -> CaptureUiState) = _ui.update {
        it.copy(camera = change(it.camera))
    }

    private fun notice(@StringRes text: Int, arg: String? = null) = send(CaptureEffect.Notice(text, arg))

    private fun send(effect: CaptureEffect) {
        viewModelScope.launch { _effects.send(effect) }
    }

    companion object {
        /** Um bloco da Sepolia sai a cada ~12 s. */
        const val POLL_INTERVAL_MS = RegistrationWatcher.POLL_INTERVAL_MS

        private const val NANOS_PER_MILLI = 1_000_000L

        private const val OUTCOME_WITH_LOCATION = "com_localizacao"
        private const val OUTCOME_WITHOUT_LOCATION = "sem_localizacao"
    }
}
