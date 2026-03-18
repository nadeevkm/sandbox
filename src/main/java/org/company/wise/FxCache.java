package org.company.wise;

import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

/*
    Provided by Irina Vasileva
 */
public class FxCache<KEY, VAL> {
    private final Map<KEY, TimedValue<VAL>> objects = new ConcurrentHashMap<>();

    private final int ttl;

    private final Function<KEY, VAL> dataProvider;

    private final Clock clock;

    public FxCache(int ttl, Function<KEY, VAL> provider, Clock clock) {
        this.ttl = ttl;
        dataProvider = provider;
        this.clock = clock;
    }

    public FxCache(int ttl, Function<KEY, VAL> provider) {
        this(ttl, provider, Clock.systemUTC());
    }

    public VAL get(KEY key) {
        return getOrLoad(key).value;
    }

    private TimedValue<VAL> getOrLoad(KEY key) {
        cleanUpCheck();

        long now = clock.millis();

        if (objects.containsKey(key))
            return objects.computeIfAbsent(key, ignore -> new TimedValue<>(notNull(dataProvider.apply(key)), now));
        else
            return objects.computeIfPresent(key, (k, v) -> {
                if (v.loadedAt + ttl >= now)
                    return v;
                else
                    return new TimedValue<>(notNull(dataProvider.apply(key)), now);
            });
    }

    private void cleanUpCheck() {
        if(objects.size() > 1_000) {

        }
    }

    private VAL notNull(VAL val) {
        if(val == null)
            throw new RuntimeException("Not null");

        return val;
    }

    private static class TimedValue<VAL> {
        private final VAL value;

        private final long loadedAt;

        private TimedValue(VAL value, long at) {
            this.value = value;
            loadedAt = at;
        }
    }


}
