package ibd.index.btree;

import java.util.Iterator;

public class PartKeysIterator implements Iterator<DictionaryPair> {

    static final int CHUNK = 8;

    final BPlusTreeFile btree;

    final int[] starts;

    final int parts;

    int chunk;

    AllKeysIterator current;

    PartKeysIterator(BPlusTreeFile btree, int[] starts, int part, int parts) {
        this.btree = btree;
        this.starts = starts;
        this.parts = parts;
        this.chunk = part;
    }

    @Override
    public boolean hasNext() {
        while (current == null || !current.hasNext()) {
            if (chunk >= starts.length) {
                return false;
            }
            current = new AllKeysIterator(btree, starts[chunk], chunk + 1 < starts.length ? starts[chunk + 1] : -1);
            chunk += parts;
        }
        return true;
    }

    @Override
    public DictionaryPair next() {
        return hasNext() ? current.next() : null;
    }
}
