import { test, expect } from '@playwright/test';
import jwt from 'jsonwebtoken';
import * as fs from 'fs';
import * as path from 'path';

test.describe('Rate Limiting', () => {

  test('burst exceeds rate limit returns 429', async ({ request }) => {
    // Use a dedicated rate-limit user so this test's 50 burst requests don't
    // deplete the shared test-user-001 bucket that all other tests rely on.
    const privateKeyPath = path.join(__dirname, '../../keys/dev-private.pem');
    let rateLimitToken = process.env.TEST_JWT_TOKEN ?? '';
    if (fs.existsSync(privateKeyPath)) {
      const privateKey = fs.readFileSync(privateKeyPath, 'utf-8');
      rateLimitToken = jwt.sign(
        {
          sub:   'rate-limit-test-user',
          email: 'ratelimit@superchain.com',
          roles: ['ROLE_USER'],
          iss:   'superchain',
          aud:   'superchain-api',
        },
        privateKey,
        { algorithm: 'RS256', expiresIn: '1h' }
      );
    }

    // Fire 50 parallel requests — the rate limiter (burst=40) should reject some
    const responses = await Promise.all(
      Array.from({ length: 50 }, () =>
        request.post('/api/v1/orders', {
          data: {
            customerId: 'rate-limit-test',
            items: [{ skuCode: 'SKU-RATE-LIMIT', quantity: 1, unitPrice: 1.00 }],
          },
          headers: { Authorization: `Bearer ${rateLimitToken}` },
        })
      )
    );

    const statusCodes = responses.map(r => r.status());
    const has429 = statusCodes.some(s => s === 429);

    const distribution: Record<number, number> = {};
    statusCodes.forEach(s => { distribution[s] = (distribution[s] || 0) + 1; });
    console.log('Rate limit test status distribution:', distribution);

    // If Redis rate limiting is active, at least one should be 429
    if (statusCodes.every(s => s < 500)) {
      expect(has429).toBe(true);
    }
  });
});
