import { test, expect } from '@playwright/test';
import jwt from 'jsonwebtoken';
import * as fs from 'fs';
import * as path from 'path';

test.describe('Authentication', () => {

  test('missing Authorization header returns 401', async ({ request }) => {
    const res = await request.get('/api/v1/orders', {
      headers: { Authorization: '' },  // override the global auth header
    });
    expect(res.status()).toBe(401);
  });

  test('invalid JWT token returns 401', async ({ request }) => {
    const res = await request.get('/api/v1/orders', {
      headers: { Authorization: 'Bearer this.is.not.valid' },
    });
    expect(res.status()).toBe(401);
  });

  test('expired JWT returns 401', async ({ request }) => {
    const privateKeyPath = path.join(__dirname, '../../keys/dev-private.pem');
    if (!fs.existsSync(privateKeyPath)) {
      test.skip(true, 'Dev private key not available — skipping expired JWT test');
      return;
    }

    const privateKey  = fs.readFileSync(privateKeyPath, 'utf-8');
    const expiredToken = jwt.sign(
      { sub: 'user', email: 'e@test.com', roles: ['ROLE_USER'], iss: 'superchain', aud: 'superchain-api' },
      privateKey,
      { algorithm: 'RS256', expiresIn: -1 }  // Already expired
    );

    const res = await request.get('/api/v1/orders', {
      headers: { Authorization: `Bearer ${expiredToken}` },
    });
    expect(res.status()).toBe(401);
  });

  test('valid JWT allows access to orders endpoint', async ({ request }) => {
    // Uses the global TEST_JWT_TOKEN set in globalSetup
    const res = await request.get('/api/v1/orders');
    // 429 is a valid "auth succeeded" outcome — JWT was validated, rate limiter triggered
    expect([200, 204, 429]).toContain(res.status());
  });

  test('actuator health is accessible without auth', async ({ request }) => {
    const res = await request.get('/actuator/health', {
      headers: { Authorization: '' },  // Remove auth header
    });
    expect(res.status()).toBe(200);
  });
});
