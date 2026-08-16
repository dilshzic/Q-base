package com.algorithmx.q_base.feature.chat.presentation

import android.util.Log
import androidx.lifecycle.viewModelScope
import com.algorithmx.q_base.core.data.chat.isAdmin
import com.algorithmx.q_base.core.data.chat.MessageEntity
import kotlinx.coroutines.launch

fun ChatViewModel.addParticipant(chatId: String, userId: String) {
    viewModelScope.launch {
        val chat = chatLocalDataSource.getChatById(chatId) ?: return@launch

        // Admin Check
        if (chat.isGroup && !chat.isAdmin(currentUserId)) {
            _actionFeedback.emit("Only an admin can add participants")
            return@launch
        }

        if (userId.isBlank()) {
            _actionFeedback.emit("Invalid participant")
            return@launch
        }

        val participants = chat.participantIds
            .split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toMutableList()

        if (participants.contains(userId)) {
            _actionFeedback.emit("Participant is already in the group")
            return@launch
        }

        participants.add(userId)
        val updatedParticipants = participants.joinToString(",")

        chatLocalDataSource.updateParticipants(chatId, updatedParticipants)
        syncRepository.addParticipantToRemote(chatId, userId)

        // System message for participant added
        sendMessage(chatId, "added a new participant", type = "DB_CHANGE")

        _actionFeedback.emit("Participant added successfully")
    }
}

fun ChatViewModel.removeParticipant(chatId: String, userId: String) {
    viewModelScope.launch {
        val chat = chatLocalDataSource.getChatById(chatId) ?: return@launch

        // Admin Check
        if (!chat.isAdmin(currentUserId)) {
            _actionFeedback.emit("Only an admin can remove participants")
            return@launch
        }

        val currentParticipants = chat.participantIds
            .split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toMutableList()
        if (currentParticipants.contains(userId)) {
            currentParticipants.remove(userId)
            val updatedParticipants = currentParticipants.joinToString(",")

            val currentAdmins = chat.adminIds.toMutableList()
            if (currentAdmins.contains(userId) && currentAdmins.size == 1) {
                _actionFeedback.emit("Group must have at least one admin")
                return@launch
            }
            currentAdmins.remove(userId)

            chatLocalDataSource.upsertChat(chat.copy(
                participantIds = updatedParticipants,
                adminIds = currentAdmins
            ))
            syncRepository.removeParticipantFromRemote(chatId, userId)

            sendMessage(chatId, "removed a participant", type = "DB_CHANGE")
            _actionFeedback.emit("Participant removed successfully")
        }
    }
}

fun ChatViewModel.promoteParticipantToAdmin(chatId: String, userId: String) {
    viewModelScope.launch {
        val chat = chatLocalDataSource.getChatById(chatId) ?: return@launch

        // Admin Check
        if (!chat.isAdmin(currentUserId)) {
            _actionFeedback.emit("Only an admin can promote members")
            return@launch
        }

        val currentAdmins = chat.adminIds.toMutableList()
        if (!currentAdmins.contains(userId)) {
            currentAdmins.add(userId)

            chatLocalDataSource.upsertChat(chat.copy(adminIds = currentAdmins))
            syncRepository.promoteParticipantToAdminOnRemote(chatId, userId)

            sendMessage(chatId, "promoted a member to admin", type = "DB_CHANGE")
            _actionFeedback.emit("Participant promoted to Admin successfully")
        }
    }
}

fun ChatViewModel.demoteAdmin(chatId: String, userId: String) {
    viewModelScope.launch {
        val chat = chatLocalDataSource.getChatById(chatId) ?: return@launch

        // Admin Check
        if (!chat.isAdmin(currentUserId)) {
            _actionFeedback.emit("Only an admin can demote admins")
            return@launch
        }

        val currentAdmins = chat.adminIds.toMutableList()
        if (currentAdmins.contains(userId)) {
            if (currentAdmins.size == 1) {
                _actionFeedback.emit("Group must have at least one admin")
                return@launch
            }
            currentAdmins.remove(userId)

            chatLocalDataSource.upsertChat(chat.copy(adminIds = currentAdmins))
            syncRepository.demoteAdminOnRemote(chatId, userId)

            sendMessage(chatId, "demoted an admin to member", type = "DB_CHANGE")
            _actionFeedback.emit("Admin demoted to member successfully")
        }
    }
}

fun ChatViewModel.leaveGroup(chatId: String) {
    viewModelScope.launch {
        val chat = chatLocalDataSource.getChatById(chatId) ?: return@launch
        val currentParticipants = chat.participantIds.split(",").toMutableList()
        currentParticipants.remove(currentUserId)
        val updatedParticipants = currentParticipants.joinToString(",")

        if (updatedParticipants.isEmpty()) {
            chatLocalDataSource.deleteChatById(chatId)
            chatLocalDataSource.deleteMessagesByChatId(chatId)
            syncRepository.deleteChatOnRemote(chatId)
        } else {
            val currentAdmins = chat.adminIds
            if (currentAdmins.contains(currentUserId) && currentAdmins.size == 1) {
                _actionFeedback.emit("You must promote another admin before leaving")
                return@launch
            }
            chatLocalDataSource.deleteChatById(chatId)
            chatLocalDataSource.deleteMessagesByChatId(chatId)
            syncRepository.removeParticipantFromRemote(chatId, currentUserId)
        }
        _actionFeedback.emit("You left the group")
    }
}

fun ChatViewModel.reportGroup(chatId: String, reason: String) {
    viewModelScope.launch {
        try {
            val chat = chatLocalDataSource.getChatById(chatId) ?: return@launch
            syncRepository.reportGroup(chat, reason)
            sendMessage(chatId, "reported the group", type = "ADMIN_ALERT")
            chatLocalDataSource.updateReportedStatus(chatId, true)
            _actionFeedback.emit("Group reported successfully.")
        } catch (e: Exception) {
            Log.e("ChatViewModel", "Failed to report group", e)
            _actionFeedback.emit("Failed to report group: ${e.message}")
        }
    }
}

fun ChatViewModel.reportUser(userId: String, reason: String) {
    viewModelScope.launch {
        try {
            val user = userDao.getUserById(userId) ?: return@launch
            syncRepository.reportUser(user, reason)
            _actionFeedback.emit("User reported successfully.")
        } catch (e: Exception) {
            Log.e("ChatViewModel", "Failed to report user", e)
            _actionFeedback.emit("Failed to report user: ${e.message}")
        }
    }
}

fun ChatViewModel.reportMessage(message: MessageEntity, reason: String) {
    viewModelScope.launch {
        try {
            syncRepository.reportMessage(message, reason)
            sendMessage(message.chatId, "reported a message", type = "ADMIN_ALERT")
            _actionFeedback.emit("Message reported. Our moderation team will review this interaction.")
        } catch (e: Exception) {
            _actionFeedback.emit("Failed to report message: ${e.message}")
        }
    }
}

fun ChatViewModel.toggleMute(chatId: String, isMuted: Boolean) {
    viewModelScope.launch {
        chatLocalDataSource.updateMutedStatus(chatId, isMuted)
        val chat = chatLocalDataSource.getChatById(chatId)
        val label = if (chat?.isGroup == true) "Group" else "Chat"
        _actionFeedback.emit(if (isMuted) "$label muted" else "$label unmuted")
    }
}

fun ChatViewModel.toggleBlock(chatId: String, isBlocked: Boolean) {
    viewModelScope.launch {
        chatLocalDataSource.updateBlockedStatus(chatId, isBlocked)
        val chat = chatLocalDataSource.getChatById(chatId) ?: return@launch
        val label = if (chat.isGroup) "Group" else "Chat"
        _actionFeedback.emit(if (isBlocked) "$label blocked" else "$label unblocked")

        // Sync block status to the peer in P2P chats
        if (!chat.isGroup) {
            val peerId = chat.participantIds.split(",")
                .map { it.trim() }
                .firstOrNull { it != currentUserId && it.isNotEmpty() }
            if (peerId != null) {
                val systemMessage = MessageEntity(
                    messageId = java.util.UUID.randomUUID().toString(),
                    chatId = chatId,
                    senderId = currentUserId,
                    payload = "{\"op\":\"BLOCK_STATE\",\"value\":$isBlocked}",
                    type = "BLOCK_STATUS_PATCH",
                    timestamp = System.currentTimeMillis()
                )
                try {
                    syncRepository.sendMessage(systemMessage)
                } catch (e: Exception) {
                    Log.e("ChatViewModel", "Failed to send block status sync message", e)
                }
            }
        }
    }
}

fun ChatViewModel.deleteChat(chatId: String) {
    syncRepository.deleteChatAndMessagesGlobally(chatId)
}

fun ChatViewModel.clearChatMessages(chatId: String) {
    viewModelScope.launch {
        try {
            chatLocalDataSource.deleteMessagesByChatId(chatId)
            syncRepository.clearChatMessagesOnRemote(chatId)
            _actionFeedback.emit("Chat history cleared")
        } catch (e: Exception) {
            _actionFeedback.emit("Failed to clear chat: ${e.message}")
        }
    }
}

fun ChatViewModel.dismissGroupReport(reportId: String) {
    viewModelScope.launch {
        try {
            syncRepository.dismissGroupReport(reportId)
            _actionFeedback.emit("Group report dismissed")
        } catch (e: Exception) {
            _actionFeedback.emit("Failed to dismiss report: ${e.message}")
        }
    }
}

fun ChatViewModel.dismissMessageReport(reportId: String) {
    viewModelScope.launch {
        try {
            syncRepository.dismissMessageReport(reportId)
            _actionFeedback.emit("Message report dismissed")
        } catch (e: Exception) {
            _actionFeedback.emit("Failed to dismiss report: ${e.message}")
        }
    }
}

fun ChatViewModel.deleteReportedMessage(messageId: String, reportId: String) {
    viewModelScope.launch {
        try {
            syncRepository.deleteReportedMessage(messageId, reportId)
            _actionFeedback.emit("Message deleted and report resolved")
        } catch (e: Exception) {
            _actionFeedback.emit("Failed to delete message: ${e.message}")
        }
    }
}