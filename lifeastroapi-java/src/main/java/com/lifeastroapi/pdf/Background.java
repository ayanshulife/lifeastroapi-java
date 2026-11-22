package com.lifeastroapi.pdf;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/** Runs the blocking print calls for the future-returning methods. */
final class Background {

    private static final AtomicInteger THREADS = new AtomicInteger();
    private static final ExecutorService POOL = Executors.newCachedThreadPool(task -> {
        Thread thread = new Thread(task, "lifeastro-pdf-" + THREADS.incrementAndGet());
        thread.setDaemon(true);
        return thread;
    });

    private Background() {
    }

    /** Cancelling the returned future interrupts the work, which closes its browser tab. */
    static <T> CompletableFuture<T> run(Supplier<T> work) {
        CompletableFuture<T> out = new CompletableFuture<>();
        AtomicBoolean finished = new AtomicBoolean();
        Future<?> task = POOL.submit(() -> {
            try {
                if (out.isDone()) {
                    return;
                }
                T value = work.get();
                finished.set(true);
                out.complete(value);
            } catch (Throwable e) {
                finished.set(true);
                out.completeExceptionally(e);
            }
        });
        out.whenComplete((value, error) -> {
            // Also covers orTimeout(). Not for the work's own failure: that thread may be running
            // the caller's exceptionally(...) and must not find itself interrupted.
            if (error != null && !finished.get()) {
                task.cancel(true);
            }
        });
        return out;
    }
}
