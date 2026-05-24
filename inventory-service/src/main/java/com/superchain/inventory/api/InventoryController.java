package com.superchain.inventory.api;

import com.superchain.inventory.api.dto.*;
import com.superchain.inventory.application.InventoryService;
import com.superchain.inventory.domain.model.StockReservation;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.List;

@RestController
@RequestMapping("/api/v1/inventory")
public class InventoryController {

    private final InventoryService inventoryService;

    public InventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @PostMapping
    public ResponseEntity<Void> createItem(
            @Valid @RequestBody CreateInventoryRequest request,
            UriComponentsBuilder uriBuilder) {
        var item = inventoryService.createItem(request);
        var location = uriBuilder.path("/api/v1/inventory/{sku}").buildAndExpand(item.getSkuCode()).toUri();
        return ResponseEntity.created(location).build();
    }

    @GetMapping("/{skuCode}")
    public ResponseEntity<StockLevelResponse> getStockLevel(@PathVariable String skuCode) {
        return ResponseEntity.ok(inventoryService.getStockLevel(skuCode));
    }

    @PutMapping("/{skuCode}/adjust")
    public ResponseEntity<Void> adjustStock(
            @PathVariable String skuCode,
            @Valid @RequestBody AdjustStockRequest request) {
        inventoryService.adjustStock(skuCode, request.delta());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{skuCode}/reservations")
    public ResponseEntity<List<ReservationResponse>> getActiveReservations(@PathVariable String skuCode) {
        var reservations = inventoryService.getActiveReservations(skuCode)
                .stream()
                .map(this::toReservationResponse)
                .toList();
        return ResponseEntity.ok(reservations);
    }

    private ReservationResponse toReservationResponse(StockReservation r) {
        return new ReservationResponse(r.getId(), r.getOrderId(), r.getSkuCode(),
                r.getReservedQuantity(), r.getStatus(), r.getCreatedAt());
    }
}
