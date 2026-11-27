package com.fiveskies.weather;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;

final class CitySwipeLayout extends FrameLayout {
    interface Navigation {
        boolean canMove(int direction);
        void move(int direction);
        void gestureEnded();
    }

    private final Navigation navigation;
    private final int slop;
    private final int[] rootPosition = new int[2];
    private float startX, startY;
    private boolean eligible, gesture, dragging;

    CitySwipeLayout(Context context, Navigation navigation) {
        super(context);
        this.navigation = navigation;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    boolean isTrackingGesture() { return gesture; }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                startX = event.getX();
                startY = event.getY();
                getRootView().getLocationOnScreen(rootPosition);
                eligible = !ownsHorizontalGesture(this, (int) event.getRawX() - rootPosition[0],
                    (int) event.getRawY() - rootPosition[1]);
                gesture = true;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                eligible = false;
                break;
            default:
                break;
        }
        boolean consumed = super.dispatchTouchEvent(event);
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                || (action == MotionEvent.ACTION_DOWN && !consumed)) {
            gesture = false;
            navigation.gestureEnded();
        }
        return consumed;
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        if (event.getActionMasked() != MotionEvent.ACTION_MOVE || !eligible) return false;
        float horizontal = Math.abs(event.getX() - startX);
        float vertical = Math.abs(event.getY() - startY);
        if (vertical > slop && vertical >= horizontal) eligible = false;
        if (horizontal <= slop || horizontal <= vertical * 1.4f) return false;
        dragging = true;
        return true;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) return true;
        if (action == MotionEvent.ACTION_MOVE && !dragging) onInterceptTouchEvent(event);
        if (!dragging || getChildCount() == 0) return true;

        float distance = event.getX() - startX;
        int direction = distance < 0 ? 1 : -1;
        View card = getChildAt(0);
        if (action == MotionEvent.ACTION_MOVE) {
            if (ValueAnimator.areAnimatorsEnabled()) {
                card.animate().cancel();
                card.setTranslationX(distance * (eligible && navigation.canMove(direction) ? .66f : .14f));
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            if (action == MotionEvent.ACTION_UP && eligible && navigation.canMove(direction)
                    && Math.abs(distance) >= Math.max(slop * 3, getWidth() * .16f)) {
                gesture = false;
                navigation.move(direction);
            } else if (ValueAnimator.areAnimatorsEnabled()) {
                card.animate().translationX(0).setDuration(170).start();
            } else {
                card.setTranslationX(0);
            }
        }
        return true;
    }

    private static boolean ownsHorizontalGesture(View view, int x, int y) {
        Rect bounds = new Rect();
        if (!view.getGlobalVisibleRect(bounds) || !bounds.contains(x, y)) return false;
        if (view instanceof HorizontalScrollView || view instanceof WebView) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                if (ownsHorizontalGesture(group.getChildAt(i), x, y)) return true;
            }
        }
        return false;
    }
}
