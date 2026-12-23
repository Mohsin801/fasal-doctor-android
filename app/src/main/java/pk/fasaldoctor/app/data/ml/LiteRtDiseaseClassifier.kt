package pk.fasaldoctor.app.data.ml

import android.content.Context
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter
import pk.fasaldoctor.app.core.common.DefaultDispatcher
import pk.fasaldoctor.app.domain.model.ModelConfig
import pk.fasaldoctor.app.domain.repository.ClassifierOutput
import pk.fasaldoctor.app.domain.repository.DiseaseClassifier
import java.io.FileInputStream
import java.io.IOException
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runs assets/fasal_model.tflite with LiteRT on the CPU, off the main thread.
 * The interpreter is created on first use and reused; a mutex keeps it single-threaded.
 */
@Singleton
class LiteRtDiseaseClassifier @Inject constructor(
    @ApplicationContext private val context: Context,
    @DefaultDispatcher private val dispatcher: CoroutineDispatcher,
) : DiseaseClassifier {

    private val mutex = Mutex()
    private var cachedConfig: ModelConfig? = null
    private var interpreter: Interpreter? = null

    override suspend fun config(): ModelConfig = withContext(dispatcher) {
        mutex.withLock { configLocked() }
    }

    override suspend fun classify(imagePath: String): ClassifierOutput = withContext(dispatcher) {
        mutex.withLock {
            val config = configLocked()
            val model = interpreterLocked(config)

            val bitmap = BitmapFactory.decodeFile(imagePath) ?: throw IOException("Cannot read $imagePath")
            val input = ImagePreprocessor.toModelInput(bitmap, config.inputSize)
            bitmap.recycle()

            val output = Array(1) { FloatArray(config.labels.size) }
            val start = SystemClock.elapsedRealtime()
            model.run(input, output)
            val elapsed = SystemClock.elapsedRealtime() - start

            Log.i(TAG, "Inference took $elapsed ms; output=${output[0].joinToString(limit = 7)}")
            ClassifierOutput(output[0], elapsed)
        }
    }

    private fun configLocked(): ModelConfig = cachedConfig ?: run {
        val meta = context.assets.open(META_FILE).bufferedReader().use { it.readText() }
        val labels = context.assets.open(LABELS_FILE).bufferedReader().use { it.readText() }
        ModelMetadataParser.parse(meta, labels).also { cachedConfig = it }
    }

    private fun interpreterLocked(config: ModelConfig): Interpreter = interpreter ?: run {
        val options = Interpreter.Options().setNumThreads(NUM_THREADS)
        Interpreter(loadModelFile(), options).also { created ->
            val outputShape = created.getOutputTensor(0).shape()
            check(outputShape.last() == config.labels.size) {
                "Model outputs ${outputShape.contentToString()} but there are ${config.labels.size} labels"
            }
            interpreter = created
        }
    }

    private fun loadModelFile(): MappedByteBuffer =
        context.assets.openFd(MODEL_FILE).use { fd ->
            FileInputStream(fd.fileDescriptor).use { stream ->
                stream.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
            }
        }

    private companion object {
        const val TAG = "FasalClassifier"
        const val MODEL_FILE = "fasal_model.tflite"
        const val LABELS_FILE = "labels.txt"
        const val META_FILE = "model_meta.json"
        const val NUM_THREADS = 4
    }
}
