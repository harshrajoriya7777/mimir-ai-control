package dev.mimir.control.data.defaults

import dev.mimir.control.data.model.AiCategory
import dev.mimir.control.data.model.AiEntry
import dev.mimir.control.data.model.AiProviderType
import dev.mimir.control.data.model.LifeOsService
import dev.mimir.control.data.model.OpenInMode
import dev.mimir.control.data.model.PromptTemplate
import dev.mimir.control.data.model.ServerProfile

object Defaults {

    val defaultAis: List<AiEntry> = listOf(
        AiEntry(
            id = "muse",
            name = "Muse",
            url = "https://muse.ai",
            category = AiCategory.CHAT,
            colorHex = "#D97706",
            iconKey = "Mu",
            openInMode = OpenInMode.WEBVIEW,
            providerType = AiProviderType.WEB,
            isEnabled = true,
            isCatalogueItem = false,
            sortOrder = 0,
            subtitle = "Muse workspace",
            loginNote = "Sign in directly in the in-app tab."
        ),
        AiEntry(
            id = "gemini",
            name = "Gemini",
            url = "https://gemini.google.com",
            category = AiCategory.CHAT,
            colorHex = "#3358E6",
            iconKey = "Ge",
            openInMode = OpenInMode.CUSTOM_TAB,
            providerType = AiProviderType.WEB,
            isEnabled = true,
            isCatalogueItem = false,
            sortOrder = 1,
            subtitle = "Google Gemini",
            loginNote = "Defaults to Chrome Custom Tab because Google blocks sign-in in embedded WebViews."
        ),
        AiEntry(
            id = "chatgpt",
            name = "ChatGPT",
            url = "https://chatgpt.com",
            category = AiCategory.CHAT,
            colorHex = "#059669",
            iconKey = "GP",
            openInMode = OpenInMode.WEBVIEW,
            providerType = AiProviderType.WEB,
            isEnabled = true,
            isCatalogueItem = false,
            sortOrder = 2,
            subtitle = "OpenAI ChatGPT",
            loginNote = "Works in WebView with email/password. Switch to Chrome Custom Tab if using Google Sign-In."
        ),
        AiEntry(
            id = "claude",
            name = "Claude",
            url = "https://claude.ai",
            category = AiCategory.CHAT,
            colorHex = "#C2410C",
            iconKey = "Cl",
            openInMode = OpenInMode.WEBVIEW,
            providerType = AiProviderType.WEB,
            isEnabled = true,
            isCatalogueItem = false,
            sortOrder = 3,
            subtitle = "Anthropic Claude",
            loginNote = "Works in WebView. Switch to Chrome Custom Tab if Google Sign-In or verification asks for a full browser."
        ),
        AiEntry(
            id = "perplexity",
            name = "Perplexity",
            url = "https://www.perplexity.ai",
            category = AiCategory.RESEARCH,
            colorHex = "#0D9488",
            iconKey = "Px",
            openInMode = OpenInMode.WEBVIEW,
            providerType = AiProviderType.WEB,
            isEnabled = true,
            isCatalogueItem = false,
            sortOrder = 4,
            subtitle = "Web research",
            loginNote = "Works in WebView. Switch to Chrome Custom Tab if Google Sign-In is required."
        ),
        AiEntry(
            id = "hermes",
            name = "Hermes",
            url = "https://web.telegram.org/",
            category = AiCategory.AGENT,
            colorHex = "#5E3AD9",
            iconKey = "Hm",
            openInMode = OpenInMode.TELEGRAM_APP,
            providerType = AiProviderType.WEB,
            isEnabled = true,
            isCatalogueItem = false,
            sortOrder = 5,
            subtitle = "Telegram bot agent",
            loginNote = "Set your Telegram bot link in AI settings, or open Telegram Web."
        )
    )

    val catalogueAis: List<AiEntry> = listOf(
        AiEntry(
            id = "cat_grok",
            name = "Grok",
            url = "https://grok.com",
            category = AiCategory.CHAT,
            colorHex = "#334155",
            iconKey = "Gk",
            openInMode = OpenInMode.WEBVIEW,
            isEnabled = false,
            isCatalogueItem = true,
            sortOrder = 100,
            subtitle = "Chat, xAI"
        ),
        AiEntry(
            id = "cat_deepseek",
            name = "DeepSeek",
            url = "https://chat.deepseek.com",
            category = AiCategory.CODING,
            colorHex = "#2563EB",
            iconKey = "DS",
            openInMode = OpenInMode.WEBVIEW,
            isEnabled = false,
            isCatalogueItem = true,
            sortOrder = 101,
            subtitle = "Coding, Research"
        ),
        AiEntry(
            id = "cat_kimi",
            name = "Kimi",
            url = "https://www.kimi.com",
            category = AiCategory.RESEARCH,
            colorHex = "#6D28D9",
            iconKey = "Km",
            openInMode = OpenInMode.WEBVIEW,
            isEnabled = false,
            isCatalogueItem = true,
            sortOrder = 102,
            subtitle = "Long context"
        ),
        AiEntry(
            id = "cat_qwen",
            name = "Qwen",
            url = "https://chat.qwen.ai",
            category = AiCategory.CODING,
            colorHex = "#4F46E5",
            iconKey = "Qw",
            openInMode = OpenInMode.WEBVIEW,
            isEnabled = false,
            isCatalogueItem = true,
            sortOrder = 103,
            subtitle = "Chat, Coding"
        ),
        AiEntry(
            id = "cat_mistral",
            name = "Mistral Le Chat",
            url = "https://chat.mistral.ai",
            category = AiCategory.CHAT,
            colorHex = "#EA580C",
            iconKey = "Mi",
            openInMode = OpenInMode.WEBVIEW,
            isEnabled = false,
            isCatalogueItem = true,
            sortOrder = 104,
            subtitle = "Chat, Mistral"
        ),
        AiEntry(
            id = "cat_poe",
            name = "Poe",
            url = "https://poe.com",
            category = AiCategory.CHAT,
            colorHex = "#0F766E",
            iconKey = "Po",
            openInMode = OpenInMode.WEBVIEW,
            isEnabled = false,
            isCatalogueItem = true,
            sortOrder = 105,
            subtitle = "Multi-model chat"
        ),
        AiEntry(
            id = "cat_huggingchat",
            name = "HuggingChat",
            url = "https://huggingface.co/chat",
            category = AiCategory.CHAT,
            colorHex = "#CA8A04",
            iconKey = "HC",
            openInMode = OpenInMode.WEBVIEW,
            isEnabled = false,
            isCatalogueItem = true,
            sortOrder = 106,
            subtitle = "Open-source models"
        ),
        AiEntry(
            id = "cat_meta",
            name = "Meta AI",
            url = "https://www.meta.ai",
            category = AiCategory.CHAT,
            colorHex = "#1D4ED8",
            iconKey = "Me",
            openInMode = OpenInMode.WEBVIEW,
            isEnabled = false,
            isCatalogueItem = true,
            sortOrder = 107,
            subtitle = "Chat, Meta"
        ),
        AiEntry(
            id = "cat_copilot",
            name = "Copilot",
            url = "https://copilot.microsoft.com",
            category = AiCategory.CHAT,
            colorHex = "#0284C7",
            iconKey = "Cp",
            openInMode = OpenInMode.WEBVIEW,
            isEnabled = false,
            isCatalogueItem = true,
            sortOrder = 108,
            subtitle = "Chat, Microsoft"
        ),
        AiEntry(
            id = "cat_notebooklm",
            name = "NotebookLM",
            url = "https://notebooklm.google.com",
            category = AiCategory.RESEARCH,
            colorHex = "#15803D",
            iconKey = "NL",
            openInMode = OpenInMode.CUSTOM_TAB,
            isEnabled = false,
            isCatalogueItem = true,
            sortOrder = 109,
            subtitle = "Source research (Chrome Custom Tab)"
        )
    )

    val defaultTemplates: List<PromptTemplate> = listOf(
        PromptTemplate(
            id = "tpl_master",
            title = "Master prompt",
            category = "Core",
            isDefault = true,
            sortOrder = 0,
            content = "Act as an expert collaborator. Ask clarifying questions first if requirements are ambiguous, state assumptions clearly, give direct actionable output, and avoid filler."
        ),
        PromptTemplate(
            id = "tpl_compare",
            title = "Compare prompt",
            category = "Analysis",
            isDefault = true,
            sortOrder = 1,
            content = "Compare the options below across cost, reliability, security, maintenance effort, and edge cases. End with a clear recommendation and why:\n\n[Topic / Options]"
        ),
        PromptTemplate(
            id = "tpl_plan_day",
            title = "Plan my day",
            category = "Productivity",
            isDefault = true,
            sortOrder = 2,
            content = "Help me plan my day with realistic time blocks, top 3 priorities, deep-work windows, and short breaks. Here is what I need to finish today:\n\n[Tasks & Constraints]"
        ),
        PromptTemplate(
            id = "tpl_cyber",
            title = "Cybersecurity lesson",
            category = "Learning",
            isDefault = true,
            sortOrder = 3,
            content = "Teach me this cybersecurity concept from first principles: threat model, real attack mechanism, how to detect it, and concrete defensive hardening steps.\n\nTopic: [Topic]"
        ),
        PromptTemplate(
            id = "tpl_research",
            title = "Deep research",
            category = "Research",
            isDefault = true,
            sortOrder = 4,
            content = "Do a deep technical analysis of this topic. Separate verified facts from speculation, list primary tradeoffs, cite specific mechanisms, and highlight open questions.\n\nTopic: [Topic]"
        ),
        PromptTemplate(
            id = "tpl_animation",
            title = "Animation script",
            category = "Creative",
            isDefault = true,
            sortOrder = 5,
            content = "Write a tight, visual scene-by-scene animation script with voiceover lines, on-screen visual cues, pacing beats, and sound design notes for:\n\n[Concept & Duration]"
        ),
        PromptTemplate(
            id = "tpl_agent",
            title = "Agent prompt",
            category = "Automation",
            isDefault = true,
            sortOrder = 6,
            content = "Goal: [Objective]\nConstraints: verify before acting, do not fabricate results, report exact command/tool output, and stop for confirmation before destructive changes."
        )
    )

    val defaultServers: List<ServerProfile> = listOf(
        ServerProfile(
            id = "deeptutor_micro",
            name = "Primary Server",
            host = "",
            sshPort = 22,
            username = "ubuntu",
            pinnedEd25519Fingerprint = "",
            tailscaleHost = "",
            description = "DeepTutor + Life OS server (configure host in Server Control)",
            isHermes = false,
            backupScheduleNote = "Configure SSH host, key, and optional schedule in Server Control"
        ),
        ServerProfile(
            id = "hermes_server",
            name = "Hermes Server",
            host = "",
            sshPort = 22,
            username = "ubuntu",
            pinnedEd25519Fingerprint = "",
            tailscaleHost = "",
            description = "24/7 Agent Gateway server (configure host in Server Control)",
            isHermes = true,
            backupScheduleNote = "Optional dedicated agent gateway server"
        )
    )

    val defaultLifeOsServices: List<LifeOsService> = listOf(
        LifeOsService(
            id = "memos",
            name = "Notes",
            subtitle = "Memos",
            remotePort = 5230,
            path = "/",
            loginUsernameHint = "",
            isVisible = true,
            sortOrder = 0
        ),
        LifeOsService(
            id = "vikunja",
            name = "Tasks",
            subtitle = "Vikunja",
            remotePort = 3456,
            path = "/",
            loginUsernameHint = "",
            isVisible = true,
            sortOrder = 1
        ),
        LifeOsService(
            id = "radicale",
            name = "Calendar",
            subtitle = "Radicale CalDAV",
            remotePort = 5232,
            path = "/",
            loginUsernameHint = "",
            isVisible = true,
            sortOrder = 2
        ),
        LifeOsService(
            id = "deeptutor",
            name = "DeepTutor",
            subtitle = "Study workspace",
            remotePort = 3782,
            path = "/",
            loginUsernameHint = "",
            isVisible = true,
            sortOrder = 3
        ),
        LifeOsService(
            id = "dashboard",
            name = "Dashboard",
            subtitle = "Server landing",
            remotePort = 8080,
            path = "/",
            loginUsernameHint = "",
            isVisible = true,
            sortOrder = 4
        ),
        LifeOsService(
            id = "ntfy",
            name = "ntfy",
            subtitle = "Push alerts",
            remotePort = 8085,
            path = "/",
            loginUsernameHint = "",
            isVisible = true,
            sortOrder = 5
        ),
        LifeOsService(
            id = "gatus",
            name = "Gatus",
            subtitle = "Health monitor",
            remotePort = 8086,
            path = "/",
            loginUsernameHint = "",
            isVisible = true,
            sortOrder = 6
        ),
        LifeOsService(
            id = "vaultwarden",
            name = "Vaultwarden",
            subtitle = "Disabled by default",
            remotePort = 8222,
            path = "/",
            loginUsernameHint = "",
            isVisible = false, // Explicitly hidden/disabled by default per user request
            sortOrder = 7
        )
    )

    const val HERMES_BOT_USERNAME = ""
    const val HERMES_BOT_URL = "https://web.telegram.org/"
    const val TAILSCALE_PACKAGE = "com.tailscale.ipn"
}
