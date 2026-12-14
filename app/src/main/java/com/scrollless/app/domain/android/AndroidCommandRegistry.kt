package com.scrollless.app.domain.android

interface AndroidCommandRegistry {
    fun isSupported(command: AndroidCommand): Boolean
    fun commands(): Set<String>
}

class DefaultAndroidCommandRegistry : AndroidCommandRegistry {
    private val names = setOf(
        "open_settings", "open_camera", "open_application", "open_split_screen", "open_system_settings",
        "battery_information", "device_information", "internet_connectivity", "current_date_time",
        "flashlight", "set_alarm", "create_timer", "multi_action"
    )

    override fun isSupported(command: AndroidCommand): Boolean = when (command) {
        is AndroidCommand.MultiAction -> command.actions.isNotEmpty() && command.actions.all(::isSupported)
        AndroidCommand.OpenSettings, AndroidCommand.OpenCamera, AndroidCommand.BatteryInformation,
        AndroidCommand.DeviceInformation, AndroidCommand.InternetConnectivity, AndroidCommand.CurrentDateTime -> true
        is AndroidCommand.OpenApplication, is AndroidCommand.OpenSplitScreen, is AndroidCommand.OpenSystemSettings,
        is AndroidCommand.Flashlight, is AndroidCommand.SetAlarm, is AndroidCommand.CreateTimer -> true
        is AndroidCommand.Messaging -> true
        is AndroidCommand.FileOperation -> true
    }

    override fun commands(): Set<String> = names
}
