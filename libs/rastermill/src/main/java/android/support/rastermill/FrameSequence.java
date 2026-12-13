/*
 * FrameSequence / FrameSequenceDrawable shim for Rune.
 *
 * Rune code, not AOSP code. Licensed under the Apache License, Version 2.0.
 *
 * AOSP's messaging app animates GIFs through "rastermill" (frameworks/ex/framesequence),
 * a native JNI decoder (BitmapDecoderJNI.cpp -> libframesequence). Shipping that native
 * library means an NDK build plus a vendored decoder for a feature that the platform can
 * now do itself: android.graphics.ImageDecoder (API 28+) returns an AnimatedImageDrawable
 * for GIF/WebP/APNG.
 *
 * This file keeps the small API surface com.android.messaging already calls
 * (decodeStream, start, stop, destroy, isDestroyed) on top of ImageDecoder, so the call
 * sites stay untouched and no native code is needed.
 */
package android.support.rastermill;

import android.graphics.ImageDecoder;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;

public class FrameSequence {
    private static final String TAG = "FrameSequence";

    private final byte[] mBytes;
    private Drawable mDrawable;

    private FrameSequence(byte[] bytes) {
        mBytes = bytes;
    }

    public static FrameSequence decodeStream(InputStream inputStream) {
        if (inputStream == null) {
            return null;
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16 * 1024];
            int read;
            while ((read = inputStream.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            byte[] bytes = out.toByteArray();
            if (bytes.length == 0) {
                return null;
            }
            return new FrameSequence(bytes);
        } catch (IOException e) {
            Log.w(TAG, "decodeStream failed", e);
            return null;
        }
    }

    public static FrameSequence decodeByteArray(byte[] bytes, int offset, int length) {
        if (bytes == null || length <= 0) {
            return null;
        }
        byte[] copy = new byte[length];
        System.arraycopy(bytes, offset, copy, 0, length);
        return new FrameSequence(copy);
    }

    Drawable decodeDrawable() {
        if (mDrawable == null) {
            try {
                ImageDecoder.Source source =
                        ImageDecoder.createSource(ByteBuffer.wrap(mBytes));
                mDrawable = ImageDecoder.decodeDrawable(source);
            } catch (IOException e) {
                Log.w(TAG, "ImageDecoder could not decode animated image", e);
            }
        }
        return mDrawable;
    }

    public int getWidth() {
        Drawable d = decodeDrawable();
        return d == null ? 0 : d.getIntrinsicWidth();
    }

    public int getHeight() {
        Drawable d = decodeDrawable();
        return d == null ? 0 : d.getIntrinsicHeight();
    }
}
