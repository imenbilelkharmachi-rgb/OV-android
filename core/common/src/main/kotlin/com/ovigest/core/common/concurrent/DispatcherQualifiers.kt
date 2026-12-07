package com.ovigest.core.common.concurrent

import javax.inject.Qualifier

/** Qualifiers Hilt : dispatchers et scope applicatif injectables (module fourni par core/database). */
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class IoDispatcher
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class DefaultDispatcher
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class ApplicationScope