package com.alfifi.tvtracker.core.domain.model

/**
 * The ceiling on a `?data=` share payload, in characters.
 *
 * A shared list or profile is entirely inside the URL, so the size of that URL is the size of the
 * work the app does on a link it did not write. Two layers enforce this ceiling — the deep-link
 * router (before the URI is parsed) and the importer (before the base64 is decoded) — and they
 * must agree: a router that admits a link the importer refuses is a dead end for the user, and an
 * importer that admits more than the router is a hole. The constant lives here, in the module both
 * of them depend on, so there is one number.
 *
 * Generous for a shared list with posters: the app's own links stay under ~2 KB.
 */
object SharePayloadLimits {

    const val MAX_CHARS: Int = 256 * 1024
}

/**
 * The one percent-decoder every share-payload reader uses.
 *
 * A `?data=` payload arrives percent-encoded (`%2B`/`%2F`/`%3D`) so the base64 alphabet survives a
 * query string, and messaging apps sometimes encode it a second time (`%252B`). The base64 and
 * URL-safe alphabets contain no `%`, so decoding repeatedly — bounded, until no `%XX` escape
 * remains — can only reconstruct the payload the sender wrote; it can never invent one. A literal
 * `+` stays a plus: in a payload it is base64, not a space. Callers that decode a *name* (where a
 * second pass could rewrite literal text) pass [MAX_PASSES] of 1.
 */
object SharePayloadDecoding {

    /** Most decoding passes one value ever needs: plain, once- and twice-encoded forms. */
    const val MAX_PASSES: Int = 3

    fun percentDecoded(value: String, maxPasses: Int = MAX_PASSES): String {
        var current = value
        repeat(maxPasses) {
            val next = decodeOnce(current)
            if (next == current) return current
            current = next
        }
        return current
    }

    /** Decodes each `%XX` escape as one UTF-8 byte; anything else passes through untouched. */
    private fun decodeOnce(value: String): String {
        val raw = value.toByteArray(Charsets.UTF_8)
        val decoded = java.io.ByteArrayOutputStream(raw.size)
        var index = 0
        while (index < raw.size) {
            val escaped = raw[index] == PERCENT_BYTE && index + 2 < raw.size
            val byte = if (escaped) {
                String(raw, index + 1, HEX_PAIR_LENGTH, Charsets.UTF_8).toIntOrNull(RADIX_HEX)
            } else {
                null
            }
            if (byte != null) {
                decoded.write(byte)
                index += HEX_ESCAPE_LENGTH
            } else {
                decoded.write(raw[index].toInt())
                index++
            }
        }
        return decoded.toString(Charsets.UTF_8.name())
    }

    private const val PERCENT_BYTE: Byte = 37
    private const val HEX_PAIR_LENGTH = 2
    private const val HEX_ESCAPE_LENGTH = 3
    private const val RADIX_HEX = 16
}
