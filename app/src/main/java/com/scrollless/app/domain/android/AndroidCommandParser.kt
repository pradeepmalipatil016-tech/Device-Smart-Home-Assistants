package com.scrollless.app.domain.android

import java.util.Locale

interface AndroidCommandParser {
    fun parse(input: String): AndroidCommand?
}

class DefaultAndroidCommandParser : AndroidCommandParser {
    private val timePattern = Regex("(?:at\\s+)?(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?", RegexOption.IGNORE_CASE)
    private val durationPattern = Regex("(\\d+)\\s*(seconds?|minutes?|hours?)", RegexOption.IGNORE_CASE)

    override fun parse(input: String): AndroidCommand? {
        val original = input.trim().replaceFirst(
            Regex("^(?:(?:hey|okay|ok)[,!:]?\\s+)?(?:scrollless|lessly)[,!:]?\\s+", RegexOption.IGNORE_CASE),
            ""
        )
        parseCameraRequest(original)?.let { return it }
        parseSplitScreen(original)?.let { return it }
        val multi = parseMultiAction(original)
        if (multi != null) return multi
        return parseSingle(original)
    }

    private fun parseCameraRequest(input: String): AndroidCommand.OpenCamera? {
        val cameraRequest = Regex(
            "^(?:(?:open|launch|start)\\s+(?:the\\s+)?(?:camera|camara)(?:(?:\\s*,\\s*|\\s+and\\s+)(?:then\\s+)?(?:take|capture)\\s+(?:a\\s+)?(?:photo|picture))?|(?:take|capture)\\s+(?:a\\s+)?(?:photo|picture)(?:\\s+with\\s+(?:the\\s+)?(?:camera|camara))?)$",
            RegexOption.IGNORE_CASE
        )
        return if (cameraRequest.matches(input.trim().trimEnd('.', '?', '!').trim())) AndroidCommand.OpenCamera else null
    }

    private fun parseSplitScreen(input: String): AndroidCommand.OpenSplitScreen? {
        val match = Regex(
            "^(?:(?:hey|okay|ok)\\s+)?(?:(?:scrollless|lessly)[,!:]?\\s+)?(?:(?:please|can\\s+you|could\\s+you|would\\s+you)\\s+)*(?:open|launch|start|put)\\s+(.+?)\\s*,?\\s+(?:and|with)\\s+(.+?)\\s+(?:(?:(?:in|into|on)\\s+(?:the\\s+)?)?split[ -]screen(?:\\s+mode)?|side\\s+by\\s+side)(?:\\s+please)?[.!?]*$",
            RegexOption.IGNORE_CASE
        ).matchEntire(input.trim()) ?: return null
        fun appName(value: String) = value.trim().trimEnd(',', ':', '.')
            .replace(Regex("\\s+(?:app|application)$", RegexOption.IGNORE_CASE), "")
            .trim()
        val first = appName(match.groupValues[1])
        val second = appName(match.groupValues[2])
        if (first.isBlank() || second.isBlank()) return null
        return AndroidCommand.OpenSplitScreen(first, second)
    }

    private fun parseSingle(input: String): AndroidCommand? {
        val original = input.trim().trimEnd('.', '?', '!').trim()
        val text = original.lowercase(Locale.ROOT)
        if (text.isEmpty()) return null
        parseCameraRequest(original)?.let { return it }
        return when {
            text.matches(Regex("(?:open|launch|show)\\s+(?:phone\\s+)?settings")) -> AndroidCommand.OpenSettings
            text.matches(Regex("(?:(?:show|check|get)\\s+(?:my\\s+)?battery(?: percentage| level)?|what is (?:my\\s+)?battery(?: percentage| level)?)")) -> AndroidCommand.BatteryInformation
            text.matches(Regex("(?:show|check|get)\\s+(?:my\\s+)?device(?: information| details)?|what phone am i using")) -> AndroidCommand.DeviceInformation
            text.matches(Regex("(?:show|check)\\s+(?:my\\s+)?internet(?: connection| connectivity)?(?: status)?")) -> AndroidCommand.InternetConnectivity
            text.matches(Regex("(?:what(?:'s| is)(?: the)? )?(?:current )?(?:date and time|time and date|time|date)")) -> AndroidCommand.CurrentDateTime
            text.matches(Regex("(?:turn|switch)\\s+(on|off)\\s+(?:the\\s+)?flashlight|(?:turn|switch)\\s+(?:the\\s+)?flashlight\\s+(on|off)")) -> {
                val enabled = text.contains("on")
                AndroidCommand.Flashlight(enabled)
            }
            text.matches(Regex("(?:open|launch)\\s+(?:wifi|wi-fi)\\s+settings")) -> AndroidCommand.OpenSystemSettings(SystemSetting.WIFI)
            text.matches(Regex("(?:open|launch)\\s+bluetooth\\s+settings")) -> AndroidCommand.OpenSystemSettings(SystemSetting.BLUETOOTH)
            text.matches(Regex("(?:open|launch)\\s+(?:display|screen)\\s+settings")) -> AndroidCommand.OpenSystemSettings(SystemSetting.DISPLAY)
            text.matches(Regex("(?:open|launch)\\s+sound\\s+settings")) -> AndroidCommand.OpenSystemSettings(SystemSetting.SOUND)
            text.matches(Regex("open\\s+whatsapp\\s+chat\\s+with\\s+.+")) -> AndroidCommand.Messaging(
                recipientName = original.replaceFirst(Regex("^open\\s+whatsapp\\s+chat\\s+with\\s+", RegexOption.IGNORE_CASE), "").trim(), message = null,
                platform = MessagingPlatform.WHATSAPP, openChatOnly = true
            )
            isFileCommand(text) -> parseFileCommand(original, text)
            text.startsWith("message ") || text.startsWith("send ") -> parseMessaging(original)
            text.startsWith("set an alarm") || text.startsWith("set alarm") -> parseAlarm(text)
            text.startsWith("set a timer") || text.startsWith("set timer") || text.startsWith("start a timer") -> parseTimer(text)
            text.startsWith("open ") || text.startsWith("launch ") || text.startsWith("start ") -> parseApplication(original)
            else -> null
        }
    }

    private fun parseMultiAction(input: String): AndroidCommand? {
        val original = input.trim()
        if (original.isEmpty()) return null

        // Keep the common WhatsApp phrasing as one messaging command. Splitting it at
        // "and" would otherwise lose the message or recipient before confirmation.
        val whatsappMessage = Regex(
            "^open\\s+whatsapp(?:\\s+(?:app|application))?\\s+and\\s+(?:then\\s+)?(?:send|message)\\s+.+",
            RegexOption.IGNORE_CASE
        )
        if (whatsappMessage.matches(original)) {
            val messagePart = original.replaceFirst(Regex("^.*?\\band\\s+(?:then\\s+)?", RegexOption.IGNORE_CASE), "").trim()
            return parseSingle(messagePart.replaceFirst(Regex("\\bon\\s+whatsapp\\s*$", RegexOption.IGNORE_CASE), " on WhatsApp"))
        }

        val lower = original.lowercase(Locale.ROOT)
        val isLikelyOrderedAppRequest = lower.matches(Regex("^(open|launch|start)\\b.+\\b(and|then)\\b.+"))
        if (!isLikelyOrderedAppRequest) return null

        val parts = original.split(Regex("\\s+(?:and\\s+then|then|and)\\s+", RegexOption.IGNORE_CASE))
            .map { it.trim().trimEnd('.', '?', '!').trim() }
            .filter { it.isNotEmpty() }
        if (parts.size < 2) return null

        val commands = parts.mapNotNull { part ->
            val normalized = part
                .replace(Regex("\\s+at\\s+(?:a\\s+)?time$", RegexOption.IGNORE_CASE), "")
                .trim()
            val withVerb = if (normalized.matches(Regex("^(open|launch|start|show)\\b.*", RegexOption.IGNORE_CASE))) {
                normalized
            } else {
                "open $normalized"
            }
            parseSingle(withVerb)
        }
        return if (commands.size == parts.size && commands.size > 1) AndroidCommand.MultiAction(commands) else null
    }

    private fun parseAlarm(text: String): AndroidCommand? {
        val match = timePattern.find(text.removePrefix("set an alarm").removePrefix("set alarm").trim()) ?: return null
        var hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].ifEmpty { "0" }.toIntOrNull() ?: return null
        if (minute !in 0..59) return null
        val meridiem = match.groupValues[3]
        if (meridiem.equals("pm", true) && hour < 12) hour += 12
        if (meridiem.equals("am", true) && hour == 12) hour = 0
        if (hour !in 0..23) return null
        return AndroidCommand.SetAlarm(hour, minute)
    }

    private fun parseTimer(text: String): AndroidCommand? {
        val match = durationPattern.find(text) ?: return null
        val value = match.groupValues[1].toLongOrNull() ?: return null
        val seconds = when (match.groupValues[2].lowercase()) {
            "second", "seconds" -> value
            "minute", "minutes" -> value * 60
            "hour", "hours" -> value * 3600
            else -> return null
        }
        return if (seconds > 0) AndroidCommand.CreateTimer(seconds) else null
    }

    private fun parseApplication(input: String): AndroidCommand? {
        val name = input
            .replaceFirst(Regex("^(open|launch|start)\\s+(?:my\\s+)?", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+(?:app|application)$", RegexOption.IGNORE_CASE), "")
            .trim()
        return name.takeIf { it.isNotEmpty() }?.let(AndroidCommand::OpenApplication)
    }

    private fun parseMessaging(original: String): AndroidCommand {
        val text = original.lowercase()
        val messagePattern = Regex("^message\\s+(.+?)\\s+saying\\s+(.+)$", RegexOption.IGNORE_CASE)
        messagePattern.matchEntire(original)?.let { match ->
            return AndroidCommand.Messaging(match.groupValues[1].trim(), match.groupValues[2].trim(), MessagingPlatform.WHATSAPP)
        }

        val sendPattern = Regex("^send\\s+(.+?)\\s+to\\s+(.+?)(?:\\s+on\\s+(whatsapp|sms))?$", RegexOption.IGNORE_CASE)
        sendPattern.matchEntire(original)?.let { match ->
            val candidateMessage = match.groupValues[1].trim()
            val normalizedCandidateMessage = candidateMessage.lowercase()
            val platformText = match.groupValues[3].lowercase()
            val platform = if (platformText == "sms" || normalizedCandidateMessage == "an sms" || normalizedCandidateMessage == "sms") MessagingPlatform.SMS else MessagingPlatform.WHATSAPP
            val message = if (normalizedCandidateMessage == "an sms" || normalizedCandidateMessage == "sms" || normalizedCandidateMessage == "a message") null else candidateMessage
            return AndroidCommand.Messaging(match.groupValues[2].trim(), message, platform)
        }

        return AndroidCommand.Messaging(
            recipientName = null,
            message = original.removeFirstWord().trim().takeIf { it.isNotEmpty() },
            platform = if (text.contains("sms")) MessagingPlatform.SMS else MessagingPlatform.WHATSAPP
        )
    }

    private fun isFileCommand(text: String): Boolean {
        if (!text.startsWith("open ") && !text.startsWith("find ") && !text.startsWith("show ") && !text.startsWith("search ")) return false
        return listOf(
            "file", "files", "folder", "downloads", "downloaded", "screenshot", "screenshots",
            "pdf", "resume", "document", "documents", "java", "programs", "source", "project", "report",
            "docx", "xlsx", "pptx", "image", "photo", "video", "audio", "zip", "spreadsheet", "excel",
            "presentation", "powerpoint", "text"
        ).any(text::contains)
    }

    private fun parseFileCommand(original: String, text: String): AndroidCommand {
        if (text.matches(Regex("(?:open|show)\\s+(?:my\\s+)?downloads(?:\\s+folder)?"))) {
            return AndroidCommand.FileOperation(FileAction.OPEN_DOWNLOADS)
        }
        val recent = text.contains("recent") || text.contains("latest")
        val type = when {
            text.contains("pdf") -> FileType.PDF
            text.contains("screenshot") -> FileType.IMAGE
            text.contains("java") -> FileType.SOURCE
            text.contains("document") || text.contains("resume") || text.contains("docx") || text.contains("word") -> FileType.DOCUMENT
            text.contains("image") || text.contains("photo") -> FileType.IMAGE
            text.contains("video") -> FileType.VIDEO
            text.contains("audio") -> FileType.AUDIO
            text.contains("zip") -> FileType.ZIP
            text.contains("spreadsheet") || text.contains("excel") || text.contains("xlsx") || text.contains("xls ") -> FileType.SPREADSHEET
            text.contains("presentation") || text.contains("powerpoint") || text.contains("pptx") || text.contains("ppt ") -> FileType.PRESENTATION
            text.contains("text") -> FileType.TEXT
            else -> null
        }
        val open = text.startsWith("open ")
        val query = original
            .replaceFirst(Regex("^(open|find|show|search(?:\\s+for)?)\\s+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\b(my|the|latest|recently|recent|files?|named|folder|documents?|downloaded|screenshots?|programs?)\\b", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\b(pdfs?|docx?|xls[x]?|ppt[x]?|java|image|photo|video|audio|zip|spreadsheet|excel|presentation|powerpoint|text|source)\\b", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\s+"), " ").trim().takeIf { it.isNotEmpty() }
        return AndroidCommand.FileOperation(
            action = if (open) FileAction.OPEN_FILE else FileAction.SEARCH,
            query = query,
            fileType = type,
            recentOnly = recent
        )
    }

    private fun String.removeFirstWord(): String = substringAfter(' ', missingDelimiterValue = "")
}
