import jwt from 'jsonwebtoken';
import * as fs from 'fs';
import * as path from 'path';

/**
 * Generates a test JWT using the dev RSA private key.
 * Runs once before all test suites.
 */
async function globalSetup() {
  const privateKeyPath = process.env.TEST_JWT_PRIVATE_KEY_PATH
      || path.join(__dirname, '../keys/dev-private.pem');

  const privateKeyEnv = process.env.TEST_JWT_PRIVATE_KEY;

  let privateKey: string;
  if (privateKeyEnv) {
    // Support inline PEM from CI (newlines escaped as \n)
    privateKey = privateKeyEnv.replace(/\\n/g, '\n');
  } else if (fs.existsSync(privateKeyPath)) {
    privateKey = fs.readFileSync(privateKeyPath, 'utf-8');
  } else {
    throw new Error(
      `JWT private key not found.\n` +
      `  File checked: ${privateKeyPath}\n` +
      `  Fix: run 'bash scripts/generate-keys.sh' or set TEST_JWT_PRIVATE_KEY env var.`
    );
  }

  const token = jwt.sign(
    {
      sub:   'test-user-001',
      email: 'test@superchain.com',
      roles: ['ROLE_USER', 'ROLE_ADMIN'],
      iss:   'superchain',
      aud:   'superchain-api',
    },
    privateKey,
    {
      algorithm: 'RS256',
      expiresIn: '1h',
    }
  );

  process.env.TEST_JWT_TOKEN = token;
  console.log('✅ Test JWT generated successfully');

  // Seed shared SKUs so the inventory consumer can process order-flow events without 404 errors.
  // Order-flow tests create orders with these SKUs; without inventory records the consumer
  // retries 3× per message, blocking the consumer group for ~3s each and delaying inventory tests.
  const baseURL = process.env.BASE_URL || 'http://localhost:8080';
  const sharedSkus = [
    { skuCode: 'SKU-E2E-WIDGET',       productName: 'E2E Widget',             initialQuantity: 10000 },
    { skuCode: 'SKU-RATE-LIMIT',       productName: 'Rate Limit Test SKU',    initialQuantity: 10000 },
    { skuCode: 'SKU-E2E-NOTIF',        productName: 'E2E Notification SKU',   initialQuantity: 10000 },
    { skuCode: 'SKU-E2E-NOTIF-SINGLE', productName: 'E2E Notif Single SKU',   initialQuantity: 10000 },
  ];
  for (const item of sharedSkus) {
    try {
      const res = await fetch(`${baseURL}/api/v1/inventory`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'Authorization': `Bearer ${token}` },
        body: JSON.stringify(item),
      });
      if (res.status === 201)  console.log(`  ✅ Seeded inventory: ${item.skuCode}`);
      else if (res.status === 409) console.log(`  ℹ️  Already exists: ${item.skuCode}`);
      else console.warn(`  ⚠️  Seeding ${item.skuCode} returned HTTP ${res.status}`);
    } catch (e) {
      console.warn(`  ⚠️  Could not seed ${item.skuCode}: ${e}`);
    }
  }
}

export default globalSetup;
