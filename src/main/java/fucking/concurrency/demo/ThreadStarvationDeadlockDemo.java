package fucking.concurrency.demo;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static java.util.concurrent.CompletableFuture.supplyAsync;

/**
 * Thread starvation deadlock: a pool of {@code count} workers runs
 * {@code count} outer tasks. Each outer task sleeps so every worker is
 * occupied, then submits an inner task to the same pool with
 * {@code CompletableFuture.supplyAsync} and blocks in {@code join()}.
 * The inner tasks need those workers to start, so they stay queued.
 * {@code main} sleeps three seconds, then reports {@code active=5, queued=5}
 * because none of the outer futures is done.
 * Workers are daemon threads, so the JVM exits after that report.
 * <p>
 * Brian Goetz et al., <i>Java Concurrency in Practice</i> (Addison-Wesley, 2006),
 * §8.1 “Thread starvation deadlock”
 * In a single-threaded executor, a task that submits another task to the same
 * executor and waits for its result always deadlocks. The same thing can
 * happen in a larger pool if every worker is blocked waiting for a task
 * still on the work queue.
 * <p>
 * SEI CERT Oracle Coding Standard for Java,
 * <a href="https://cmu-sei.github.io/secure-coding-standards/sei-cert-oracle-coding-standard-for-java/rules/thread-pools-tps/tps01-j/">TPS01-J</a>:
 * do not execute interdependent tasks in a bounded thread pool.
 * Thread-starvation deadlock occurs when running tasks submit other tasks to
 * the same pool and wait for them, and the pool cannot run all of them at once.
 *
 * @see CyclicThreadPoolDeadLockDemo
 */
public class ThreadStarvationDeadlockDemo {
    public static void main(String[] args) throws Exception {
        // deadlock will occur for any count.
        final int count = 5;
        ThreadPoolExecutor pool = newFixedDaemonThreadPool(count);

        List<CompletableFuture<String>> list = new ArrayList<>();

        for (int i = 0; i < count; i++) {
            CompletableFuture<String> outerTask = supplyAsync(() -> {
                System.out.println("outer task");
                // sleep to let outer tasks occupy every pool thread
                // before submitting inner tasks, this is necessary for the deadlock.
                sleep(1000);

                CompletableFuture<String> innerTask = supplyAsync(() -> {
                    System.out.println("inner task");
                    return "ok";
                }, pool);
                // wait for inner task to complete
                return innerTask.join();

            }, pool);

            list.add(outerTask);
        }

        Thread.sleep(3000);
        for (CompletableFuture<String> cf : list) {
            if (cf.isDone()) return;
        }
        System.err.printf("Fuck! Thread starvation deadlock. active=%d, queued=%d. inner task never ran.%n",
                pool.getActiveCount(), pool.getQueue().size());
    }

    private static ThreadPoolExecutor newFixedDaemonThreadPool(int nThreads) {
        return new ThreadPoolExecutor(nThreads, nThreads,
                0L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(),
                r -> {
                    Thread thread = new Thread(r);
                    thread.setDaemon(true);
                    return thread;
                });
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            throw new RuntimeException(ex);
        }
    }
}
