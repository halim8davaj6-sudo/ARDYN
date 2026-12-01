package com.ardyn.alphashift.domain

data class Workplace(
    val id: String,
    val name: String,
    val category: WorkplaceCategory,
    val defaultTravelMinutes: Int = 15,
    val isEnabled: Boolean = true
)

enum class WorkplaceCategory {
    EMERGENCY_115,
    SOCIAL_SECURITY_CLINIC,
    CUSTOM
}
