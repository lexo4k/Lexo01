# AURION IA — Rebuild V2

Status: implementation plan and technical baseline. This branch is the clean rebuild track; do not merge the previous UI/runtime wholesale.

## Confirmed causes in the current implementation

1. The Android WebView startup callback invokes `resumeAuthorizedModelSetup()`. That method scans storage and, when it does not find a model, authorizes and starts a GGUF download automatically. This makes first launch feel blocked and couples opening the app to a very large transfer.
2. The chat JavaScript sends every prompt to `AurionNative.sendLocalMessage()`. There is no online provider/router in the user-facing send path. The UI therefore cannot actually switch to a remote model when local inference is slow or unavailable.
3. `sendLocalMessage()` acquires a global inference mutex and loads the model inside the request path (`localModel ?: loadLocalModel()`). The first answer pays model initialization cost; all local turns are serialized behind the same lock.
4. The Android activity mixes WebView lifecycle, model downloads, native inference, speech, location, backups, and Minecraft relay/service code. This creates unnecessary startup work and makes failures difficult to isolate.
5. The model profiles include 0.5B/1.5B/3B GGUF choices, but model size alone does not guarantee fast first-token latency on a given phone. The runtime must benchmark device memory/CPU and expose realistic expectations.

## Rebuild principles

- Start immediately. App launch must never download or initialize a multi-hundred-megabyte model automatically.
- Chat must have explicit routing: Online, Offline, and Auto. Auto prefers a healthy online provider when configured and falls back to a loaded local model; it must not silently wait for an unavailable route.
- Never load a GGUF model on the message-send path. Model preparation is an explicit background task with progress, cancellation, and a ready state. Keep one warmed model runtime while the app process lives.
- Use a bounded inference queue, cancellation, timeouts, streaming token delivery, and first-token/total-latency telemetry.
- Use a compact, device-compatible local model profile selected by measured RAM, not an arbitrary large default. Offer a clear model download action and resumable download.
- Keep chat UI responsive independently of inference. Persist each user turn immediately; stream assistant output incrementally; recover interrupted turns.
- Preserve existing conversation and memory backups by migration. Never delete user data during rebuild or update.
- Remove all Minecraft UI, services, relay clients, permissions, and startup hooks. Minecraft is permanently out of scope.
- Keep voice as a separate input/output subsystem so speech initialization cannot delay text chat.
- Updates are staged, integrity-checked, and installed through Android's official package installer. App APK replacement is never silent.

## Target modules

- `app-shell`: native lifecycle, permissions, navigation, process state.
- `chat-ui`: composer, streaming transcript, route selector, latency/status indicators.
- `conversation-core`: request IDs, cancellation, history, context assembly.
- `model-router`: explicit Auto/Online/Offline routing and bounded fallback policy.
- `online-provider`: provider interface, secure credential storage, streaming HTTP client, connection test.
- `local-runtime`: llama.cpp adapter, model lifecycle, device capability check, warm-up and unload.
- `memory-store`: versioned local database, retrieval, export/import and migration of existing JSON backups.
- `voice`: Android speech recognition and TTS, initialized on demand.
- `update-manager`: signed manifest, hash verification, staged download and Android installer handoff.

## Response latency acceptance criteria

- Cold app launch does not download or load a model.
- Composer remains interactive during all network/model operations.
- A request shows a visible acknowledgement immediately (under 100 ms on-device).
- Online route starts streaming as soon as the provider sends its first token; use a 20 s connection timeout and a clear error/fallback state.
- Offline route is unavailable until a compatible model is explicitly installed and warmed. Never fake an answer or label an uninitialized runtime as ready.
- Record first-token latency, generation duration, route, model/provider, and errors locally for diagnostics.
- Cancel stops the active network request or local generation and releases the UI state.
- Chat history and memory survive process death and app upgrades.

## Security and configuration

- Do not hardcode provider API keys in source, APK, GitHub Actions, or assets.
- Online provider credentials must be entered by the user or supplied by a trusted backend; store locally with Android Keystore-backed encryption.
- If no online provider is configured, show the exact missing configuration and keep Offline available.
- Never send local conversation history to an online provider without a clear route/consent policy.

## Delivery gates

1. Remove automatic model download/load and all Minecraft coupling.
2. Introduce request router and a real streaming online provider interface.
3. Make local runtime warm-up explicit and measure latency on the target device.
4. Migrate conversation/memory persistence without data loss.
5. Add voice and signed updater after text chat is stable.
6. Run unit tests, APK build, static checks, then physical-device smoke tests for cold launch, online response, offline response, cancellation, and restart recovery.

A successful Gradle build is not evidence that online credentials, model performance, or physical-device behavior are correct. Do not claim those are verified until they are tested.


## First-party offline cognition core (implemented)

The Android app now includes `OfflineCore`, a deterministic Kotlin component that runs entirely on-device and does not call an API. It handles greetings, identity/capability questions, local date/time, arithmetic with precedence/parentheses, basic status, and narrowly scoped recall from context explicitly supplied by the app. Unknown/open-ended prompts return no answer from this component; the app then clearly requests an installed GGUF model instead of fabricating a response.

This is the first native AURION-owned reasoning layer, not a trained generative language model. It establishes the local intent/response boundary and has unit tests. The GGUF runtime remains the generative engine for open-ended conversation when installed. Future work can expand the local planner, tool registry, retrieval, and safe action execution without making a cloud API mandatory.
