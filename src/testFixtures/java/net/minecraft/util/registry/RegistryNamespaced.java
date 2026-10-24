package net.minecraft.util.registry;

public class RegistryNamespaced<K, V> {
    private final java.util.Map<V, K> names = new java.util.IdentityHashMap<>();
    public void register(int id, K name, V value) { names.put(value, name); }
    public K getNameForObject(V value) { return names.get(value); }
}
