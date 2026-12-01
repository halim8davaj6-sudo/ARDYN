package com.ardyn.alphashift.domain

object DefaultWorkplaces {
    val all = listOf(
        Workplace(
            id = "emergency-115",
            name = "اورژانس ۱۱۵",
            category = WorkplaceCategory.EMERGENCY_115
        ),
        Workplace(
            id = "social-security-clinic",
            name = "درمانگاه تأمین اجتماعی",
            category = WorkplaceCategory.SOCIAL_SECURITY_CLINIC
        )
    )
}
