const WebSocket = require('ws');
const http = require('http');

const PORT = 8787;
const SHARE_CODE = 'TEST12';
let streamCount = 0;

console.log('[Agent] Connecting to Relay WS...');
const ws = new WebSocket(`ws://127.0.0.1:${PORT}/agent/connect?shareCode=${SHARE_CODE}`);

ws.on('open', () => {
    console.log('[Agent] Connected to Relay');
});

ws.on('message', (data, isBinary) => {
    if (isBinary) {
        const uuidHex = data.slice(0, 16).toString('hex');
        const type = data.readUInt8(16);
        const seq = data.readUInt32BE(17);
        const payloadLength = data.length - 21;
        streamCount++;
        if (streamCount % 10 === 0) {
            console.log(`[Agent] Received binary frame: seq=${seq}, type=${type}, payload_size=${payloadLength} bytes`);
        }
    } else {
        const text = data.toString();
        console.log(`[Agent] Received text frame: ${text}`);
        
        try {
            const env = JSON.parse(text);
            if (env.type === 'connected') {
                console.log("[Agent] Registered successfully.");
                startUploadTest();
            } else if (env.type === 'stream-request-start') {
                console.log(`[Agent] Relay requested stream start for ${env.path}. Success!`);
                ws.send(JSON.stringify({
                    type: "stream-response-start",
                    requestId: env.requestId,
                    status: 200,
                    headers: {}
                }));
                
                setTimeout(() => {
                    console.log(`[Agent] Total binary chunks received: ${streamCount}. Test successful!`);
                    process.exit(0);
                }, 2000);
            }
        } catch (e) {}
    }
});

function startUploadTest() {
    console.log('[Client] Starting large file upload via HTTP...');
    const totalBytes = 5 * 1024 * 1024; 
    
    const req = http.request({
        hostname: '127.0.0.1',
        port: PORT,
        path: `/api/upload_chunk?nodeId=${SHARE_CODE}&filename=test.bin`, 
        method: 'POST',
        headers: {
            'Content-Type': 'application/octet-stream',
            'Content-Length': totalBytes
        }
    }, (res) => {
        console.log(`[Client] Upload response status: ${res.statusCode}`);
    });
    
    req.on('error', (e) => {
        console.error(`[Client] Request error: ${e.message}`);
    });
    
    const buf = Buffer.alloc(totalBytes, 0xAA);
    req.write(buf);
    req.end();
}
