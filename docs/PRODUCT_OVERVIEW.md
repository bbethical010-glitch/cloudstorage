> **Production Documentation:** For authoritative technical architecture, exact measured limits, and repair records, see [PRODUCTION_REPAIR_PLAN.md](PRODUCTION_REPAIR_PLAN.md) and [production/S24_DOCUMENTATION_RECONCILIATION.md](production/S24_DOCUMENTATION_RECONCILIATION.md).

# Easy Storage Cloud — Your Phone is Your Cloud 🚀

Easy Storage Cloud transforms an Android device into a private, self-hosted personal storage node accessible directly from any modern web browser or second Android device.

---

## 🌟 The Core Concept: How It Works

### 🏢 The Centralized Cloud
Conventional cloud services require you to upload your personal files to corporate data centers. If network connectivity to their servers fails or subscription tiers lapse, access is restricted, and files may be indexed or scanned for marketing analytics.

### 📱 The Easy Storage Way (Self-Hosted Peer-to-Peer)
Easy Storage Cloud hosts your files directly on your physical Android hardware:
- **Direct P2P Transfer**: When both devices negotiate a direct WebRTC connection, file bytes stream directly between browser and phone without touching cloud servers.
- **Relay Fallback**: When restrictive cellular firewalls or symmetric NAT prevent direct P2P, encrypted file chunks transit an ephemeral relay proxy memory without persistent cloud storage.
- **No Third-Party Telemetry**: Zero ads, zero analytics trackers, and zero external cloud databases.

---

## ✨ System Capabilities & Truthful Limits

### 🧩 1. Reliable Transport Chunking
- WebRTC DataChannel payloads use strict **64 KiB transport framing** to prevent buffer bloat and mobile Out-Of-Memory exceptions.
- Chunked streaming ensures transfers are verified byte-for-byte with cryptographic SHA-256 validation.

### 🔋 2. Android Foreground Service
- Node execution runs as a compliant Android **Foreground Service (`dataSync`)** with an ongoing persistent status notification.
- Keeps file transfers running reliably while the screen is locked, subject to standard Android OS battery optimization and thermal management.

### 🛑 3. Role-Based Access & 24-Hour Session Expiry
- Authentication tokens automatically expire after **24 hours** from issuance.
- Granular permissions: **Viewer** (read/download only), **Contributor** (upload new files), **Manager** (create/rename/delete within root), and **Owner** (full control).

### 🔒 4. Client-Side Encrypted Vault
- Encrypted vault supports client-side **AES-256-GCM** encryption for confidential documents up to the **64 MiB container ceiling**.
- Passkeys are evaluated client-side in memory and never transmitted across the network or stored in plaintext.

---

## 🚀 Everyday Storage Profile

### 💾 1. Hardware-Bounded Capacity
Storage capacity is physically determined by your Android device's available internal storage or attached USB-C / OTG external drive (SSD or flash drive) formatted with a supported filesystem and granted through Android's Storage Access Framework (SAF).

### 🔒 2. Privacy Architecture
- File storage remains on your physical hardware.
- No commercial telemetry, ad networks, or cloud database sync.
- Relay infrastructure handles signaling, NAT traversal, and memory-buffered HTTP fallback.

### 🌍 3. Universal Browser Access
- Access your files from Chrome, Safari, Firefox, or Edge without installing client desktop software.
- The web management console is served directly from the node or static relay gateway.

---

## 👥 How Security & Permissions Work (Explained Simply)

Giving someone a link to your phone sounds scary, so we built a strict security wall around your folders. Here is how it works:

1. **The 6-Digit Secret Key**: Every time you turn on your cloud, your phone creates a randomized 6-digit "Share Code." Nobody can even ask to connect unless you give them this code.
2. **The Heavy Scrambler (PBKDF2)**: When you set a password, the app runs it through a digital blender 120,000 times before storing it! This makes it practically impossible for hacker computers to "guess" your password.
3. **The "Access Cards" (Role-Based Access Control)**: You don't have to hand over the keys to the kingdom. When sharing a folder, you can choose their specific access card:
   * **👀 Viewers**: Can look at and download files. They cannot delete, move, or change anything. Excellent for sharing a wedding album with family.
   * **✍️ Contributors**: Can see files and add their own new ones, but cannot mess with your existing files. Perfect for letting your team turn in their homework assignments.
   * **🛠️ Managers**: Can create folders, rename files, and delete bad items, but cannot touch the master system settings.
   * **👑 Admin**: Full, unrestricted control (This is always YOU!).

---

## 🤝 Phone-to-Phone Express (The Native P2P Client)

Need to send a massive movie folder straight to your friend's Android phone? 
With the new **P2P Client**, both of you just open the Easy Storage Cloud app on your phones. You type in their code, and the two phones directly link up over the internet. You can browse their shared files and pull them directly into your phone's downloads folder. 
*Think of it like a super-charged, unlimited-range version of AirDrop that works whether your friend is sitting on the couch next to you or is halfway across the world.*

---

## 🛠️ Summarizing Your Real-World Experience

Using Easy Storage Cloud is as simple as 1-2-3:
1. **🚀 Open & Start**: Open the app on your primary phone and tap "Start Server." Write down your 6-digit Share Code.
2. **🌐 Connect**: Type the web link and code into your laptop browser, or use the app on your second Android device.
3. **📂 Enjoy Your Files**: Drag-and-drop pictures, play videos, or download zip files directly from your phone’s physical memory.

**Your data. Your device. Your cloud. Fully upgraded for 2026.**
