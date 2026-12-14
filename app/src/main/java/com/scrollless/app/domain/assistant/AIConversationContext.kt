package com.scrollless.app.domain.assistant

interface AIConversationContext {
    fun messages(conversationId: String): List<AIMessage>
    fun append(conversationId: String, messages: List<AIMessage>)
}

class InMemoryAIConversationContext : AIConversationContext {
    private val messagesByConversation = linkedMapOf<String, MutableList<AIMessage>>()

    @Synchronized
    override fun messages(conversationId: String): List<AIMessage> = messagesByConversation[conversationId].orEmpty().toList()

    @Synchronized
    override fun append(conversationId: String, messages: List<AIMessage>) {
        messagesByConversation.getOrPut(conversationId) { mutableListOf() }.addAll(messages)
    }
}
