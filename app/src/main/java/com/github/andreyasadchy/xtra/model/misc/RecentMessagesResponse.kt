package com.github.andreyasadchy.xtra.model.misc

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName

@Serializable
class RecentMessagesResponse(
    val messages: List<String>,
    @SerialName("error_code") val errorCode: String? = null,
)
