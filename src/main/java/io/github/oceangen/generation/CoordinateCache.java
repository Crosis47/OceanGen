package io.github.oceangen.generation;

import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.BiFunction;

/** A fixed-size cache. Recomputing a displaced entry has no effect on generation. */
final class CoordinateCache<T> {
    private final AtomicReferenceArray<Entry<T>> slots;

    CoordinateCache(int size) {
        slots = new AtomicReferenceArray<>(size);
    }

    T get(int x, int z, BiFunction<Integer, Integer, T> load) {
        int slot = (int) Noise.hash(0, x, z) & (slots.length() - 1);
        Entry<T> current = slots.get(slot);
        if (current != null && current.x == x && current.z == z) {
            return current.value;
        }
        T value = load.apply(x, z);
        slots.set(slot, new Entry<>(x, z, value));
        return value;
    }

    private record Entry<T>(int x, int z, T value) {}
}
