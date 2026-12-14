# ScrollLess Android Intelligence Layer

## Boundary

The Android Intelligence Layer is a capability module connected to the existing `ScrollLessAssistant`. It is not an assistant and does not classify arbitrary requests with an LLM.

```text
User input
  -> ScrollLessAssistant
  -> deterministic AndroidCommandParser
  -> AndroidCommandRegistry
  -> AndroidCapabilityProvider
  -> permission / confirmation checks
  -> AndroidActionExecutor
  -> verified AndroidActionResult
```

If parsing returns no known command, the request follows the existing AI provider router. Recognised deterministic commands complete locally and do not require internet access or a cloud provider.

## Supported commands

- Open Settings, Camera, and an installed application with an exact visible label.
- Open Wi-Fi, Bluetooth, Display and Sound system settings.
- Read battery percentage and charging state.
- Read manufacturer, model and Android version.
- Read internet connectivity state.
- Read the current local date and time.
- Turn the flashlight on or off where a controllable camera flashlight exists.
- Open alarm setup with a requested hour and minute.
- Open timer setup with a requested duration.

## Status contract

Every parsed command returns one of `SUCCESS`, `NEEDS_PERMISSION`, `NEEDS_CONFIRMATION`, `UNSUPPORTED` or `FAILED`. The assistant wraps this result as a structured `AIResponse` with provider ID `android-intelligence`.

`NEEDS_PERMISSION` is used for runtime-protected operations such as flashlight control without camera permission. `NEEDS_CONFIRMATION` is used before alarm or timer setup. `UNSUPPORTED` is returned when the device or installed application cannot provide the requested capability. The executor does not claim success when an Android API or Intent fails.

## Android restrictions and permissions

The manifest declares `android.permission.CAMERA` for flashlight capability detection and torch control. The app must request this runtime permission through an Activity/UI coordinator before retrying the action. The executor does not bypass Android permission or security controls.

Alarm and timer requests use `AlarmClock` Intents and require user approval in the system application. The app does not silently write alarms or timers and does not need an exact-alarm permission for this flow. Launching other applications is limited to packages installed on the device and resolved by `PackageManager`.

## Privacy and offline behavior

Device information, battery data, connectivity and command arguments stay local. They are not sent to a provider for deterministic commands. Local-only Mode remains enforced by the existing AI policy for requests that fall through to provider routing. No arbitrary code, shell command or AI-generated package name is executed.

## Future capabilities

Add a user-facing confirmation coordinator, runtime permission request flow, safer application allowlists, richer verification callbacks, media and notification capabilities, and persistent command history without creating another assistant.
