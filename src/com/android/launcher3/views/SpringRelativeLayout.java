/*
 * Copyright (C) 2018 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.launcher3.views;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.widget.EdgeEffect;
import android.widget.RelativeLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.RecyclerView.EdgeEffectFactory;

import com.android.launcher3.Utilities;

import app.lawnchair.anim.PixelAllAppsMotionHelper;

/**
 * View group to allow rendering overscroll effect in a child at the parent level
 */
public class SpringRelativeLayout extends RelativeLayout {

    private static final float OVERSCROLL_MAX_FRACTION = 0.085f;

    // fixed edge at the time force is applied
    private final EdgeEffect mEdgeGlowTop;
    private final EdgeEffect mEdgeGlowBottom;

    private float mOverscrollShiftPx = 0f;
    private float mOverscrollPullAccumPx = 0f;
    private ValueAnimator mOverscrollAnimator;

    private final ValueAnimator.AnimatorUpdateListener mOverscrollUpdateListener = anim -> {
        mOverscrollShiftPx = (Float) anim.getAnimatedValue();
        invalidate();
    };

    private final AnimatorListenerAdapter mOverscrollEndListener = new AnimatorListenerAdapter() {
        @Override
        public void onAnimationEnd(Animator animation) {
            mOverscrollShiftPx = 0f;
            mOverscrollPullAccumPx = 0f;
            invalidate();
        }
    };

    public SpringRelativeLayout(Context context) {
        this(context, null);
    }

    public SpringRelativeLayout(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public SpringRelativeLayout(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        if (Utilities.ATLEAST_S) {
            mEdgeGlowTop = new EdgeEffect(context, attrs);
            mEdgeGlowBottom = new EdgeEffect(context, attrs);
        } else {
            mEdgeGlowTop = new EdgeEffect(context);
            mEdgeGlowBottom = new EdgeEffect(context);
        }
        setWillNotDraw(false);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (mOverscrollAnimator != null) {
            mOverscrollAnimator.cancel();
        }
        mOverscrollShiftPx = 0f;
        mOverscrollPullAccumPx = 0f;
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (mOverscrollShiftPx != 0f) {
            int save = canvas.save();
            canvas.translate(0f, mOverscrollShiftPx);
            super.dispatchDraw(canvas);
            canvas.restoreToCount(save);
        } else {
            super.dispatchDraw(canvas);
        }
    }

    @Override
    public void draw(Canvas canvas) {
        super.draw(canvas);
        if (!Utilities.ATLEAST_S && PixelAllAppsMotionHelper.isSpringSettleEnabled()) {
            return;
        }
        if (!mEdgeGlowTop.isFinished()) {
            final int restoreCount = canvas.save();
            canvas.translate(0, 0);
            mEdgeGlowTop.setSize(getWidth(), getHeight());
            if (mEdgeGlowTop.draw(canvas)) {
                postInvalidateOnAnimation();
            }
            canvas.restoreToCount(restoreCount);
        }
        if (!mEdgeGlowBottom.isFinished()) {
            final int restoreCount = canvas.save();
            final int width = getWidth();
            final int height = getHeight();
            canvas.translate(-width, height);
            canvas.rotate(180, width, 0);
            mEdgeGlowBottom.setSize(width, height);
            if (mEdgeGlowBottom.draw(canvas)) {
                postInvalidateOnAnimation();
            }
            canvas.restoreToCount(restoreCount);
        }
    }

    private boolean useLegacySpringOverscroll() {
        return !Utilities.ATLEAST_S && PixelAllAppsMotionHelper.isSpringSettleEnabled();
    }

    private void applyPullImpulse(float signedDeltaFraction) {
        int h = getHeight();
        if (h <= 0) return;
        if (mOverscrollAnimator != null && mOverscrollAnimator.isRunning()) {
            mOverscrollAnimator.cancel();
        }
        float maxOffset = h * OVERSCROLL_MAX_FRACTION;
        mOverscrollPullAccumPx += signedDeltaFraction * h * 0.45f;
        mOverscrollShiftPx = PixelAllAppsMotionHelper.computeDampedPullOffsetPx(
                mOverscrollPullAccumPx, maxOffset);
        invalidate();
    }

    private void releaseSpringOverscroll() {
        if (mOverscrollShiftPx == 0f) {
            mOverscrollPullAccumPx = 0f;
            return;
        }
        mOverscrollPullAccumPx = 0f;
        mOverscrollAnimator = PixelAllAppsMotionHelper.createOverscrollSettleAnimator(
                mOverscrollAnimator,
                mOverscrollShiftPx,
                mOverscrollUpdateListener,
                mOverscrollEndListener);
        mOverscrollAnimator.start();
    }

    /**
     * Absorbs the velocity as a result for swipe-up fling
     */
    protected void absorbSwipeUpVelocity(int velocity) {
        if (useLegacySpringOverscroll()) {
            int h = getHeight();
            if (h > 0) {
                float impulse = -Math.min(h * 0.055f, Math.abs(velocity) * 0.008f);
                mOverscrollShiftPx = impulse;
                releaseSpringOverscroll();
            }
            return;
        }
        mEdgeGlowBottom.onAbsorb(velocity);
        invalidate();
    }

    protected void absorbPullDeltaDistance(float deltaDistance, float displacement) {
        if (useLegacySpringOverscroll()) {
            applyPullImpulse(-deltaDistance);
            return;
        }
        mEdgeGlowBottom.onPull(deltaDistance, displacement);
        invalidate();
    }

    public void onRelease() {
        if (useLegacySpringOverscroll()) {
            releaseSpringOverscroll();
            return;
        }
        mEdgeGlowBottom.onRelease();
    }

    public EdgeEffectFactory createEdgeEffectFactory() {
        return new ProxyEdgeEffectFactory();
    }

    private class ProxyEdgeEffectFactory extends EdgeEffectFactory {

        @NonNull @Override
        protected EdgeEffect createEdgeEffect(RecyclerView view, int direction) {
            if (direction == DIRECTION_TOP) {
                return new EdgeEffectProxy(getContext(), mEdgeGlowTop, 1f);
            } else if (direction == DIRECTION_BOTTOM && !Utilities.ATLEAST_S) {
                return new EdgeEffectProxy(getContext(), mEdgeGlowBottom, -1f);
            }
            return super.createEdgeEffect(view, direction);
        }
    }

    private class EdgeEffectProxy extends EdgeEffect {

        private final EdgeEffect mParent;
        private final float mDirectionSign;

        EdgeEffectProxy(Context context, EdgeEffect parent, float directionSign) {
            super(context);
            mParent = parent;
            mDirectionSign = directionSign;
        }

        @Override
        public boolean draw(Canvas canvas) {
            return false;
        }

        private void invalidateParentScrollEffect() {
            if (!mParent.isFinished()) {
                invalidate();
            }
        }

        @Override
        public void onAbsorb(int velocity) {
            if (useLegacySpringOverscroll()) {
                int h = getHeight();
                if (h > 0) {
                    mOverscrollShiftPx =
                            mDirectionSign * Math.min(h * 0.055f, Math.abs(velocity) * 0.008f);
                    releaseSpringOverscroll();
                }
                return;
            }
            mParent.onAbsorb(velocity);
            invalidateParentScrollEffect();
        }

        @Override
        public void onPull(float deltaDistance) {
            if (useLegacySpringOverscroll()) {
                applyPullImpulse(mDirectionSign * deltaDistance);
                return;
            }
            mParent.onPull(deltaDistance);
            invalidateParentScrollEffect();
        }

        @Override
        public void onPull(float deltaDistance, float displacement) {
            if (useLegacySpringOverscroll()) {
                applyPullImpulse(mDirectionSign * deltaDistance);
                return;
            }
            mParent.onPull(deltaDistance, displacement);
            invalidateParentScrollEffect();
        }

        @Override
        public void onRelease() {
            if (useLegacySpringOverscroll()) {
                releaseSpringOverscroll();
                return;
            }
            mParent.onRelease();
            invalidateParentScrollEffect();
        }

        @Override
        public void finish() {
            if (useLegacySpringOverscroll()) {
                mOverscrollPullAccumPx = 0f;
            }
            mParent.finish();
        }

        @Override
        public boolean isFinished() {
            return mOverscrollShiftPx == 0f && mParent.isFinished();
        }
    }
}
