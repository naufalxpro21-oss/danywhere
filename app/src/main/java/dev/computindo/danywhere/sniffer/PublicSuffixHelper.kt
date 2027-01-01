package dev.computindo.danywhere.sniffer

/**
 * Pure JVM eTLD+1 helper covering common multi-level public suffixes
 * (Indonesian ccTLDs and widely used international second-level TLDs).
 */
object PublicSuffixHelper {
    private val MULTI_PART_SUFFIXES = setOf(
        // Indonesia
        "co.id", "web.id", "or.id", "ac.id", "go.id", "sch.id",
        "net.id", "my.id", "biz.id", "mil.id", "desa.id", "ponpes.id",
        // UK
        "co.uk", "org.uk", "ac.uk", "gov.uk", "net.uk", "me.uk", "ltd.uk", "plc.uk",
        // Australia / NZ
        "com.au", "net.au", "org.au", "edu.au", "gov.au", "id.au", "asn.au",
        "co.nz", "net.nz", "org.nz", "govt.nz", "ac.nz",
        // APAC
        "co.jp", "ne.jp", "or.jp", "ac.jp", "go.jp", "ed.jp", "gr.jp",
        "com.sg", "net.sg", "org.sg", "edu.sg", "gov.sg",
        "com.my", "net.my", "org.my", "edu.my", "gov.my",
        "com.ph", "net.ph", "org.ph", "edu.ph", "gov.ph",
        "com.vn", "net.vn", "org.vn", "edu.vn", "gov.vn",
        "co.th", "in.th", "ac.th", "or.th", "go.th",
        "com.tw", "net.tw", "org.tw", "edu.tw", "gov.tw",
        "com.hk", "net.hk", "org.hk", "edu.hk", "gov.hk",
        "co.kr", "ne.kr", "or.kr", "re.kr", "go.kr", "ac.kr",
        "co.in", "net.in", "org.in", "gen.in", "firm.in", "ind.in", "gov.in", "ac.in",
        "com.cn", "net.cn", "org.cn", "gov.cn", "edu.cn",
        // Americas / EMEA
        "com.br", "net.br", "org.br", "gov.br",
        "com.mx", "org.mx", "gob.mx",
        "com.ar", "net.ar", "org.ar",
        "com.tr", "net.tr", "org.tr", "gen.tr",
        "co.za", "org.za", "net.za", "gov.za",
        "com.ru", "net.ru", "org.ru",
        "co.il", "org.il", "net.il",
        "com.eg", "com.sa", "com.ae",
        "com.ua", "net.ua", "org.ua",
        "co.cc", "com.es", "org.es", "nom.es",
        // Common shared hosting / CDN suffixes
        "github.io", "gitlab.io", "pages.dev", "workers.dev", "netlify.app",
        "vercel.app", "web.app", "firebaseapp.com", "blogspot.com", "wordpress.com",
    )

    private val IPV4_REGEX = Regex("""^\d{1,3}(?:\.\d{1,3}){3}$""")

    /**
     * Returns the registrable domain (eTLD+1) for a normalized hostname.
     * Example: `ads.sub.example.co.id` -> `example.co.id`.
     */
    fun rootDomain(rawHost: String?): String {
        val host = AdBlockConfig.normalizeHost(rawHost) ?: return ""
        if (host == "localhost" || host.contains(':') || IPV4_REGEX.matches(host)) {
            return host
        }
        val parts = host.split('.').filter { it.isNotBlank() }
        if (parts.size <= 2) return host
        val lastTwo = "${parts[parts.size - 2]}.${parts[parts.size - 1]}"
        return if (lastTwo in MULTI_PART_SUFFIXES && parts.size >= 3) {
            parts.takeLast(3).joinToString(".")
        } else {
            lastTwo
        }
    }

    fun isSameSite(hostA: String?, hostB: String?): Boolean {
        val a = rootDomain(hostA)
        val b = rootDomain(hostB)
        return a.isNotEmpty() && b.isNotEmpty() && a == b
    }

    fun isThirdParty(requestHost: String?, pageHost: String?): Boolean {
        val reqRoot = rootDomain(requestHost)
        val pageRoot = rootDomain(pageHost)
        if (reqRoot.isEmpty() || pageRoot.isEmpty()) return false
        return reqRoot != pageRoot
    }
}
