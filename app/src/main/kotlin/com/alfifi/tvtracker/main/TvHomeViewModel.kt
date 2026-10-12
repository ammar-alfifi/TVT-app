package com.alfifi.tvtracker.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.base.Failure
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.repository.MediaRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TvHomeViewModel @Inject constructor(
    private val mediaRepository: MediaRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        _uiState.value = HomeUiState.Loading
        viewModelScope.launch {
            _uiState.value = try {
                val movies = mediaRepository.trendingMovies(refresh = false)
                val series = mediaRepository.trendingSeries(refresh = false)
                if (movies.isEmpty() && series.isEmpty()) {
                    HomeUiState.Error("لا توجد نتائج لعرضها")
                } else {
                    HomeUiState.Success(movies, series)
                }
            } catch (failure: Failure) {
                HomeUiState.Error(failure.msg ?: "تعذّر تحميل المحتوى")
            } catch (e: IllegalStateException) {
                HomeUiState.Error(e.message ?: "خطأ غير متوقع")
            }
        }
    }
}

sealed interface HomeUiState {
    data object Loading : HomeUiState

    data class Success(
        val trendingMovies: List<MediaSummary>,
        val trendingSeries: List<MediaSummary>,
    ) : HomeUiState

    data class Error(val message: String) : HomeUiState
}
