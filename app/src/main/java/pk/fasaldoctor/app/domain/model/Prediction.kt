package pk.fasaldoctor.app.domain.model

/** One class and its probability (0..1). [labelKey] is a line of labels.txt, e.g. "wheat_brown_rust". */
data class Prediction(val labelKey: String, val probability: Float)
