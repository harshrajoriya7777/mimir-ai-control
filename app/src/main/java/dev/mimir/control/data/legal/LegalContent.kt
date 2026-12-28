package dev.mimir.control.data.legal

object LegalContent {
    val privacyPolicyText = """
        Mimir AI Control Privacy Policy
        Effective Date: 24 December 2026

        1. Personal, Local-First Design
        Mimir AI Control is built for personal use. All app settings, prompt templates, AI lists, server profiles, and chat history for custom API models are stored locally on your device. There is no developer backend, no analytics, no advertising SDK, and no tracking.

        2. Credentials & Sensitive Data
        - Web AI Logins: You sign in directly on each AI provider's official website or Chrome Custom Tab. Mimir never asks for, reads, stores, or transmits your passwords for Muse, Gemini, ChatGPT, Claude, Perplexity, Memos, or Vikunja.
        - SSH Keys & API Keys: If you import an SSH private key or enter an OpenAI-compatible API key, it is encrypted at rest inside Android Keystore-backed EncryptedSharedPreferences on your device. Keys are never uploaded, never logged, and never included in JSON backup exports.
        - Host Key Pinning: Server SSH host-key fingerprints are verified locally before any tunnel or command runs.

        3. Network Connections
        - Official AI Providers: Traffic goes directly from your device to the official HTTPS endpoints you open or configure. Each provider's own privacy policy and terms apply when you use their service.
        - Your Servers: Connections to your servers travel over Tailscale or your built-in SSH tunnel using your own key. Plain HTTP is restricted strictly to local loopback tunnel endpoints (127.0.0.1) and configured Tailscale (*.ts.net) hosts.

        4. Permissions Used
        - INTERNET and ACCESS_NETWORK_STATE: Required to load AI tools, check server reachability, and monitor network transitions.
        - FOREGROUND_SERVICE / FOREGROUND_SERVICE_DATA_SYNC: Used only while your SSH tunnel or ntfy background listener is active.
        - POST_NOTIFICATIONS (optional): Requested when you start the SSH tunnel notification or enable ntfy alert notifications on Android 13+.
        - RECORD_AUDIO / CAMERA (optional): Requested ONLY when you explicitly approve a WebView AI origin's microphone or camera prompt for voice/media chat.
        - Biometric / Device Credential: Used only if you enable App Lock or Server Control lock.

        5. Data Deletion & Backup
        You can clear WebView cookies/cache, delete imported SSH keys or API keys, or export/delete settings anytime in Settings. Uninstalling the app removes all local data.

        6. Non-Affiliation Disclaimer
        Mimir AI Control is an independent personal launcher and SSH utility. It is not affiliated with, endorsed by, or sponsored by Muse, Google (Gemini, NotebookLM), OpenAI (ChatGPT), Anthropic (Claude), Perplexity, Telegram, xAI (Grok), DeepSeek, Moonshot (Kimi), Alibaba (Qwen), Mistral, Poe, Hugging Face, Meta, Microsoft, Tailscale, Memos, Vikunja, Radicale, ntfy, Gatus, or DeepTutor. All product names and URLs refer strictly to their official services.
    """.trimIndent()

    val playDataSafetySummary = """
        Google Play Data Safety Reference (if ever published; personal sideload build):
        - Data collected by developer: None.
        - Data shared with third parties: None by Mimir; requests go directly to user-selected AI services or user's own servers.
        - Encryption in transit: HTTPS for web/API endpoints; SSH2/Tailscale for private servers.
        - Encryption at rest: Android Keystore AES-256-GCM via EncryptedSharedPreferences for SSH keys, API keys, and salted PIN hashes.
        - Data deletion mechanism: Clear WebView data, delete keys, or uninstall app.
        - Tracking / Ads / Analytics: None.
    """.trimIndent()
}
