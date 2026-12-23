package pk.fasaldoctor.app.domain.repository

import pk.fasaldoctor.app.domain.model.ModelConfig

/** The on-device model. Implemented with LiteRT in the data layer. */
interface DiseaseClassifier {

    suspend fun config(): ModelConfig

    /** Runs the model on a saved, upright photo and returns raw probabilities in label order. */
    suspend fun classify(imagePath: String): ClassifierOutput
}

class ClassifierOutput(val probabilities: FloatArray, val inferenceMillis: Long)
