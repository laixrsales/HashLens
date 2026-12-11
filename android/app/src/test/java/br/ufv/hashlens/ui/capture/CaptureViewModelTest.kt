package br.ufv.hashlens.ui.capture

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import br.ufv.hashlens.R
import br.ufv.hashlens.config.ChainConfig
import br.ufv.hashlens.core.metrics.Metric
import br.ufv.hashlens.data.chain.RegistryReader
import br.ufv.hashlens.data.chain.TxCost
import br.ufv.hashlens.data.local.FailureReason
import br.ufv.hashlens.data.local.ImageOrigin
import br.ufv.hashlens.data.local.LocalImageDao
import br.ufv.hashlens.data.local.LocalImageEntity
import br.ufv.hashlens.data.local.RegistrationStatus
import br.ufv.hashlens.data.location.DeviceLocationSource
import br.ufv.hashlens.data.location.LocationFix
import br.ufv.hashlens.data.location.LocationOptIn
import br.ufv.hashlens.data.location.LocationPermission
import br.ufv.hashlens.data.wallet.WalletEvent
import br.ufv.hashlens.data.wallet.WalletSession
import br.ufv.hashlens.data.wallet.WalletState
import br.ufv.hashlens.domain.model.CaptureLocation
import br.ufv.hashlens.domain.model.ImageRecord
import br.ufv.hashlens.domain.model.NotEligibleReason
import br.ufv.hashlens.domain.model.PHash
import br.ufv.hashlens.domain.model.Sha256
import br.ufv.hashlens.domain.usecase.CaptureAndRegisterUseCase
import br.ufv.hashlens.domain.usecase.CaptureResult
import br.ufv.hashlens.domain.usecase.RegistrationProgress
import br.ufv.hashlens.domain.usecase.RetryRegistrationUseCase
import br.ufv.hashlens.testing.MutableClock
import br.ufv.hashlens.testing.RecordingMetrics
import br.ufv.hashlens.ui.common.AddressFormat
import br.ufv.hashlens.ui.common.PermissionStatus
import br.ufv.hashlens.work.PendingTxReconciler
import br.ufv.hashlens.work.PendingTxScheduler
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import java.math.BigDecimal
import java.math.BigInteger
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * T057 e T058: câmera → Acompanhamento do registro (ux.md §4.4 e §4.5) a partir do progresso e do
 * resultado do caso de uso, do acompanhamento da transação e da carteira durante a operação.
 *
 * 030/T012: localização opcional na câmera (data-model §5 e §6, contracts/ui-states.md §1 e §2),
 * com uma [FakeLocationSource] no lugar do GPS.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CaptureViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val walletState = MutableStateFlow<WalletState>(CONNECTED)
    private val session = mockk<WalletSession> {
        every { state } returns walletState
        every { events } returns MutableSharedFlow<WalletEvent>()
    }
    private val captureAndRegister = mockk<CaptureAndRegisterUseCase>()
    private val retryRegistration = mockk<RetryRegistrationUseCase>()
    private val reconciler = mockk<PendingTxReconciler>(relaxUnitFun = true)
    private val images = mockk<LocalImageDao>()
    private val reader = mockk<RegistryReader>()
    private var tracked = 0
    private val scheduler = PendingTxScheduler { tracked++ }
    private val config = ChainConfig(rpcUrl = "", registryAddress = CONTRACT, reownProjectId = "")
    private val clock = MutableClock(NOW)
    private val metrics = RecordingMetrics()
    private val photo = mockk<Bitmap>()
    private val thumbnail = mockk<ImageBitmap>()
    private val locationOptIn = LocationOptIn()
    private val locationSource = FakeLocationSource()

    /** GPS de teste: leituras e serviço controlados pelo teste, relógio monotônico manual. */
    private class FakeLocationSource : DeviceLocationSource {
        val fixes = MutableStateFlow<LocationFix?>(null)
        val enabled = MutableStateFlow(true)
        var now = FIX.elapsedRealtimeNanos
        var collectors = 0

        override fun updates() = fixes.filterNotNull().onStart { collectors++ }.onCompletion { collectors-- }

        override fun isEnabled() = enabled

        override fun elapsedRealtimeNanos() = now
    }

    @BeforeEach
    fun setMain() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun resetMain() = Dispatchers.resetMain()

    private fun TestScope.viewModel() = CaptureViewModel(
        captureAndRegister = captureAndRegister,
        retryRegistration = retryRegistration,
        reconciler = reconciler,
        images = images,
        reader = reader,
        session = session,
        scheduler = scheduler,
        config = config,
        clock = clock,
        metrics = metrics,
        locationOptIn = locationOptIn,
        locationSource = locationSource,
        applicationScope = backgroundScope
    )

    /** Câmera visível com a permissão [permission] e a opção de localização ligada. */
    private fun CaptureViewModel.withLocation(permission: LocationPermission = LocationPermission.Precise) = apply {
        onCameraVisible(true)
        onLocationPermissionChanged(permission)
        onCameraAction(CaptureAction.ToggleLocation)
    }

    private fun CaptureViewModel.location() = ui.value.camera.location

    private fun TestScope.effects(viewModel: CaptureViewModel): List<CaptureEffect> {
        val collected = mutableListOf<CaptureEffect>()
        backgroundScope.launch(dispatcher) { viewModel.effects.collect { collected += it } }
        return collected
    }

    /** O caso de uso avisa [progress] e termina com [result]. */
    private fun capture(result: CaptureResult, vararg progress: RegistrationProgress) {
        coEvery { captureAndRegister(photo, ROTATION, ADDRESS, any(), any()) } coAnswers {
            val onProgress = arg<(RegistrationProgress) -> Unit>(4)
            progress.forEach(onProgress)
            result
        }
    }

    private fun image(status: RegistrationStatus, recordId: Long? = null, failure: FailureReason? = null) =
        LocalImageEntity(
            localId = LOCAL_ID,
            contentUri = "content://media/external/images/media/42",
            sha256Hex = SHA.hex,
            pHashHex = "fe44819b7ec4c03b",
            origin = ImageOrigin.CAPTURE,
            walletAddress = ADDRESS.lowercase(),
            deviceId = 3,
            status = status,
            txHash = TX,
            recordId = recordId,
            failureReason = failure,
            createdAt = NOW.toEpochMilli()
        )

    private fun CaptureViewModel.stage() = ui.value.progress.shouldNotBeNull().stage

    @Test
    fun `sem carteira pronta não fotografa e avisa`() = runTest(dispatcher) {
        walletState.value = WalletState.Connected(ADDRESS, chainId = 1)
        val viewModel = viewModel()
        val effects = effects(viewModel)

        viewModel.canTakePhoto() shouldBe false

        effects shouldBe listOf(CaptureEffect.Notice(R.string.notice_wallet_not_ready))
    }

    @Test
    fun `localização começa desligada e a foto sai sem ela`() = runTest(dispatcher) {
        capture(CaptureResult.Submitted(LOCAL_ID, TX))
        coEvery { images.getById(LOCAL_ID) } returns image(RegistrationStatus.PENDING)
        val viewModel = viewModel()
        viewModel.onCameraVisible(true)

        viewModel.location() shouldBe LocationStatus.Off
        viewModel.canTakePhoto() shouldBe true
        viewModel.onPhotoTaken(photo, ROTATION, thumbnail)

        coVerify(exactly = 1) { captureAndRegister(photo, ROTATION, ADDRESS, null, any()) }
        locationSource.collectors shouldBe 0
    }

    @Test
    fun `ligar sem permissão mostra a explicação e Continuar pede a permissão`() = runTest(dispatcher) {
        val viewModel = viewModel()
        val effects = effects(viewModel)
        viewModel.onLocationPermissionChanged(LocationPermission.None)

        viewModel.onCameraAction(CaptureAction.ToggleLocation)

        viewModel.ui.value.camera.locationExplanation shouldBe true
        locationOptIn.enabled.value shouldBe false

        viewModel.onCameraAction(CaptureAction.ContinueLocationExplanation)

        viewModel.ui.value.camera.locationExplanation shouldBe false
        effects shouldBe listOf(CaptureEffect.RequestLocationPermission)
    }

    @Test
    fun `Agora não fecha a explicação e a opção continua desligada`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.onLocationPermissionChanged(LocationPermission.None)
        viewModel.onCameraAction(CaptureAction.ToggleLocation)

        viewModel.onCameraAction(CaptureAction.DismissLocationExplanation)

        viewModel.ui.value.camera.locationExplanation shouldBe false
        viewModel.location() shouldBe LocationStatus.Off
    }

    @Test
    fun `permissão concedida liga a opção e procura a localização`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.onCameraVisible(true)
        viewModel.onLocationPermissionChanged(LocationPermission.None)
        viewModel.onCameraAction(CaptureAction.ToggleLocation)

        viewModel.onLocationPermissionResult(LocationPermission.Approximate, PermissionStatus.Granted)

        locationOptIn.enabled.value shouldBe true
        viewModel.location() shouldBe LocationStatus.Searching
        locationSource.collectors shouldBe 1

        locationSource.fixes.value = FIX

        viewModel.location() shouldBe LocationStatus.Ready(FIX.accuracyMeters!!, approximate = true)
    }

    @Test
    fun `permissão negada volta a Off e avisa, com pedir de novo ou abrir as configurações`() = runTest(dispatcher) {
        val viewModel = viewModel()
        val effects = effects(viewModel)
        viewModel.onLocationPermissionChanged(LocationPermission.None)
        viewModel.onCameraAction(CaptureAction.ToggleLocation)

        viewModel.onLocationPermissionResult(LocationPermission.None, PermissionStatus.Denied)

        viewModel.location() shouldBe LocationStatus.Off
        viewModel.ui.value.camera.locationNotice shouldBe PermissionStatus.Denied
        viewModel.onCameraAction(CaptureAction.LocationPermissionAction)

        viewModel.onLocationPermissionResult(LocationPermission.None, PermissionStatus.PermanentlyDenied)
        viewModel.ui.value.camera.locationNotice shouldBe PermissionStatus.PermanentlyDenied
        viewModel.onCameraAction(CaptureAction.LocationPermissionAction)

        effects shouldBe listOf(CaptureEffect.RequestLocationPermission, CaptureEffect.OpenAppSettings)
        locationOptIn.enabled.value shouldBe false
    }

    @Test
    fun `com permissão concedida ligar é imediato, sem explicação`() = runTest(dispatcher) {
        val viewModel = viewModel().withLocation()

        viewModel.ui.value.camera.locationExplanation shouldBe false
        viewModel.location() shouldBe LocationStatus.Searching
    }

    @Test
    fun `sem localização válida o disparador não fotografa`() = runTest(dispatcher) {
        val viewModel = viewModel().withLocation()

        viewModel.canTakePhoto() shouldBe false

        locationSource.enabled.value = false
        viewModel.location() shouldBe LocationStatus.ServiceDisabled
        viewModel.canTakePhoto() shouldBe false

        locationSource.enabled.value = true
        locationSource.fixes.value = FIX.copy(isMock = true)
        viewModel.location() shouldBe LocationStatus.Untrusted
        viewModel.canTakePhoto() shouldBe false
    }

    @Test
    fun `Capturar sem localização desliga a opção sem tirar a foto`() = runTest(dispatcher) {
        val viewModel = viewModel().withLocation()

        viewModel.onCameraAction(CaptureAction.CaptureWithoutLocation)

        locationOptIn.enabled.value shouldBe false
        viewModel.location() shouldBe LocationStatus.Off
        locationSource.collectors shouldBe 0
        coVerify(exactly = 0) { captureAndRegister(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `toque com Ready revalida e passa a localização ao caso de uso`() = runTest(dispatcher) {
        capture(CaptureResult.Submitted(LOCAL_ID, TX))
        coEvery { images.getById(LOCAL_ID) } returns image(RegistrationStatus.PENDING)
        val viewModel = viewModel().withLocation()
        locationSource.fixes.value = FIX
        viewModel.location() shouldBe LocationStatus.Ready(FIX.accuracyMeters!!, approximate = false)

        viewModel.canTakePhoto() shouldBe true
        viewModel.onPhotoTaken(photo, ROTATION, thumbnail)

        coVerify(exactly = 1) { captureAndRegister(photo, ROTATION, ADDRESS, LOCATION, any()) }
    }

    @Test
    fun `localização que envelheceu desde o último estado não tira a foto e volta a procurar`() = runTest(dispatcher) {
        val viewModel = viewModel().withLocation()
        locationSource.fixes.value = FIX
        viewModel.location().shouldBeInstanceOf<LocationStatus.Ready>()

        // 30 s e 1 ns depois da leitura, antes da próxima atualização da tela
        locationSource.now = FIX.elapsedRealtimeNanos + 30_000_000_001

        viewModel.canTakePhoto() shouldBe false
        viewModel.location() shouldBe LocationStatus.Searching
    }

    @Test
    fun `a opção vale para a próxima abertura da câmera, no mesmo processo`() = runTest(dispatcher) {
        viewModel().withLocation()

        val next = viewModel()
        next.onLocationPermissionChanged(LocationPermission.Precise)

        next.location() shouldBe LocationStatus.Searching
    }

    @Test
    fun `só procura a localização com a câmera visível`() = runTest(dispatcher) {
        val viewModel = viewModel().withLocation()
        locationSource.collectors shouldBe 1

        viewModel.onCameraVisible(false)

        locationSource.collectors shouldBe 0
    }

    @Test
    fun `permissão retirada nas configurações desliga a opção`() = runTest(dispatcher) {
        val viewModel = viewModel().withLocation()

        viewModel.onLocationPermissionChanged(LocationPermission.None)

        locationOptIn.enabled.value shouldBe false
        viewModel.location() shouldBe LocationStatus.Off
    }

    @Test
    fun `mede do toque até a foto na galeria, com ou sem localização (SC-004)`() = runTest(dispatcher) {
        coEvery { captureAndRegister(photo, ROTATION, ADDRESS, any(), any()) } coAnswers {
            clock.advance(Duration.ofSeconds(2))
            arg<(RegistrationProgress) -> Unit>(4)(RegistrationProgress.Saved(LOCAL_ID))
            CaptureResult.Failed(LOCAL_ID, FailureReason.REJECTED)
        }
        val viewModel = viewModel()
        viewModel.onCameraVisible(true)

        viewModel.canTakePhoto() shouldBe true
        viewModel.onPhotoTaken(photo, ROTATION, thumbnail)
        viewModel.onProgressAction(RegistrationProgressAction.RetakePhoto)
        viewModel.withLocation()
        locationSource.fixes.value = FIX
        viewModel.canTakePhoto() shouldBe true
        viewModel.onPhotoTaken(photo, ROTATION, thumbnail)

        metrics.records.filter { it.metric == Metric.CAPTURE_TO_SAVED } shouldBe listOf(
            RecordingMetrics.Record(Metric.CAPTURE_TO_SAVED, Duration.ofSeconds(2), "sem_localizacao"),
            RecordingMetrics.Record(Metric.CAPTURE_TO_SAVED, Duration.ofSeconds(2), "com_localizacao")
        )
    }

    @Test
    fun `com a carteira aberta mostra a aprovação com o custo estimado`() = runTest(dispatcher) {
        coEvery { captureAndRegister(photo, ROTATION, ADDRESS, any(), any()) } coAnswers {
            val onProgress = arg<(RegistrationProgress) -> Unit>(4)
            onProgress(RegistrationProgress.Saved(LOCAL_ID))
            onProgress(RegistrationProgress.AwaitingWallet(COST))
            kotlinx.coroutines.awaitCancellation()
        }
        val viewModel = viewModel()

        viewModel.onPhotoTaken(photo, ROTATION, thumbnail)

        viewModel.stage() shouldBe RegistrationStage.AwaitingApproval(BigDecimal("0.0002"))
        viewModel.ui.value.progress?.thumbnail shouldBe thumbnail
    }

    @Test
    fun `enviado fica pendente e agenda o acompanhamento em segundo plano`() = runTest(dispatcher) {
        capture(CaptureResult.Submitted(LOCAL_ID, TX), RegistrationProgress.Saved(LOCAL_ID))
        coEvery { images.getById(LOCAL_ID) } returns image(RegistrationStatus.PENDING)
        val viewModel = viewModel()

        viewModel.onPhotoTaken(photo, ROTATION, thumbnail)

        viewModel.stage() shouldBe RegistrationStage.Pending
        tracked shouldBe 1
    }

    @Test
    fun `vínculo do aparelho aparece antes da aprovação`() = runTest(dispatcher) {
        coEvery { captureAndRegister(photo, ROTATION, ADDRESS, any(), any()) } coAnswers {
            val onProgress = arg<(RegistrationProgress) -> Unit>(4)
            onProgress(RegistrationProgress.Saved(LOCAL_ID))
            onProgress(RegistrationProgress.BindingDevice(newKey = true, cost = COST))
            kotlinx.coroutines.awaitCancellation()
        }
        val viewModel = viewModel()

        viewModel.onPhotoTaken(photo, ROTATION, thumbnail)

        viewModel.stage() shouldBe RegistrationStage.BindingDevice(newKey = true)
    }

    @Test
    fun `verificação da integridade aparece antes do vínculo`() = runTest(dispatcher) {
        coEvery { captureAndRegister(photo, ROTATION, ADDRESS, any(), any()) } coAnswers {
            val onProgress = arg<(RegistrationProgress) -> Unit>(4)
            onProgress(RegistrationProgress.Saved(LOCAL_ID))
            onProgress(RegistrationProgress.VerifyingDevice)
            kotlinx.coroutines.awaitCancellation()
        }
        val viewModel = viewModel()

        viewModel.onPhotoTaken(photo, ROTATION, thumbnail)

        viewModel.stage() shouldBe RegistrationStage.VerifyingDevice
    }

    @Test
    fun `pendente confirma pelo acompanhamento e mostra a data e os detalhes técnicos`() = runTest(dispatcher) {
        capture(CaptureResult.Submitted(LOCAL_ID, TX), RegistrationProgress.Saved(LOCAL_ID))
        coEvery { images.getById(LOCAL_ID) } returnsMany listOf(
            image(RegistrationStatus.PENDING),
            image(RegistrationStatus.CONFIRMED, recordId = 7)
        )
        coEvery { reader.getRecord(7) } returns record(7)
        val viewModel = viewModel()

        viewModel.onPhotoTaken(photo, ROTATION, thumbnail)
        advanceTimeBy(CaptureViewModel.POLL_INTERVAL_MS + 1)

        viewModel.stage() shouldBe RegistrationStage.Confirmed(REGISTERED_AT)
        val technical = viewModel.ui.value.progress.shouldNotBeNull().technical
        technical.first().value shouldBe "#7"
        technical.last().url shouldBe config.transactionUrl(TX)
        coVerify { reconciler.check(any()) }
    }

    @Test
    fun `pendente que falha por prazo mostra a falha`() = runTest(dispatcher) {
        capture(CaptureResult.Submitted(LOCAL_ID, TX))
        coEvery { images.getById(LOCAL_ID) } returns
            image(RegistrationStatus.FAILED, failure = FailureReason.TIMEOUT)
        val viewModel = viewModel()

        viewModel.onPhotoTaken(photo, ROTATION, thumbnail)

        viewModel.stage() shouldBe RegistrationStage.Failed(RegistrationFailure.Timeout)
    }

    @Test
    fun `saldo insuficiente mostra custo e saldo e leva ao faucet`() = runTest(dispatcher) {
        capture(CaptureResult.InsufficientFunds(LOCAL_ID, LOW))
        val viewModel = viewModel()
        val effects = effects(viewModel)

        viewModel.onPhotoTaken(photo, ROTATION, thumbnail)
        viewModel.onProgressAction(RegistrationProgressAction.OpenFaucet)

        viewModel.stage() shouldBe RegistrationStage.InsufficientFunds(BigDecimal("0.0002"), BigDecimal("0.00001"))
        effects shouldBe listOf(CaptureEffect.OpenUrl(config.faucetUrl))
    }

    @Test
    fun `mede da foto tirada até a transação aprovada e enviada (SC-008)`() = runTest(dispatcher) {
        coEvery { captureAndRegister(photo, ROTATION, ADDRESS, any(), any()) } coAnswers {
            // Gravar, conferir e esperar a aprovação na carteira
            clock.advance(Duration.ofSeconds(18))
            CaptureResult.Submitted(LOCAL_ID, TX)
        }
        coEvery { images.getById(LOCAL_ID) } returns image(RegistrationStatus.PENDING)
        val viewModel = viewModel()

        viewModel.onPhotoTaken(photo, ROTATION, thumbnail)

        metrics.records shouldBe
            listOf(RecordingMetrics.Record(Metric.CAPTURE_TO_SUBMITTED, Duration.ofSeconds(18), "Submitted"))
    }

    @Test
    fun `recusa na carteira também é medida, e o reenvio aparece como reenvio`() = runTest(dispatcher) {
        capture(CaptureResult.Failed(LOCAL_ID, FailureReason.REJECTED))
        coEvery { retryRegistration(LOCAL_ID, ADDRESS, any()) } coAnswers {
            clock.advance(Duration.ofSeconds(7))
            CaptureResult.Submitted(LOCAL_ID, TX)
        }
        coEvery { images.getById(LOCAL_ID) } returns image(RegistrationStatus.PENDING)
        val viewModel = viewModel()

        viewModel.onPhotoTaken(photo, ROTATION, thumbnail)
        viewModel.onProgressAction(RegistrationProgressAction.Retry)

        metrics.records shouldBe listOf(
            RecordingMetrics.Record(Metric.CAPTURE_TO_SUBMITTED, Duration.ZERO, "Failed:REJECTED"),
            RecordingMetrics.Record(Metric.CAPTURE_TO_SUBMITTED, Duration.ofSeconds(7), "Submitted:reenvio")
        )
    }

    @Test
    fun `aparelho recusado pelo atestador mostra o motivo, sem Tentar de novo`() = runTest(dispatcher) {
        capture(CaptureResult.NotEligible(LOCAL_ID, NotEligibleReason.MODIFIED), RegistrationProgress.Saved(LOCAL_ID))
        val viewModel = viewModel()

        viewModel.onPhotoTaken(photo, ROTATION, thumbnail)

        viewModel.stage() shouldBe RegistrationStage.DeviceNotEligible(NotEligibleReason.MODIFIED)
        viewModel.stage().canRetry shouldBe false
    }

    @Test
    fun `atestador fora do ar e tentar de novo reenvia a mesma foto`() = runTest(dispatcher) {
        capture(CaptureResult.AttesterUnavailable(LOCAL_ID), RegistrationProgress.Saved(LOCAL_ID))
        coEvery { retryRegistration(LOCAL_ID, ADDRESS, any()) } returns CaptureResult.Submitted(LOCAL_ID, TX)
        coEvery { images.getById(LOCAL_ID) } returns image(RegistrationStatus.PENDING)
        val viewModel = viewModel()

        viewModel.onPhotoTaken(photo, ROTATION, thumbnail)
        viewModel.stage() shouldBe RegistrationStage.Failed(RegistrationFailure.AttesterUnavailable)
        viewModel.onProgressAction(RegistrationProgressAction.Retry)

        viewModel.stage() shouldBe RegistrationStage.Pending
        coVerify(exactly = 1) { captureAndRegister(photo, ROTATION, ADDRESS, any(), any()) }
        coVerify { retryRegistration(LOCAL_ID, ADDRESS, any()) }
    }

    @Test
    fun `recusa na carteira e tentar de novo reenvia com a mesma carteira`() = runTest(dispatcher) {
        capture(CaptureResult.Failed(LOCAL_ID, FailureReason.REJECTED))
        coEvery { retryRegistration(LOCAL_ID, ADDRESS, any()) } returns
            CaptureResult.Submitted(LOCAL_ID, TX)
        coEvery { images.getById(LOCAL_ID) } returns image(RegistrationStatus.PENDING)
        val viewModel = viewModel()

        viewModel.onPhotoTaken(photo, ROTATION, thumbnail)
        viewModel.stage() shouldBe RegistrationStage.Failed(RegistrationFailure.Rejected)
        viewModel.onProgressAction(RegistrationProgressAction.Retry)

        viewModel.stage() shouldBe RegistrationStage.Pending
        coVerify { retryRegistration(LOCAL_ID, ADDRESS, any()) }
    }

    @Test
    fun `tentar de novo com outra conta avisa qual carteira conectar`() = runTest(dispatcher) {
        capture(CaptureResult.Failed(LOCAL_ID, FailureReason.REJECTED))
        coEvery { retryRegistration(LOCAL_ID, OTHER, any()) } returns
            CaptureResult.WrongWallet(LOCAL_ID, ADDRESS.lowercase())
        val viewModel = viewModel()
        val effects = effects(viewModel)
        viewModel.onPhotoTaken(photo, ROTATION, thumbnail)
        walletState.value = WalletState.Connected(OTHER, ChainConfig.SEPOLIA_CHAIN_ID)

        viewModel.onProgressAction(RegistrationProgressAction.Retry)

        viewModel.stage() shouldBe RegistrationStage.Failed(RegistrationFailure.Rejected)
        effects shouldBe listOf(
            CaptureEffect.Notice(R.string.notice_wrong_wallet_retry, AddressFormat.short(ADDRESS.lowercase()))
        )
    }

    @Test
    fun `já registrada leva ao Resultado da verificação do registro`() = runTest(dispatcher) {
        capture(CaptureResult.AlreadyRegistered(recordId = 5))
        val viewModel = viewModel()
        val effects = effects(viewModel)

        viewModel.onPhotoTaken(photo, ROTATION, thumbnail)
        viewModel.onProgressAction(RegistrationProgressAction.ViewRecord(5))

        viewModel.stage() shouldBe RegistrationStage.AlreadyRegistered(5)
        effects shouldBe listOf(CaptureEffect.ViewRecord(5))
    }

    @Test
    fun `troca de conta ou de rede com a carteira aberta avisa`() = runTest(dispatcher) {
        coEvery { captureAndRegister(photo, ROTATION, ADDRESS, any(), any()) } coAnswers {
            arg<(RegistrationProgress) -> Unit>(4)(RegistrationProgress.AwaitingWallet(COST))
            kotlinx.coroutines.awaitCancellation()
        }
        val viewModel = viewModel()
        val effects = effects(viewModel)
        viewModel.onPhotoTaken(photo, ROTATION, thumbnail)

        walletState.value = WalletState.Connected(OTHER, ChainConfig.SEPOLIA_CHAIN_ID)
        walletState.value = WalletState.Connected(ADDRESS, chainId = 1)
        walletState.value = WalletState.Disconnected

        effects shouldBe listOf(
            CaptureEffect.Notice(R.string.notice_wallet_account_changed, AddressFormat.short(ADDRESS)),
            CaptureEffect.Notice(R.string.notice_wallet_network_changed),
            CaptureEffect.Notice(R.string.notice_wallet_disconnected)
        )
    }

    @Test
    fun `falha ao salvar na galeria pede para fotografar de novo`() = runTest(dispatcher) {
        coEvery { captureAndRegister(photo, ROTATION, ADDRESS, any(), any()) } throws IOException("sem espaço")
        val viewModel = viewModel()

        viewModel.onPhotoTaken(photo, ROTATION, thumbnail)

        viewModel.stage() shouldBe RegistrationStage.Failed(RegistrationFailure.SaveFailed)
        viewModel.onProgressAction(RegistrationProgressAction.RetakePhoto)
        viewModel.ui.value.progress.shouldBeNull()
        viewModel.ui.value.camera.camera shouldBe CameraState.Ready
    }

    @Test
    fun `flash alterna e a câmera troca de lente`() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.onCameraAction(CaptureAction.ToggleFlash)
        viewModel.ui.value.camera.flash shouldBe FlashMode.On
        viewModel.onCameraAction(CaptureAction.ToggleFlash)
        viewModel.ui.value.camera.flash shouldBe FlashMode.Auto
        viewModel.onCameraAction(CaptureAction.ToggleFlash)
        viewModel.ui.value.camera.flash shouldBe FlashMode.Off

        viewModel.onCameraAction(CaptureAction.SwitchCamera)
        viewModel.ui.value.lens shouldBe CameraLens.Front
    }

    @Test
    fun `erro da câmera e tentar de novo`() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.onCameraError()
        viewModel.ui.value.camera.camera shouldBe CameraState.Error
        viewModel.onCameraAction(CaptureAction.Retry)
        viewModel.ui.value.camera.camera.shouldBeInstanceOf<CameraState.Ready>()
    }

    private fun record(id: Long) = ImageRecord(
        id = id,
        sha256 = SHA,
        pHash = PHash.fromHex("fe44819b7ec4c03b"),
        parentId = null,
        originalId = id,
        registrant = ADDRESS,
        deviceId = 3,
        signature = ByteArray(64),
        timestamp = REGISTERED_AT,
        operations = ""
    )

    private companion object {
        const val CONTRACT = "0xF2f42B34414936e456c6AC10c4844f456CAD65Ba"
        const val ADDRESS = "0x1234567890AbcdEF1234567890aBcdef12345678"
        const val OTHER = "0xAbCdEf0123456789aBcDeF0123456789AbCdEf01"
        const val TX = "0x3333333333333333333333333333333333333333333333333333333333333333"
        const val LOCAL_ID = 11L
        const val ROTATION = 90
        val CONNECTED = WalletState.Connected(ADDRESS, ChainConfig.SEPOLIA_CHAIN_ID)
        val NOW: Instant = Instant.parse("2026-10-10T18:00:00Z")
        val REGISTERED_AT: Instant = Instant.parse("2026-10-10T18:00:24Z")
        val SHA = Sha256("55824746f88c258e4ef10a10027ba7751e85b67c866f63023bdf90c2207aa527")

        // 200 mil de gás × 1 gwei = 0,0002 SepoliaETH
        val COST = TxCost(BigInteger.valueOf(200_000), BigInteger.valueOf(1_000_000_000), BigInteger.TEN.pow(18))
        val LOW = COST.copy(balance = BigInteger.TEN.pow(13))

        val FIX = LocationFix(
            latitude = -20.757125,
            longitude = -42.874461,
            accuracyMeters = 7.6f,
            elapsedRealtimeNanos = 1_000_000_000_000,
            fixedAt = Instant.parse("2026-10-10T17:59:58Z"),
            isMock = false
        )
        val LOCATION = CaptureLocation(FIX.latitude, FIX.longitude, FIX.accuracyMeters!!, FIX.fixedAt)
    }
}
