# AirDive — OpenAI Skydive-Style Copilot for Android

**AirDive** is a standalone native Kotlin + Jetpack Compose Android app inspired by **OpenAI Skydive**: a real-time screen-seeing, voice-and-text copilot with a collapsible floating HUD pill, click-through ink annotations, and safety-guarded UI automation across Android apps.

## Key Capabilities

1. **Multi-Provider AI Engine (+ Offline Demo Mode)**
   - **OpenAI**: Responses API (`gpt-5.4`, `gpt-6.1-terra`, `gpt-4o`) with high-detail vision + custom OpenAI-compatible base URL support + **Realtime API WebSocket** (`gpt-realtime-2.1`) full-duplex voice & screen frames.
   - **Google Gemini**: Multimodal `generateContent` (`gemini-2.5-flash`, `gemini-2.5-pro`) + **Gemini Live WebSocket** (`BidiGenerateContent`) full-duplex audio & screen frames.
   - **Anthropic Claude**: Messages API (`claude-sonnet-4-5`, `claude-opus-4-1`) with vision + structured tool emission (`emit_screen_step`).
   - **Offline Demo Mode**: Works immediately with **no API key** by analyzing the live Android Accessibility UI tree (`AccessibilityNodeInfo`) to highlight controls, draw click-through ink, tap matching buttons, type text, and run interactive parachute/HUD demos.

2. **Two-Window Native Android Overlay**
   - **Click-Through Ink Overlay (`InkOverlayController` + `InkCanvasView`)**: 60fps animated Canvas rendering circles, corner-highlighted bounding boxes, directional arrows, tap ripples, swipe trails, freehand stroke paths, and frosted callout cards without blocking touches to underlying apps.
   - **Collapsible Floating HUD Pill (`HudOverlayController`)**: Draggable capsule pill with live status indicator, animated mic level bars, Mic toggle, instant `STOP` kill switch, expandable text prompt bar (dynamically toggling IME focus only when typing), and live Safety Review cards.

3. **Screen Perception & Accessibility Actions**
   - **Hybrid Screen Understanding**: Combines JPEG screen capture (`AccessibilityService.takeScreenshot()` on Android 11+ or optional continuous `MediaProjection` stream) with a compact normalized (`0..1000`) Accessibility UI node map (with automatic password field redaction).
   - **Gesture & Action Executor (`AirDiveAccessibilityService` + `ActionExecutor`)**: Dispatches taps, double-taps, long-presses, swipes, text entry (`ACTION_SET_TEXT` with clipboard fallback), app launches, and system navigation (`BACK`, `HOME`, `RECENTS`, `NOTIFICATIONS`, `QUICK_SETTINGS`) at configurable `Deliberate`, `Balanced`, or `Fast` speeds.

4. **Built-In Safety Guardrails**
   - **Sensitive Action Review (`SafetyGuard`)**: Automatically pauses and prompts inside the floating HUD before actions involving sending/posting, payments/purchases, deletions/uninstalls, system permission grants, or password fields.
   - **Auto-Yield on User Touch**: Detects manual user taps/scrolls and pauses automatically so you always stay in control.
   - **Keystore-Encrypted API Keys (`SecureKeyStore`)**: Stores API keys locally using `AndroidKeyStore` AES-256-GCM encryption.

5. **Interactive In-App Sandbox**
   - Test click-through ink, chart Q&A, media playback, timer adjustments, text entry, and Safety Guard confirmations right inside AirDive before using it across third-party apps.

## Building & Testing

Requires Android SDK (API 35) and JDK 17/21:

```bash
# Run JVM unit tests
gradle testDebugUnitTest

# Build debug APK
gradle assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.
