package dev.jun.gyeot.core;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Bounded device resources, not a limit on a room's tool calls. */
public final class WorkRoomPool {
    private final ThreadPoolExecutor executor;
    private final IdentityHashMap<Object, Task> tasks = new IdentityHashMap<>();

    /** Three rooms at once; the rest wait their turn. WAITING is only a memory ceiling, far past ordinary use (it was 9: a twelfth request was refused). */
    public static final int WORKERS = 3, WAITING = 200, CEILING = WORKERS + WAITING;
    public WorkRoomPool() { this(WORKERS, WAITING); }

    public WorkRoomPool(int workers, int waiting) {
        AtomicInteger names = new AtomicInteger();
        // A large waiting room (the browser's, which takes a batch of any size) is a linked queue: nothing is reserved up front.
        java.util.concurrent.BlockingQueue<Runnable> queue = waiting > 1024 ? new java.util.concurrent.LinkedBlockingQueue<>(waiting) : new ArrayBlockingQueue<>(waiting);
        executor = new ThreadPoolExecutor(workers, workers, 0L, TimeUnit.MILLISECONDS,
                queue, runnable -> {
                    Thread thread = new Thread(runnable, "work-room-" + names.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                }, new ThreadPoolExecutor.AbortPolicy());
    }

    public synchronized boolean execute(Object token, Runnable action) {
        if (token == null || action == null) throw new NullPointerException();
        if (tasks.containsKey(token)) return false;
        Task task = new Task(token, action);
        tasks.put(token, task);
        try { executor.execute(task); return true; }
        catch (RejectedExecutionException rejected) { tasks.remove(token); return false; }
    }

    /** Only removes work that has not begun. Running tasks retain their physical slot. */
    public synchronized boolean cancelQueued(Object token) {
        Task task = tasks.get(token);
        if (task == null || task.started || !executor.remove(task)) return false;
        tasks.remove(token);
        return true;
    }

    /**
     * A started task that was stopped gives its place up at once: a worker is added for the queue while its thread still
     * winds down (a stopped turn's request may take long to close), and taken away again when it ends. Before, a stopped turn
     * kept its place until its connection closed, and with the other places busy the next turn waited its turn for good (준:
     * "실수로 정지버튼을 눌렀는데 그 후로 진행이 안돼"). False when the task was not running here.
     */
    public synchronized boolean release(Object token) {
        Task task = tasks.get(token);
        if (task == null || !task.started || task.released) return false;
        task.released = true; tasks.remove(token);
        executor.setMaximumPoolSize(executor.getMaximumPoolSize() + 1);
        executor.setCorePoolSize(executor.getCorePoolSize() + 1);
        return true;
    }
    /** Workers now, those of stopped tasks still winding down included. */
    public synchronized int workers() { return executor.getCorePoolSize(); }
    public synchronized boolean contains(Object token) { return tasks.containsKey(token); }
    public synchronized int activeCount() {
        int count = 0;
        for (Task task : tasks.values()) if (task.started) count++;
        return count;
    }
    public synchronized int queuedCount() { return tasks.size() - activeCount(); }
    public synchronized boolean hasRoom() {
        return !executor.isShutdown() && tasks.size() < executor.getMaximumPoolSize() + executor.getQueue().remainingCapacity() + executor.getQueue().size();
    }
    public synchronized void shutdownNow() {
        List<Runnable> abandoned = executor.shutdownNow();
        for (Runnable runnable : abandoned) {
            Task task = (Task) runnable;
            if (tasks.get(task.token) == task) tasks.remove(task.token);
        }
    }

    private final class Task implements Runnable {
        final Object token;
        final Runnable action;
        boolean started, released;
        Task(Object token, Runnable action) { this.token = token; this.action = action; }
        public void run() {
            synchronized (WorkRoomPool.this) { started = true; }
            try { action.run(); }
            finally {
                synchronized (WorkRoomPool.this) {
                    if (tasks.get(token) == this) tasks.remove(token);
                    // Its place was given up when it was stopped: the extra worker goes again.
                    if (released && !executor.isShutdown()) { executor.setCorePoolSize(executor.getCorePoolSize() - 1); executor.setMaximumPoolSize(executor.getMaximumPoolSize() - 1); }
                }
            }
        }
    }
}
