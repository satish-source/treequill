package dev.treequill.app.core

object Validation {
    private val EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    private val DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val USERNAME_REGEX = Regex("^[a-z0-9][a-z0-9_-]{2,29}$")

    fun validateEmail(email: String): String? {
        val clean = email.trim()
        if (clean.isEmpty() || !EMAIL_REGEX.matches(clean)) {
            return "Enter a valid email address."
        }
        return null
    }

    fun validatePassword(password: String): String? {
        if (password.length < 10) return "Password must be at least 10 characters."
        if (password.length > 128) return "Password cannot exceed 128 characters."
        if (!password.any { it in 'a'..'z' }) return "Include at least one lowercase letter."
        if (!password.any { it in 'A'..'Z' }) return "Include at least one uppercase letter."
        if (!password.any { it in '0'..'9' }) return "Include at least one number."
        return null
    }

    fun validateFullName(name: String): String? {
        val clean = name.trim()
        if (clean.length < 2 || clean.length > 80) {
            return "Enter your name (2-80 characters)."
        }
        return null
    }

    fun validatePlantingInput(
        speciesId: String?,
        customSpeciesName: String?,
        treesCountText: String,
        plantingDate: String,
        latitudeText: String,
        longitudeText: String,
        locationName: String?,
        notes: String?
    ): String? {
        val hasCatalog = !speciesId.isNullOrBlank()
        val cleanCustom = customSpeciesName?.trim().orEmpty()
        if (!hasCatalog && cleanCustom.length < 2) {
            return "Select a species from the catalog or enter a custom species name (at least 2 chars)."
        }
        if (cleanCustom.length > 120) {
            return "Custom species name cannot exceed 120 characters."
        }
        val count = treesCountText.trim().toIntOrNull()
        if (count == null || count < 1 || count > 100_000) {
            return "Tree count must be between 1 and 100,000."
        }
        if (!DATE_REGEX.matches(plantingDate.trim())) {
            return "Use YYYY-MM-DD date format."
        }
        val lat = latitudeText.trim().toDoubleOrNull()
        if (lat == null || !lat.isFinite() || lat < -90.0 || lat > 90.0) {
            return "Latitude must be between -90 and 90."
        }
        val lng = longitudeText.trim().toDoubleOrNull()
        if (lng == null || !lng.isFinite() || lng < -180.0 || lng > 180.0) {
            return "Longitude must be between -180 and 180."
        }
        if ((locationName?.trim()?.length ?: 0) > 160) {
            return "Site / neighborhood name cannot exceed 160 characters."
        }
        if ((notes?.trim()?.length ?: 0) > 1500) {
            return "Notes cannot exceed 1500 characters."
        }
        return null
    }

    fun validateCheckInInput(
        checkedAt: String,
        survivedCountText: String,
        heightCmText: String
    ): String? {
        if (!DATE_REGEX.matches(checkedAt.trim())) {
            return "Use YYYY-MM-DD date format."
        }
        val survived = survivedCountText.trim().toIntOrNull()
        if (survived == null || survived < 0) {
            return "Survived count cannot be negative."
        }
        if (heightCmText.isNotBlank()) {
            val height = heightCmText.trim().toDoubleOrNull()
            if (height == null || !height.isFinite() || height < 0.0 || height > 15000.0) {
                return "Height must be between 0 and 15,000 cm."
            }
        }
        return null
    }

    fun validateProfileUpdate(username: String, displayName: String): String? {
        val u = username.trim().lowercase()
        if (!USERNAME_REGEX.matches(u)) {
            return "Username must be 3-30 lowercase letters, numbers, - or _."
        }
        val d = displayName.trim()
        if (d.isEmpty() || d.length > 80) {
            return "Display name must be 1-80 characters."
        }
        return null
    }

    fun validateReminderInput(title: String, date: String, recurrenceDaysText: String): String? {
        val cleanTitle = title.trim()
        if (cleanTitle.length < 2 || cleanTitle.length > 160) {
            return "Enter a reminder title (2-160 characters)."
        }
        if (!DATE_REGEX.matches(date.trim())) {
            return "Use YYYY-MM-DD date format."
        }
        if (recurrenceDaysText.isNotBlank()) {
            val days = recurrenceDaysText.trim().toIntOrNull()
            if (days == null || days < 1 || days > 365) {
                return "Repeat interval must be between 1 and 365 days."
            }
        }
        return null
    }
}
