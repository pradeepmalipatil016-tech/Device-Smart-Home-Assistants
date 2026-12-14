package com.scrollless.app.domain.android

sealed interface AndroidCommand {
    /** A single utterance can contain an ordered set of Android actions. */
    data class MultiAction(val actions: List<AndroidCommand>) : AndroidCommand
    data object OpenSettings : AndroidCommand
    data object OpenCamera : AndroidCommand
    data class OpenApplication(val name: String) : AndroidCommand
    data class OpenSplitScreen(val firstApplication: String, val secondApplication: String) : AndroidCommand
    data class OpenSystemSettings(val kind: SystemSetting) : AndroidCommand
    data object BatteryInformation : AndroidCommand
    data object DeviceInformation : AndroidCommand
    data object InternetConnectivity : AndroidCommand
    data object CurrentDateTime : AndroidCommand
    data class Flashlight(val enabled: Boolean) : AndroidCommand
    data class SetAlarm(val hour: Int, val minute: Int) : AndroidCommand
    data class CreateTimer(val durationSeconds: Long) : AndroidCommand
    data class Messaging(
        val recipientName: String?,
        val message: String?,
        val platform: MessagingPlatform,
        val openChatOnly: Boolean = false,
        val phoneNumber: String? = null
    ) : AndroidCommand
    data class FileOperation(
        val action: FileAction,
        val query: String? = null,
        val fileType: FileType? = null,
        val recentOnly: Boolean = false,
        val selectedUri: String? = null
    ) : AndroidCommand
}

enum class SystemSetting { WIFI, BLUETOOTH, DISPLAY, SOUND }
enum class MessagingPlatform(val displayName: String) { WHATSAPP("WhatsApp"), SMS("SMS") }
enum class FileAction { OPEN_DOWNLOADS, SEARCH, OPEN_FILE }
enum class FileType(val extensions: Set<String>, val mimeTypes: Set<String>) {
    PDF(setOf("pdf"), setOf("application/pdf")),
    TEXT(setOf("txt"), setOf("text/plain")),
    DOCUMENT(setOf("doc", "docx"), setOf("application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document")),
    SPREADSHEET(setOf("xls", "xlsx"), setOf("application/vnd.ms-excel", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")),
    PRESENTATION(setOf("ppt", "pptx"), setOf("application/vnd.ms-powerpoint", "application/vnd.openxmlformats-officedocument.presentationml.presentation")),
    IMAGE(setOf("jpg", "jpeg", "png", "gif", "webp"), setOf("image/*")),
    VIDEO(setOf("mp4", "mkv", "webm", "3gp"), setOf("video/*")),
    AUDIO(setOf("mp3", "m4a", "wav", "ogg"), setOf("audio/*")),
    ZIP(setOf("zip"), setOf("application/zip", "application/x-zip-compressed")),
    SOURCE(setOf("java", "kt", "kts", "py", "js", "ts", "cpp", "c", "h"), setOf("text/plain", "text/x-java"))
}

enum class AndroidActionStatus {
    SUCCESS,
    NEEDS_PERMISSION,
    NEEDS_CONFIRMATION,
    NEEDS_CONTACT_SELECTION,
    NEEDS_FILE_SELECTION,
    UNSUPPORTED,
    INVALID_REQUEST,
    READY_FOR_USER,
    FAILED
}

data class AndroidActionResult(
    val status: AndroidActionStatus,
    val message: String,
    val command: AndroidCommand,
    val details: Map<String, String> = emptyMap()
)
