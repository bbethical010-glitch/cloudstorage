import { expect, test } from '@playwright/test';

const fixture = '/tests/relay-auth/fixture.html';
const password = 'correct horse battery staple';
const knownMetadata = {
  format: 'easy-storage-vault',
  version: 1,
  kdf: {
    version: 1,
    algorithm: 'PBKDF2-HMAC-SHA-256',
    iterations: 600000,
    salt: 'AAECAwQFBgcICQoLDA0ODw',
  },
  verifier: 'RVNDVgEDEBESExQVFhcYGRobaXMOvD2M3Bi52_6t4YUVj31Mt5LjFb_NqlVpx76IlD75ANzoXiNqPRJBxui3vg',
};

test.describe('S14 encrypted vault contract', () => {
  test.beforeEach(async ({ page }) => {
    await page.goto(fixture);
  });

  test('unlocks the fixed v1 verifier vector and keeps only a memory key', async ({ page }) => {
    const result = await page.evaluate(async ({ password, metadata }) => {
      const vault = await import('/src/app/lib/crypto.ts');
      await vault.lockVault();
      await vault.unlockVault(password, metadata as any);
      const active = await vault.getVaultKey();
      const keyId = vault.getVaultKeyId();
      const rawKey = sessionStorage.getItem('vault_raw_key');
      vault.lockVault();
      return { active: active !== null, keyId, rawKey, afterLock: await vault.getVaultKey() };
    }, { password, metadata: knownMetadata });

    expect(result).toEqual({
      active: true,
      keyId: `vault-v1-${knownMetadata.kdf.salt}`,
      rawKey: null,
      afterLock: null,
    });
  });

  test('rejects wrong passwords and verifier tampering without retaining a key', async ({ page }) => {
    const result = await page.evaluate(async ({ password, metadata }) => {
      const vault = await import('/src/app/lib/crypto.ts');
      const attempt = async (candidate: any) => {
        await vault.lockVault();
        try {
          await vault.unlockVault(password, candidate);
          return { rejected: false, active: (await vault.getVaultKey()) !== null };
        } catch (error) {
          return { rejected: String(error).includes('VAULT_UNLOCK_FAILED'), active: (await vault.getVaultKey()) !== null };
        }
      };
      const wrongPassword = await (async () => {
        await vault.lockVault();
        try {
          await vault.unlockVault('wrong horse battery staple', metadata as any);
          return { rejected: false, active: (await vault.getVaultKey()) !== null };
        } catch (error) {
          return { rejected: String(error).includes('VAULT_UNLOCK_FAILED'), active: (await vault.getVaultKey()) !== null };
        }
      })();
      const verifier = metadata.verifier.slice(0, -1) + (metadata.verifier.endsWith('A') ? 'B' : 'A');
      const tampered = await attempt({ ...metadata, verifier });
      return { wrongPassword, tampered };
    }, { password, metadata: knownMetadata });

    expect(result).toEqual({
      wrongPassword: { rejected: true, active: false },
      tampered: { rejected: true, active: false },
    });
  });

  test('authenticates chunk and filename envelopes and rejects tampering', async ({ page }) => {
    const result = await page.evaluate(async ({ password }) => {
      const vault = await import('/src/app/lib/crypto.ts');
      const created = await vault.createVaultMetadata(password);
      const source = new TextEncoder().encode('vault payload with authenticated bytes');
      const encrypted = await vault.encryptChunk(created.key, source);
      const decrypted = await vault.decryptChunk(created.key, encrypted);
      const filenameA = await vault.encryptFilename(created.key, 'report—秘密.txt');
      const filenameB = await vault.encryptFilename(created.key, 'report—秘密.txt');
      const decryptedName = await vault.decryptFilename(created.key, filenameA);
      const tampered = encrypted.slice();
      tampered[tampered.length - 1] ^= 1;
      let tamperRejected = false;
      try {
        await vault.decryptChunk(created.key, tampered);
      } catch (error) {
        tamperRejected = String(error).includes('VAULT_TAMPERED');
      }
      return {
        metadata: created.metadata,
        roundTrip: new TextDecoder().decode(decrypted),
        overhead: encrypted.length - source.length,
        filenameSuffix: filenameA.endsWith('.vault1'),
        randomizedNames: filenameA !== filenameB,
        decryptedName,
        tamperRejected,
      };
    }, { password });

    expect(result.metadata).toMatchObject({ format: 'easy-storage-vault', version: 1 });
    expect(result.roundTrip).toBe('vault payload with authenticated bytes');
    expect(result.overhead).toBe(34);
    expect(result.filenameSuffix).toBe(true);
    expect(result.randomizedNames).toBe(true);
    expect(result.decryptedName).toBe('report—秘密.txt');
    expect(result.tamperRejected).toBe(true);
  });

  test('clears legacy raw-key residue and rejects malformed metadata', async ({ page }) => {
    const result = await page.evaluate(async () => {
      const vault = await import('/src/app/lib/crypto.ts');
      sessionStorage.setItem('vault_raw_key', 'legacy-raw-key');
      await vault.lockVault();
      let malformedRejected = false;
      try {
        await vault.unlockVault('correct horse battery staple', { format: 'easy-storage-vault', version: 1 } as any);
      } catch (error) {
        malformedRejected = String(error).includes('VAULT_FORMAT_INVALID');
      }
      return { rawKey: sessionStorage.getItem('vault_raw_key'), active: await vault.getVaultKey(), malformedRejected };
    });

    expect(result).toEqual({ rawKey: null, active: null, malformedRejected: true });
  });

  test('reuses stored encrypted names for lookup instead of re-encrypting them', async ({ page }) => {
    const result = await page.evaluate(async ({ password }) => {
      const vault = await import('/src/app/lib/crypto.ts');
      const storage = await import('/src/app/lib/StorageAdapter.ts');
      const created = await vault.createVaultMetadata(password);
      const storedName = await vault.encryptFilename(created.key, 'old.txt');
      const requests: Array<{ endpoint: string; body?: string }> = [];
      const apiFetch = async (endpoint: string, options: RequestInit = {}) => {
        requests.push({ endpoint, body: typeof options.body === 'string' ? options.body : undefined });
        return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
      };
      await storage.StorageAdapter.renameItem({ path: 'SecureVault', id: storedName, newName: 'new.txt' }, apiFetch);
      await storage.StorageAdapter.deleteItem({ path: 'SecureVault', id: storedName }, apiFetch);
      const renameBody = new URLSearchParams(requests[0].body);
      const deleteQuery = new URL(requests[1].endpoint, location.origin).searchParams;
      return {
        renameIdPreserved: renameBody.get('id') === storedName,
        deleteIdPreserved: deleteQuery.get('id') === storedName,
        newNameIsEncrypted: renameBody.get('newName') !== 'new.txt' && renameBody.get('newName')?.endsWith('.vault1'),
      };
    }, { password });

    expect(result).toEqual({ renameIdPreserved: true, deleteIdPreserved: true, newNameIsEncrypted: true });
  });
});
