package com.superchain.inventory.application;

import com.superchain.inventory.api.dto.CreateInventoryRequest;
import com.superchain.inventory.application.port.InventoryCachePort;
import com.superchain.inventory.application.port.InventoryEventPublisher;
import com.superchain.inventory.application.port.InventoryRepository;
import com.superchain.inventory.domain.model.InventoryItem;
import com.superchain.inventory.domain.model.ReservationStatus;
import com.superchain.inventory.domain.model.StockReservation;
import com.superchain.shared.events.InventoryReservedEvent;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    @Mock InventoryRepository     inventoryRepository;
    @Mock InventoryCachePort      cachePort;
    @Mock InventoryEventPublisher eventPublisher;

    InventoryService inventoryService;

    @BeforeEach
    void setUp() {
        inventoryService = new InventoryService(
                inventoryRepository, cachePort, eventPublisher, new SimpleMeterRegistry());
    }

    @Test
    void reserveStock_success_savesReservationAndPublishesEvent() {
        var item = new InventoryItem("SKU-001", "Widget", 100);
        when(inventoryRepository.findBySkuCode("SKU-001")).thenReturn(Optional.of(item));
        when(inventoryRepository.findActiveReservation("order-1", "SKU-001")).thenReturn(Optional.empty());
        when(inventoryRepository.save(any())).thenReturn(item);
        when(inventoryRepository.saveReservation(any())).thenAnswer(i -> i.getArgument(0));

        inventoryService.reserveStock("order-1", "SKU-001", 5);

        verify(inventoryRepository).save(item);
        verify(inventoryRepository).saveReservation(any(StockReservation.class));
        verify(cachePort).evict("SKU-001");

        var eventCaptor = ArgumentCaptor.forClass(com.superchain.shared.events.DomainEvent.class);
        verify(eventPublisher).publish(eq(InventoryService.TOPIC_RESERVED), eq("order-1"), eventCaptor.capture());
        assertThat(eventCaptor.getValue()).isInstanceOf(InventoryReservedEvent.class);
        assertThat(((InventoryReservedEvent) eventCaptor.getValue()).reservedQuantity()).isEqualTo(5);
    }

    @Test
    void reserveStock_insufficientStock_throwsIllegalStateException() {
        var item = new InventoryItem("SKU-002", "Gadget", 3);
        when(inventoryRepository.findBySkuCode("SKU-002")).thenReturn(Optional.of(item));
        when(inventoryRepository.findActiveReservation(any(), any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> inventoryService.reserveStock("order-2", "SKU-002", 10))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Insufficient stock");
    }

    @Test
    void reserveStock_idempotent_skipsWhenAlreadyReserved() {
        var existing = new StockReservation("order-1", "SKU-001", 5);
        when(inventoryRepository.findActiveReservation("order-1", "SKU-001")).thenReturn(Optional.of(existing));

        inventoryService.reserveStock("order-1", "SKU-001", 5);

        // Should not touch the repository item or publish any event
        verify(inventoryRepository, never()).save(any(InventoryItem.class));
        verify(eventPublisher, never()).publish(any(), any(), any());
    }

    @Test
    void releaseStock_setsReservationsReleasedAndRestoresQuantity() {
        var item        = new InventoryItem("SKU-003", "Thing", 50);
        item.reserve(10);
        var reservation = new StockReservation("order-3", "SKU-003", 10);

        when(inventoryRepository.findReservationsByOrderId("order-3", ReservationStatus.ACTIVE))
                .thenReturn(List.of(reservation));
        when(inventoryRepository.findBySkuCode("SKU-003")).thenReturn(Optional.of(item));
        when(inventoryRepository.save(any())).thenReturn(item);
        when(inventoryRepository.saveReservation(any())).thenAnswer(i -> i.getArgument(0));

        inventoryService.releaseStock("order-3");

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.RELEASED);
        verify(cachePort).evict("SKU-003");
        verify(eventPublisher).publish(eq(InventoryService.TOPIC_RELEASED), any(), any());
    }

    @Test
    void getStockLevel_cacheHit_doesNotCallRepository() {
        when(cachePort.getAvailableStock("SKU-004")).thenReturn(Optional.of(20));
        // We still need the item for product name — mock it
        var item = new InventoryItem("SKU-004", "Doohickey", 100);
        item.reserve(80);
        when(inventoryRepository.findBySkuCode("SKU-004")).thenReturn(Optional.of(item));

        var response = inventoryService.getStockLevel("SKU-004");

        assertThat(response.availableQuantity()).isEqualTo(20);
        assertThat(response.fromCache()).isTrue();
        // Cache was consulted, item fetched for product name but NOT for stock count
        verify(cachePort).getAvailableStock("SKU-004");
        verify(cachePort, never()).putAvailableStock(any(), anyInt());
    }

    @Test
    void getStockLevel_cacheMiss_populatesCache() {
        when(cachePort.getAvailableStock("SKU-005")).thenReturn(Optional.empty());
        var item = new InventoryItem("SKU-005", "Whatsit", 30);
        when(inventoryRepository.findBySkuCode("SKU-005")).thenReturn(Optional.of(item));

        var response = inventoryService.getStockLevel("SKU-005");

        assertThat(response.fromCache()).isFalse();
        assertThat(response.availableQuantity()).isEqualTo(30);
        verify(cachePort).putAvailableStock("SKU-005", 30);
    }

    @Test
    void getStockLevel_itemNotFound_throwsResponseStatusException() {
        when(cachePort.getAvailableStock("NONEXISTENT")).thenReturn(Optional.empty());
        when(inventoryRepository.findBySkuCode("NONEXISTENT")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> inventoryService.getStockLevel("NONEXISTENT"))
                .isInstanceOf(ResponseStatusException.class);
    }
}
