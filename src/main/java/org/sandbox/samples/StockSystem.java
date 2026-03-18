package org.sandbox.samples;

import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

record Item(
        long id,
        boolean isExclusive
) {
}

record OrderEntry(
        long itemId,
        int count
) {
}

public class StockSystem {
    Map<Long, Item> itemInfo = new ConcurrentHashMap<>();
    Map<Long, Integer> storage = new ConcurrentHashMap<>();
    Map<Long, Map<Long, Integer>> orders = new ConcurrentHashMap<>(); // order entry is itemId to quantity

    List<OrderValidator> validators = new LinkedList<>();

    Map<Long, ReentrantLock> locks = new ConcurrentHashMap<>();

    private void refillItem(Long itemId, Integer quantity) {
        storage.compute(itemId, (k, v) -> v == null ? quantity : v + quantity);
    }

    private void addToOrder(Long orderId, Long itemId, Integer quantity) {
        var orderLock = locks.computeIfAbsent(orderId, (k) -> new ReentrantLock());
        orderLock.lock();
        try {
            var orderEntry = orders.computeIfAbsent(orderId, k -> new HashMap<>());
            var itemCount = orderEntry.getOrDefault(itemId, 0);

            // validate order changes
            List<String> errors = new LinkedList<>();
            for (var validator : validators) {
                if (validator.isApplicable(itemInfo.get(itemId))) {
                    if (!validator.isValid(itemCount, itemId, quantity)) {
                        errors.add(validator.getErrorDescription());
                    }
                }
            }
            if (!errors.isEmpty()) {
                throw new RuntimeException(String.join(";", errors));
            }

            // reduce items supply count
            storage.compute(itemId, (k, v) -> {
                        if (v == null || v - quantity < 0) {
                            throw new IllegalStateException("Not enough quantity");
                        } else {
                            return v - quantity;
                        }
                    }
            );

            orderEntry.put(itemId, itemCount + quantity);
        } finally {
            orderLock.unlock();
        }
    }
}


interface OrderValidator {
    boolean isApplicable(Item item);

    boolean isValid(Integer itemCount, Long itemId, Integer quantity);

    String getErrorDescription();
}

class ExclusiveItemsValidator implements OrderValidator {

    private final Integer EXCL_ITEM_THRESHOLD = 5;

    @Override
    public boolean isApplicable(Item item) {
        return item.isExclusive();
    }

    @Override
    public boolean isValid(Integer itemCount, Long itemId, Integer quantity) {
        return itemCount + quantity <= EXCL_ITEM_THRESHOLD;
    }

    @Override
    public String getErrorDescription() {
        return "Quantity should of exclusive items should be less then " + EXCL_ITEM_THRESHOLD;
    }
}

class TotalAddCountItemsValidator implements OrderValidator {

    private final Integer TOTAL_ITEM_THRESHOLD = 10;

    @Override
    public boolean isApplicable(Item item) {
        return true;
    }

    @Override
    public boolean isValid(Integer itemCount, Long itemId, Integer quantity) {
        return quantity <= TOTAL_ITEM_THRESHOLD;
    }

    @Override
    public String getErrorDescription() {
        return "Added quantity should be less then " + TOTAL_ITEM_THRESHOLD;
    }
}

interface GenInter<T1, T2> {
    T1 method1(T2 obj);
}

class DescDouble implements GenInter<Double, Integer> {

    @Override
    public Double method1(Integer obj) {
        return Double.valueOf(obj);
    }
}

class DescGen<T1, T2> implements GenInter<T1, T2> {

    @Override
    public T1 method1(T2 obj) {
        return null;
    }
}

class Separ1 <T> {
    public T get(T val){
        return val;
    }
}

class Separ2 {
    public <T> T get(T val){
        return val;
    }
}