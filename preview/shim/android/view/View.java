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
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;

/**
 * Desktop stand-in for android.view.View: just the calls ClassicView makes.
 * Like Android, everything runs on one UI thread (UI below): posted runnables, key input and drawing.
 * invalidate() only raises a flag; the emulator redraws when it sees it.
 *
 * The crawler can take the timers into its own hands: between manualTime() and realTime() a posted runnable waits
 * until advance() reaches its time.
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
        if (waiting != null) {
            Posted p = new Posted(this, r, clock.getAsLong() + Math.max(0, ms));
            int at = waiting.size();
            while (at > 0 && waiting.get(at - 1).due > p.due) at--;      // after those due at the same moment
            waiting.add(at, p);
            return true;
        }
        List<ScheduledFuture<?>> l = pending.computeIfAbsent(r, k -> new ArrayList<>());
        l.removeIf(ScheduledFuture::isDone);
        // an exception in a scheduled task is otherwise swallowed by the executor: show it
        l.add(UI.schedule(() -> { try { r.run(); } catch (Throwable t) { t.printStackTrace(); crash = t; } }, ms, TimeUnit.MILLISECONDS));
        return true;
    }

    public synchronized boolean removeCallbacks(Runnable r) {
        if (waiting != null) waiting.removeIf(p -> p.view == this && p.r == r);
        List<ScheduledFuture<?>> l = pending.remove(r);
        if (l != null) for (ScheduledFuture<?> f : l) f.cancel(false);
        return true;
    }

    // ---- manual time (the crawler only; call all of it on the UI thread) ----

    /** A runnable that waits for advance(). */
    private static final class Posted {
        final View view;
        final Runnable r;
        final long due;
        Posted(View view, Runnable r, long due) { this.view = view; this.r = r; this.due = due; }
    }

    private static List<Posted> waiting;                 // next one first; null = real time
    private static LongSupplier clock;
    private static LongConsumer step;

    /**
     * From now on what is posted runs only inside advance(). There is one clock, the app's own: `now` reads it and
     * `step` stops it and moves it on by some ms, so a timer and the code that asks for the time always agree.
     * What was posted before stays on the executor.
     */
    public static void manualTime(LongSupplier now, LongConsumer step) {
        clock = now;
        View.step = step;
        waiting = new ArrayList<>();
        step.accept(0);
    }

    /** Timers run by themselves again. What was still waiting is dropped. */
    public static void realTime() { waiting = null; clock = null; step = null; }

    /**
     * Lets ms go by: runs everything that comes due, in order, each with the clock at its own time, and also what
     * those runnables post if it falls inside the ms. An exception goes straight to the caller.
     */
    public static void advance(long ms) {
        long end = clock.getAsLong() + ms;
        while (!waiting.isEmpty() && waiting.get(0).due <= end) {
            Posted p = waiting.remove(0);
            step.accept(Math.max(0, p.due - clock.getAsLong()));
            p.r.run();
        }
        step.accept(Math.max(0, end - clock.getAsLong()));
    }

    protected void onSizeChanged(int w, int h, int ow, int oh) { }
    protected void onDraw(Canvas c) { }
    protected void onAttachedToWindow() { }
    protected void onDetachedFromWindow() { }
}
