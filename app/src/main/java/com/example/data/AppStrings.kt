package com.example.data

/**
 * Lightweight bilingual UI localization (Arabic RTL + English LTR) for Boti control platform.
 */
object AppStrings {
    fun isAr(lang: AppLanguage) = lang == AppLanguage.AR

    fun appTitle(lang: AppLanguage) = if (isAr(lang)) "Boti" else "Boti"
    fun platformSubtitle(lang: AppLanguage) = if (isAr(lang)) "منصة تشغيل البوتات المستقلة" else "Autonomous AI Agent Platform"

    // Navigation
    fun navOverview(lang: AppLanguage) = if (isAr(lang)) "نظرة عامة" else "Overview"
    fun navFactory(lang: AppLanguage) = if (isAr(lang)) "المصنع" else "Factory"
    fun navAgents(lang: AppLanguage) = if (isAr(lang)) "بوتاتي" else "My Bots"
    fun navFleets(lang: AppLanguage) = if (isAr(lang)) "الأساطيل" else "Fleets"
    fun navTasks(lang: AppLanguage) = if (isAr(lang)) "المهام" else "Tasks"
    fun navMore(lang: AppLanguage) = if (isAr(lang)) "المزيد" else "More"

    // Overview
    fun overviewTitle(lang: AppLanguage) = if (isAr(lang)) "مركز التحكم" else "Control Center"
    fun createAgentCta(lang: AppLanguage) = if (isAr(lang)) "إنشاء بوت مستقل" else "Create Agent"
    fun activeAgents(lang: AppLanguage) = if (isAr(lang)) "بوتات تعمل" else "Running"
    fun idleOrReadyAgents(lang: AppLanguage) = if (isAr(lang)) "جاهزة / خاملة" else "Ready / Idle"
    fun failedAgents(lang: AppLanguage) = if (isAr(lang)) "متعثرة" else "Failed"
    fun tasksCompleted(lang: AppLanguage) = if (isAr(lang)) "مهام منفذة" else "Measured Tasks"
    fun tokensEstimated(lang: AppLanguage) = if (isAr(lang)) "توكنات مُقدّرة" else "Est. Tokens"
    fun fleetBlueprints(lang: AppLanguage) = if (isAr(lang)) "مخططات أساطيل" else "Fleet Blueprints"
    fun recentActivity(lang: AppLanguage) = if (isAr(lang)) "سجل التدقيق الحديث" else "Recent Audit Events"
    fun infraStatusLabel(lang: AppLanguage) = if (isAr(lang)) "حالة البنية" else "Infrastructure"
    fun infraHonestStatus(lang: AppLanguage) = if (isAr(lang)) {
        "التنفيذ الحي عبر Firebase AI Logic + App Check • العمال السحابيون المستمرون غير منشورين"
    } else {
        "Live AI via Firebase AI Logic + App Check • Persistent cloud workers not deployed"
    }

    // Wizard
    fun wizardTitle(lang: AppLanguage) = if (isAr(lang)) "معالج إنشاء بوت مستقل" else "Agent Creation Wizard"
    fun nextStep(lang: AppLanguage) = if (isAr(lang)) "التالي" else "Next"
    fun previousStep(lang: AppLanguage) = if (isAr(lang)) "السابق" else "Back"
    fun deployAgent(lang: AppLanguage) = if (isAr(lang)) "إنشاء ونشر البوت" else "Provision & Deploy"
    fun autoTemplatesTab(lang: AppLanguage) = if (isAr(lang)) "توليد تلقائي بـ Gemini" else "Gemini Templates"
    fun wizardTab(lang: AppLanguage) = if (isAr(lang)) "معالج 10 خطوات" else "10-Step Wizard"

    // Security & Settings
    fun securityTitle(lang: AppLanguage) = if (isAr(lang)) "الأمان والمطورين" else "Security & Developer"
    fun settingsTitle(lang: AppLanguage) = if (isAr(lang)) "الإعدادات والخصوصية" else "Settings & Privacy"
    fun themeLabel(lang: AppLanguage) = if (isAr(lang)) "المظهر" else "Appearance"
    fun languageLabel(lang: AppLanguage) = if (isAr(lang)) "اللغة واتجاه الواجهة" else "Language & Direction"
    fun exportData(lang: AppLanguage) = if (isAr(lang)) "تصدير بياناتي (JSON)" else "Export My Data (JSON)"
    fun deleteAccountData(lang: AppLanguage) = if (isAr(lang)) "حذف بياناتي وحسابي" else "Delete My Account & Data"
    fun signOut(lang: AppLanguage) = if (isAr(lang)) "تسجيل الخروج" else "Sign Out"
    fun measuredBadge(lang: AppLanguage) = if (isAr(lang)) "مقاس فعلياً" else "Measured"
    fun estimatedBadge(lang: AppLanguage) = if (isAr(lang)) "تقديري" else "Estimated"
}
