import { expect, test } from '@playwright/test';
import {
  buildRelayNodeUrl,
  isAllowedRelayBaseUrl,
  normalizeRelayBaseUrl,
  toWebSocketUrl,
} from '../../src/app/lib/endpointContract';

const nodeId = 'c'.repeat(64);

test.describe('S17 endpoint contract', () => {
  test('preserves custom relay origins and scopes node URLs', () => {
    const relay = 'https://relay.example.test/custom/';
    expect(normalizeRelayBaseUrl(relay)).toBe('https://relay.example.test/custom');
    expect(buildRelayNodeUrl(relay, nodeId)).toBe(`https://relay.example.test/custom/node/${nodeId.toUpperCase()}`);
    expect(toWebSocketUrl(relay)).toBe('wss://relay.example.test/custom');
  });

  test('rejects insecure remote and credential-bearing relay authorities', () => {
    expect(isAllowedRelayBaseUrl('http://relay.example.test')).toBe(false);
    expect(isAllowedRelayBaseUrl('https://user:secret@relay.example.test')).toBe(false);
  });
});
