package com.scrollless.app.presentation.assistant

import android.Manifest
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scrollless.app.domain.assistant.AIResponseContent
import com.scrollless.app.domain.assistant.AssistantInput
import com.scrollless.app.domain.assistant.AssistantResult
import com.scrollless.app.domain.assistant.ScrollLessAssistant
import com.scrollless.app.data.android.AndroidFileAccessStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AssistantMessage(val text: String, val fromUser: Boolean)

data class AssistantContactOption(val label: String, val phoneNumber: String)
data class AssistantFileOption(val label: String, val uri: String, val mimeType: String = "")

data class PendingAssistantAction(
    val input: String,
    val recipient: String,
    val platform: String,
    val message: String,
    val contactOptions: List<AssistantContactOption> = emptyList(),
    val fileOptions: List<AssistantFileOption> = emptyList(),
    val requiresFileSelection: Boolean = false
)

data class AssistantUiState(
    val messages: List<AssistantMessage> = emptyList(),
    val isProcessing: Boolean = false,
    val pendingAction: PendingAssistantAction? = null,
    val requestContactsPermission: Boolean = false,
    val requestFileTree: Boolean = false,
    val requestMediaPermission: String? = null
)

@HiltViewModel
class AssistantViewModel @Inject constructor(
    private val assistant: ScrollLessAssistant,
    private val fileAccessStore: AndroidFileAccessStore
) : ViewModel() {
    private val _state = MutableStateFlow(AssistantUiState())
    val state: StateFlow<AssistantUiState> = _state.asStateFlow()

    fun send(text: String, source: AssistantInput.Source = AssistantInput.Source.TEXT, onResponse: ((String) -> Unit)? = null): Boolean {
        val input = text.trim()
        if (input.isEmpty() || _state.value.isProcessing) return false
        _state.value = _state.value.copy(
            messages = _state.value.messages + AssistantMessage(input, fromUser = true),
            isProcessing = true,
            pendingAction = null,
            requestContactsPermission = false,
            requestFileTree = false,
            requestMediaPermission = null
        )
        viewModelScope.launch { handleResult(input, assistant.process(AssistantInput(input, source)), onResponse) }
        return true
    }

    fun confirmPending(selectedPhoneNumber: String? = null) {
        val pending = _state.value.pendingAction ?: return
        if (_state.value.isProcessing) return
        _state.value = _state.value.copy(isProcessing = true, requestContactsPermission = false, requestFileTree = false, requestMediaPermission = null)
        viewModelScope.launch {
            handleResult(pending.input, assistant.confirm(AssistantInput(pending.input, AssistantInput.Source.TEXT), selectedPhoneNumber))
        }
    }

    fun selectFile(uri: String) {
        val pending = _state.value.pendingAction ?: return
        val selected = pending.fileOptions.firstOrNull { it.uri == uri } ?: return
        _state.value = _state.value.copy(
            pendingAction = pending.copy(fileOptions = listOf(selected), requiresFileSelection = false)
        )
    }

    fun onFileTreeResult(uri: Uri?) {
        val granted = uri != null && fileAccessStore.persistReadTree(uri)
        _state.value = _state.value.copy(
            messages = _state.value.messages + AssistantMessage(
                if (granted) "Folder access granted. You can search the authorized files." else "Folder access was cancelled or could not be persisted.",
                fromUser = false
            ),
            pendingAction = null,
            requestFileTree = false,
            requestMediaPermission = null
        )
    }

    fun onMediaPermissionResult(granted: Boolean) {
        val pending = _state.value.pendingAction ?: return
        if (!granted) {
            _state.value = _state.value.copy(
                messages = _state.value.messages + AssistantMessage("Media permission was not granted; only authorized files can be searched.", fromUser = false),
                pendingAction = null,
                requestMediaPermission = null
            )
            return
        }
        _state.value = _state.value.copy(isProcessing = true, requestMediaPermission = null)
        viewModelScope.launch {
            handleResult(pending.input, assistant.process(AssistantInput(pending.input, AssistantInput.Source.TEXT)))
        }
    }

    fun onContactsPermissionResult(granted: Boolean) {
        val pending = _state.value.pendingAction ?: return
        if (!granted) {
            _state.value = _state.value.copy(
                messages = _state.value.messages + AssistantMessage("Contacts permission was not granted.", fromUser = false),
                pendingAction = null,
                requestContactsPermission = false,
                requestFileTree = false,
                requestMediaPermission = null
            )
        } else {
            _state.value = _state.value.copy(isProcessing = true, requestContactsPermission = false)
            viewModelScope.launch {
                handleResult(pending.input, assistant.process(AssistantInput(pending.input, AssistantInput.Source.TEXT)))
            }
        }
    }

    private fun handleResult(input: String, result: AssistantResult, onResponse: ((String) -> Unit)? = null) {
        val response = when (result) {
            is AssistantResult.Success -> when (val content = result.response.content) {
                is AIResponseContent.Structured -> {
                    val labels = content.fields.entries
                        .filter { it.key.startsWith("file_") && it.key.endsWith("_label") }
                        .sortedBy { it.key }
                        .map { it.value.toString() }
                    (content.fields["message"]?.toString()
                        ?: "Action completed with status ${content.fields["status"] ?: result.response.status}.") +
                        if (labels.isEmpty()) "" else "\n" + labels.joinToString("\n") { "• $it" }
                }
                is AIResponseContent.Text -> content.value
            }
            is AssistantResult.Failure -> result.error.message
            is AssistantResult.Unsupported -> result.message
        }
        val fields = (result as? AssistantResult.Success)?.response?.content as? AIResponseContent.Structured
        val status = fields?.fields?.get("status")?.toString()
        val permission = fields?.fields?.get("permission")?.toString()
        val fileOptions = fields?.fields?.entries
            ?.filter { it.key.startsWith("file_") && it.key.endsWith("_label") }
            ?.sortedBy { it.key }
            ?.mapNotNull { entry ->
                val index = entry.key.removePrefix("file_").removeSuffix("_label").toIntOrNull() ?: return@mapNotNull null
                AssistantFileOption(
                    label = entry.value.toString(),
                    uri = fields.fields["file_${index}_uri"]?.toString().orEmpty(),
                    mimeType = fields.fields["file_${index}_mime"]?.toString().orEmpty()
                )
            }.orEmpty()
        val normalizedFileOptions = if (fileOptions.isNotEmpty()) fileOptions else {
            val fileName = fields?.fields?.get("file_name")?.toString()
            val fileUri = fields?.fields?.get("file_uri")?.toString()
            if (!fileName.isNullOrBlank() && !fileUri.isNullOrBlank()) {
                listOf(AssistantFileOption(fileName, fileUri, fields.fields["file_mime"]?.toString().orEmpty()))
            } else emptyList()
        }
        val pending = if (status == "NEEDS_CONFIRMATION" || status == "NEEDS_CONTACT_SELECTION" || status == "NEEDS_FILE_SELECTION" || status == "NEEDS_PERMISSION") {
            PendingAssistantAction(
                input = input,
                recipient = fields.fields["recipient"]?.toString().orEmpty(),
                platform = fields.fields["platform"]?.toString().orEmpty(),
                message = fields.fields["message"]?.toString().orEmpty(),
                contactOptions = fields.fields.entries
                    .filter { it.key.endsWith("_label") && it.key.startsWith("candidate_") }
                    .sortedBy { it.key }
                    .mapNotNull { entry ->
                        val index = entry.key.removePrefix("candidate_").removeSuffix("_label").toIntOrNull() ?: return@mapNotNull null
                        val number = fields.fields["candidate_${index}_number"]?.toString().orEmpty()
                        AssistantContactOption(entry.value.toString(), number)
                    },
                fileOptions = normalizedFileOptions,
                requiresFileSelection = status == "NEEDS_FILE_SELECTION"
            )
        } else null
        _state.value = _state.value.copy(
            messages = _state.value.messages + AssistantMessage(response, fromUser = false),
            isProcessing = false,
            pendingAction = pending,
            requestContactsPermission = status == "NEEDS_PERMISSION" && permission == Manifest.permission.READ_CONTACTS,
            requestFileTree = status == "NEEDS_PERMISSION" && permission == "OPEN_DOCUMENT_TREE",
            requestMediaPermission = permission?.takeIf {
                it == Manifest.permission.READ_EXTERNAL_STORAGE || it == Manifest.permission.READ_MEDIA_IMAGES ||
                    it == Manifest.permission.READ_MEDIA_VIDEO || it == Manifest.permission.READ_MEDIA_AUDIO
            }
        )
        onResponse?.invoke(response)
    }
}
