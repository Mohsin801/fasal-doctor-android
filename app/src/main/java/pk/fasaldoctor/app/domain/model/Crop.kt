package pk.fasaldoctor.app.domain.model

/** Crops the model knows. [key] matches the crop names in model_meta.json and the label prefixes. */
enum class Crop(val key: String) {
    WHEAT("wheat"),
    COTTON("cotton");

    companion object {
        val DEFAULT = WHEAT

        fun fromKey(key: String?): Crop? = entries.firstOrNull { it.key == key }
    }
}
