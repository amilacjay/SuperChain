package com.superchain.inventory.application;

import com.superchain.inventory.application.port.InventoryCachePort;
import com.superchain.inventory.application.port.InventoryEventPublisher;
import com.superchain.inventory.application.port.InventoryRepository;
import com.superchain.inventory.api.dto.CreateInventoryRequest;
import com.superchain.inventory.api.dto.StockLevelResponse;
import com.superchain.inventory.domain.model.InventoryItem;
import com.superchain.inventory.domain.model.ReservationStatus;
import com.superchain.inventory.domain.model.StockReservation;
import com.superchain.shared.events.InventoryReleasedEvent;
import com.superchain.shared.events.InventoryReservedEvent;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

@Service
@Transactional
public class InventoryService {

    private static final Logger log = LoggerFactory.getLogger(InventoryService.class);

    static final String TOPIC_RESERVED = "superchain.inventory.reserved";
    static final String TOPIC_RELEASED = "superchain.inventory.released";

    private final InventoryRepository     inventoryRepository;
    private final InventoryCachePort      cachePort;
    private final InventoryEventPublisher eventPublisher;

    // Cache hit/miss counters for custom Micrometer gauge
    private final AtomicLong cacheHits   = new AtomicLong(0);
    private final AtomicLong cacheMisses = new AtomicLong(0);

    public InventoryService(InventoryRepository inventoryRepository,
                            InventoryCachePort cachePort,
                            InventoryEventPublisher eventPublisher,
                            MeterRegistry meterRegistry) {
        this.inventoryRepository = inventoryRepository;
        this.cachePort           = cachePort;
        this.eventPublisher      = eventPublisher;

        // Register cache hit ratio as a Gauge metric
        meterRegistry.gauge("inventory.cache.hit.ratio", this, service -> {
            long hits   = service.cacheHits.get();
            long misses = service.cacheMisses.get();
            long total  = hits + misses;
            return total == 0 ? 0.0 : (double) hits / total;
        });
    }

    public InventoryItem createItem(CreateInventoryRequest request) {
        if (inventoryRepository.findBySkuCode(request.skuCode()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "SKU already exists: " + request.skuCode());
        }
        var item = new InventoryItem(request.skuCode(), request.productName(), request.initialQuantity());
        return inventoryRepository.save(item);
    }

    @Retryable(retryFor = ObjectOptimisticLockingFailureException.class,
               maxAttempts = 3,
               backoff = @Backoff(delay = 100))
    public void reserveStock(String orderId, String skuCode, int quantity) {
        // Idempotency: skip if already reserved for this order+sku
        if (inventoryRepository.findActiveReservation(orderId, skuCode).isPresent()) {
            log.debug("Skipping duplicate reservation for orderId={} skuCode={}", orderId, skuCode);
            return;
        }

        var item = findItemOrThrow(skuCode);
        item.reserve(quantity);
        inventoryRepository.save(item);

        var reservation = new StockReservation(orderId, skuCode, quantity);
        inventoryRepository.saveReservation(reservation);

        cachePort.evict(skuCode);

        var event = new InventoryReservedEvent(
                UUID.randomUUID().toString(),
                orderId,
                Instant.now(),
                orderId,
                skuCode,
                quantity
        );
        eventPublisher.publish(TOPIC_RESERVED, orderId, event);
        log.info("Reserved {} units of {} for order {}", quantity, skuCode, orderId);
    }

    @Retryable(retryFor = ObjectOptimisticLockingFailureException.class,
               maxAttempts = 3,
               backoff = @Backoff(delay = 100))
    public void releaseStock(String orderId) {
        var reservations = inventoryRepository.findReservationsByOrderId(orderId, ReservationStatus.ACTIVE);
        if (reservations.isEmpty()) {
            log.debug("No active reservations to release for orderId={}", orderId);
            return;
        }

        for (var reservation : reservations) {
            var item = findItemOrThrow(reservation.getSkuCode());
            item.release(reservation.getReservedQuantity());
            inventoryRepository.save(item);
            reservation.release();
            inventoryRepository.saveReservation(reservation);
            cachePort.evict(reservation.getSkuCode());

            var event = new InventoryReleasedEvent(
                    UUID.randomUUID().toString(),
                    orderId,
                    Instant.now(),
                    orderId,
                    reservation.getSkuCode(),
                    reservation.getReservedQuantity()
            );
            eventPublisher.publish(TOPIC_RELEASED, orderId, event);
        }
        log.info("Released all reservations for order {}", orderId);
    }

    @Transactional(readOnly = true)
    public StockLevelResponse getStockLevel(String skuCode) {
        // Cache-aside: check Redis first
        var cached = cachePort.getAvailableStock(skuCode);
        if (cached.isPresent()) {
            cacheHits.incrementAndGet();
            var item = findItemOrThrow(skuCode);
            return new StockLevelResponse(skuCode, item.getProductName(), cached.get(),
                    item.getReservedQuantity(), item.getTotalQuantity(), true);
        }

        cacheMisses.incrementAndGet();
        var item = findItemOrThrow(skuCode);
        cachePort.putAvailableStock(skuCode, item.getAvailableQuantity());
        return new StockLevelResponse(skuCode, item.getProductName(), item.getAvailableQuantity(),
                item.getReservedQuantity(), item.getTotalQuantity(), false);
    }

    public void adjustStock(String skuCode, int delta) {
        var item = findItemOrThrow(skuCode);
        item.adjustStock(delta);
        inventoryRepository.save(item);
        cachePort.evict(skuCode);
    }

    @Transactional(readOnly = true)
    public List<StockReservation> getActiveReservations(String skuCode) {
        return inventoryRepository.findReservationsBySkuCode(skuCode, ReservationStatus.ACTIVE);
    }

    private InventoryItem findItemOrThrow(String skuCode) {
        return inventoryRepository.findBySkuCode(skuCode)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Inventory item not found: " + skuCode));
    }
}
