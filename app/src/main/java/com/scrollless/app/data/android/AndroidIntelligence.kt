package com.scrollless.app.data.android

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import com.scrollless.app.domain.android.AndroidActionExecutor
import com.scrollless.app.domain.android.AndroidActionResult
import com.scrollless.app.domain.android.AndroidActionStatus
import com.scrollless.app.domain.android.AndroidCapabilityProvider
import com.scrollless.app.domain.android.AndroidCommand
import com.scrollless.app.domain.android.AndroidCommandEngine
import com.scrollless.app.domain.android.AndroidCommandParser
import com.scrollless.app.domain.android.AndroidCommandRegistry
import com.scrollless.app.domain.android.SystemSetting
import com.scrollless.app.domain.android.MessagingPlatform
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DefaultAndroidCommandEngine(
    private val parser: AndroidCommandParser,
    private val registry: AndroidCommandRegistry,
    private val capabilities: AndroidCapabilityProvider,
    private val executor: AndroidActionExecutor
) : AndroidCommandEngine {
    override suspend fun handle(input: String): AndroidActionResult? = process(input, confirmed = false, selectedPhoneNumber = null)

    override suspend fun confirm(input: String, selectedPhoneNumber: String?): AndroidActionResult? =
        process(input, confirmed = true, selectedPhoneNumber = selectedPhoneNumber)

    private suspend fun process(input: String, confirmed: Boolean, selectedPhoneNumber: String?): AndroidActionResult? {
        val command = parser.parse(input) ?: return null
        if (!registry.isSupported(command)) {
            return AndroidActionResult(AndroidActionStatus.UNSUPPORTED, "This Android command is not supported.", command)
        }
        if (!capabilities.supports(command)) {
            return AndroidActionResult(
                AndroidActionStatus.UNSUPPORTED,
                capabilities.unavailableReason(command) ?: "This Android capability is unavailable.",
                command
            )
        }
        val resolvedCommand = resolveSelection(command, selectedPhoneNumber)
        return if (resolvedCommand is AndroidCommand.Messaging) {
            (executor as? MessagingAndroidActionExecutor)?.executeMessaging(resolvedCommand, confirmed)
                ?: executor.execute(resolvedCommand)
        } else {
            executor.execute(resolvedCommand)
        }
    }

    private fun resolveSelection(command: AndroidCommand, selectedValue: String?): AndroidCommand = when {
        selectedValue == null -> command
        command is AndroidCommand.Messaging -> command.copy(phoneNumber = selectedValue)
        command is AndroidCommand.FileOperation -> command.copy(selectedUri = selectedValue)
        command is AndroidCommand.MultiAction -> command.copy(actions = command.actions.map { resolveSelection(it, selectedValue) })
        else -> command
    }
}

interface MessagingAndroidActionExecutor {
    suspend fun executeMessaging(command: AndroidCommand.Messaging, confirmed: Boolean): AndroidActionResult
}

class DefaultAndroidCapabilityProvider(private val context: Context) : AndroidCapabilityProvider {
    override fun supports(command: AndroidCommand): Boolean = when (command) {
        is AndroidCommand.MultiAction -> command.actions.isNotEmpty() && command.actions.all(::supports)
        AndroidCommand.OpenSettings, AndroidCommand.OpenCamera, AndroidCommand.BatteryInformation,
        AndroidCommand.DeviceInformation, AndroidCommand.InternetConnectivity, AndroidCommand.CurrentDateTime -> true
        is AndroidCommand.OpenSystemSettings -> true
        is AndroidCommand.OpenApplication -> findApplication(command.name) != null
        is AndroidCommand.OpenSplitScreen -> findApplication(command.firstApplication) != null && findApplication(command.secondApplication) != null
        is AndroidCommand.Flashlight -> context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED || cameraIdWithFlash() != null
        is AndroidCommand.SetAlarm, is AndroidCommand.CreateTimer -> true
        is AndroidCommand.Messaging -> true
        is AndroidCommand.FileOperation -> true
    }

    override fun unavailableReason(command: AndroidCommand): String? = when (command) {
        is AndroidCommand.MultiAction -> command.actions.firstOrNull { !supports(it) }?.let { unavailableReason(it) }
        is AndroidCommand.OpenApplication -> "${command.name} is not installed or cannot be launched."
        is AndroidCommand.OpenSplitScreen -> when {
            findApplication(command.firstApplication) == null -> "${command.firstApplication} is not installed or cannot be launched."
            findApplication(command.secondApplication) == null -> "${command.secondApplication} is not installed or cannot be launched."
            else -> null
        }
        is AndroidCommand.Flashlight -> "This device does not expose a controllable camera flashlight."
        else -> null
    }

    fun findApplication(name: String): android.content.pm.ResolveInfo? {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val requestedNames = applicationAliases(name)
        return context.packageManager.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)
            .firstOrNull { info ->
                info.activityInfo.packageName != context.packageName && (
                    applicationAliases(info.activityInfo.applicationInfo.loadLabel(context.packageManager).toString()).any(requestedNames::contains) ||
                        applicationAliases(info.loadLabel(context.packageManager).toString()).any(requestedNames::contains)
                    )
            }
    }

    private fun normalizeApplicationName(value: String): String = value.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    private fun applicationAliases(value: String): Set<String> {
        val normalized = normalizeApplicationName(value)
        return when (normalized) {
            "maps", "google maps" -> setOf("maps", "google maps")
            "chatgpt", "openai chatgpt" -> setOf("chatgpt", "openai chatgpt")
            "whatsapp", "whatsapp messenger" -> setOf("whatsapp", "whatsapp messenger")
            else -> setOf(normalized)
        }
    }

    fun cameraIdWithFlash(): String? {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return null
        return manager.cameraIdList.firstOrNull { id ->
            manager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    }
}

class DefaultAndroidActionExecutor(
    private val context: Context,
    private val capabilities: DefaultAndroidCapabilityProvider,
    private val files: AndroidFileManager
) : AndroidActionExecutor, MessagingAndroidActionExecutor {
    private val contacts = AndroidContactResolver(context)
    override suspend fun execute(command: AndroidCommand, confirmed: Boolean): AndroidActionResult = try {
        when (command) {
            is AndroidCommand.MultiAction -> executeMultiAction(command, confirmed)
            AndroidCommand.OpenSettings -> start(Settings.ACTION_SETTINGS, "Settings opened.", command)
            AndroidCommand.OpenCamera -> start(
                Intent("android.media.action.IMAGE_CAPTURE"),
                "Camera opened. Take the photo in the Camera app.",
                command
            )
            is AndroidCommand.OpenSystemSettings -> start(systemSettingsIntent(command.kind), "System settings opened.", command)
            is AndroidCommand.OpenApplication -> openApplication(command)
            is AndroidCommand.OpenSplitScreen -> openSplitScreen(command)
            AndroidCommand.BatteryInformation -> batteryInformation(command)
            AndroidCommand.DeviceInformation -> AndroidActionResult(
                AndroidActionStatus.SUCCESS,
                "Device information retrieved.",
                command,
                mapOf("manufacturer" to Build.MANUFACTURER, "model" to Build.MODEL, "android_version" to Build.VERSION.RELEASE)
            )
            AndroidCommand.InternetConnectivity -> connectivity(command)
            AndroidCommand.CurrentDateTime -> AndroidActionResult(
                AndroidActionStatus.SUCCESS,
                "Current date and time retrieved.",
                command,
                mapOf("value" to DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault()).format(Date()))
            )
            is AndroidCommand.Flashlight -> flashlight(command)
            is AndroidCommand.SetAlarm -> if (!confirmed) confirmation(command, "Setting an alarm requires your confirmation.") else startAlarm(command)
            is AndroidCommand.CreateTimer -> if (!confirmed) confirmation(command, "Creating a timer requires your confirmation.") else startTimer(command)
            is AndroidCommand.Messaging -> executeMessaging(command, confirmed)
            is AndroidCommand.FileOperation -> files.execute(command, confirmed)
        }
    } catch (_: SecurityException) {
        AndroidActionResult(AndroidActionStatus.NEEDS_PERMISSION, "Android permission is required for this action.", command)
    } catch (_: ActivityNotFoundException) {
        AndroidActionResult(AndroidActionStatus.UNSUPPORTED, "The requested application has no available launch activity.", command)
    } catch (_: Exception) {
        AndroidActionResult(AndroidActionStatus.FAILED, "Android could not complete this action.", command)
    }

    private suspend fun executeMultiAction(command: AndroidCommand.MultiAction, confirmed: Boolean): AndroidActionResult {
        if (command.actions.isEmpty()) {
            return AndroidActionResult(AndroidActionStatus.INVALID_REQUEST, "No Android actions were recognized.", command)
        }

        // Check gated actions before launching an earlier app. This keeps requests
        // such as "open WhatsApp and send ..." behind the existing confirmation UI.
        if (!confirmed) {
            command.actions.firstOrNull(::requiresConfirmation)?.let { gated ->
                val preflight = executeChild(gated, confirmed = false)
                if (preflight.status != AndroidActionStatus.SUCCESS) return preflight.copy(command = command)
            }
        }

        val results = mutableListOf<AndroidActionResult>()
        command.actions.forEach { action ->
            val result = executeChild(action, confirmed)
            if (result.status !in setOf(AndroidActionStatus.SUCCESS, AndroidActionStatus.READY_FOR_USER)) {
                return result.copy(
                    command = command,
                    message = "Action '${actionLabel(action)}' failed: ${result.message}"
                )
            }
            results += result
        }
        val readyForUser = results.any { it.status == AndroidActionStatus.READY_FOR_USER }
        val message = buildString {
            append(results.joinToString(" ") { it.message })
            if (command.actions.count { it is AndroidCommand.OpenApplication } > 1) {
                append(" Android displays one foreground app at a time; the last launched app is now in front.")
            }
        }
        return AndroidActionResult(
            status = if (readyForUser) AndroidActionStatus.READY_FOR_USER else AndroidActionStatus.SUCCESS,
            message = message,
            command = command,
            details = results.flatMapIndexed { index, result ->
                listOf("action_${index + 1}" to result.message) + result.details.entries.map { (key, value) -> "action_${index + 1}_$key" to value }
            }.toMap()
        )
    }

    private suspend fun executeChild(command: AndroidCommand, confirmed: Boolean): AndroidActionResult =
        if (command is AndroidCommand.Messaging) executeMessaging(command, confirmed) else execute(command, confirmed)

    private fun requiresConfirmation(command: AndroidCommand): Boolean = when (command) {
        is AndroidCommand.Messaging, is AndroidCommand.SetAlarm, is AndroidCommand.CreateTimer, is AndroidCommand.FileOperation -> true
        else -> false
    }

    private fun actionLabel(command: AndroidCommand): String = when (command) {
        is AndroidCommand.OpenApplication -> command.name
        is AndroidCommand.OpenSplitScreen -> "${command.firstApplication} and ${command.secondApplication}"
        is AndroidCommand.Messaging -> "${command.platform.displayName} message"
        is AndroidCommand.MultiAction -> "multiple actions"
        AndroidCommand.OpenSettings -> "Settings"
        AndroidCommand.OpenCamera -> "Camera"
        is AndroidCommand.OpenSystemSettings -> "${command.kind.name.lowercase()} settings"
        AndroidCommand.BatteryInformation -> "battery information"
        AndroidCommand.DeviceInformation -> "device information"
        AndroidCommand.InternetConnectivity -> "connectivity"
        AndroidCommand.CurrentDateTime -> "date and time"
        is AndroidCommand.Flashlight -> "flashlight"
        is AndroidCommand.SetAlarm -> "alarm"
        is AndroidCommand.CreateTimer -> "timer"
        is AndroidCommand.FileOperation -> "file action"
    }

    override suspend fun executeMessaging(command: AndroidCommand.Messaging, confirmed: Boolean): AndroidActionResult {
        val recipient = command.recipientName?.trim().orEmpty()
        if (recipient.isEmpty()) return AndroidActionResult(AndroidActionStatus.INVALID_REQUEST, "Please provide a recipient.", command)
        if (!command.openChatOnly && command.message?.trim().isNullOrEmpty()) {
            return AndroidActionResult(AndroidActionStatus.INVALID_REQUEST, "Please provide a message to send.", command)
        }

        val phoneNumber = command.phoneNumber ?: when (val result = try { contacts.resolve(recipient) } catch (_: ContactsPermissionRequired) {
            return AndroidActionResult(
                AndroidActionStatus.NEEDS_PERMISSION,
                "Contacts permission is required to find $recipient.",
                command,
                mapOf("permission" to Manifest.permission.READ_CONTACTS)
            )
        }) {
            is ContactResolution.Missing -> return AndroidActionResult(AndroidActionStatus.UNSUPPORTED, "No contact named $recipient was found.", command)
            is ContactResolution.Ambiguous -> return AndroidActionResult(
                AndroidActionStatus.NEEDS_CONTACT_SELECTION,
                "Multiple contacts named $recipient were found. Select the correct contact.",
                command,
                result.contacts.flatMapIndexed { index, contact ->
                    listOf(
                        "candidate_${index}_label" to "${contact.displayName} (${contact.phoneNumber})",
                        "candidate_${index}_number" to contact.phoneNumber
                    )
                }.toMap()
            )
            is ContactResolution.Resolved -> result.contact.phoneNumber
        }

        if (!confirmed) {
            return AndroidActionResult(
                AndroidActionStatus.NEEDS_CONFIRMATION,
                "Confirm opening ${command.platform.displayName} for $recipient with message: ${command.message.orEmpty().ifBlank { "(open chat)" }}",
                command,
                mapOf("recipient" to recipient, "platform" to command.platform.displayName, "message" to command.message.orEmpty())
            )
        }
        return when (command.platform) {
            MessagingPlatform.WHATSAPP -> openWhatsApp(command, phoneNumber)
            MessagingPlatform.SMS -> openSms(command, phoneNumber)
        }
    }

    private suspend fun openWhatsApp(command: AndroidCommand.Messaging, phoneNumber: String): AndroidActionResult {
        val digits = phoneNumber.filter { it.isDigit() || it == '+' }.removePrefix("+")
        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://wa.me/$digits?text=${android.net.Uri.encode(command.message.orEmpty())}"))
            .setPackage("com.whatsapp")
        if (intent.resolveActivity(context.packageManager) == null) {
            return AndroidActionResult(AndroidActionStatus.UNSUPPORTED, "WhatsApp is not installed or cannot open this conversation.", command)
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        withContext(Dispatchers.Main.immediate) { context.startActivity(intent) }
        return AndroidActionResult(AndroidActionStatus.READY_FOR_USER, "WhatsApp opened with the message prepared. Press Send in WhatsApp.", command)
    }

    private suspend fun openSms(command: AndroidCommand.Messaging, phoneNumber: String): AndroidActionResult {
        val intent = Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:${android.net.Uri.encode(phoneNumber)}"))
            .putExtra("sms_body", command.message.orEmpty())
        if (intent.resolveActivity(context.packageManager) == null) {
            return AndroidActionResult(AndroidActionStatus.UNSUPPORTED, "No SMS application is available.", command)
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        withContext(Dispatchers.Main.immediate) { context.startActivity(intent) }
        return AndroidActionResult(AndroidActionStatus.READY_FOR_USER, "SMS application opened with the message prepared. Press Send.", command)
    }

    private suspend fun start(action: String, message: String, command: AndroidCommand): AndroidActionResult = start(Intent(action), message, command)

    private suspend fun start(intent: Intent, message: String, command: AndroidCommand): AndroidActionResult {
        if (intent.resolveActivity(context.packageManager) == null) {
            return AndroidActionResult(AndroidActionStatus.UNSUPPORTED, "No Android activity can handle this action.", command)
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        withContext(Dispatchers.Main.immediate) { context.startActivity(intent) }
        return AndroidActionResult(AndroidActionStatus.SUCCESS, message, command)
    }

    private suspend fun openApplication(command: AndroidCommand.OpenApplication): AndroidActionResult {
        val app = capabilities.findApplication(command.name)
            ?: return AndroidActionResult(AndroidActionStatus.UNSUPPORTED, "${command.name} is not installed or cannot be launched.", command)
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(app.activityInfo.packageName, app.activityInfo.name)
        if (intent.resolveActivity(context.packageManager) == null) {
            return AndroidActionResult(AndroidActionStatus.UNSUPPORTED, "The requested application has no available launch activity.", command)
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        withContext(Dispatchers.Main.immediate) { context.startActivity(intent) }
        return AndroidActionResult(AndroidActionStatus.SUCCESS, "${command.name} opened.", command)
    }

    private suspend fun openSplitScreen(command: AndroidCommand.OpenSplitScreen): AndroidActionResult {
        val first = capabilities.findApplication(command.firstApplication)
            ?: return AndroidActionResult(AndroidActionStatus.UNSUPPORTED, "${command.firstApplication} is not installed or cannot be launched.", command)
        val second = capabilities.findApplication(command.secondApplication)
            ?: return AndroidActionResult(AndroidActionStatus.UNSUPPORTED, "${command.secondApplication} is not installed or cannot be launched.", command)
        fun launcherIntent(app: android.content.pm.ResolveInfo) = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(app.activityInfo.packageName, app.activityInfo.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val firstIntent = launcherIntent(first)
        val secondIntent = launcherIntent(second).addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        if (firstIntent.resolveActivity(context.packageManager) == null || secondIntent.resolveActivity(context.packageManager) == null) {
            return AndroidActionResult(AndroidActionStatus.UNSUPPORTED, "One of the requested applications has no available launch activity.", command)
        }
        withContext(Dispatchers.Main.immediate) {
            context.startActivity(firstIntent)
            context.startActivity(secondIntent)
        }
        return AndroidActionResult(
            AndroidActionStatus.READY_FOR_USER,
            "I asked Android to open ${command.firstApplication} and ${command.secondApplication} side by side. If they opened one at a time, start split screen from Recents and select the other app; Android only honors adjacent launches when split screen is available.",
            command
        )
    }

    private fun batteryInformation(command: AndroidCommand): AndroidActionResult {
        val battery = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val percentage = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val charging = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) battery.isCharging else false
        return if (percentage in 0..100) AndroidActionResult(AndroidActionStatus.SUCCESS, "Battery information retrieved.", command, mapOf("percentage" to percentage.toString(), "charging" to charging.toString()))
        else AndroidActionResult(AndroidActionStatus.FAILED, "Battery information is unavailable.", command)
    }

    private fun connectivity(command: AndroidCommand): AndroidActionResult {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val network = manager.activeNetwork
        val connected = network != null && manager.getNetworkCapabilities(network)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        return AndroidActionResult(AndroidActionStatus.SUCCESS, "Connectivity status retrieved.", command, mapOf("connected" to connected.toString()))
    }

    private fun flashlight(command: AndroidCommand.Flashlight): AndroidActionResult {
        if (context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return AndroidActionResult(AndroidActionStatus.NEEDS_PERMISSION, "Camera permission is required to control the flashlight.", command)
        }
        val id = capabilities.cameraIdWithFlash() ?: return AndroidActionResult(AndroidActionStatus.UNSUPPORTED, "This device does not expose a controllable flashlight.", command)
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        manager.setTorchMode(id, command.enabled)
        return AndroidActionResult(AndroidActionStatus.SUCCESS, if (command.enabled) "Flashlight turned on." else "Flashlight turned off.", command, mapOf("verified" to "system_accepted"))
    }

    private suspend fun startAlarm(command: AndroidCommand.SetAlarm): AndroidActionResult = start(
        Intent(android.provider.AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(android.provider.AlarmClock.EXTRA_HOUR, command.hour)
            putExtra(android.provider.AlarmClock.EXTRA_MINUTES, command.minute)
        }, "Alarm setup opened.", command)

    private suspend fun startTimer(command: AndroidCommand.CreateTimer): AndroidActionResult = start(
        Intent(android.provider.AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(android.provider.AlarmClock.EXTRA_LENGTH, command.durationSeconds.toInt())
        }, "Timer setup opened.", command)

    private fun systemSettingsIntent(kind: SystemSetting): Intent = Intent(when (kind) {
        SystemSetting.WIFI -> Settings.ACTION_WIFI_SETTINGS
        SystemSetting.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS
        SystemSetting.DISPLAY -> Settings.ACTION_DISPLAY_SETTINGS
        SystemSetting.SOUND -> Settings.ACTION_SOUND_SETTINGS
    })

    private fun confirmation(command: AndroidCommand, message: String) = AndroidActionResult(AndroidActionStatus.NEEDS_CONFIRMATION, message, command)
}
