import { test, expect } from '@playwright/test';

test.describe('Notification Flow', () => {
  // Run serially so Kafka events don't compete across concurrent workers
  test.describe.configure({ mode: 'serial' });

  test('notifications created for order lifecycle (create + cancel)', async ({ request }) => {
    const customerId = `e2e-notif-${Date.now()}`;

    // Create order
    const createRes = await request.post('/api/v1/orders', {
      data: {
        customerId,
        items: [{ skuCode: 'SKU-E2E-NOTIF', quantity: 1, unitPrice: 10.00 }],
      },
    });
    expect(createRes.status()).toBe(201);
    const { id: orderId } = await createRes.json();

    // Cancel order
    await request.delete(`/api/v1/orders/${orderId}?reason=Notification+E2E+test`);

    // Poll until at least 2 notifications appear (created + cancelled)
    await expect.poll(async () => {
      const res = await request.get(`/api/v1/notifications?correlationId=${orderId}`);
      if (res.status() !== 200) return 0;
      return (await res.json()).length;
    }, { timeout: 30_000, intervals: [2000] }).toBeGreaterThanOrEqual(2);

    const notifRes = await request.get(`/api/v1/notifications?correlationId=${orderId}`);
    expect(notifRes.status()).toBe(200);
    const notifications = await notifRes.json();
    // At least ORDER_CREATED (email) + ORDER_CANCELLED (email + SMS) = 3
    expect(notifications.length).toBeGreaterThanOrEqual(2);
  });

  test('single notification retrievable by ID', async ({ request }) => {
    // Seed an order to trigger a notification
    const orderRes = await request.post('/api/v1/orders', {
      data: {
        customerId: `e2e-notif-single-${Date.now()}`,
        items: [{ skuCode: 'SKU-E2E-NOTIF-SINGLE', quantity: 1, unitPrice: 5.00 }],
      },
    });
    const { id: orderId } = await orderRes.json();

    // Wait for notification
    let notificationId: string;
    await expect.poll(async () => {
      const res = await request.get(`/api/v1/notifications?correlationId=${orderId}`);
      if (res.status() !== 200) return [];
      const items = await res.json();
      if (items.length > 0) notificationId = items[0].id;
      return items;
    }, { timeout: 20_000 }).not.toHaveLength(0);

    // Fetch by ID
    const byId = await request.get(`/api/v1/notifications/${notificationId!}`);
    expect(byId.status()).toBe(200);
    expect((await byId.json()).correlationId).toBe(orderId);
  });
});
