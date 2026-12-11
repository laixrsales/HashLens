package br.ufv.hashlens.ui.capture

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.ufv.hashlens.ui.common.PermissionStatus
import br.ufv.hashlens.ui.theme.HashLensTheme
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 030/T021: localização na câmera sem estado (contracts/ui-states.md §1 e §2): alternância, faixa
 * de cada [LocationStatus], disparador bloqueado sem localização válida, ações e descrições de
 * acessibilidade. Textos literais em pt-BR.
 */
@RunWith(AndroidJUnit4::class)
class CaptureLocationScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val actions = mutableListOf<CaptureAction>()

    private fun show(state: CaptureUiState) = compose.setContent {
        HashLensTheme { CaptureScreen(state, onAction = { actions += it }) }
    }

    @Test
    fun opcaoComecaDesligadaEODisparadorFotografa() {
        show(CaptureUiState())

        compose.onNodeWithContentDescription(
            "Incluir localização na foto: desligado"
        ).assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Fotografar").assertIsEnabled()
        compose.onNodeWithText("A foto será registrada").assertIsDisplayed()
        actions shouldBe listOf(CaptureAction.ToggleLocation)
    }

    @Test
    fun procurandoBloqueiaODisparadorEOfereceCapturarSemLocalizacao() {
        show(CaptureUiState(location = LocationStatus.Searching))

        compose.onNodeWithContentDescription("Incluir localização na foto: ligado").assertIsDisplayed()
        compose.onNodeWithText("Procurando sua localização…").assertIsDisplayed()
        compose.onNodeWithContentDescription("Aguardando localização").assertIsNotEnabled()
        compose.onNodeWithText("Capturar sem localização").performClick()
        actions shouldBe listOf(CaptureAction.CaptureWithoutLocation)
    }

    @Test
    fun prontaLiberaODisparador() {
        show(CaptureUiState(location = LocationStatus.Ready(7.6f, approximate = false)))

        compose.onNodeWithText("Localização pronta (± 8 m)").assertIsDisplayed()
        compose.onNodeWithContentDescription("Fotografar").assertIsEnabled().performClick()
        compose.onNodeWithText("Capturar sem localização").assertDoesNotExist()
        actions shouldBe listOf(CaptureAction.TakePhoto)
    }

    @Test
    fun aproximadaMostraAPrecisaoEmKm() {
        show(CaptureUiState(location = LocationStatus.Ready(1600f, approximate = true)))

        compose.onNodeWithText("Localização aproximada (± 1,6 km)").assertIsDisplayed()
        compose.onNodeWithContentDescription("Fotografar").assertIsEnabled()
    }

    @Test
    fun servicoDesligadoBloqueiaODisparador() {
        show(CaptureUiState(location = LocationStatus.ServiceDisabled))
        compose.onNodeWithText("A localização do aparelho está desligada.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Aguardando localização").assertIsNotEnabled()
        compose.onNodeWithText("Capturar sem localização").assertIsDisplayed()
    }

    @Test
    fun simuladaBloqueiaODisparador() {
        show(CaptureUiState(location = LocationStatus.Untrusted))

        compose.onNodeWithText("A localização deste aparelho não é confiável (localização simulada).")
            .assertIsDisplayed()
        compose.onNodeWithContentDescription("Aguardando localização").assertIsNotEnabled()
    }

    @Test
    fun explicacaoContinuaOuAgoraNao() {
        show(CaptureUiState(locationExplanation = true))

        compose.onNodeWithText("Incluir a localização na foto?").assertIsDisplayed()
        compose.onNodeWithText("Agora não").performClick()
        compose.onNodeWithText("Continuar").performClick()
        actions shouldBe listOf(CaptureAction.DismissLocationExplanation, CaptureAction.ContinueLocationExplanation)
    }

    @Test
    fun permissaoNegadaOferecePermitirOuAbrirConfiguracoes() {
        show(CaptureUiState(locationNotice = PermissionStatus.Denied))
        compose.onNodeWithText("Para incluir a localização, permita o acesso à localização.").assertIsDisplayed()
        compose.onNodeWithText("Permitir").performClick()
        actions shouldBe listOf(CaptureAction.LocationPermissionAction)
    }

    @Test
    fun permissaoNegadaDeVezAbreConfiguracoes() {
        show(CaptureUiState(locationNotice = PermissionStatus.PermanentlyDenied))

        compose.onNodeWithText("Abrir configurações").performClick()
        actions shouldBe listOf(CaptureAction.LocationPermissionAction)
    }
}
