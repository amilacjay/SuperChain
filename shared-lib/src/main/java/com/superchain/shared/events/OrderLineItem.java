package com.superchain.shared.events;

import java.math.BigDecimal;

public record OrderLineItem(
        String skuCode,
        int quantity,
        BigDecimal unitPrice
) {}
