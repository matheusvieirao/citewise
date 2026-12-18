package io.github.matheusvieirao.citewise.rules

object RuleMatrixRenderer {
    fun render(
        profiles: AnalysisProfileProvider,
        registry: RuleRegistry,
    ): String = buildString {
        appendLine("# Analysis profile and rule matrix")
        appendLine()
        appendLine("<!-- GENERATED FILE: regenerate with CITEWISE_UPDATE_RULE_MATRIX=true. Do not edit by hand. -->")
        appendLine()
        appendLine("This file is rendered from the PostgreSQL analysis profiles and the registered rules.")
        appendLine("Flyway seeds the initial rows; admins edit profile rules through /api/v1/admin/analysis-profiles.")
        appendLine()
        appendLine("## Rules")
        appendLine()
        appendLine("| Rule code | Default severity | Description |")
        appendLine("| --- | --- | --- |")
        for (rule in registry.all()) {
            appendLine("| `${rule.code.name}` | ${rule.code.defaultSeverity} | ${rule.code.summary} |")
        }
        appendLine()
        appendLine("## Seed profiles")
        appendLine()
        appendLine("| Profile name | Document type | Channel | Enabled rules |")
        appendLine("| --- | --- | --- | ---: |")
        for (profile in profiles.all()) {
            appendLine(
                "| `${profile.name}` | ${profile.documentType} | ${profile.channel} | ${profile.enabledRules.size} |",
            )
        }
        appendLine()
        appendLine("## Matrix")
        appendLine()
        append("| Rule code |")
        for (profile in profiles.all()) {
            append(" ${profile.channel} / ${profile.documentType} |")
        }
        appendLine()
        append("| --- |")
        repeat(profiles.all().size) { append(" --- |") }
        appendLine()
        for (rule in registry.all()) {
            append("| `${rule.code.name}` |")
            for (profile in profiles.all()) {
                val selection = profile.enabledRules.firstOrNull { it.code == rule.code }
                val cell = if (selection == null) {
                    "-"
                } else {
                    val effective = selection.severityOverride ?: rule.code.defaultSeverity
                    if (selection.severityOverride != null) "$effective*" else "$effective"
                }
                append(" $cell |")
            }
            appendLine()
        }
        appendLine()
        appendLine("`-` means the rule is disabled for that profile. `*` marks a profile severity override.")
        appendLine("The effective severity is the override when present; otherwise it is the rule default.")
    }
}
