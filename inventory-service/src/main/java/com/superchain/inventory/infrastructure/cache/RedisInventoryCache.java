package com.superchain.inventory.infrastructure.cache;

import com.superchain.inventory.application.port.InventoryCachePort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

@Component
public class RedisInventoryCache implements InventoryCachePort {

    private static final Logger log = LoggerFactory.getLogger(RedisInventoryCache.class);
    private static final String KEY_PREFIX = "inventory:stock:";
    private static final Duration TTL = Duration.ofMinutes(5);

    private final StringRedisTemplate redisTemplate;

    public RedisInventoryCache(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public Optional<Integer> getAvailableStock(String skuCode) {
        try {
            var value = redisTemplate.opsForValue().get(key(skuCode));
            return Optional.ofNullable(value).map(Integer::parseInt);
        } catch (Exception e) {
            log.warn("Redis read failed for skuCode={}: {}", skuCode, e.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public void putAvailableStock(String skuCode, int quantity) {
        try {
            redisTemplate.opsForValue().set(key(skuCode), String.valueOf(quantity), TTL);
        } catch (Exception e) {
            log.warn("Redis write failed for skuCode={}: {}", skuCode, e.getMessage());
        }
    }

    @Override
    public void evict(String skuCode) {
        try {
            redisTemplate.delete(key(skuCode));
        } catch (Exception e) {
            log.warn("Redis evict failed for skuCode={}: {}", skuCode, e.getMessage());
        }
    }

    private String key(String skuCode) {
        return KEY_PREFIX + skuCode;
    }
}
