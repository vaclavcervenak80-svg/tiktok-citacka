package sk.tiktoklive.reader2026.state

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import sk.tiktoklive.reader2026.model.UiState

/**
 * Vrstva STATE: jediný zdroj pravdy o stave obrazovky.
 * ViewModel mení stav len cez [update], UI ho len číta.
 */
class ReaderStateStore(initial: UiState = UiState()) {
    private val _state = MutableStateFlow(initial)
    val state: StateFlow<UiState> = _state.asStateFlow()
    val value: UiState get() = _state.value

    fun update(transform: (UiState) -> UiState) = _state.update(transform)
}
