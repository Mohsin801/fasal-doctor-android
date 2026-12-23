package pk.fasaldoctor.app.presentation.common

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import pk.fasaldoctor.app.domain.model.AppLanguage
import pk.fasaldoctor.app.domain.model.Scan
import pk.fasaldoctor.app.domain.model.ScanAdvice
import pk.fasaldoctor.app.domain.usecase.GetScanAdviceUseCase

/** A scan with the content to show for it (title, healthy or not), for History and Home lists. */
data class ScanListItem(val scan: Scan, val advice: ScanAdvice)

fun Flow<List<Scan>>.toListItems(getAdvice: GetScanAdviceUseCase, language: AppLanguage): Flow<List<ScanListItem>> =
    map { scans -> scans.map { ScanListItem(it, getAdvice(it, language)) } }
