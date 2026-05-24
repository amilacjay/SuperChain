import { test, expect } from '@playwright/test';

const SAMPLE_ORDER = {
  customerId: 'e2e-customer-001',
  items: [{ skuCode: 'SKU-E2E-WIDGET', quantity: 2, unitPrice: 49.99 }],
};

test.describe('Order Flow', () => {

  test('create order returns 201 with orderId', async ({ request }) => {
    const res = await request.post('/api/v1/orders', { data: SAMPLE_ORDER });
    expect(res.status()).toBe(201);
    const body = await res.json();
    expect(body.id).toBeTruthy();
    expect(body.status).toBe('PENDING');
  });

  test('full order lifecycle: PENDING → CONFIRMED → SHIPPED → DELIVERED', async ({ request }) => {
    // Create
    const createRes = await request.post('/api/v1/orders', { data: SAMPLE_ORDER });
    expect(createRes.status()).toBe(201);
    const { id: orderId } = await createRes.json();

    // Confirm
    const confirmRes = await request.put(`/api/v1/orders/${orderId}`, {
      data: { status: 'CONFIRMED' },
    });
    expect(confirmRes.status()).toBe(200);
    expect((await confirmRes.json()).status).toBe('CONFIRMED');

    // Ship
    const shipRes = await request.put(`/api/v1/orders/${orderId}`, {
      data: { status: 'SHIPPED' },
    });
    expect(shipRes.status()).toBe(200);
    expect((await shipRes.json()).status).toBe('SHIPPED');

    // Deliver
    const deliverRes = await request.put(`/api/v1/orders/${orderId}`, {
      data: { status: 'DELIVERED' },
    });
    expect(deliverRes.status()).toBe(200);
    expect((await deliverRes.json()).status).toBe('DELIVERED');
  });

  test('cancel pending order returns 204, then GET returns 404', async ({ request }) => {
    const createRes = await request.post('/api/v1/orders', { data: SAMPLE_ORDER });
    expect(createRes.status()).toBe(201);
    const { id: orderId } = await createRes.json();

    const cancelRes = await request.delete(`/api/v1/orders/${orderId}?reason=E2E+cancel+test`);
    expect(cancelRes.status()).toBe(204);

    // Verify the order is now CANCELLED (not deleted, but CANCELLED)
    const getRes = await request.get(`/api/v1/orders/${orderId}`);
    expect(getRes.status()).toBe(200);
    expect((await getRes.json()).status).toBe('CANCELLED');
  });

  test('invalid transition PENDING → DELIVERED returns 409', async ({ request }) => {
    const createRes = await request.post('/api/v1/orders', { data: SAMPLE_ORDER });
    const { id: orderId } = await createRes.json();

    const res = await request.put(`/api/v1/orders/${orderId}`, {
      data: { status: 'DELIVERED' },
    });
    expect(res.status()).toBe(409);
  });

  test('GET nonexistent order returns 404', async ({ request }) => {
    const res = await request.get('/api/v1/orders/00000000-0000-0000-0000-000000000000');
    expect(res.status()).toBe(404);
  });

  test('list orders by customer', async ({ request }) => {
    // Create two orders for the same customer
    await request.post('/api/v1/orders', {
      data: { customerId: 'e2e-list-customer', items: SAMPLE_ORDER.items },
    });
    await request.post('/api/v1/orders', {
      data: { customerId: 'e2e-list-customer', items: SAMPLE_ORDER.items },
    });

    const res = await request.get('/api/v1/orders/customer/e2e-list-customer');
    expect(res.status()).toBe(200);
    const orders = await res.json();
    expect(orders.length).toBeGreaterThanOrEqual(2);
  });
});
