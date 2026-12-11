package br.ufv.hashlens.ui.capture

import br.ufv.hashlens.ui.ScreenshotTest
import org.junit.Test

/** T055: Câmera em todos os estados de ux.md §4.4; 030/T018: estados da localização (ui-states.md §1 e §2). */
class CaptureScreenshotTest : ScreenshotTest() {
    @Test
    fun ready() = screenSnapshot("Captura_pronta") { CaptureSamples.Ready() }

    @Test
    fun processing() = screenSnapshot("Captura_processando") { CaptureSamples.Processing() }

    @Test
    fun permissionDenied() = screenSnapshot("Captura_sem_permissao") { CaptureSamples.PermissionDenied() }

    @Test
    fun permissionPermanentlyDenied() =
        screenSnapshot("Captura_sem_permissao_configuracoes") { CaptureSamples.PermissionPermanentlyDenied() }

    @Test
    fun error() = screenSnapshot("Captura_erro") { CaptureSamples.Error() }

    @Test
    fun locationSearching() = screenSnapshot("Captura_localizacao_procurando") { CaptureSamples.LocationSearching() }

    @Test
    fun locationReady() = screenSnapshot("Captura_localizacao_pronta") { CaptureSamples.LocationReady() }

    @Test
    fun locationApproximate() =
        screenSnapshot("Captura_localizacao_aproximada") { CaptureSamples.LocationApproximate() }

    @Test
    fun locationServiceDisabled() =
        screenSnapshot("Captura_localizacao_desligada") { CaptureSamples.LocationServiceDisabled() }

    @Test
    fun locationUntrusted() = screenSnapshot("Captura_localizacao_simulada") { CaptureSamples.LocationUntrusted() }

    @Test
    fun locationExplanation() =
        screenSnapshot("Captura_localizacao_explicacao") { CaptureSamples.LocationExplanation() }

    @Test
    fun locationDenied() = screenSnapshot("Captura_localizacao_negada") { CaptureSamples.LocationDenied() }

    @Test
    fun locationPermanentlyDenied() =
        screenSnapshot("Captura_localizacao_negada_configuracoes") { CaptureSamples.LocationPermanentlyDenied() }
}
