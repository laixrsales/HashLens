package br.ufv.hashlens.ui.capture

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FlashAuto
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.NoPhotography
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import br.ufv.hashlens.R
import br.ufv.hashlens.ui.common.PermissionStatus
import br.ufv.hashlens.ui.components.ErrorState
import br.ufv.hashlens.ui.components.MessageState
import br.ufv.hashlens.ui.components.PrimaryButton
import br.ufv.hashlens.ui.components.cornerMarks
import br.ufv.hashlens.ui.preview.SampleData
import br.ufv.hashlens.ui.theme.HashLensTheme

/**
 * Estado da Câmera (ux.md §4.4).
 *
 * @property location estado da localização opcional (030); o disparador só fica habilitado em
 *   [LocationStatus.Off] e [LocationStatus.Ready].
 * @property locationExplanation explicação antes de pedir a permissão de localização (030 FR-004).
 * @property locationNotice permissão de localização negada no último pedido (`Denied` ou
 *   `PermanentlyDenied`): aviso com a ação de pedir de novo ou abrir as configurações.
 */
data class CaptureUiState(
    val camera: CameraState = CameraState.Ready,
    val flash: FlashMode = FlashMode.Off,
    /** Falso em aparelhos com uma câmera só. */
    val canSwitchCamera: Boolean = true,
    val location: LocationStatus = LocationStatus.Off,
    val locationExplanation: Boolean = false,
    val locationNotice: PermissionStatus? = null
) {
    val shutterEnabled: Boolean get() = camera != CameraState.Processing && location.allowsShutter
}

sealed interface CameraState {
    data object Ready : CameraState

    /** Foto tirada: codificando e calculando os identificadores antes do registro. */
    data object Processing : CameraState

    /** Sem permissão; [status] decide entre pedir de novo e abrir as configurações. */
    data class PermissionNeeded(val status: PermissionStatus) : CameraState

    data object Error : CameraState
}

/** Ordem de [CaptureAction.ToggleFlash]: desligado → ligado → automático. */
enum class FlashMode(val icon: ImageVector, @StringRes val description: Int) {
    Off(Icons.Outlined.FlashOff, R.string.flash_off),
    On(Icons.Outlined.FlashOn, R.string.flash_on),
    Auto(Icons.Outlined.FlashAuto, R.string.flash_auto)
}

sealed interface CaptureAction {
    data object TakePhoto : CaptureAction

    data object SwitchCamera : CaptureAction

    data object ToggleFlash : CaptureAction

    data object Close : CaptureAction

    /** Ação da explicação de permissão: pedir de novo ou abrir as configurações. */
    data object PermissionAction : CaptureAction

    data object Retry : CaptureAction

    /** Liga ou desliga "Incluir localização na foto" (030). */
    data object ToggleLocation : CaptureAction

    /** Desliga a opção quando a localização não fica pronta (FR-012); não tira a foto. */
    data object CaptureWithoutLocation : CaptureAction

    /** "Continuar" da explicação: pede a permissão de localização. */
    data object ContinueLocationExplanation : CaptureAction

    /** "Agora não" da explicação: a opção continua desligada. */
    data object DismissLocationExplanation : CaptureAction

    /** Ação do aviso de localização negada: pedir de novo ou abrir as configurações. */
    data object LocationPermissionAction : CaptureAction
}

/**
 * Câmera (ux.md §4.4): visor em tela cheia, sempre escuro, com os controles na zona do polegar.
 * Sem permissão ou com erro, a tela volta ao tema do app, porque não há visor.
 *
 * Com a localização ligada (030 contracts/ui-states.md §1), uma faixa acima do disparador mostra o
 * estado dela, e o disparador só libera com a localização pronta.
 *
 * @param viewfinder visor da câmera (CameraX, ligado em T057), desenhado atrás dos controles.
 */
@Composable
fun CaptureScreen(
    state: CaptureUiState,
    onAction: (CaptureAction) -> Unit,
    modifier: Modifier = Modifier,
    viewfinder: @Composable (Modifier) -> Unit = {}
) {
    when (val camera = state.camera) {
        CameraState.Ready, CameraState.Processing -> {
            Viewfinder(state, onAction, modifier, viewfinder)
            if (state.locationExplanation) LocationExplanationDialog(onAction)
        }
        is CameraState.PermissionNeeded -> ThemedMessage(onAction, modifier) {
            // Não é erro: a pessoa ainda pode permitir. Ícone neutro e ação primária
            val explanation = camera.status.cameraExplanation
            MessageState(
                icon = Icons.Outlined.PhotoCamera,
                iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                title = stringResource(explanation?.title ?: R.string.camera_permission_title),
                message = stringResource(explanation?.message ?: R.string.camera_permission_message)
            ) {
                PrimaryButton(
                    stringResource(explanation?.action ?: R.string.camera_permission_allow),
                    onClick = { onAction(CaptureAction.PermissionAction) }
                )
            }
        }
        CameraState.Error -> ThemedMessage(onAction, modifier) {
            ErrorState(
                icon = Icons.Outlined.NoPhotography,
                title = stringResource(R.string.camera_error_title),
                message = stringResource(R.string.camera_error_message),
                actionLabel = stringResource(R.string.action_try_again),
                onAction = { onAction(CaptureAction.Retry) }
            )
        }
    }
}

@Composable
private fun Viewfinder(
    state: CaptureUiState,
    onAction: (CaptureAction) -> Unit,
    modifier: Modifier,
    viewfinder: @Composable (Modifier) -> Unit
) {
    val camera = HashLensTheme.cameraColors
    val spacing = HashLensTheme.spacing
    val processing = state.camera == CameraState.Processing
    Box(
        modifier
            .fillMaxSize()
            .background(camera.background)
    ) {
        viewfinder(Modifier.fillMaxSize())
        // Processando: o visor escurece para deixar claro que a câmera está ocupada
        if (processing) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(camera.scrim)
            )
        }
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            TopControls(state, processing, onAction)
            // Cantoneiras brancas: "esta é a imagem que será registrada" (direção visual §5)
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = spacing.xl)
                    .cornerMarks(
                        camera.content,
                        HashLensTheme.sizes.cornerMarkStroke,
                        HashLensTheme.sizes.cornerMarkLength
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (processing) ProcessingLabel()
            }
            LocationStrips(state, onAction)
            BottomControls(state, processing, onAction)
        }
    }
}

/** Fechar, a indicação de registro, a localização e o flash, no topo. */
@Composable
private fun TopControls(state: CaptureUiState, processing: Boolean, onAction: (CaptureAction) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        CameraIconButton(Icons.Outlined.Close, stringResource(R.string.action_close)) {
            onAction(CaptureAction.Close)
        }
        // Só o espaço entre os botões: com fonte grande, a etiqueta quebra a linha
        Box(
            Modifier
                .weight(1f)
                .padding(horizontal = HashLensTheme.spacing.sm),
            contentAlignment = Alignment.Center
        ) {
            // Com o disparador bloqueado pela localização, a faixa de baixo explica o que falta
            if (state.location.allowsShutter) RegisterHint()
        }
        LocationToggle(on = state.location != LocationStatus.Off, enabled = !processing) {
            onAction(CaptureAction.ToggleLocation)
        }
        Spacer(Modifier.size(HashLensTheme.spacing.sm))
        CameraIconButton(state.flash.icon, stringResource(state.flash.description), enabled = !processing) {
            onAction(CaptureAction.ToggleFlash)
        }
    }
}

/** Estado da localização ou o aviso de permissão negada, logo acima do disparador. */
@Composable
private fun LocationStrips(state: CaptureUiState, onAction: (CaptureAction) -> Unit) {
    val notice = state.locationNotice?.locationExplanation
    Column(Modifier.padding(bottom = HashLensTheme.spacing.md)) {
        if (notice != null && state.location == LocationStatus.Off) {
            CameraNoticeStrip(
                text = stringResource(notice.message),
                action = stringResource(notice.action),
                onAction = { onAction(CaptureAction.LocationPermissionAction) }
            )
        } else {
            LocationStatusStrip(state.location) { onAction(CaptureAction.CaptureWithoutLocation) }
        }
    }
}

/** Disparador no centro e trocar câmera à direita, na zona do polegar. */
@Composable
private fun BottomControls(state: CaptureUiState, processing: Boolean, onAction: (CaptureAction) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        // Equilibra o botão de trocar câmera, para o disparador ficar no centro
        Spacer(Modifier.size(HashLensTheme.sizes.minTouchTarget))
        Shutter(
            enabled = state.shutterEnabled,
            onClick = { onAction(CaptureAction.TakePhoto) },
            description = stringResource(
                if (state.location.allowsShutter) R.string.action_take_photo else R.string.shutter_waiting_location
            )
        )
        if (state.canSwitchCamera) {
            CameraIconButton(
                Icons.Outlined.Cameraswitch,
                stringResource(R.string.action_switch_camera),
                enabled = !processing
            ) { onAction(CaptureAction.SwitchCamera) }
        } else {
            Spacer(Modifier.size(HashLensTheme.sizes.minTouchTarget))
        }
    }
}

/** Explicação antes do pedido de permissão de localização (030 contracts/ui-states.md §2). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocationExplanationDialog(onAction: (CaptureAction) -> Unit) {
    BasicAlertDialog(onDismissRequest = { onAction(CaptureAction.DismissLocationExplanation) }) {
        LocationExplanationCard(onAction)
    }
}

/** Conteúdo do diálogo, também desenhado pela moldura dos previews ([CaptureSamples.LocationExplanation]). */
@Composable
private fun LocationExplanationCard(onAction: (CaptureAction) -> Unit) {
    val spacing = HashLensTheme.spacing
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(Modifier.padding(spacing.xl), verticalArrangement = Arrangement.spacedBy(spacing.lg)) {
            Text(
                stringResource(R.string.location_explanation_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                stringResource(R.string.location_explanation_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                TextButton(onClick = { onAction(CaptureAction.DismissLocationExplanation) }) {
                    Text(stringResource(R.string.action_not_now))
                }
                TextButton(onClick = { onAction(CaptureAction.ContinueLocationExplanation) }) {
                    Text(stringResource(R.string.action_continue))
                }
            }
        }
    }
}

/** Sem visor: tema do app, com o botão de fechar e a mensagem no centro. */
@Composable
private fun ThemedMessage(onAction: (CaptureAction) -> Unit, modifier: Modifier, content: @Composable () -> Unit) {
    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(HashLensTheme.spacing.lg)
        ) {
            IconButton(onClick = { onAction(CaptureAction.Close) }) {
                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.action_close))
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { content() }
        }
    }
}

/** Visor fictício dos previews: a foto de exemplo no lugar do CameraX. */
@Composable
private fun SampleViewfinder(modifier: Modifier) {
    Image(
        SampleData.Photo.landscape(),
        contentDescription = stringResource(R.string.camera_viewfinder_description),
        contentScale = ContentScale.Crop,
        modifier = modifier
    )
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun CaptureReadyPreview() = HashLensTheme { CaptureSamples.Ready() }

@Preview
@Composable
private fun CaptureProcessingPreview() = HashLensTheme { CaptureSamples.Processing() }

@PreviewLightDark
@Composable
private fun CapturePermissionPreview() = HashLensTheme { CaptureSamples.PermissionDenied() }

@Preview
@Composable
private fun CapturePermissionSettingsPreview() = HashLensTheme { CaptureSamples.PermissionPermanentlyDenied() }

@Preview
@Composable
private fun CaptureErrorPreview() = HashLensTheme { CaptureSamples.Error() }

@PreviewLightDark
@PreviewFontScale
@Composable
private fun CaptureLocationSearchingPreview() = HashLensTheme { CaptureSamples.LocationSearching() }

@PreviewLightDark
@PreviewFontScale
@Composable
private fun CaptureLocationReadyPreview() = HashLensTheme { CaptureSamples.LocationReady() }

@PreviewLightDark
@Composable
private fun CaptureLocationApproximatePreview() = HashLensTheme { CaptureSamples.LocationApproximate() }

@PreviewLightDark
@Composable
private fun CaptureLocationServiceDisabledPreview() = HashLensTheme { CaptureSamples.LocationServiceDisabled() }

@PreviewLightDark
@Composable
private fun CaptureLocationUntrustedPreview() = HashLensTheme { CaptureSamples.LocationUntrusted() }

@PreviewLightDark
@PreviewFontScale
@Composable
private fun CaptureLocationExplanationPreview() = HashLensTheme { CaptureSamples.LocationExplanation() }

@PreviewLightDark
@Composable
private fun CaptureLocationDeniedPreview() = HashLensTheme { CaptureSamples.LocationDenied() }

@Preview
@Composable
private fun CaptureLocationDeniedSettingsPreview() = HashLensTheme { CaptureSamples.LocationPermanentlyDenied() }

/** Estados da Câmera (ux.md §4.4), compartilhados por previews e screenshot tests. */
// Um composable por estado da tela, como os outros *Samples
@Suppress("TooManyFunctions")
object CaptureSamples {
    @Composable
    fun Ready() = CaptureScreen(CaptureUiState(), onAction = {}, viewfinder = { SampleViewfinder(it) })

    @Composable
    fun Processing() = CaptureScreen(
        CaptureUiState(camera = CameraState.Processing, flash = FlashMode.Auto),
        onAction = {},
        viewfinder = { SampleViewfinder(it) }
    )

    @Composable
    fun PermissionDenied() =
        CaptureScreen(CaptureUiState(camera = CameraState.PermissionNeeded(PermissionStatus.Denied)), onAction = {})

    @Composable
    fun PermissionPermanentlyDenied() = CaptureScreen(
        CaptureUiState(camera = CameraState.PermissionNeeded(PermissionStatus.PermanentlyDenied)),
        onAction = {}
    )

    @Composable
    fun Error() = CaptureScreen(CaptureUiState(camera = CameraState.Error), onAction = {})

    @Composable
    fun LocationSearching() = WithLocation(CaptureUiState(location = LocationStatus.Searching))

    @Composable
    fun LocationReady() =
        WithLocation(CaptureUiState(location = LocationStatus.Ready(PRECISE_METERS, approximate = false)))

    @Composable
    fun LocationApproximate() =
        WithLocation(CaptureUiState(location = LocationStatus.Ready(APPROXIMATE_METERS, approximate = true)))

    @Composable
    fun LocationServiceDisabled() = WithLocation(CaptureUiState(location = LocationStatus.ServiceDisabled))

    @Composable
    fun LocationUntrusted() = WithLocation(CaptureUiState(location = LocationStatus.Untrusted))

    @Composable
    fun LocationDenied() = WithLocation(CaptureUiState(locationNotice = PermissionStatus.Denied))

    @Composable
    fun LocationPermanentlyDenied() = WithLocation(CaptureUiState(locationNotice = PermissionStatus.PermanentlyDenied))

    /**
     * Explicação antes da permissão, sobre a câmera. Moldura como a da folha de carteira: o diálogo
     * abre numa janela própria, que o Robolectric não captura.
     */
    @Composable
    fun LocationExplanation() = Box(Modifier.fillMaxSize()) {
        Ready()
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = DIALOG_SCRIM_ALPHA))
                .padding(HashLensTheme.spacing.xl),
            contentAlignment = Alignment.Center
        ) { LocationExplanationCard(onAction = {}) }
    }

    @Composable
    private fun WithLocation(state: CaptureUiState) =
        CaptureScreen(state, onAction = {}, viewfinder = { SampleViewfinder(it) })

    private const val DIALOG_SCRIM_ALPHA = 0.32f
    private const val PRECISE_METERS = 7.6f
    private const val APPROXIMATE_METERS = 1600f
}
