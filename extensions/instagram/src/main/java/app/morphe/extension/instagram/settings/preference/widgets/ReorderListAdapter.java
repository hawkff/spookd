/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.settings.preference.widgets;

import android.animation.TimeInterpolator;
import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.PathInterpolator;
import android.widget.BaseAdapter;
import android.widget.ListView;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A list whose rows are reordered by dragging their handle; subclasses build the rows and own the order. */
abstract class ReorderListAdapter<T> extends BaseAdapter {
    private static final TimeInterpolator MOVE_INTERPOLATOR =
            new PathInterpolator(0.77f, 0f, 0.175f, 1f);
    private static final TimeInterpolator SETTLE_INTERPOLATOR =
            new PathInterpolator(0.23f, 1f, 0.32f, 1f);

    final Context context;
    private final DragSession<T> dragSession = new DragSession<>();
    private final Runnable edgeScroll = this::scrollWhileDragging;
    private boolean edgeScrollPending;
    private float dragPointerY;
    private ListView listView;

    ReorderListAdapter(Context context) {
        this.context = context;
    }

    /** The rows in their current order. */
    abstract List<T> items();

    abstract View createRow(T item);

    /** Moves {@code item} to {@code target} in the order {@link #items} returns. */
    abstract void move(T item, int target);

    void attachListView(ListView listView) {
        this.listView = listView;
        listView.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View view) {
            }

            @Override
            public void onViewDetachedFromWindow(View view) {
                cancelDragImmediately();
            }
        });
    }

    @Override
    public int getCount() {
        return items().size();
    }

    @Override
    public T getItem(int position) {
        return items().get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        T item = getItem(position);
        View row = createRow(item);
        row.setTag(item);
        row.setAlpha(item == dragSession.item ? 0f : 1f);
        return row;
    }

    boolean onListTouch(View ignored, MotionEvent event) {
        if (dragSession.settling) return true;

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (dragSession.isActive()) return true;
                int position = listView.pointToPosition(
                        Math.round(event.getX()),
                        Math.round(event.getY())
                );
                View row = rowAt(position);
                if (row == null || !InstagramPreferenceStyle.isNavigationDragHandleHit(
                        row,
                        event.getRawX(),
                        event.getRawY()
                )) {
                    return false;
                }
                T item = getItem(position);
                View overlayView = createOverlayRow(item, row);
                dragSession.begin(
                        item,
                        position,
                        event.getPointerId(0),
                        event.getY() - row.getTop(),
                        overlayView
                );
                row.setAlpha(0f);
                listView.requestDisallowInterceptTouchEvent(true);
                updateEdgeScroll(event.getY());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragSession.isActive()) return false;
                int pointerIndex = event.findPointerIndex(dragSession.pointerId);
                if (pointerIndex < 0) {
                    settleDrag();
                    return true;
                }
                float y = event.getY(pointerIndex);
                View overlay = dragSession.overlayView;
                overlay.setY(y - dragSession.touchOffsetY);
                movePlaceholderIfNeeded(
                        overlay.getY() + (overlay.getHeight() / 2f)
                );
                updateEdgeScroll(y);
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                return dragSession.isActive();
            case MotionEvent.ACTION_POINTER_UP:
                if (!dragSession.isActive()) return false;
                if (event.getPointerId(event.getActionIndex()) == dragSession.pointerId) {
                    settleDrag();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!dragSession.isActive()) return false;
                settleDrag();
                return true;
            default:
                return dragSession.isActive();
        }
    }

    private void updateEdgeScroll(float pointerY) {
        dragPointerY = pointerY;
        if (edgeScrollPending) return;
        edgeScrollPending = true;
        listView.postDelayed(edgeScroll, 16L);
    }

    private void scrollWhileDragging() {
        edgeScrollPending = false;
        if (!dragSession.isActive() || dragSession.settling
                || !listView.isAttachedToWindow()) return;

        int edge = Math.min(InstagramPreferenceStyle.dp(context, 48), listView.getHeight() / 2);
        int direction = dragPointerY < edge ? -1
                : dragPointerY > listView.getHeight() - edge ? 1 : 0;
        if (direction == 0 || !listView.canScrollVertically(direction)) return;

        if (!dragSession.layoutPending) {
            listView.scrollListBy(direction * InstagramPreferenceStyle.dp(context, 8));
            View overlay = dragSession.overlayView;
            movePlaceholderIfNeeded(overlay.getY() + overlay.getHeight() / 2f);
        }
        updateEdgeScroll(dragPointerY);
    }

    private void stopEdgeScroll() {
        listView.removeCallbacks(edgeScroll);
        edgeScrollPending = false;
    }

    private View createOverlayRow(T item, View sourceRow) {
        View overlay = createRow(item);
        overlay.setTag(item);
        overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        int width = sourceRow.getWidth();
        int height = sourceRow.getHeight();
        overlay.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        );
        overlay.layout(0, 0, width, height);
        overlay.setX(sourceRow.getLeft());
        overlay.setY(sourceRow.getTop());
        listView.getOverlay().add(overlay);
        InstagramPreferenceStyle.setNavigationRowDragging(overlay, true, true);
        return overlay;
    }

    private void movePlaceholderIfNeeded(float draggedCenterY) {
        if (dragSession.layoutPending) return;

        float[] centers = visibleRowCenters();
        int target = targetPosition(
                draggedCenterY,
                dragSession.position,
                listView.getFirstVisiblePosition(),
                centers
        );
        if (target < 0 || target >= getCount() || target == dragSession.position) return;

        Map<Object, Float> previousTops = captureVisibleTops();
        if (!dragSession.moveTo(target, getCount())) return;
        move(dragSession.item, target);
        animateNextLayout(previousTops);
        notifyDataSetChanged();
    }

    private float[] visibleRowCenters() {
        int childCount = listView.getChildCount();
        float[] centers = new float[childCount];
        for (int index = 0; index < childCount; index++) {
            View child = listView.getChildAt(index);
            centers[index] = child.getTop() + (child.getHeight() / 2f);
        }
        return centers;
    }

    private Map<Object, Float> captureVisibleTops() {
        Map<Object, Float> tops = new HashMap<>();
        for (int index = 0; index < listView.getChildCount(); index++) {
            View child = listView.getChildAt(index);
            Object tag = child.getTag();
            if (tag != null) tops.put(tag, child.getY());
        }
        return tops;
    }

    private void animateNextLayout(Map<Object, Float> previousTops) {
        ViewTreeObserver observer = listView.getViewTreeObserver();
        if (!observer.isAlive()) return;

        dragSession.layoutPending = true;
        observer.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                ViewTreeObserver currentObserver = listView.getViewTreeObserver();
                if (currentObserver.isAlive()) currentObserver.removeOnPreDrawListener(this);
                dragSession.layoutPending = false;
                animateDisplacedRows(previousTops);
                if (dragSession.settling) settleOverlayToPlaceholder();
                return true;
            }
        });
    }

    private void animateDisplacedRows(Map<Object, Float> previousTops) {
        for (int index = 0; index < listView.getChildCount(); index++) {
            View child = listView.getChildAt(index);
            Object tag = child.getTag();
            if (tag == null || tag == dragSession.item) continue;

            Float previousTop = previousTops.get(tag);
            if (previousTop == null) continue;
            float translation = previousTop - child.getTop();
            if (Math.abs(translation) < 0.5f) continue;

            child.animate().cancel();
            child.setTranslationY(translation);
            child.animate()
                    .translationY(0f)
                    .setDuration(InstagramPreferenceStyle.NAVIGATION_DRAG_DURATION_MS)
                    .setInterpolator(MOVE_INTERPOLATOR)
                    .start();
        }
    }

    private void settleDrag() {
        if (!dragSession.isActive() || dragSession.settling) return;

        stopEdgeScroll();
        dragSession.settling = true;
        if (dragSession.layoutPending) return;
        settleOverlayToPlaceholder();
    }

    private void settleOverlayToPlaceholder() {
        View overlay = dragSession.overlayView;
        View finalRow = rowAt(dragSession.position);
        if (finalRow == null) {
            completeDrag(overlay);
            return;
        }

        overlay.animate().cancel();
        overlay.animate()
                .y(finalRow.getTop())
                .translationZ(0f)
                .setDuration(InstagramPreferenceStyle.NAVIGATION_DRAG_DURATION_MS)
                .setInterpolator(SETTLE_INTERPOLATOR)
                .withEndAction(() -> completeDrag(overlay))
                .start();
    }

    void cancelDragImmediately() {
        if (!dragSession.isActive()) return;
        completeDrag(dragSession.overlayView);
    }

    private void completeDrag(View overlay) {
        if (overlay == null || overlay != dragSession.overlayView) return;

        stopEdgeScroll();
        overlay.animate().withEndAction(null);
        overlay.animate().cancel();
        InstagramPreferenceStyle.setNavigationRowDragging(overlay, false, false);
        listView.getOverlay().remove(overlay);
        dragSession.finish();
        notifyDataSetChanged();
        listView.requestDisallowInterceptTouchEvent(false);
    }

    private View rowAt(int position) {
        int childIndex = position - listView.getFirstVisiblePosition();
        return childIndex >= 0 && childIndex < listView.getChildCount()
                ? listView.getChildAt(childIndex)
                : null;
    }

    private static int targetPosition(
            float draggedCenterY,
            int currentPosition,
            int firstVisiblePosition,
            float[] rowCenters
    ) {
        if (rowCenters.length == 0) return currentPosition;

        int currentVisibleIndex = currentPosition - firstVisiblePosition;
        if (currentVisibleIndex < 0) {
            int targetPosition = currentPosition;
            for (int index = 0; index < rowCenters.length; index++) {
                if (draggedCenterY <= rowCenters[index]) break;
                targetPosition = firstVisiblePosition + index;
            }
            return targetPosition;
        }
        if (currentVisibleIndex >= rowCenters.length) {
            int targetPosition = currentPosition;
            for (int index = rowCenters.length - 1; index >= 0; index--) {
                if (draggedCenterY >= rowCenters[index]) break;
                targetPosition = firstVisiblePosition + index;
            }
            return targetPosition;
        }

        int targetVisibleIndex = currentVisibleIndex;
        while (targetVisibleIndex < rowCenters.length - 1
                && draggedCenterY > rowCenters[targetVisibleIndex + 1]) {
            targetVisibleIndex++;
        }
        while (targetVisibleIndex > 0
                && draggedCenterY < rowCenters[targetVisibleIndex - 1]) {
            targetVisibleIndex--;
        }
        return firstVisiblePosition + targetVisibleIndex;
    }

    private static final class DragSession<T> {
        private T item;
        private int position = ListView.INVALID_POSITION;
        private int pointerId = MotionEvent.INVALID_POINTER_ID;
        private float touchOffsetY;
        private View overlayView;
        private boolean layoutPending;
        private boolean settling;

        void begin(
                T item,
                int position,
                int pointerId,
                float touchOffsetY,
                View overlayView
        ) {
            this.item = item;
            this.position = position;
            this.pointerId = pointerId;
            this.touchOffsetY = touchOffsetY;
            this.overlayView = overlayView;
            layoutPending = false;
            settling = false;
        }

        boolean isActive() {
            return item != null
                    && position != ListView.INVALID_POSITION
                    && overlayView != null;
        }

        boolean moveTo(int target, int count) {
            if (!isActive()
                    || settling
                    || target < 0
                    || target >= count
                    || target == position) {
                return false;
            }
            position = target;
            return true;
        }

        void finish() {
            item = null;
            position = ListView.INVALID_POSITION;
            pointerId = MotionEvent.INVALID_POINTER_ID;
            touchOffsetY = 0f;
            overlayView = null;
            layoutPending = false;
            settling = false;
        }
    }
}
