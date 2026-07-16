
### WebRTC & WebSocket Tunnels
When proxying file uploads or large binary requests through a Ktor Relay or WebRTC/WebSocket tunnel:
1. NEVER buffer the entire payload into memory to send as a single Base64-encoded JSON message.
2. ALWAYS flag the endpoint as a streaming request (e.g. `shouldStream`) so the tunnel handles it via binary chunking (e.g. `forwardStreamingEnvelope`), preventing `500` errors related to `maxFrameSize` or OutOfMemory exceptions.
