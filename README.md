# Device-Smart-Home-Assistants
# Lessly

Lessly is an Android assistant for voice and text commands, everyday phone actions, and optional AI providers.

## Features

- Send requests by typing or using voice input.
- Ask Lessly to perform supported Android actions, such as opening apps, checking device information, or opening the camera.
- Use optional AI providers for general assistant requests.
- Choose Light or Dark theme.
- Manage personalization and account settings.

## Notes

- General AI requests need a provider configured in the app. Supported Android actions can be handled without an AI provider.
- Camera requests open the Camera app. Take the photo using its on-screen controls.
- Split-screen requests ask Android to open the apps side by side. Android may not honor the request on every device or from every screen; if needed, start split screen from Recents and select the other app. See [Android’s multi-window documentation](https://developer.android.com/develop/ui/views/layout/support-multi-window-mode).
- Some actions require Android permissions or user confirmation.

## Requirements

- Android Studio with JDK 17
- Android SDK 35
- Android 8.0 (API 26) or later

## Setup

Add the required project configuration to a local `local.properties` file in the project root:

```properties
SUPABASE_URL=your_supabase_url
SUPABASE_PUBLISHABLE_KEY=your_supabase_publishable_key
```

The n8n gateway settings are optional:

```properties
N8N_GATEWAY_BASE_URL=your_gateway_url
N8N_AUTHORIZED_WORKFLOW_IDS=your_authorized_workflow_ids
```

Keep `local.properties` and credentials private. Do not commit them to the repository.

## Build

On Windows:

```powershell
.\gradlew.bat :app:assembleDebug
```

Run unit tests with:

```powershell
.\gradlew.bat test
```

On macOS or Linux, use `./gradlew` in place of `.\gradlew.bat`.

## Privacy

Lessly requests Android permissions when needed. Some features use optional cloud services or configured AI providers, so review the relevant provider settings before sending requests.
