package com.jacob.answerassistant.session.di

import javax.inject.Qualifier

/**
 * Qualifies the application-scoped [kotlinx.coroutines.CoroutineScope] used for
 * session work, so it cannot collide with any other scope binding.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope
