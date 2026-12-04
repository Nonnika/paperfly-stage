package cn.paperfly.workbench.activation

/** Input grammar shared by the page and notification reply. Pairing codes are never persisted. */
class PairingInput private constructor(@JvmField val port: Int, @JvmField val code: String) {
    override fun toString(): String = "PairingInput(port=$port)"

    companion object {
        @JvmStatic
        fun port(value: String?): Int {
            if (value == null || value.trim().isEmpty()) return 0
            val text = value.trim()
            require(PORT.matches(text)) { "请输入 1–65535 的端口号" }
            val port = text.toInt()
            require(port in 1..65535) { "端口号应为 1–65535" }
            return port
        }

        @JvmStatic
        fun parse(input: String?, defaultPort: Int): PairingInput {
            val words: List<String> = if (input == null) emptyList() else input.trim().split(SPLIT)
            var port = defaultPort
            val code: String
            when (words.size) {
                1 -> code = words[0]
                2 -> {
                    port = port(words[0])
                    code = words[1]
                }
                else -> throw IllegalArgumentException("请输入 6 位配对码，或“配对端口 配对码”")
            }
            require(CODE.matches(code)) { "配对码需要 6 位数字" }
            require(port in 0..65535) { "配对端口无效" }
            return PairingInput(port, code)
        }

        private val PORT = Regex("[0-9]{1,5}")
        private val CODE = Regex("[0-9]{6}")
        private val SPLIT = Regex("[\\s:：,，]+")
    }
}
