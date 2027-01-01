package io.github.nrshafi.kerf.tools.urlclean

internal data class RedirectRule(
    val label: String,
    val matches: (hostLower: String, pathLower: String) -> Boolean,
    val queryKeys: List<String> = emptyList(),
    val pathExtractor: ((path: String) -> String?)? = null,
)

internal enum class ParamMatchReason(val label: String) {
    CAMPAIGN("Campaign tag"),
    CLICK_ID("Ad click ID"),
    ANALYTICS("Analytics"),
    EMAIL("Email tracker"),
    SHARE_TOKEN("Share token"),
    SHARE_SOURCE("Share source"),
    REFERRER("Referrer"),
    AFFILIATE("Affiliate"),
    ROTATING_TOKEN("Rotating share token"),
    ALLOWLIST("Non-essential param"),
    MANUAL("Removed manually"),
    STRIP_ALL("Strip-all mode"),
}

internal data class DomainRule(
    val label: String,
    val matchesHost: (hostLower: String) -> Boolean,
    val stripExact: Map<String, ParamMatchReason> = emptyMap(),
    val stripPrefixes: List<Pair<String, ParamMatchReason>> = emptyList(),
    val stripDynamic: ((keyRaw: String, keyLower: String, value: String, pathLower: String) -> ParamMatchReason?)? = null,
    val allowlistForPath: ((pathLower: String) -> Set<String>?)? = null,
)

/**
 * Clean-room Apache-2.0 rule catalog for offline URL sanitization.
 * Combines universal tracking rules, host-scoped blocklists, rotating-token heuristics,
 * and path-scoped allowlists for platforms that rotate parameter names (X, Instagram, Threads).
 */
internal object UrlSanitizerRules {
    private val BASE64URL_TOKEN_REGEX = Regex("""^[A-Za-z0-9_-]{14,48}={0,2}$""")
    private val X_TWO_CHAR_KEY_REGEX = Regex("""^[A-Z0-9]{2}$""")
    private val IG_FOUR_LETTER_KEY_REGEX = Regex("""^[a-z]{4}$""")
    private val AMAZON_REF_PATH_REGEX = Regex("""/ref=[^/?#]*""")
    private val REDDIT_MAIL_REDIRECT_REGEX = Regex("""^/CL0/([^/?#]+)(?:/|$)""", RegexOption.IGNORE_CASE)
    private val TRACKING_FRAGMENT_PREFIXES = listOf("echobox=", "xtor=")

    private val INSTAGRAM_RESERVED_ROOT_SEGMENTS = setOf(
        "accounts", "oauth", "challenge", "api", "direct", "explore", "legal",
        "developer", "graphql", "about", "directory", "privacy", "safety",
        "session", "web", "emails", "consent", "lite", "download", "help",
    )

    private val INSTAGRAM_CONTENT_ROOT_SEGMENTS = setOf(
        "p", "reel", "reels", "tv", "share", "stories",
    )

    private val INSTAGRAM_CONTENT_ALLOWLIST = setOf(
        "img_index", "media_id", "story_media_id", "reel_ids", "hl", "locale",
    )

    private val X_RESERVED_ROOT_SEGMENTS = setOf(
        "search", "explore", "home", "notifications", "messages", "bookmarks",
        "settings", "account", "login", "signup", "logout", "compose", "intent",
        "share", "oauth", "jobs", "lists", "topics", "tos", "privacy",
    )

    private val X_INTENT_ALLOWLIST = setOf(
        "text", "url", "hashtags", "via", "in_reply_to", "tweet_id", "related", "lang",
    )

    private val X_SEARCH_ALLOWLIST = setOf(
        "q", "f", "lang", "src", "vertical", "pf",
    )

    private val X_CONTENT_ALLOWLIST = setOf("lang")

    private val THREADS_ALLOWLIST = setOf("hl")

    val OPAQUE_SHORTENER_HOSTS: Set<String> = setOf(
        "t.co", "bit.ly", "bitly.com", "tinyurl.com", "amzn.to", "a.co",
        "vm.tiktok.com", "vt.tiktok.com", "rb.gy", "ow.ly", "is.gd", "v.gd",
        "fb.watch", "lnkd.in", "spotify.link", "spoti.fi", "youtu.be",
        "shorturl.at", "buff.ly", "dlvr.it", "ift.tt", "goo.gl", "x.co",
        "qr.ae", "pin.it", "redd.it",
    )

    val REDIRECT_SHORTENER_ONLY_HOSTS: Set<String> = setOf(
        "t.co", "bit.ly", "bitly.com", "tinyurl.com", "amzn.to", "a.co",
        "vm.tiktok.com", "vt.tiktok.com", "rb.gy", "ow.ly", "is.gd", "v.gd",
        "fb.watch", "lnkd.in", "spotify.link", "spoti.fi", "shorturl.at",
        "buff.ly", "dlvr.it", "ift.tt", "goo.gl", "x.co", "qr.ae", "pin.it",
    )

    val AMAZON_REF_REGEX: Regex = AMAZON_REF_PATH_REGEX

    val TRACKING_FRAGMENTS: List<String> = TRACKING_FRAGMENT_PREFIXES

    val UNIVERSAL_PREFIXES: List<Pair<String, ParamMatchReason>> = listOf(
        "utm_" to ParamMatchReason.CAMPAIGN,
        "utm-" to ParamMatchReason.CAMPAIGN,
        "mtm_" to ParamMatchReason.ANALYTICS,
        "matomo_" to ParamMatchReason.ANALYTICS,
        "piwik_" to ParamMatchReason.ANALYTICS,
        "pk_" to ParamMatchReason.ANALYTICS,
        "stm_" to ParamMatchReason.ANALYTICS,
        "hsa_" to ParamMatchReason.CAMPAIGN,
        "mc_" to ParamMatchReason.EMAIL,
        "fb_action_" to ParamMatchReason.ANALYTICS,
        "_ga" to ParamMatchReason.ANALYTICS,
        "ga_" to ParamMatchReason.ANALYTICS,
        "wicked" to ParamMatchReason.CAMPAIGN,
        "vero_" to ParamMatchReason.EMAIL,
        "oly_" to ParamMatchReason.EMAIL,
        "itm_" to ParamMatchReason.CAMPAIGN,
        "wt_" to ParamMatchReason.ANALYTICS,
        "oft_" to ParamMatchReason.EMAIL,
        "at_medium" to ParamMatchReason.CAMPAIGN,
        "at_campaign" to ParamMatchReason.CAMPAIGN,
        "at_custom" to ParamMatchReason.CAMPAIGN,
        "at_creation" to ParamMatchReason.CAMPAIGN,
        "at_platform" to ParamMatchReason.CAMPAIGN,
    )

    val UNIVERSAL_EXACT: Map<String, ParamMatchReason> = buildMap {
        // Click IDs
        listOf(
            "fbclid", "gclid", "gclsrc", "gbraid", "wbraid", "dclid", "msclkid",
            "twclid", "ttclid", "li_fat_id", "epik", "yclid", "ysclid", "yaclid",
            "rdt_cid", "srsltid", "rb_clickid", "ndclid", "irclickid", "irgwc",
            "ef_id", "s_kwcid", "scid", "s_cid", "sc_cid", "cmpid", "icid", "ncid",
            "aff_fcid", "aff_fsk", "aff_platform", "aff_trace_key",
        ).forEach { put(it, ParamMatchReason.CLICK_ID) }

        // Share tokens (cross-site — e.g. Instagram attaches igsh/igshid/igsi to external links)
        listOf(
            "igshid", "igsh", "igsi", "sr_share", "share_id", "share_app_id",
            "sender_device", "is_from_webapp", "is_copy_url", "web_id",
            "mibextid", "__twitter_impression",
        ).forEach { put(it, ParamMatchReason.SHARE_TOKEN) }

        // Referrer & attribution
        listOf(
            "fb_ref", "fb_source", "fb_comment_id", "ref_src", "ref_url", "refsrc",
            "guccounter", "guce_referrer", "guce_referrer_sig", "wprov",
            "action_object_map", "action_type_map", "action_ref_map",
        ).forEach { put(it, ParamMatchReason.REFERRER) }

        // Analytics & email marketing
        listOf(
            "_gl", "_openstat", "spm", "mkt_tok", "ck_subscriber_id", "_kx",
            "_hsenc", "_hsmi", "__hstc", "__hssc", "__hsfp", "hsctatracking",
            "dm_i", "ml_subscriber", "ml_subscriber_hash",
            "_bta_tid", "_bta_c", "gdfms", "gdftrk", "gdffi",
        ).forEach { put(it, ParamMatchReason.EMAIL) }

        // Google Search / general SERP noise
        listOf(
            "ved", "ei", "oq", "gs_lcrp", "gs_lcp", "sourceid", "aqs", "bih", "biw",
            "rlz", "sxsrf", "sca_esv", "uact", "iflsig", "sclient",
        ).forEach { put(it, ParamMatchReason.ANALYTICS) }
    }

    val REDIRECT_RULES: List<RedirectRule> = listOf(
        RedirectRule(
            label = "Facebook redirect",
            matches = { host, path ->
                (host == "l.facebook.com" || host == "lm.facebook.com" || host == "m.facebook.com") &&
                    path.startsWith("/l.php")
            },
            queryKeys = listOf("u"),
        ),
        RedirectRule(
            label = "Instagram redirect",
            matches = { host, _ -> host == "l.instagram.com" },
            queryKeys = listOf("u"),
        ),
        RedirectRule(
            label = "Threads redirect",
            matches = { host, _ -> host == "l.threads.net" || host == "l.threads.com" },
            queryKeys = listOf("u"),
        ),
        RedirectRule(
            label = "Google redirect",
            matches = { host, path -> isGoogleDomain(host) && path == "/url" },
            queryKeys = listOf("url", "q"),
        ),
        RedirectRule(
            label = "Google Ads click",
            matches = { host, path ->
                (host == "googleadservices.com" || host == "www.googleadservices.com") &&
                    path.startsWith("/pagead/aclk")
            },
            queryKeys = listOf("adurl"),
        ),
        RedirectRule(
            label = "Reddit outbound",
            matches = { host, _ -> host == "out.reddit.com" },
            queryKeys = listOf("url"),
        ),
        RedirectRule(
            label = "Reddit Mail click",
            matches = { host, path ->
                host == "click.redditmail.com" && path.startsWith("/cl0/")
            },
            pathExtractor = { path ->
                REDDIT_MAIL_REDIRECT_REGEX.find(path)?.groupValues?.getOrNull(1)
            },
        ),
        RedirectRule(
            label = "YouTube redirect",
            matches = { host, path ->
                (host == "youtube.com" || host == "www.youtube.com" || host == "m.youtube.com") &&
                    path == "/redirect"
            },
            queryKeys = listOf("q"),
        ),
        RedirectRule(
            label = "Outlook SafeLink",
            matches = { host, _ -> host.endsWith("safelinks.protection.outlook.com") },
            queryKeys = listOf("url"),
        ),
        RedirectRule(
            label = "LinkedIn redirect",
            matches = { host, path ->
                (host == "linkedin.com" || host == "www.linkedin.com") && path.startsWith("/safety/go")
            },
            queryKeys = listOf("url"),
        ),
        RedirectRule(
            label = "Bluesky redirect",
            matches = { host, path -> host == "go.bsky.app" && path.startsWith("/redirect") },
            queryKeys = listOf("u"),
        ),
        RedirectRule(
            label = "WhatsApp redirect",
            matches = { host, path -> host == "l.wl.co" && path.startsWith("/l") },
            queryKeys = listOf("u"),
        ),
        RedirectRule(
            label = "Tumblr redirect",
            matches = { host, path -> host == "t.umblr.com" && path.startsWith("/redirect") },
            queryKeys = listOf("z"),
        ),
        RedirectRule(
            label = "VK redirect",
            matches = { host, path ->
                (host == "vk.com" || host == "m.vk.com") && path.startsWith("/away.php")
            },
            queryKeys = listOf("to"),
        ),
        RedirectRule(
            label = "Geniuslink redirect",
            matches = { host, path ->
                host == "target.georiot.com" && path.startsWith("/proxy.ashx")
            },
            queryKeys = listOf("gr_url"),
        ),
        RedirectRule(
            label = "LinkSynergy redirect",
            matches = { host, path ->
                host == "click.linksynergy.com" && path.startsWith("/link")
            },
            queryKeys = listOf("murl"),
        ),
    )

    val DOMAIN_RULES: List<DomainRule> = listOf(
        // X / Twitter — uses allowlist on post/profile/media paths to defeat rotating share keys
        // (e.g. s=, t=, a=, EC=, WB=, M5=, 2N= introduced late 2026).
        DomainRule(
            label = "X / Twitter",
            matchesHost = ::isXOrTwitterHost,
            stripExact = mapOf(
                "s" to ParamMatchReason.SHARE_SOURCE,
                "t" to ParamMatchReason.SHARE_TOKEN,
                "a" to ParamMatchReason.SHARE_TOKEN,
                "cxt" to ParamMatchReason.ANALYTICS,
                "cn" to ParamMatchReason.EMAIL,
                "via" to ParamMatchReason.SHARE_SOURCE,
                "mx" to ParamMatchReason.ANALYTICS,
                "ref_src" to ParamMatchReason.REFERRER,
                "ref_url" to ParamMatchReason.REFERRER,
                "refsrc" to ParamMatchReason.REFERRER,
                "twclid" to ParamMatchReason.CLICK_ID,
                "__twitter_impression" to ParamMatchReason.ANALYTICS,
                "original_referer" to ParamMatchReason.REFERRER,
                "tw_p" to ParamMatchReason.ANALYTICS,
            ),
            stripDynamic = { keyRaw, _, value, pathLower ->
                when {
                    X_TWO_CHAR_KEY_REGEX.matches(keyRaw) && BASE64URL_TOKEN_REGEX.matches(value) ->
                        ParamMatchReason.ROTATING_TOKEN
                    keyRaw.equals("src", ignoreCase = true) && !pathLower.startsWith("/search") ->
                        ParamMatchReason.SHARE_SOURCE
                    else -> null
                }
            },
            allowlistForPath = { pathLower ->
                val segments = pathSegments(pathLower)
                val first = segments.firstOrNull().orEmpty()
                when {
                    pathLower.startsWith("/search") -> X_SEARCH_ALLOWLIST
                    pathLower.startsWith("/intent/") || first == "share" -> X_INTENT_ALLOWLIST
                    segments.size >= 3 && segments[1] == "status" -> X_CONTENT_ALLOWLIST
                    first == "i" && segments.getOrNull(1) in setOf(
                        "status", "web", "article", "spaces", "broadcasts", "communities", "trending",
                    ) -> X_CONTENT_ALLOWLIST
                    first.isNotEmpty() && first !in X_RESERVED_ROOT_SEGMENTS -> X_CONTENT_ALLOWLIST
                    else -> null
                }
            },
        ),
        // Instagram — uses allowlist on post/reel/tv/story/profile paths to defeat IGShareIdParams
        // rotating 4-letter keys (stkn, srtk, xtok, vrfl, rpxt, psln, obrf, mdxt, exln, dlrf, cplk, lqvp, avpt...).
        DomainRule(
            label = "Instagram",
            matchesHost = ::isInstagramHost,
            stripExact = buildMap {
                listOf(
                    "igsh", "igshid", "igsi", "stkn", "srtk", "xtok", "vrfl", "rpxt",
                    "psln", "obrf", "mdxt", "exln", "dlrf", "cplk", "lqvp", "avpt",
                    "ig_rid", "ig_mid", "ig_cache_key", "dl_rf", "s",
                ).forEach { put(it, ParamMatchReason.SHARE_TOKEN) }
                put("fbclid", ParamMatchReason.CLICK_ID)
                put("mibextid", ParamMatchReason.SHARE_TOKEN)
                put("utm_source", ParamMatchReason.CAMPAIGN)
            },
            stripDynamic = { _, keyLower, value, pathLower ->
                val isContentPath = isInstagramContentPath(pathLower)
                if (isContentPath &&
                    IG_FOUR_LETTER_KEY_REGEX.matches(keyLower) &&
                    keyLower !in INSTAGRAM_CONTENT_ALLOWLIST &&
                    BASE64URL_TOKEN_REGEX.matches(value)
                ) {
                    ParamMatchReason.ROTATING_TOKEN
                } else {
                    null
                }
            },
            allowlistForPath = { pathLower ->
                if (isInstagramContentPath(pathLower)) INSTAGRAM_CONTENT_ALLOWLIST else null
            },
        ),
        // Threads — shares Meta's rotating share tokens and xmt/slof parameters.
        DomainRule(
            label = "Threads",
            matchesHost = ::isThreadsHost,
            stripExact = buildMap {
                listOf(
                    "xmt", "slof", "stkn", "igsh", "igshid", "igsi", "srtk", "xtok",
                    "vrfl", "rpxt", "psln", "obrf", "mdxt", "exln", "dlrf", "cplk",
                    "lqvp", "avpt", "ig_rid",
                ).forEach { put(it, ParamMatchReason.SHARE_TOKEN) }
                put("fbclid", ParamMatchReason.CLICK_ID)
                put("mibextid", ParamMatchReason.SHARE_TOKEN)
            },
            allowlistForPath = { pathLower ->
                val segments = pathSegments(pathLower)
                val first = segments.firstOrNull().orEmpty()
                when {
                    first == "t" -> THREADS_ALLOWLIST
                    first.startsWith("@") && (segments.size == 1 || segments.getOrNull(1) == "post") ->
                        THREADS_ALLOWLIST
                    else -> null
                }
            },
        ),
        // YouTube & YouTube Music
        DomainRule(
            label = "YouTube",
            matchesHost = ::isYouTubeHost,
            stripExact = mapOf(
                "si" to ParamMatchReason.SHARE_TOKEN,
                "is" to ParamMatchReason.SHARE_TOKEN,
                "pp" to ParamMatchReason.ANALYTICS,
                "feature" to ParamMatchReason.SHARE_SOURCE,
                "kw" to ParamMatchReason.CAMPAIGN,
                "ab_channel" to ParamMatchReason.ANALYTICS,
                "app" to ParamMatchReason.SHARE_SOURCE,
                "attribution_link" to ParamMatchReason.REFERRER,
                "embeds_euri" to ParamMatchReason.REFERRER,
                "embeds_origin" to ParamMatchReason.REFERRER,
                "embeds_referring_euri" to ParamMatchReason.REFERRER,
                "embeds_referring_origin" to ParamMatchReason.REFERRER,
                "embeds_widget_referrer" to ParamMatchReason.REFERRER,
                "source_ve_path" to ParamMatchReason.ANALYTICS,
                "cbrd" to ParamMatchReason.ANALYTICS,
                "ucbcb" to ParamMatchReason.ANALYTICS,
            ),
        ),
        // Facebook
        DomainRule(
            label = "Facebook",
            matchesHost = ::isFacebookHost,
            stripExact = mapOf(
                "fbclid" to ParamMatchReason.CLICK_ID,
                "mibextid" to ParamMatchReason.SHARE_TOKEN,
                "ref" to ParamMatchReason.REFERRER,
                "refid" to ParamMatchReason.REFERRER,
                "ref_component" to ParamMatchReason.REFERRER,
                "ref_page" to ParamMatchReason.REFERRER,
                "sfnsn" to ParamMatchReason.SHARE_SOURCE,
                "fs" to ParamMatchReason.ANALYTICS,
                "eav" to ParamMatchReason.ANALYTICS,
                "paipv" to ParamMatchReason.ANALYTICS,
                "rdid" to ParamMatchReason.SHARE_TOKEN,
                "share_url" to ParamMatchReason.SHARE_TOKEN,
                "notif_id" to ParamMatchReason.ANALYTICS,
                "notif_t" to ParamMatchReason.ANALYTICS,
                "acontext" to ParamMatchReason.ANALYTICS,
                "__cft__" to ParamMatchReason.ANALYTICS,
                "__tn__" to ParamMatchReason.ANALYTICS,
                "__xts__" to ParamMatchReason.ANALYTICS,
                "fref" to ParamMatchReason.REFERRER,
                "hc_ref" to ParamMatchReason.REFERRER,
                "hc_location" to ParamMatchReason.REFERRER,
                "pnref" to ParamMatchReason.REFERRER,
                "comment_tracking" to ParamMatchReason.ANALYTICS,
                "action_history" to ParamMatchReason.ANALYTICS,
            ),
            stripPrefixes = listOf(
                "fb_" to ParamMatchReason.ANALYTICS,
                "__cft__" to ParamMatchReason.ANALYTICS,
                "__xts__" to ParamMatchReason.ANALYTICS,
            ),
        ),
        // TikTok
        DomainRule(
            label = "TikTok",
            matchesHost = ::isTikTokHost,
            stripExact = buildMap {
                listOf(
                    "_r", "_t", "_d", "sec_uid", "sec_user_id", "u_code", "checksum",
                    "tt_from", "share_app_id", "share_item_id", "share_link_id",
                    "share_author_id", "share_music_id", "share_sign", "is_from_webapp",
                    "sender_device", "sender_web_id", "is_copy_url", "web_id",
                    "enable_checksum", "enter_from", "enter_method", "sharer_language",
                    "social_sharing", "ug_biz_name", "ug_campaign_id", "ug_source",
                    "embed_source", "refer", "referer_url", "referer_video_id",
                    "user_id", "language",
                ).forEach { put(it, ParamMatchReason.SHARE_TOKEN) }
            },
        ),
        // Reddit
        DomainRule(
            label = "Reddit",
            matchesHost = ::isRedditHost,
            stripExact = mapOf(
                "share_id" to ParamMatchReason.SHARE_TOKEN,
                "rdt" to ParamMatchReason.ANALYTICS,
                "rdt_cid" to ParamMatchReason.CLICK_ID,
                "ref" to ParamMatchReason.REFERRER,
                "ref_source" to ParamMatchReason.REFERRER,
                "ref_campaign" to ParamMatchReason.CAMPAIGN,
                "correlation_id" to ParamMatchReason.ANALYTICS,
                "correlator" to ParamMatchReason.ANALYTICS,
                "app_name" to ParamMatchReason.SHARE_SOURCE,
                "ios_app" to ParamMatchReason.SHARE_SOURCE,
                "android_app" to ParamMatchReason.SHARE_SOURCE,
                "\$deep_link" to ParamMatchReason.ANALYTICS,
                "\$3p" to ParamMatchReason.ANALYTICS,
                "\$original_url" to ParamMatchReason.REFERRER,
                "chained_posts" to ParamMatchReason.ANALYTICS,
            ),
        ),
        // Spotify & SoundCloud
        DomainRule(
            label = "Spotify",
            matchesHost = { host ->
                host == "open.spotify.com" || host == "spotify.link" || host == "soundcloud.com" ||
                    host.endsWith(".soundcloud.com")
            },
            stripExact = mapOf(
                "si" to ParamMatchReason.SHARE_TOKEN,
                "nd" to ParamMatchReason.ANALYTICS,
                "dlsi" to ParamMatchReason.SHARE_TOKEN,
                "context" to ParamMatchReason.ANALYTICS,
                "sp_cid" to ParamMatchReason.ANALYTICS,
                "pt" to ParamMatchReason.ANALYTICS,
                "pi" to ParamMatchReason.ANALYTICS,
                "go" to ParamMatchReason.ANALYTICS,
                "dl_branch" to ParamMatchReason.ANALYTICS,
                "dl_mobileapp" to ParamMatchReason.ANALYTICS,
                "flow_ctx" to ParamMatchReason.ANALYTICS,
                "flow_id" to ParamMatchReason.ANALYTICS,
            ),
        ),
        // Amazon
        DomainRule(
            label = "Amazon",
            matchesHost = ::isAmazonHost,
            stripExact = buildMap {
                listOf(
                    "tag", "linkcode", "camp", "creative", "creativeasin", "ascsubtag",
                ).forEach { put(it, ParamMatchReason.AFFILIATE) }
                listOf(
                    "ref", "ref_", "qid", "sr", "sprefix", "crid", "dib", "dib_tag",
                    "hvadid", "hvdev", "hvlocphy", "hvnetw", "hvqmt", "hvrand", "hvtargid",
                    "hydadcr", "mcid", "sbo", "social_share", "starsleft", "skiptwisterog",
                ).forEach { put(it, ParamMatchReason.ANALYTICS) }
            },
            stripPrefixes = listOf(
                "pf_rd_" to ParamMatchReason.ANALYTICS,
                "pd_rd_" to ParamMatchReason.ANALYTICS,
            ),
        ),
        // LinkedIn
        DomainRule(
            label = "LinkedIn",
            matchesHost = { host -> host == "linkedin.com" || host.endsWith(".linkedin.com") },
            stripExact = mapOf(
                "trk" to ParamMatchReason.ANALYTICS,
                "trkinfo" to ParamMatchReason.ANALYTICS,
                "trkemail" to ParamMatchReason.EMAIL,
                "lipi" to ParamMatchReason.ANALYTICS,
                "refid" to ParamMatchReason.REFERRER,
                "trackingid" to ParamMatchReason.ANALYTICS,
                "midtoken" to ParamMatchReason.EMAIL,
                "midsig" to ParamMatchReason.EMAIL,
                "ebp" to ParamMatchReason.ANALYTICS,
                "rcm" to ParamMatchReason.SHARE_TOKEN,
                "originalsubdomain" to ParamMatchReason.ANALYTICS,
            ),
        ),
        // AliExpress / Daraz / Shopee
        DomainRule(
            label = "Shopping",
            matchesHost = { host ->
                host.contains("aliexpress.") || host.contains("daraz.") || host.contains("shopee.")
            },
            stripExact = buildMap {
                listOf(
                    "pvid", "algo_pvid", "algo_exp_id", "aff_fcid", "aff_fsk", "aff_platform",
                    "sk", "aff_trace_key", "terminal_id", "afsmartredirect",
                    "pdp_npi", "utparam-url", "sourcetype", "srcsns", "spreadtype",
                    "social_params", "biztype", "businesstype", "shareid", "fromrankid",
                    "frompage", "pdp_ext_f", "curpageloguid", "tt",
                ).forEach { put(it, ParamMatchReason.AFFILIATE) }
            },
        ),
        // eBay
        DomainRule(
            label = "eBay",
            matchesHost = { host -> host.split('.').any { it == "ebay" } },
            stripExact = buildMap {
                listOf(
                    "mkevt", "mkcid", "mkrid", "campid", "customid", "toolid",
                    "ssspo", "sssrc", "ssuid", "widget_ver", "media", "_trkparms",
                    "_trksid", "hash",
                ).forEach { put(it, ParamMatchReason.AFFILIATE) }
            },
        ),
        // Bilibili
        DomainRule(
            label = "Bilibili",
            matchesHost = { host -> host == "bilibili.com" || host.endsWith(".bilibili.com") },
            stripExact = buildMap {
                listOf(
                    "vd_source", "seid", "share_source", "share_medium", "share_plat",
                    "share_session_id", "share_tag", "share_times", "copy_link",
                    "spm_id_from", "from_spmid", "bbid", "ts", "buvid", "unique_k",
                    "is_story_h5", "mid", "plat_id",
                ).forEach { put(it, ParamMatchReason.SHARE_TOKEN) }
            },
        ),
        // Substack
        DomainRule(
            label = "Substack",
            matchesHost = { host -> host == "substack.com" || host.endsWith(".substack.com") },
            stripExact = mapOf(
                "isfreemail" to ParamMatchReason.EMAIL,
                "isfromemail" to ParamMatchReason.EMAIL,
                "r" to ParamMatchReason.SHARE_TOKEN,
                "ref" to ParamMatchReason.REFERRER,
                "triedredirect" to ParamMatchReason.ANALYTICS,
            ),
        ),
        // Medium
        DomainRule(
            label = "Medium",
            matchesHost = { host -> host == "medium.com" || host.endsWith(".medium.com") },
            stripExact = mapOf(
                "source" to ParamMatchReason.REFERRER,
                "sk" to ParamMatchReason.SHARE_TOKEN,
                "gi" to ParamMatchReason.ANALYTICS,
            ),
        ),
        // Netflix
        DomainRule(
            label = "Netflix",
            matchesHost = { host -> host == "netflix.com" || host.endsWith(".netflix.com") },
            stripExact = mapOf(
                "trkid" to ParamMatchReason.ANALYTICS,
                "tctx" to ParamMatchReason.ANALYTICS,
            ),
        ),
        // Google Search
        DomainRule(
            label = "Google",
            matchesHost = ::isGoogleDomain,
            stripExact = mapOf(
                "usg" to ParamMatchReason.ANALYTICS,
                "sa" to ParamMatchReason.ANALYTICS,
            ),
        ),
        // Bing & DuckDuckGo
        DomainRule(
            label = "Bing",
            matchesHost = { host -> host == "bing.com" || host.endsWith(".bing.com") },
            stripExact = mapOf(
                "cvid" to ParamMatchReason.ANALYTICS,
                "form" to ParamMatchReason.ANALYTICS,
                "pc" to ParamMatchReason.ANALYTICS,
                "pq" to ParamMatchReason.ANALYTICS,
                "qpvt" to ParamMatchReason.ANALYTICS,
            ),
        ),
        DomainRule(
            label = "DuckDuckGo",
            matchesHost = { host -> host == "duckduckgo.com" || host.endsWith(".duckduckgo.com") },
            stripExact = mapOf(
                "t" to ParamMatchReason.ANALYTICS,
                "atb" to ParamMatchReason.ANALYTICS,
            ),
        ),
        // Pinterest
        DomainRule(
            label = "Pinterest",
            matchesHost = { host -> host.split('.').any { it == "pinterest" } },
            stripExact = mapOf(
                "e_t" to ParamMatchReason.ANALYTICS,
                "e_t_s" to ParamMatchReason.ANALYTICS,
                "e_t_cs" to ParamMatchReason.ANALYTICS,
                "ouuid" to ParamMatchReason.ANALYTICS,
                "pin_unauth" to ParamMatchReason.ANALYTICS,
                "invite_code" to ParamMatchReason.SHARE_TOKEN,
                "sender" to ParamMatchReason.SHARE_TOKEN,
            ),
        ),
        // WhatsApp
        DomainRule(
            label = "WhatsApp",
            matchesHost = { host -> host == "whatsapp.com" || host.endsWith(".whatsapp.com") },
            stripExact = mapOf(
                "link_source" to ParamMatchReason.SHARE_SOURCE,
                "link_medium" to ParamMatchReason.SHARE_SOURCE,
            ),
        ),
        // Snapchat
        DomainRule(
            label = "Snapchat",
            matchesHost = { host -> host == "snapchat.com" || host.endsWith(".snapchat.com") },
            stripExact = mapOf("share_id" to ParamMatchReason.SHARE_TOKEN),
        ),
        // Wikipedia
        DomainRule(
            label = "Wikipedia",
            matchesHost = { host -> host == "wikipedia.org" || host.endsWith(".wikipedia.org") },
            stripExact = mapOf("wprov" to ParamMatchReason.ANALYTICS),
        ),
    )

    fun isAmazonHost(host: String): Boolean = host.split('.').any { it == "amazon" || it == "amzn" }

    private fun isYouTubeHost(host: String): Boolean =
        host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtu.be" ||
            host == "youtube-nocookie.com" || host.endsWith(".youtube-nocookie.com")

    private fun isXOrTwitterHost(host: String): Boolean =
        host == "x.com" || host.endsWith(".x.com") ||
            host == "twitter.com" || host.endsWith(".twitter.com") ||
            host == "fxtwitter.com" || host.endsWith(".fxtwitter.com") ||
            host == "vxtwitter.com" || host.endsWith(".vxtwitter.com") ||
            host == "fixupx.com" || host.endsWith(".fixupx.com") ||
            host == "xcancel.com" || host.endsWith(".xcancel.com")

    private fun isInstagramHost(host: String): Boolean =
        host == "instagram.com" || host.endsWith(".instagram.com") ||
            host == "instagr.am" || host.endsWith(".instagr.am") ||
            host == "ddinstagram.com" || host.endsWith(".ddinstagram.com") ||
            host == "kkinstagram.com" || host.endsWith(".kkinstagram.com")

    private fun isThreadsHost(host: String): Boolean =
        host == "threads.net" || host.endsWith(".threads.net") ||
            host == "threads.com" || host.endsWith(".threads.com")

    private fun isFacebookHost(host: String): Boolean =
        host == "facebook.com" || host.endsWith(".facebook.com") ||
            host == "fb.com" || host.endsWith(".fb.com") ||
            host == "fb.watch"

    private fun isTikTokHost(host: String): Boolean =
        host == "tiktok.com" || host.endsWith(".tiktok.com") ||
            host == "tiktokv.com" || host.endsWith(".tiktokv.com")

    private fun isRedditHost(host: String): Boolean =
        host == "reddit.com" || host.endsWith(".reddit.com") || host == "redd.it"

    private fun isGoogleDomain(host: String): Boolean {
        val parts = host.split('.')
        val googleIdx = parts.indexOf("google")
        return googleIdx >= 0 && googleIdx < parts.lastIndex &&
            parts.drop(googleIdx + 1).all { it.length in 2..3 }
    }

    private fun isInstagramContentPath(pathLower: String): Boolean {
        val segments = pathSegments(pathLower)
        val first = segments.firstOrNull().orEmpty()
        if (first.isEmpty()) return false
        if (first in INSTAGRAM_CONTENT_ROOT_SEGMENTS) return true
        return segments.size == 1 && first !in INSTAGRAM_RESERVED_ROOT_SEGMENTS
    }

    private fun pathSegments(pathLower: String): List<String> =
        pathLower.split('/').filter { it.isNotEmpty() }
}
