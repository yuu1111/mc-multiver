package io.github.yuu1111.mcmultiver;

import groovy.lang.Closure;
import org.gradle.api.Action;

final class GroovyAction {
    private GroovyAction() {}

    static <T> Action<T> from(Closure<?> configure) {
        return target -> {
            Closure<?> closure = configure.rehydrate(target, configure.getOwner(), configure.getThisObject());
            closure.setResolveStrategy(Closure.DELEGATE_FIRST);
            if (closure.getMaximumNumberOfParameters() == 0) {
                closure.call();
            } else {
                closure.call(target);
            }
        };
    }
}
