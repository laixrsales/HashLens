package br.ufv.hashlens.ui.verify

import br.ufv.hashlens.ui.common.LocationFormat
import io.kotest.matchers.shouldBe
import java.util.Locale
import org.junit.jupiter.api.Test

/**
 * Formatação da localização (030 contracts/exif-location.md §5).
 *
 * Parte da 030/T024 antecipada na US1, porque a câmera mostra a precisão ("Localização pronta
 * (± 8 m)"); coordenadas e URI `geo:` entram na US2.
 */
class LocationFormatTest {
    @Test
    fun `precisão em metros inteiros, arredondada para cima`() {
        LocationFormat.accuracy(8.4f, PT_BR) shouldBe "± 9 m"
        LocationFormat.accuracy(8f, PT_BR) shouldBe "± 8 m"
        LocationFormat.accuracy(4.3f, PT_BR) shouldBe "± 5 m"
        LocationFormat.accuracy(0.2f, PT_BR) shouldBe "± 1 m"
        LocationFormat.accuracy(1000f, PT_BR) shouldBe "± 1000 m"
    }

    @Test
    fun `acima de 1000 m em km com 1 casa, arredondada para cima, no separador do idioma`() {
        LocationFormat.accuracy(1600f, PT_BR) shouldBe "± 1,6 km"
        LocationFormat.accuracy(1601f, PT_BR) shouldBe "± 1,7 km"
        LocationFormat.accuracy(1000.5f, PT_BR) shouldBe "± 1,1 km"
        LocationFormat.accuracy(1600f, Locale.US) shouldBe "± 1.6 km"
        LocationFormat.accuracy(12_000f, PT_BR) shouldBe "± 12,0 km"
    }

    private companion object {
        val PT_BR: Locale = Locale.forLanguageTag("pt-BR")
    }
}
