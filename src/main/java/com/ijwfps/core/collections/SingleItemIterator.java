package com.ijwfps.core.collections;

import java.util.Iterator;
import java.util.NoSuchElementException;

/**
 * Zero-allocation reusable single-element iterator.
 */
public final class SingleItemIterator<T> implements Iterator<T> {
    private T item;
    private boolean hasNext;

    public Iterator<T> reset(T item) {
        this.item = item;
        this.hasNext = true;
        return this;
    }

    @Override
    public boolean hasNext() {
        return this.hasNext;
    }

    @Override
    public T next() {
        if (!this.hasNext) {
            throw new NoSuchElementException();
        }
        this.hasNext = false;
        T value = this.item;
        this.item = null;
        return value;
    }
}
