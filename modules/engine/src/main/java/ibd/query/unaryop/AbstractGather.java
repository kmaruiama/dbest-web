package ibd.query.unaryop;

import ibd.query.Operation;
import ibd.query.OperationIterator;
import ibd.query.Tuple;
import ibd.query.sourceop.ParallelIndexScan;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;

public abstract class AbstractGather extends UnaryOperation {

    static final Tuple END = new Tuple();

    static final int QUEUE_SIZE = 1024;

    Operation[] copies;

    ParallelIndexScan[] scans;

    GatherIterator running = null;

    public AbstractGather(boolean interleaved, Operation... copies) throws Exception {
        super(copies[0]);
        this.copies = copies;
        for (int i = 1; i < copies.length; i++) {
            copies[i].setParentOperation(this);
            childOperations.add(copies[i]);
        }
        scans = new ParallelIndexScan[copies.length];
        for (int i = 0; i < copies.length; i++) {
            scans[i] = findParallelScan(copies[i]);
            if (scans[i] == null) {
                throw new Exception("Gather copy " + i + " has no parallel index scan");
            }
            scans[i].setPart(i, copies.length, interleaved);
        }
    }

    private static ParallelIndexScan findParallelScan(Operation op) {
        if (op instanceof ParallelIndexScan) {
            return (ParallelIndexScan) op;
        }
        for (Operation child : op.getChildOperations()) {
            ParallelIndexScan scan = findParallelScan(child);
            if (scan != null) {
                return scan;
            }
        }
        return null;
    }

    abstract GatherIterator iterator(List<Tuple> processedTuples);

    @Override
    public Iterator<Tuple> lookUp_(List<Tuple> processedTuples, boolean withFilterDelegation) {
        stop();
        running = iterator(processedTuples);
        return running;
    }

    void stop() {
        if (running != null) {
            running.stop();
            running = null;
        }
    }

    @Override
    public void close() throws Exception {
        stop();
        for (Operation copy : copies) {
            copy.close();
        }
    }

    abstract class GatherIterator extends OperationIterator {

        Thread[] threads;

        ArrayBlockingQueue<Tuple>[] queues;

        volatile Throwable error;

        volatile boolean stopped = false;

        boolean started = false;

        GatherIterator(List<Tuple> processedTuples, ArrayBlockingQueue<Tuple>[] queues) {
            this.queues = queues;
            threads = new Thread[copies.length];
            for (int i = 0; i < copies.length; i++) {
                scans[i].setCancelled(false);
                int copy = i;
                List<Tuple> ownTuples = new ArrayList<>(processedTuples);
                threads[i] = new Thread(() -> produce(copy, ownTuples), "gather-" + i);
                threads[i].setDaemon(true);
            }
        }

        void produce(int copy, List<Tuple> ownTuples) {
            try {
                Iterator<Tuple> it = copies[copy].lookUp(ownTuples, false);
                while (!stopped && it.hasNext()) {
                    put(copy, it.next());
                }
            } catch (Throwable t) {
                error = t;
            }
            try {
                put(copy, END);
            } catch (InterruptedException e) {
            }
        }

        void put(int copy, Tuple tuple) throws InterruptedException {
            if (!stopped) {
                queues[copy].put(tuple);
            }
        }

        Tuple take(int copy) {
            if (stopped) {
                throw new IllegalStateException("Iterator was closed");
            }
            if (!started) {
                started = true;
                for (Thread thread : threads) {
                    thread.start();
                }
            }
            Tuple tuple;
            try {
                tuple = queues[copy].take();
            } catch (InterruptedException e) {
                stop();
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Gather was interrupted", e);
            }
            if (tuple == END && error != null) {
                Throwable failure = error;
                stop();
                throw new IllegalStateException("Gather copy failed: " + failure.getMessage(), failure);
            }
            return tuple;
        }

        void stop() {
            stopped = true;
            for (int i = 0; i < copies.length; i++) {
                scans[i].setCancelled(true);
                queues[i].clear();
            }
            boolean interrupted = false;
            for (Thread thread : threads) {
                while (thread.isAlive()) {
                    try {
                        thread.join();
                    } catch (InterruptedException e) {
                        interrupted = true;
                    }
                }
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
