package com.dz.smartalarm;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 轻量下拉刷新（不依赖 AndroidX）：
 * 列表滚到顶部后继续往下拉，顶部会露出提示条；松手达到阈值触发刷新。
 * 布局里需要在 ScrollView 内容的最前面放一个 id 为 tvRefresh 的 TextView 作为提示条。
 */
public class PullRefreshView extends ScrollView {

    public interface OnRefreshListener {
        void onRefresh();
    }

    private TextView header;
    private OnRefreshListener listener;
    private boolean dragging;
    private boolean refreshing;
    private float downY;
    private float lastY;
    private int touchSlop;
    private int pullPx;
    private int threshold;
    private int holdHeight;
    private int maxPull;
    private ValueAnimator anim;

    public PullRefreshView(Context c) {
        super(c);
        init(c);
    }

    public PullRefreshView(Context c, AttributeSet a) {
        super(c, a);
        init(c);
    }

    public PullRefreshView(Context c, AttributeSet a, int defStyle) {
        super(c, a, defStyle);
        init(c);
    }

    private void init(Context c) {
        touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        float den = c.getResources().getDisplayMetrics().density;
        threshold = (int) (64 * den + 0.5f);
        holdHeight = (int) (46 * den + 0.5f);
        maxPull = (int) (110 * den + 0.5f);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        header = (TextView) findViewById(R.id.tvRefresh);
        if (header != null) {
            header.setText("下拉刷新");
            header.setHeight(0);
        }
    }

    public void setOnRefreshListener(OnRefreshListener l) {
        listener = l;
    }

    private void applyPull(int px) {
        pullPx = px;
        if (header == null) return;
        ViewGroup.LayoutParams lp = header.getLayoutParams();
        if (lp != null) {
            lp.height = px;
            header.setLayoutParams(lp);
        }
    }

    private void updateHeader() {
        if (header == null) return;
        if (refreshing) {
            header.setText("正在刷新…");
            header.setTextColor(0xFFFFB08E);
        } else if (pullPx >= threshold) {
            header.setText("松开刷新");
            header.setTextColor(0xFFFF7A45);
        } else {
            header.setText("下拉刷新");
            header.setTextColor(0xFFA6B0C3);
        }
    }

    private void cancelAnim() {
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (refreshing) return false;
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downY = ev.getY();
                lastY = ev.getY();
                dragging = false;
                break;
            case MotionEvent.ACTION_MOVE:
                float dy = ev.getY() - downY;
                if (!dragging && dy > touchSlop && getScrollY() <= 0) {
                    dragging = true;
                    lastY = ev.getY();
                    cancelAnim();
                    return true;
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                break;
        }
        return super.onInterceptTouchEvent(ev);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (dragging) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_MOVE: {
                    float y = ev.getY();
                    int dy = (int) (y - lastY);
                    lastY = y;
                    if (dy != 0) {
                        int np = pullPx + (int) (dy * 0.55f);
                        if (np < 0) np = 0;
                        if (np > maxPull) np = maxPull;
                        applyPull(np);
                        updateHeader();
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    if (pullPx >= threshold && !refreshing) {
                        startRefresh();
                    } else {
                        animateTo(0, 0);
                    }
                    return true;
            }
            return true;
        }
        return super.onTouchEvent(ev);
    }

    private void startRefresh() {
        refreshing = true;
        updateHeader();
        animateTo(holdHeight, 100);
        if (listener != null) listener.onRefresh();
    }

    /** 刷新完成：提示「已刷新」并收回头部 */
    public void finishRefresh() {
        if (!refreshing) {
            animateTo(0, 0);
            return;
        }
        refreshing = false;
        if (header != null) {
            header.setText("已刷新");
            header.setTextColor(0xFF5CC98B);
        }
        animateTo(0, 350);
    }

    private void animateTo(final int target, int delay) {
        cancelAnim();
        if (pullPx == target) {
            applyPull(target);
            updateHeader();
            return;
        }
        anim = ValueAnimator.ofInt(pullPx, target);
        anim.setDuration(200);
        anim.setStartDelay(delay);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator a) {
                applyPull((Integer) a.getAnimatedValue());
            }
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator a) {
                anim = null;
                if (!refreshing && pullPx == 0) updateHeader();
            }
        });
        anim.start();
    }
}
