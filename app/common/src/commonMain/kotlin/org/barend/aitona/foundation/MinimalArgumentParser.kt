package org.barend.aitona.foundation

/** Arguments having "-" or "--" are keys; then take the next token as their value ("-language nl"). */
class MinimalArgumentParser(argv: List<String>) {
    private val map = mutableMapOf<String, String>()
    init {
        var i = 0
        while (i < argv.size) {
            val arg = argv[i]
            if (arg.startsWith("-") && i + 1 < argv.size) {
                map[arg.trimStart('-')] = argv[i + 1]
                i += 2
            } else {
                i += 1
            }
        }
    }
    fun getString(key: String): String? = map[key]
}
