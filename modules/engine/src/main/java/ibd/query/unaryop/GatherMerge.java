package ibd.query.unaryop;

import ibd.query.ColumnDescriptor;
import ibd.query.Operation;
import ibd.query.ReferedDataSource;
import ibd.query.Tuple;
import ibd.table.prototype.Prototype;
import ibd.table.prototype.column.Column;

import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;
import java.util.concurrent.ArrayBlockingQueue;

public class GatherMerge extends AbstractGather {

    final List<ColumnDescriptor> keys = new ArrayList<>();

    public GatherMerge(Operation... copies) throws Exception {
        super(true, copies);
    }

    @Override
    public void prepare() throws Exception {
        Prototype prototype = scans[0].getTable().getPrototype();
        String alias = scans[0].getDataSourceAlias();
        if (childOperation.getExposedDataSource(alias) == null) {
            for (ReferedDataSource source : childOperation.getExposedDataSources()) {
                if (source.prototype == prototype) {
                    alias = source.alias;
                }
            }
        }
        keys.clear();
        for (Column column : prototype.getColumns()) {
            if (column.isPrimaryKey()) {
                ColumnDescriptor key = new ColumnDescriptor(alias + "." + column.getName());
                childOperation.setColumnLocation(key);
                keys.add(key);
            }
        }
        super.prepare();
    }

    int compare(Tuple a, Tuple b) {
        for (ColumnDescriptor key : keys) {
            int row = key.getColumnLocation().rowIndex;
            int col = key.getColumnLocation().colIndex;
            int comp = a.rows[row].getValue(col).compareTo(b.rows[row].getValue(col));
            if (comp != 0) {
                return comp;
            }
        }
        return 0;
    }

    @Override
    GatherIterator iterator(List<Tuple> processedTuples) {
        ArrayBlockingQueue<Tuple>[] queues = new ArrayBlockingQueue[copies.length];
        for (int i = 0; i < copies.length; i++) {
            queues[i] = new ArrayBlockingQueue<>(QUEUE_SIZE);
        }
        return new GatherIterator(processedTuples, queues) {

            Tuple[] heads;

            PriorityQueue<Integer> order;

            @Override
            protected Tuple findNextTuple() {
                if (heads == null) {
                    heads = new Tuple[copies.length];
                    order = new PriorityQueue<>((x, y) -> compare(heads[x], heads[y]));
                    for (int i = 0; i < copies.length; i++) {
                        advance(i);
                    }
                }
                Integer copy = order.poll();
                if (copy == null) {
                    return null;
                }
                Tuple tuple = heads[copy];
                advance(copy);
                return tuple;
            }

            void advance(int copy) {
                heads[copy] = take(copy);
                if (heads[copy] != END) {
                    order.add(copy);
                }
            }
        };
    }

    @Override
    public String toString() {
        return "Gather Merge (" + copies.length + " threads)";
    }
}
