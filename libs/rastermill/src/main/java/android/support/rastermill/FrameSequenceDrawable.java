/*
 * FrameSequenceDrawable shim for Rune. Rune code, Apache License 2.0.
 * See FrameSequence.java in this package for why this exists instead of AOSP's
 * native rastermill decoder.
 */
package android.support.rastermill;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.PixelFormat;

public class FrameSequenceDrawable extends Drawable implements Drawable.Callback {

    private final FrameSequence mFrameSequence;
    private final Drawable mDelegate;
    private boolean mDestroyed;
    private int mAlpha = 255;
    private ColorFilter mColorFilter;

    public FrameSequenceDrawable(FrameSequence frameSequence) {
        mFrameSequence = frameSequence;
        mDelegate = frameSequence == null ? null : frameSequence.decodeDrawable();
        if (mDelegate != null) {
            mDelegate.setCallback(this);
        }
    }

    public void start() {
        if (mDelegate instanceof AnimatedImageDrawable) {
            ((AnimatedImageDrawable) mDelegate).start();
        }
    }

    public void stop() {
        if (mDelegate instanceof AnimatedImageDrawable) {
            ((AnimatedImageDrawable) mDelegate).stop();
        }
    }

    public void destroy() {
        stop();
        mDestroyed = true;
        if (mDelegate != null) {
            mDelegate.setCallback(null);
        }
    }

    public boolean isDestroyed() {
        return mDestroyed;
    }

    public FrameSequence getFrameSequence() {
        return mFrameSequence;
    }

    public void setLoopCount(int loopCount) {
        if (mDelegate instanceof AnimatedImageDrawable && loopCount >= 0) {
            ((AnimatedImageDrawable) mDelegate).setRepeatCount(loopCount);
        }
    }

    @Override
    public void draw(Canvas canvas) {
        if (mDestroyed || mDelegate == null) {
            return;
        }
        mDelegate.setAlpha(mAlpha);
        mDelegate.setColorFilter(mColorFilter);
        mDelegate.draw(canvas);
    }

    @Override
    public void setBounds(int left, int top, int right, int bottom) {
        super.setBounds(left, top, right, bottom);
        if (mDelegate != null) {
            mDelegate.setBounds(left, top, right, bottom);
        }
    }

    @Override
    public void setAlpha(int alpha) {
        mAlpha = alpha;
        if (mDelegate != null) {
            mDelegate.setAlpha(alpha);
        }
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        mColorFilter = colorFilter;
        if (mDelegate != null) {
            mDelegate.setColorFilter(colorFilter);
        }
        invalidateSelf();
    }

    @Override
    public int getIntrinsicWidth() {
        return mDelegate == null ? 0 : mDelegate.getIntrinsicWidth();
    }

    @Override
    public int getIntrinsicHeight() {
        return mDelegate == null ? 0 : mDelegate.getIntrinsicHeight();
    }

    @Override
    public int getOpacity() {
        return mDelegate == null ? PixelFormat.TRANSPARENT : mDelegate.getOpacity();
    }

    @Override
    public boolean isStateful() {
        return mDelegate != null && mDelegate.isStateful();
    }

    @Override
    protected boolean onStateChange(int[] state) {
        return mDelegate != null && mDelegate.setState(state);
    }

    @Override
    public void invalidateDrawable(Drawable who) {
        invalidateSelf();
    }

    @Override
    public void scheduleDrawable(Drawable who, Runnable what, long when) {
        scheduleSelf(what, when);
    }

    @Override
    public void unscheduleDrawable(Drawable who, Runnable what) {
        unscheduleSelf(what);
    }
}
