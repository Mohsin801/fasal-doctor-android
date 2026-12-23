package pk.fasaldoctor.app.domain.model

/**
 * What the app shows (and says) for one scan.
 * [info] is null only if the content file has no entry for the label.
 * [contentKey] is the content entry used: the label itself, or [WheatRustRule.GENERAL_RUST].
 * [likelyRust] is set for "Wheat rust (likely X)": the short name of the rust rated highest.
 */
data class ScanAdvice(
    val info: DiseaseInfo?,
    val contentKey: String,
    val likelyRust: String? = null,
) {
    val isHealthy: Boolean get() = info?.isHealthy ?: contentKey.endsWith("_healthy")
}
