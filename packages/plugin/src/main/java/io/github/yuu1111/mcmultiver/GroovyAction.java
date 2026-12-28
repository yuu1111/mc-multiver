package io.github.yuu1111.mcmultiver;

import groovy.lang.Closure;
import org.gradle.api.Action;

final class GroovyAction {
    private GroovyAction() {}

    static <T> Action<T> from(Closure<?> configure) {
        return target -> {
            Closure<?> closure = bind(configure, target);
            if (closure.getMaximumNumberOfParameters() == 0) {
                closure.call();
            } else {
                closure.call(target);
            }
        };
    }

    private static Closure<?> bind(Closure<?> original, Object target) {
        Closure<?> bound = original.rehydrate(target, original.getOwner(), original.getThisObject());
        bound.setResolveStrategy(Closure.DELEGATE_FIRST);
        return bound;
    }
}
