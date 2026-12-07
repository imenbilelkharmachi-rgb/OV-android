package com.ovigest.feature.lambing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.domain.model.Kindling
import com.ovigest.core.domain.repository.DashboardDomainRepository
import com.ovigest.core.domain.repository.FlockRepository
import com.ovigest.core.domain.repository.ReproductionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class LambingListUiState(
    val kindlings: List<Kindling> = emptyList(),
    val codes: Map<String, String> = emptyMap(),
    val filter: LambingFilter = LambingFilter(),
    val kpis: LambingKpis = LambingKpis(),
    val sires: List<SirePerformance> = emptyList(),
    val mothers: List<Pair<String, String>> = emptyList(),
    val fathers: List<Pair<String, String>> = emptyList(),
    val totalKindlings: Int = 0,
)

/**
 * LOT 3 — liste des agnelages : filtres (période, mère, bélier, issue), indicateurs de la
 * sélection et performance par bélier. Les agneaux sont lus via DashboardDomainRepository
 * (lecture globale existante, SANS limite : aucune troncature des statistiques).
 * Filtre par défaut = toutes périodes : le comportement historique de la liste est préservé.
 */
@HiltViewModel
class LambingListViewModel @Inject constructor(
    repository: ReproductionRepository,
    domainRepository: DashboardDomainRepository,
    flockRepository: FlockRepository,
    private val clock: AppClock,
) : ViewModel() {

    private val filter = MutableStateFlow(LambingFilter())

    val state: StateFlow<LambingListUiState> = combine(
        repository.observeKindlings(),
        domainRepository.observeAllLambs(),
        flockRepository.observePedigreeLinks(),
        filter,
    ) { kindlings, lambs, links, current ->
        val today = LocalDate.ofInstant(clock.now(), ZoneId.systemDefault())
        val codes = links.associate { it.id to it.code }
        val byKindling = LambingAnalytics.groupLambs(lambs)
        val visible = LambingAnalytics.applyFilter(kindlings, byKindling, current, today)
        LambingListUiState(
            kindlings = visible,
            codes = codes,
            filter = current,
            kpis = LambingAnalytics.summarize(visible, byKindling),
            sires = LambingAnalytics.sirePerformance(visible, byKindling),
            mothers = kindlings.filter { it.deletedAt == null }
                .map { it.motherId }.distinct().map { it to (codes[it] ?: it) },
            fathers = kindlings.filter { it.deletedAt == null }
                .mapNotNull { it.fatherId }.distinct().map { it to (codes[it] ?: it) },
            totalKindlings = kindlings.count { it.deletedAt == null },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LambingListUiState())

    fun setPeriod(period: LambingPeriod) = filter.update { it.copy(period = period) }
    fun setMother(id: String?) = filter.update { it.copy(motherId = id) }
    fun setFather(id: String?) = filter.update { it.copy(fatherId = id) }
    fun setIssue(issue: LambingIssueFilter) = filter.update { it.copy(issue = issue) }
    fun clearFilters() { filter.value = LambingFilter() }
}