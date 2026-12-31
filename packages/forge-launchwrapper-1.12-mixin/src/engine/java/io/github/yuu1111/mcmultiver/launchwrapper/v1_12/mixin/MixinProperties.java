package io.github.yuu1111.mcmultiver.launchwrapper.v1_12.mixin;

import org.spongepowered.asm.service.IGlobalPropertyService;
import org.spongepowered.asm.service.IPropertyKey;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

public final class MixinProperties implements IGlobalPropertyService {
    private static final class Key implements IPropertyKey {}

    private final Map<String, Key> keys = new HashMap<>();
    private final Map<IPropertyKey, Object> values = new HashMap<>();

    @Override
    public IPropertyKey resolveKey(String name) {
        return keys.computeIfAbsent(name, ignored -> new Key());
    }

    @Override
    public <T> T getProperty(IPropertyKey key) {
        return getProperty(key, null);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T getProperty(IPropertyKey key, T fallback) {
        return (T) values.getOrDefault(key, fallback);
    }

    @Override
    public void setProperty(IPropertyKey key, Object value) {
        values.put(key, value);
    }

    @Override
    public String getPropertyString(IPropertyKey key, String fallback) {
        return Objects.toString(values.get(key), fallback);
    }
}
