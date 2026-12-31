package com.movieroulettetuesday.app.mail

import com.movieroulettetuesday.app.community.CommunityValidation
import com.movieroulettetuesday.app.net.QueryEncoding
import com.movieroulettetuesday.app.suggest.MovieSuggestion

/** Draft for "Write to the Show" (listener mail, `POST /v1/mail`). Limits match `MailRequest`. */
data class ListenerMail(
    val message: String = "",
    val subject: String = "",
    val creditName: String = "",
) {
    val trimmedMessage: String get() = message.trim()
    val trimmedSubject: String get() = subject.trim()
    val trimmedCreditName: String get() = creditName.trim()

    val isValid: Boolean
        get() = CommunityValidation.validateMail(
            message = trimmedMessage,
            subject = trimmedSubject.ifEmpty { null },
            creditName = trimmedCreditName.ifEmpty { null },
        ) == null

    val messageCharactersLeft: Int get() = MESSAGE_LIMIT - message.length

    /** Same text as an email the listener sends from their own mail app. */
    val mailtoUri: String
        get() {
            val subj = trimmedSubject.ifEmpty { "Write to the Show" }
            val lines = mutableListOf(trimmedMessage)
            if (trimmedCreditName.isNotEmpty()) {
                lines += ""
                lines += "From: $trimmedCreditName"
            }
            lines += listOf("", "Sent from the Movie Roulette Tuesday app")
            return "mailto:${MovieSuggestion.ADDRESS}?subject=${enc(subj)}&body=${enc(lines.joinToString("\n"))}"
        }

    companion object {
        const val MESSAGE_LIMIT = CommunityValidation.MAX_MAIL_MESSAGE
        const val SUBJECT_LIMIT = CommunityValidation.MAX_MAIL_SUBJECT
        const val NAME_LIMIT = CommunityValidation.MAX_CREDIT_NAME

        fun capped(text: String, limit: Int) = if (text.length > limit) text.take(limit) else text

        private fun enc(s: String) = QueryEncoding.value(s).replace("+", "%2B")
    }
}
