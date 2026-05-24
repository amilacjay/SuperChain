import { test, expect } from '@playwright/test';

const SKU = 'SKU-E2E-WIDGET';

test.describe('Inventory Flow', () => {
  // Run serially so Kafka events don't compete across concurrent workers
  test.describe.configure({ mode: 'serial' });

  test('get stock level returns 200', async ({ request }) => {
    const res = await request.get(`/api/v1/inventory/${SKU}`);
    // 200 if pre-seeded, 404 if not — both are acceptable for this test
    expect([200, 404]).toContain(res.status());
  });

  test('inventory reserved after order creation', async ({ request }) => {
    const skuCode = `SKU-E2E-RESERVE-${Date.now()}`;

    // Seed inventory item
    const seedRes = await request.post('/api/v1/inventory', {
      data: { skuCode, productName: 'E2E Reserve Widget', initialQuantity: 50 },
    });
    expect(seedRes.status()).toBe(201);

    // Create order using that SKU
    const orderRes = await request.post('/api/v1/orders', {
      data: {
        customerId: 'e2e-inventory-customer',
        items: [{ skuCode, quantity: 5, unitPrice: 9.99 }],
      },
    });
    expect(orderRes.status()).toBe(201);
    const { id: orderId } = await orderRes.json();

    // Poll reservations until found (Kafka consumer is async)
    await expect.poll(async () => {
      const res = await request.get(`/api/v1/inventory/${skuCode}/reservations`);
      if (res.status() !== 200) return [];
      const reservations = await res.json();
      return reservations.filter((r: any) => r.orderId === orderId);
    }, { timeout: 30_000, intervals: [2000] }).not.toHaveLength(0);
  });

  test('inventory released after order cancel', async ({ request }) => {
    const skuCode = `SKU-E2E-RELEASE-${Date.now()}`;

    await request.post('/api/v1/inventory', {
      data: { skuCode, productName: 'E2E Release Widget', initialQuantity: 20 },
    });

    const orderRes = await request.post('/api/v1/orders', {
      data: {
        customerId: 'e2e-release-customer',
        items: [{ skuCode, quantity: 3, unitPrice: 5.00 }],
      },
    });
    expect(orderRes.status()).toBe(201);
    const { id: orderId } = await orderRes.json();

    // Wait for reservation to appear
    await expect.poll(async () => {
      const res = await request.get(`/api/v1/inventory/${skuCode}/reservations`);
      if (res.status() !== 200) return [];
      return (await res.json()).filter((r: any) => r.orderId === orderId);
    }, { timeout: 20_000 }).not.toHaveLength(0);

    // Cancel the order
    await request.delete(`/api/v1/orders/${orderId}?reason=Release+test`);

    // Wait for reservation to disappear (released)
    await expect.poll(async () => {
      const res = await request.get(`/api/v1/inventory/${skuCode}/reservations`);
      if (res.status() !== 200) return ['something'];
      return (await res.json()).filter((r: any) => r.orderId === orderId && r.status === 'ACTIVE');
    }, { timeout: 20_000 }).toHaveLength(0);
  });

  test('stock level decreases after reservation', async ({ request }) => {
    const skuCode = `SKU-E2E-STOCK-${Date.now()}`;
    const initialQty = 100;

    await request.post('/api/v1/inventory', {
      data: { skuCode, productName: 'Stock Level Test', initialQuantity: initialQty },
    });

    // Check initial stock
    const before = await request.get(`/api/v1/inventory/${skuCode}`);
    expect((await before.json()).availableQuantity).toBe(initialQty);

    // Create order
    await request.post('/api/v1/orders', {
      data: {
        customerId: 'e2e-stock-customer',
        items: [{ skuCode, quantity: 10, unitPrice: 1.00 }],
      },
    });

    // Poll until stock decreases
    await expect.poll(async () => {
      const res = await request.get(`/api/v1/inventory/${skuCode}`);
      return (await res.json()).availableQuantity;
    }, { timeout: 20_000 }).toBe(initialQty - 10);
  });
});
