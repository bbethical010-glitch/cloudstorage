import React, { useState } from 'react';
import { Card } from '../ui/card';
import { Input } from '../ui/input';
import { Button } from '../ui/button';
import { deriveKey, setVaultKey } from '../../lib/crypto';
import { AndroidBrowser } from '../android/AndroidBrowser';
import { toast } from 'sonner';

export function VaultScreen() {
  const [unlocked, setUnlocked] = useState(false);
  const [acknowledged, setAcknowledged] = useState(false);
  const [password, setPassword] = useState('');

  const handleUnlock = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!password) {
      toast.error('Please enter a password');
      return;
    }
    try {
      const key = await deriveKey(password);
      setVaultKey(key);
      setUnlocked(true);
      toast.success('Vault unlocked');
    } catch (err) {
      toast.error('Failed to unlock vault');
    }
  };

  if (unlocked) {
    return <AndroidBrowser initialPath="/SecureVault" />;
  }

  return (
    <div className="flex flex-col items-center justify-center min-h-screen bg-[var(--surface-frost-white)] p-4 text-[#E5E7EB]">
      {!acknowledged ? (
        <Card className="w-full max-w-md p-8 bg-[var(--surface-frost-white)]/90 backdrop-blur-xl border-red-900/50 shadow-2xl shadow-red-900/20 rounded-3xl">
          <h2 className="text-2xl font-bold text-center text-red-500 mb-4 flex items-center justify-center gap-2">
            ⚠️ Critical Warning
          </h2>
          <p className="text-sm text-red-200 text-center mb-6 leading-relaxed">
            The Secure Vault uses True Zero-Knowledge End-to-End Encryption.
            <br/><br/>
            <strong>If you forget your Vault Password, your files are permanently lost with absolutely no recovery mechanism.</strong>
            <br/><br/>
            Neither we nor anyone else can recover them for you.
          </p>
          <Button 
            onClick={() => setAcknowledged(true)} 
            className="w-full h-12 bg-red-600 hover:bg-red-700 font-bold rounded-xl text-white"
          >
            I Understand and Accept the Risk
          </Button>
        </Card>
      ) : (
        <Card className="w-full max-w-sm p-8 bg-[var(--surface-frost-white)]/80 backdrop-blur-xl border-[#1F2937] shadow-2xl rounded-3xl">
          <h2 className="text-2xl font-bold text-center text-white mb-2">Secure Vault</h2>
          <p className="text-xs text-[#9CA3AF] text-center mb-6">Enter your vault password to continue.</p>
          <form onSubmit={handleUnlock} className="space-y-4">
            <Input 
              type="password" 
              placeholder="Vault Password" 
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              className="bg-[var(--surface-frost-white)] border-[#374151] text-white h-12 rounded-xl"
            />
            <Button type="submit" className="w-full h-12 bg-blue-600 hover:bg-blue-700 font-bold rounded-xl text-white">
              Unlock Vault
            </Button>
          </form>
        </Card>
      )}
    </div>
  );
}
