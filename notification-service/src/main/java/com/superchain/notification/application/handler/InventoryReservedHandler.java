package com.superchain.notification.application.handler;

import com.superchain.shared.events.InventoryReservedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class InventoryReservedHandler {

    private static final Logger log = LoggerFactory.getLogger(InventoryReservedHandler.class);

    public void handle(InventoryReservedEvent event) {
        log.info("[INVENTORY] Reserved {} units of SKU {} for order {}",
                event.reservedQuantity(), event.skuCode(), event.orderId());
    }
}
