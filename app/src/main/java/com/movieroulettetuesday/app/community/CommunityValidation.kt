package com.movieroulettetuesday.app.community

/**
 * Shared contract validation rules from `shared/backend/openapi.yaml` and `shared/backend/vectors.json`.
 * Returns null when valid, or the contract error code (`bad_request`, `invalid_option`, `invalid_stars`)
 * when invalid.
 */
object CommunityValidation {
    const val MAX_POLL_ID_LENGTH = 200
    const val MAX_MOVIE_ID_LENGTH = 200
    const val MAX_SUGGESTION_TITLE = 120
    const val MAX_SUGGESTION_CATEGORY = 120
    const val MAX_SUGGESTION_NOTE = 280
    const val MAX_CREDIT_NAME = 60
    const val MAX_APP_VERSION = 40
    const val MAX_MAIL_MESSAGE = 2000
    const val MAX_MAIL_SUBJECT = 120

    private val INSTALL_HASH_REGEX = Regex("^[0-9a-f]{64}$")
    private val POLL_ID_REGEX = Regex("^[A-Za-z0-9._-]{1,200}$")
    private val HOST_OPTION_REGEX = Regex("^host-([1-9][0-9]?)$")
    private val CUSTOM_OPTION_REGEX = Regex("^opt-([1-9][0-9]?)$")

    fun validateInstallHash(installHash: String?): String? =
        if (installHash != null && INSTALL_HASH_REGEX.matches(installHash)) null else "bad_request"

    fun validatePollId(pollId: String): String? =
        if (POLL_ID_REGEX.matches(pollId)) null else "bad_request"

    fun validatePollOption(pollId: String, option: String): String? {
        if (validatePollId(pollId) != null) return "bad_request"
        val ok = when {
            pollId.endsWith(".good-bad") -> option == "good" || option == "bad"
            pollId.endsWith(".recommend") -> option == "yes" || option == "no"
            pollId.endsWith(".argument") -> option == "tie" || HOST_OPTION_REGEX.matches(option)
            else -> CUSTOM_OPTION_REGEX.matches(option)
        }
        return if (ok) null else "invalid_option"
    }

    fun validateMovieId(movieId: String): String? =
        if (movieId.isNotEmpty() && movieId.length <= MAX_MOVIE_ID_LENGTH) null else "bad_request"

    fun validateHalfStars(halfStars: Int): String? =
        if (halfStars in 1..10) null else "invalid_stars"

    fun validateSuggestion(
        title: String?,
        category: String? = null,
        note: String? = null,
        creditName: String? = null,
        appVersion: String? = null,
    ): String? {
        val trimmedTitle = title?.trim().orEmpty()
        if (trimmedTitle.isEmpty() || trimmedTitle.length > MAX_SUGGESTION_TITLE) return "bad_request"
        if (category != null && category.trim().length > MAX_SUGGESTION_CATEGORY) return "bad_request"
        if (note != null && note.trim().length > MAX_SUGGESTION_NOTE) return "bad_request"
        if (creditName != null && creditName.trim().length > MAX_CREDIT_NAME) return "bad_request"
        if (appVersion != null && appVersion.trim().length > MAX_APP_VERSION) return "bad_request"
        return null
    }

    fun validateMail(
        message: String?,
        subject: String? = null,
        creditName: String? = null,
        appVersion: String? = null,
    ): String? {
        val trimmedMessage = message?.trim().orEmpty()
        if (trimmedMessage.isEmpty() || trimmedMessage.length > MAX_MAIL_MESSAGE) return "bad_request"
        if (subject != null && subject.trim().length > MAX_MAIL_SUBJECT) return "bad_request"
        if (creditName != null && creditName.trim().length > MAX_CREDIT_NAME) return "bad_request"
        if (appVersion != null && appVersion.trim().length > MAX_APP_VERSION) return "bad_request"
        return null
    }
}
