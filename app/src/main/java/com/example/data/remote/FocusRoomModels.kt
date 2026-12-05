package com.example.data.remote

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class FocusRoomDoc(
    @DocumentId val id: String = "",
    val passHash: String = "",
    val creatorUid: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class EncryptedSlotDoc(
    @DocumentId val id: String = "",
    val uid: String = "",
    val memberUids: List<String> = emptyList(),
    val enc: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class SyncControlDoc(
    @DocumentId val id: String = "",
    val targetUid: String = "",
    val memberUids: List<String> = emptyList(),
    val syncEnabled: Boolean = true,
    val updatedBy: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
)
