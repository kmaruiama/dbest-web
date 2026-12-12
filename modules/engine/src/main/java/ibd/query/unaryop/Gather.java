package ibd.query.unaryop;

import ibd.query.Operation;
import ibd.query.Tuple;

import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;

public class Gather extends AbstractGather {

    public Gather(Operation... copies) throws Exception {
        super(false, copies);
    }

    @Override
    GatherIterator iterator(List<Tuple> processedTuples) {
        ArrayBlockingQueue<Tuple>[] queues = new ArrayBlockingQueue[copies.length];
        ArrayBlockingQueue<Tuple> shared = new ArrayBlockingQueue<>(QUEUE_SIZE * copies.length);
        for (int i = 0; i < copies.length; i++) {
            queues[i] = shared;
        }
        return new GatherIterator(processedTuples, queues) {

            int finished = 0;

            @Override
            protected Tuple findNextTuple() {
                while (finished < copies.length) {
                    Tuple tuple = take(0);
                    if (tuple != END) {
                        return tuple;
                    }
                    finished++;
                }
                return null;
            }
        };
    }

    @Override
    public String toString() {
        return "Gather (" + copies.length + " threads)";
    }
}
