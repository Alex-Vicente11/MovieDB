package com.alexvicente.moviedb.features.popular_movies.presentation.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alexvicente.moviedb.features.popular_movies.domain.usecase.GetPopularMoviesUseCase
import com.alexvicente.moviedb.core.data.util.Resource
import com.alexvicente.moviedb.core.domain.model.Movie
import com.alexvicente.moviedb.features.popular_movies.presentation.MainUiState
import com.alexvicente.moviedb.features.search.domain.usecase.SearchMoviesUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    private val searchMoviesUseCase: SearchMoviesUseCase,
    private val getPopularMoviesUseCase: GetPopularMoviesUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow<MainUiState>(MainUiState.Idle)
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    // Última carga pedida: es la que repite retry()
    private var lastRequest: LoadRequest = LoadRequest.Popular

    fun searchMovies(query: String) = load(LoadRequest.Search(query))

    fun getPopularMovies() = load(LoadRequest.Popular)

    /**
     * Repite la última carga (Populares o la búsqueda). Solo actúa si esa carga falló: en cualquier
     * otro estado se ignora. Pasa a Loading de inmediato, así un doble toque no lanza dos cargas.
     */
    fun retry() {
        if (_uiState.value !is MainUiState.Error) return
        _uiState.value = MainUiState.Loading
        load(lastRequest)
    }

    private fun load(request: LoadRequest) {
        lastRequest = request
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            moviesFor(request).collect { resource ->
                _uiState.value = when (resource) {
                    is Resource.Loading -> MainUiState.Loading
                    is Resource.Success -> successState(request, resource.data)
                    is Resource.Error -> MainUiState.Error(resource.message)
                }
            }
        }
    }

    private fun moviesFor(request: LoadRequest): Flow<Resource<List<Movie>>> = when (request) {
        is LoadRequest.Popular -> getPopularMoviesUseCase()
        is LoadRequest.Search -> searchMoviesUseCase(request.query)
    }

    // Solo una búsqueda sin resultados muestra Empty
    private fun successState(request: LoadRequest, movies: List<Movie>): MainUiState =
        if (request is LoadRequest.Search && movies.isEmpty()) {
            MainUiState.Empty
        } else {
            MainUiState.Success(movies)
        }

    private sealed interface LoadRequest {
        data object Popular : LoadRequest
        data class Search(val query: String) : LoadRequest
    }
}