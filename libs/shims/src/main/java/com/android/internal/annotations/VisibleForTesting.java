/*
 * Rune bridging shim (not AOSP code).
 *
 * AOSP's internal annotation lives in frameworks/base/core/java/com/android/internal/annotations
 * and is not part of the public Android SDK. Rune re-implements the tiny annotation so that
 * AOSP-derived libraries (com.android.vcard) compile outside a platform build.
 *
 * Licensed under the Apache License, Version 2.0.
 */
package com.android.internal.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Retention(RetentionPolicy.CLASS)
@Target({ElementType.METHOD, ElementType.CONSTRUCTOR, ElementType.FIELD, ElementType.TYPE})
public @interface VisibleForTesting {
}
