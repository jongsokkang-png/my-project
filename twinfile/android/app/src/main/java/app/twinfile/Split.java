package app.twinfile;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

/**
 * [왼쪽 창][세로 버튼 막대][오른쪽 창].
 * 가로 화면/태블릿에서는 모두 보이고, 세로 화면에서는 한 창 + 막대만 보이며 좌우로 밀어 전환한다.
 */
final class Split extends ViewGroup {
    interface Listener { void onPane(int i); }

    private final int barW;
    private final int slop;
    private final Listener listener;
    private boolean wide;
    private int paneW;
    private int current;
    private float downX, downY, lastX;
    private boolean dragging;
    private VelocityTracker velocity;
    private ValueAnimator anim;

    Split(Context c, int barW, Listener l) {
        super(c);
        this.barW = barW;
        this.listener = l;
        this.slop = ViewConfiguration.get(c).getScaledTouchSlop();
    }

    boolean isWide() { return wide; }

    void show(int i, boolean animate) {
        current = i;
        if (anim != null) anim.cancel();
        int to = target();
        if (!animate || getWidth() == 0 || getScrollX() == to) { scrollTo(to, 0); return; }
        anim = ValueAnimator.ofInt(getScrollX(), to);
        anim.setDuration(200);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) { scrollTo((Integer) a.getAnimatedValue(), 0); }
        });
        anim.start();
    }

    private int target() { return wide || current == 0 ? 0 : paneW; }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
        float d = getResources().getDisplayMetrics().density;
        wide = w >= 560 * d;
        paneW = wide ? (w - barW) / 2 : w - barW;
        int eh = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY);
        for (int i = 0; i < getChildCount(); i++)
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(i == 1 ? barW : paneW, MeasureSpec.EXACTLY), eh);
        setMeasuredDimension(w, h);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int h = b - t;
        getChildAt(0).layout(0, 0, paneW, h);
        getChildAt(1).layout(paneW, 0, paneW + barW, h);
        getChildAt(2).layout(paneW + barW, 0, 2 * paneW + barW, h);
        if (changed && !dragging) {
            if (anim != null) anim.cancel();
            scrollTo(target(), 0);
        }
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (wide) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = lastX = e.getX();
                downY = e.getY();
                dragging = false;
                break;
            case MotionEvent.ACTION_MOVE:
                float dx = Math.abs(e.getX() - downX), dy = Math.abs(e.getY() - downY);
                if (dx > slop * 1.5f && dx > dy * 2) {
                    if (anim != null) anim.cancel();
                    lastX = e.getX();
                    dragging = true;
                    return true;
                }
                break;
        }
        return false;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (wide) return false;
        if (velocity == null) velocity = VelocityTracker.obtain();
        velocity.addMovement(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging) {
                    if (Math.abs(e.getX() - downX) <= slop * 1.5f) return true;
                    dragging = true;
                }
                scrollTo(Math.max(0, Math.min(paneW, getScrollX() + Math.round(lastX - e.getX()))), 0);
                lastX = e.getX();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                velocity.computeCurrentVelocity(1000);
                float v = velocity.getXVelocity();
                velocity.recycle();
                velocity = null;
                if (dragging) {
                    dragging = false;
                    float min = 400 * getResources().getDisplayMetrics().density;
                    int to = v < -min ? 1 : v > min ? 0 : getScrollX() > paneW / 2 ? 1 : 0;
                    listener.onPane(to);
                }
                return true;
        }
        return true;
    }
}
