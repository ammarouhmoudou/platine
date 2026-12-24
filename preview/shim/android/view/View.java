package android.view;

import android.content.Context;
import android.graphics.Canvas;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Desktop stand-in for android.view.View: just the calls ClassicView makes.
 * Like Android, everything runs on one UI thread (UI below): posted runnables, key input and drawing.
 * invalidate() only raises a flag; the emulator redraws when it sees it.
 */
public class View {
    public static final ScheduledExecutorService UI = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "ui");
        t.setDaemon(true);
        return t;
    });

    /** The last exception of a posted runnable: nobody waits for those, so the emulator and the crawler look here. */
    public static volatile Throwable crash;

    /** Set by invalidate(); the emulator clears it when it draws a frame. */
    public volatile boolean dirty = true;
    private final Map<Runnable, List<ScheduledFuture<?>>> pending = new HashMap<>();

    public View(Context c) { }
    public void setFocusable(boolean b) { }
    public void setFocusableInTouchMode(boolean b) { }
    public void setBackgroundColor(int c) { }
    public void invalidate() { dirty = true; }
    public void postInvalidateOnAnimation() { dirty = true; }
    public boolean post(Runnable r) { return postDelayed(r, 0); }

    public synchronized boolean postDelayed(Runnable r, long ms) {
        List<ScheduledFuture<?>> l = pending.computeIfAbsent(r, k -> new ArrayList<>());
        l.removeIf(ScheduledFuture::isDone);
        // an exception in a scheduled task is otherwise swallowed by the executor: show it
        l.add(UI.schedule(() -> { try { r.run(); } catch (Throwable t) { t.printStackTrace(); crash = t; } }, ms, TimeUnit.MILLISECONDS));
        return true;
    }

    public synchronized boolean removeCallbacks(Runnable r) {
        List<ScheduledFuture<?>> l = pending.remove(r);
        if (l != null) for (ScheduledFuture<?> f : l) f.cancel(false);
        return true;
    }

    protected void onSizeChanged(int w, int h, int ow, int oh) { }
    protected void onDraw(Canvas c) { }
    protected void onAttachedToWindow() { }
    protected void onDetachedFromWindow() { }
}
