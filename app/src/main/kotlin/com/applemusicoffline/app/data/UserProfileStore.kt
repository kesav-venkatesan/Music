package com.applemusicoffline.app.data

import android.content.Context

data class UserProfile(
    val displayName: String = "My Music",
    val email: String = "",
    val phone: String = "",
    val preferredLanguage: String = "All",
    val locationCountry: String = "India",
    val cityOrState: String = ""
) {
    val countryCode: String
        get() = UserProfileStore.countryCodeFor(locationCountry)

    val locationSummary: String
        get() = listOfNotNull(
            cityOrState.trim().takeIf { it.isNotBlank() },
            locationCountry.trim().takeIf { it.isNotBlank() }
        ).joinToString(", ")
}

/**
 * Local-only profile store (never uploaded anywhere).
 * Powers the Apple-ID-style clickable Profile sheet in Settings AND improves Global Search
 * accuracy using the user's preferred Language, Country storefront code, and City/State hint!
 */
object UserProfileStore {
    private const val PREFS_NAME = "user_profile_prefs"
    private const val KEY_NAME = "display_name"
    private const val KEY_EMAIL = "email"
    private const val KEY_PHONE = "phone"
    private const val KEY_LANG = "preferred_language"
    private const val KEY_COUNTRY = "location_country"
    private const val KEY_CITY = "city_or_state"
    private const val KEY_NAME_CONFIRMED = "name_confirmed"

    fun hasConfirmedName(context: Context): Boolean {
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (p.getBoolean(KEY_NAME_CONFIRMED, false)) {
            return p.getString(KEY_NAME, "").orEmpty().trim().isNotBlank()
        }
        val saved = p.getString(KEY_NAME, "").orEmpty().trim()
        // Treat pre-existing custom names (non-default) as already confirmed so owners aren't nagged
        return saved.isNotBlank() &&
            !saved.equals("My Music", ignoreCase = true) &&
            !saved.equals("User", ignoreCase = true) &&
            !saved.equals("Friend", ignoreCase = true)
    }

    val AVAILABLE_LANGUAGES = listOf("All", "Tamil", "Telugu", "Malayalam", "Kannada", "Hindi", "English")

    val AVAILABLE_COUNTRIES = listOf(
        "India" to "IN",
        "Singapore" to "SG",
        "Malaysia" to "MY",
        "United States" to "US",
        "United Kingdom" to "GB",
        "Canada" to "CA",
        "Australia" to "AU",
        "UAE" to "AE"
    )

    fun countryCodeFor(locationName: String): String {
        val clean = locationName.trim()
        return AVAILABLE_COUNTRIES.firstOrNull { it.first.equals(clean, ignoreCase = true) }?.second ?: "IN"
    }

    fun load(context: Context): UserProfile {
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val fallbackName = TelegramChannelStore.loadConfig(context).profileName.ifBlank { "My Music" }
        return UserProfile(
            displayName = p.getString(KEY_NAME, fallbackName)?.ifBlank { fallbackName } ?: fallbackName,
            email = p.getString(KEY_EMAIL, "").orEmpty(),
            phone = p.getString(KEY_PHONE, "").orEmpty(),
            preferredLanguage = p.getString(KEY_LANG, "All")?.ifBlank { "All" } ?: "All",
            locationCountry = p.getString(KEY_COUNTRY, "India")?.ifBlank { "India" } ?: "India",
            cityOrState = p.getString(KEY_CITY, "").orEmpty()
        )
    }

    fun save(context: Context, profile: UserProfile) {
        val cleanName = profile.displayName.trim().ifBlank { "My Music" }
        val isCustom = cleanName.isNotBlank() &&
            !cleanName.equals("My Music", ignoreCase = true) &&
            !cleanName.equals("User", ignoreCase = true) &&
            !cleanName.equals("Friend", ignoreCase = true)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_NAME, cleanName)
            .putBoolean(KEY_NAME_CONFIRMED, isCustom)
            .putString(KEY_EMAIL, profile.email.trim())
            .putString(KEY_PHONE, profile.phone.trim())
            .putString(KEY_LANG, profile.preferredLanguage.trim().ifBlank { "All" })
            .putString(KEY_COUNTRY, profile.locationCountry.trim().ifBlank { "India" })
            .putString(KEY_CITY, profile.cityOrState.trim())
            .apply()
    }
}
