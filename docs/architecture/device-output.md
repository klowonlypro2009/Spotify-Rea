# Remote output and device handoff

## Current state

Spotify REA currently owns local playback through its service-hosted Media3 player. It does not implement Spotify Connect, Cast remote playback, multi-room group control, Android Auto templates, or handoff to another Spotify client.

## Why this is a separate subsystem

The supplied APK contains a Spotify-specific route-provider service, Cast options configuration, structured device state and group-control schemas, per-endpoint volume requests, and an Android Auto service component. Those elements show that device handoff is more than a list of devices: it includes discovery, receiver capability/state, authentication, session ownership, remote queue/player commands, group coordination and per-member volume.

Static class and protobuf presence does not establish the transport, authentication contract, backend endpoints, or what succeeds at runtime. REA will not reuse Spotify's private Connect protocol, device identifiers, access tokens, receiver authentication, or backend requests.

## Safe integration boundary

A future remote-output feature must use:
- a public, supported Cast/MediaRouter provider SDK with its current licensing and registration requirements; or
- a documented provider protocol that the user is authorized to operate.

The provider must own its connection/authentication details. REA should expose a small app-level contract for device discovery, connection state, playback transfer, volume and disconnection, while preserving the current local Media3 player when no remote route is selected. Receiver metadata and identifiers should be treated as privacy-sensitive and should not be logged by default.

## Validation required

Remote handoff cannot be marked complete from static analysis. It requires a real receiver, supported SDK setup, authorization, connect/disconnect tests, play/pause/seek/queue tests, volume and group tests where supported, foreground/background lifecycle tests, and a clear local-playback recovery path.
