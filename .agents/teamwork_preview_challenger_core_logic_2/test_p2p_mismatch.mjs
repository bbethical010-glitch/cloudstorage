// Test payload mismatch between uploadStream and handleFilesBinaryChunk in p2pTransport.ts

function bytesToUuid(bytes) {
  const hex = Array.from(bytes).map(b => b.toString(16).padStart(2, '0')).join('');
  return `${hex.slice(0,8)}-${hex.slice(8,12)}-${hex.slice(12,16)}-${hex.slice(16,20)}-${hex.slice(20)}`;
}

// Simulating uploadStream packet creation (p2pTransport.ts lines 457-461)
function createUploadStreamDataPacket(uuidBytes, seqNum, chunkSlice) {
  const MSG_TYPE_DATA = 0;
  const packet = new Uint8Array(16 + 1 + 4 + chunkSlice.length);
  packet.set(uuidBytes, 0);
  packet.set([MSG_TYPE_DATA], 16);
  new DataView(packet.buffer).setUint32(17, seqNum, false);
  packet.set(chunkSlice, 21);
  return packet;
}

// Simulating handleFilesBinaryChunk DATA packet parsing (p2pTransport.ts lines 677-683)
function parseDataPacket(data) {
  const bytes = new Uint8Array(data);
  const idBytes = bytes.slice(0, 16);
  const transferId = bytesToUuid(idBytes);
  const msgType = bytes[16];

  if (msgType === 0) { // MSG_TYPE_DATA
    if (data.byteLength < 25) return { error: 'data_too_short' };
    const view = new DataView(data, 17, 8);
    const chunkOffset = Number(view.getBigUint64(0, false));
    const payload = new Uint8Array(data, 25);
    return { chunkOffset, payload };
  }
  return { error: 'not_data_type' };
}

console.log("=== EMPIRICAL P2P UPLOAD <-> RECEIVE MISMATCH TEST ===");

const uuidBytes = new Uint8Array([0x12,0x34,0x56,0x78, 0x12,0x34, 0x12,0x34, 0x12,0x34, 0x12,0x34,0x56,0x78,0x9a,0xbc]);
const originalPayload = new Uint8Array([65, 66, 67, 68, 69, 70, 71, 72, 73, 74]); // "ABCDEFGHIJ"
const seqNum = 1;

console.log("Original Payload:", new TextDecoder().decode(originalPayload));

// Sender creates packet via uploadStream
const sentPacket = createUploadStreamDataPacket(uuidBytes, seqNum, originalPayload);
console.log("Sent Packet Byte Length:", sentPacket.byteLength); // 16 + 1 + 4 + 10 = 31

// Receiver parses packet via handleFilesBinaryChunk
const parsed = parseDataPacket(sentPacket.buffer);

console.log("Parsed Offset (expected seqNum 1 or offset 0):", parsed.chunkOffset);
console.log("Parsed Payload (expected 'ABCDEFGHIJ'):", new TextDecoder().decode(parsed.payload));
console.log("Parsed Payload Byte Length:", parsed.payload.length);

if (new TextDecoder().decode(parsed.payload) !== new TextDecoder().decode(originalPayload)) {
  console.error("CRITICAL FAILURE: Received payload DOES NOT MATCH sent payload!");
} else {
  console.log("SUCCESS: Payload matched!");
}
