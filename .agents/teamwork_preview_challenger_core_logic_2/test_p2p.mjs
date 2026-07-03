// Test binary header parsing and exceptions in handleFilesBinaryChunk

function bytesToUuid(bytes) {
  const hex = Array.from(bytes).map(b => b.toString(16).padStart(2, '0')).join('');
  return `${hex.slice(0,8)}-${hex.slice(8,12)}-${hex.slice(12,16)}-${hex.slice(16,20)}-${hex.slice(20)}`;
}

// Simulating handleFilesBinaryChunk from p2pTransport.ts
function simulateHandleFilesBinaryChunk(data, pendingMap) {
  if (data.byteLength < 17) return { status: 'skipped_too_short' };

  const bytes = new Uint8Array(data);
  const idBytes = bytes.slice(0, 16);
  const transferId = bytesToUuid(idBytes);
  const msgType = bytes[16];

  const MSG_TYPE_DATA = 0;
  const MSG_TYPE_START = 1;
  const MSG_TYPE_END = 2;
  const MSG_TYPE_ACK = 3;
  const MSG_TYPE_ERROR = 4;

  if (msgType === MSG_TYPE_ACK || msgType === MSG_TYPE_ERROR || msgType === MSG_TYPE_END) {
    // THIS IS LINE 652 in p2pTransport.ts
    const payloadBytes = new Uint8Array(data, 21);
    const req = pendingMap.get(transferId);
    if (req) {
      const payloadText = new TextDecoder().decode(payloadBytes);
      if (msgType === MSG_TYPE_ACK || msgType === MSG_TYPE_END) {
        return { status: 'ack_success', text: payloadText };
      } else {
        return { status: 'ack_error', text: payloadText };
      }
    }
    return { status: 'ack_unhandled' };
  }

  let chunkOffset = 0;
  let payload;

  if (msgType === MSG_TYPE_DATA) {
    if (data.byteLength < 25) return { status: 'data_too_short' };
    const view = new DataView(data, 17, 8);
    chunkOffset = Number(view.getBigUint64(0, false));
    payload = new Uint8Array(data, 25);
    return { status: 'data_25', chunkOffset, payloadLen: payload.length };
  } else {
    if (data.byteLength < 24) return { status: 'legacy_too_short' };
    const view = new DataView(data, 16, 8);
    chunkOffset = Number(view.getBigUint64(0, false));
    payload = new Uint8Array(data, 24);
    return { status: 'data_24_legacy', chunkOffset, payloadLen: payload.length };
  }
}

console.log("=== EMPIRICAL P2P BINARY HEADER TEST ===");

const pending = new Map();
const testUuid = "12345678-1234-1234-1234-123456789abc";
const uuidBytes = new Uint8Array([0x12,0x34,0x56,0x78, 0x12,0x34, 0x12,0x34, 0x12,0x34, 0x12,0x34,0x56,0x78,0x9a,0xbc]);
pending.set(testUuid, { resolve: () => {}, reject: () => {} });

// TEST 1: Short ACK packet (17 bytes: 16 UUID + 1 MsgType ACK)
try {
  const shortAck = new Uint8Array(17);
  shortAck.set(uuidBytes, 0);
  shortAck[16] = 3; // MSG_TYPE_ACK
  console.log("Testing 17-byte ACK packet...");
  const res = simulateHandleFilesBinaryChunk(shortAck.buffer, pending);
  console.log("Test 1 Result:", res);
} catch (err) {
  console.error("TEST 1 UNHANDLED EXCEPTION:", err);
}

// TEST 2: 20-byte END packet (16 UUID + 1 MsgType END + 3 bytes extra)
try {
  const shortEnd = new Uint8Array(20);
  shortEnd.set(uuidBytes, 0);
  shortEnd[16] = 2; // MSG_TYPE_END
  console.log("Testing 20-byte END packet...");
  const res = simulateHandleFilesBinaryChunk(shortEnd.buffer, pending);
  console.log("Test 2 Result:", res);
} catch (err) {
  console.error("TEST 2 UNHANDLED EXCEPTION:", err);
}

// TEST 3: Standard 25-byte DATA packet (16 UUID + 1 MsgType DATA (0) + 8 Offset + payload)
try {
  const dataPacket = new Uint8Array(25 + 10);
  dataPacket.set(uuidBytes, 0);
  dataPacket[16] = 0; // MSG_TYPE_DATA
  const view = new DataView(dataPacket.buffer, 17, 8);
  view.setBigUint64(0, 4096n, false);
  console.log("Testing 25-byte DATA packet...");
  const res = simulateHandleFilesBinaryChunk(dataPacket.buffer, pending);
  console.log("Test 3 Result:", res);
} catch (err) {
  console.error("TEST 3 EXCEPTION:", err);
}
