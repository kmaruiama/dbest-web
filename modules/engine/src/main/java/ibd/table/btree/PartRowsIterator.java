package ibd.table.btree;

import ibd.index.btree.DictionaryPair;
import ibd.index.btree.table.BPlusTreeFileTable;
import ibd.index.btree.table.BinaryValue;
import ibd.table.prototype.LinkedDataRow;

import java.util.Iterator;

public class PartRowsIterator extends RowsIterator {
    Iterator<DictionaryPair> valueIterator;

    public PartRowsIterator(BPlusTreeFileTable btree, int part, int parts, boolean interleaved) {
        super(btree);
        valueIterator = interleaved ? btree.searchInterleavedIterator(part, parts) : btree.searchRangeIterator(part, parts);
    }

    @Override
    protected LinkedDataRow findNextTuple() {
        if (valueIterator.hasNext()) {
            return ((BinaryValue) valueIterator.next().getValue()).rowData;
        }
        return null;
    }
}
