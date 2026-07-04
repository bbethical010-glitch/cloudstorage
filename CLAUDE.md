## Known Limitations (Beta)

- Relay fallback buffers bodies in memory (not yet streaming) - 50MB cap on free tier
- Filenames with spaces sanitized to underscores
- Render cold starts: 10-30s delay after idle sleep
- WebRTC fallback available via TURN servers when direct P2P fails (configure via METERED_APP_NAME/METERED_API_KEY or custom TURN server)