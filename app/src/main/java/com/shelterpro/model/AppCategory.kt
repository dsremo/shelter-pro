package com.shelterpro.model

import android.content.pm.ApplicationInfo

enum class AppCategory(val label: String) {
    SOCIAL("Social"),
    BROWSING("Browsing"),
    GAMES("Games"),
    PRODUCTIVITY("Productivity"),
    COMMUNICATION("Communication"),
    MEDIA("Media"),
    SHOPPING("Shopping"),
    NEWS("News"),
    TOOLS("Tools"),
    FINANCE("Finance"),
    EDUCATION("Education"),
    HEALTH("Health"),
    TRAVEL("Travel"),
    OTHER("Other");

    companion object {
        fun fromInfo(info: ApplicationInfo, packageName: String): AppCategory {
            val systemCategory = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                info.category
            } else {
                ApplicationInfo.CATEGORY_UNDEFINED
            }
            when (systemCategory) {
                ApplicationInfo.CATEGORY_GAME -> return GAMES
                ApplicationInfo.CATEGORY_AUDIO -> return MEDIA
                ApplicationInfo.CATEGORY_VIDEO -> return MEDIA
                ApplicationInfo.CATEGORY_IMAGE -> return MEDIA
                ApplicationInfo.CATEGORY_SOCIAL -> return SOCIAL
                ApplicationInfo.CATEGORY_NEWS -> return NEWS
                ApplicationInfo.CATEGORY_MAPS -> return TRAVEL
                ApplicationInfo.CATEGORY_PRODUCTIVITY -> return PRODUCTIVITY
            }
            return classifyByPackageName(packageName.lowercase())
        }

        private fun classifyByPackageName(packageName: String): AppCategory {
            val socialKeywords = listOf("instagram", "facebook", "twitter", "tiktok", "snapchat",
                "linkedin", "reddit", "pinterest", "discord", "mastodon", "threads", "bsky",
                "tumblr", "vk.com", "weibo", "wechat")
            val browsingKeywords = listOf("chrome", "firefox", "browser", "brave", "duckduckgo",
                "opera", "vivaldi", "kiwi", "tor", "samsung.android.app.sbrowser")
            val communicationKeywords = listOf("messaging", "messenger", "whatsapp", "signal",
                "telegram", "viber", "skype", "dialer", "phone", "sms", "mail", "gmail",
                "outlook", "thunderbird", "k9", "fairemail", "protonmail", "chat", "jami")
            val gameKeywords = listOf("game", "puzzle", "arcade", "rpg", "minecraft", "pubg",
                "candycrush", "supercell", "ea.", "ubisoft", "rockstar")
            val mediaKeywords = listOf("spotify", "youtube", "netflix", "primevideo", "hotstar",
                "music", "video", "vlc", "mxplayer", "audible", "podcast", "soundcloud",
                "deezer", "tidal", "jiosaavn", "gaana")
            val shoppingKeywords = listOf("amazon", "flipkart", "myntra", "ajio", "ebay",
                "aliexpress", "shop", "store", "meesho", "swiggy", "zomato", "ubereats",
                "doordash")
            val newsKeywords = listOf("news", "bbc", "cnn", "ndtv", "reuters", "ap.news",
                "feedly", "inoreader", "rss")
            val financeKeywords = listOf("bank", "paytm", "phonepe", "gpay", "googlepay",
                "wallet", "upi", "crypto", "binance", "stocks", "trading", "zerodha",
                "groww", "razorpay", "stripe")
            val productivityKeywords = listOf("docs", "sheets", "slides", "office", "word",
                "excel", "powerpoint", "notion", "evernote", "todoist", "keep", "notes",
                "drive", "dropbox", "onedrive", "calendar", "tasks", "trello", "asana",
                "monday")
            val educationKeywords = listOf("duolingo", "khanacademy", "coursera", "udemy",
                "anki", "edx", "byjus", "unacademy", "vedantu")
            val healthKeywords = listOf("fit", "health", "google.android.apps.fitness",
                "samsung.android.app.shealth", "headspace", "calm", "strava", "myfitnesspal")
            val travelKeywords = listOf("uber", "ola", "rapido", "lyft", "maps", "navigation",
                "booking", "airbnb", "tripadvisor", "trivago", "makemytrip", "irctc",
                "indianrail")
            val toolKeywords = listOf("calculator", "clock", "alarm", "weather", "compass",
                "torch", "flashlight", "files", "explorer", "scanner", "qr", "compress",
                "zip", "vpn", "firewall", "keepass", "bitwarden", "aegis", "authenticator",
                "termux", "setting")

            val isMatch = { keywords: List<String> -> keywords.any { keyword -> packageName.contains(keyword) } }

            return when {
                isMatch(socialKeywords) -> SOCIAL
                isMatch(browsingKeywords) -> BROWSING
                isMatch(communicationKeywords) -> COMMUNICATION
                isMatch(gameKeywords) -> GAMES
                isMatch(mediaKeywords) -> MEDIA
                isMatch(shoppingKeywords) -> SHOPPING
                isMatch(newsKeywords) -> NEWS
                isMatch(financeKeywords) -> FINANCE
                isMatch(productivityKeywords) -> PRODUCTIVITY
                isMatch(educationKeywords) -> EDUCATION
                isMatch(healthKeywords) -> HEALTH
                isMatch(travelKeywords) -> TRAVEL
                isMatch(toolKeywords) -> TOOLS
                else -> OTHER
            }
        }
    }
}
