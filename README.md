# native-tether

Dual-phone Android call, SMS, contact, and call-history bridge with a ColorOS 17-styled client, forked from `amirwmr/tether` (MIT).

## Overview

`native-tether` connects a SIM-host Android phone to a second Android phone. It bridges calls, SMS, contacts, and call history into the client's ColorOS 17-styled interface over a direct, encrypted link; no account or relay server is required.

## Modules

- `android/core`: Shared Kotlin protocol, cryptography, framing, messages, codecs, and transport policy.
- `android/app`: SIM-host app for calls, SMS, contacts, call history, BLE, and the optional Wi-Fi server.
- `android/helper`: Shell-side helper for call audio and privileged device integration.
- `android/client`: Second-phone client with the ColorOS 17-styled UI, data synchronization, and optional native integrations.

## Transport & Security

- **BLE:** L2CAP/GATT is the default transport, using L2CAP with GATT fallback. Sessions use P-256 authentication and AES-256-GCM encrypted records.
- **Optional Wi-Fi:** LAN/hotspot TCP is **off by default** and uses port **47821**. It uses the same P-256 + AES-256-GCM handshake and framing as BLE. mDNS `_tether-bridge._tcp.` advertises only the 8-hex SHA-256 short fingerprint of the host key.
- **Limits:** Wi-Fi uses an 8 s handshake timeout on the client, a 30 s socket read timeout, and a 4-connection limit on the host.
- **SMS projection:** Optional Shizuku-based, one-way SMS provider projection writes synced messages into the client phone's SMS provider; read state is not mirrored back.

## Build & Test

From `android/`:

```bash
./gradlew :core:testDebugUnitTest :helper:test :app:assembleDebug :client:testDebugUnitTest :client:assembleDebug
```

## License & Attribution

MIT; see [LICENSE](LICENSE). `Phnx28/native-tether` is forked from `amirwmr/tether` (MIT); credit to the upstream authors and contributors.
