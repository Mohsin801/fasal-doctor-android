package pk.fasaldoctor.app.domain.model

/** Display content for one label, in one language (assets/diseases_ur.json / diseases_en.json). */
data class DiseaseInfo(
    val labelKey: String,
    val name: String,
    /** Short name used inside "Wheat rust (likely …)", e.g. "yellow rust"; defaults to [name]. */
    val shortName: String,
    /** Scientific or other common name, e.g. "Puccinia triticina". */
    val otherName: String,
    val isHealthy: Boolean,
    val summary: String,
    val symptoms: List<String>,
    val treatment: List<String>,
    val prevention: List<String>,
)
