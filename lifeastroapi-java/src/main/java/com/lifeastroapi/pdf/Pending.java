package com.lifeastroapi.pdf;

import java.time.Duration;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Waits with a deadline, and turns an interrupt into a cancelled print. */
final class Pending {

    private Pending() {
    }

    static long deadline(Duration timeout) {
        long nanos;
        try {
            nanos = timeout.toNanos();
        } catch (ArithmeticException e) {
            nanos = Long.MAX_VALUE; // longer than 292 years
        }
        return System.nanoTime() + Math.min(nanos, TimeUnit.DAYS.toNanos(365));
    }

    static <T> T await(CompletableFuture<T> future, long deadline, String what) {
        try {
            return future.get(Math.max(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new PdfException("The PDF call was cancelled during " + what, e);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new PdfException("Timed out during " + what
                    + " (PdfOptions.timeout covers loading, printTimeout covers printing)", e);
        } catch (CancellationException e) {
            throw new PdfException("Cancelled during " + what, e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof PdfException pdf) {
                throw new PdfException("Failed during " + what + ": " + pdf.getMessage(), pdf);
            }
            throw new PdfException("Failed during " + what + ": " + cause, cause);
        }
    }

    /** What an engine call throws: always a PdfException. */
    static PdfException failed(RuntimeException error) {
        return error instanceof PdfException pdf ? pdf : new PdfException("Printing failed: " + error, error);
    }

    static void checkNotCancelled() {
        if (Thread.currentThread().isInterrupted()) {
            throw new PdfException("The PDF call was cancelled");
        }
    }
}
