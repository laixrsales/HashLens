package br.ufv.hashlens.data.location

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Escolha de incluir a localização nas fotos (030 data-model §5, FR-002 e FR-003).
 *
 * Começa desligada e fica só na memória: sobrevive à navegação entre telas e volta a desligada
 * quando o processo do app é encerrado. Não é persistida de propósito (privacidade por padrão).
 */
@Singleton
class LocationOptIn @Inject constructor() {
    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    fun set(enabled: Boolean) {
        _enabled.value = enabled
    }
}
