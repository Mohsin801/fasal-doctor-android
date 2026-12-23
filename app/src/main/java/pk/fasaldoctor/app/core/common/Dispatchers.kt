package pk.fasaldoctor.app.core.common

import javax.inject.Qualifier

/** Disk and network work. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

/** CPU-heavy work such as image preprocessing and model inference. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DefaultDispatcher
